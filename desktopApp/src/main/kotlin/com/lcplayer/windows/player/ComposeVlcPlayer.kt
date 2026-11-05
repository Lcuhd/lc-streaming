package com.lcplayer.windows.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.awt.SwingPanel
import com.lcplayer.windows.ui.theme.StatusErrorText
import com.lcplayer.windows.ui.theme.TvCardBackground
import com.lcplayer.windows.ui.theme.TvSecondaryBlue
import com.lcplayer.windows.ui.theme.TvSurfaceVariant
import com.lcplayer.windows.ui.theme.TvTextPrimary
import com.lcplayer.windows.ui.theme.TvTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.caprica.vlcj.factory.discovery.NativeDiscovery
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import uk.co.caprica.vlcj.player.component.EmbeddedMediaPlayerComponent

/**
 * Componente isolado de reprodução de vídeo nativo no LC Player Windows.
 *
 * Diretrizes e Restrições de Ciclo de Vida:
 * 1. DETECÇÃO NATIVA DA LIBVLC ANTES DA INSTANCIAÇÃO:
 *    - Executa a descoberta da LibVLC 64-bit no Windows antes de instanciar o componente nativo.
 *    - Se a LibVLC estiver ausente ou falhar, cancela o carregamento e apresenta um erro claro sem spinner infinito.
 * 2. REUTILIZAÇÃO DO COMPONENTE NATIVO:
 *    - O EmbeddedMediaPlayerComponent é instanciado uma única vez e mantido durante trocas de canal.
 *    - É liberado (`release()`) estritamente quando o composable for descartado na saída da tela.
 * 3. DESACOPLAMENTO E SEGURANÇA DE THREADS:
 *    - Chamadas de eventos nativos da LibVLC são redirecionadas para a Thread Principal do Compose via Coroutines (`Dispatchers.Main`).
 *    - Operações I/O e de parada de vídeo nativo são executadas em `Dispatchers.IO` sem bloquear a UI.
 * 4. NENHUMA EXPOSIÇÃO DE CREDENCIAIS:
 *    - Resolução privada de URLs sem expor segredos na UI ou logs.
 */
@Composable
fun ComposeVlcPlayer(
    streamId: String,
    channelName: String,
    onResolvePlaybackUrl: suspend (streamId: String, extension: String) -> String?,
    modifier: Modifier = Modifier
) {
    var isLibVlcAvailable by remember { mutableStateOf<Boolean?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var activeFormatExtension by remember { mutableStateOf("m3u8") }
    var retryTrigger by remember { mutableStateOf(0) }
    var isMuted by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }

    val coroutineScope = rememberCoroutineScope()

    // Detecção prévia da LibVLC 64-bit no sistema antes da instanciação nativa
    LaunchedEffect(Unit) {
        val discovered = withContext(Dispatchers.IO) {
            try {
                NativeDiscovery().discover()
            } catch (_: Throwable) {
                false
            }
        }
        isLibVlcAvailable = discovered
        if (!discovered) {
            isLoading = false
            errorMessage = "LibVLC (VLC 64-bit) não foi encontrada no Windows."
        }
    }

    // Instanciação segura do componente nativo SOMENTE quando a LibVLC for detectada com sucesso
    val playerComponent = remember(isLibVlcAvailable) {
        if (isLibVlcAvailable == true) {
            try {
                EmbeddedMediaPlayerComponent()
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }
    }

    // Registro e remoção determinística do ouvinte de eventos da LibVLC
    DisposableEffect(playerComponent) {
        val comp = playerComponent
        if (comp != null) {
            val mediaPlayer = comp.mediaPlayer()
            val eventListener = object : MediaPlayerEventAdapter() {
                override fun playing(mediaPlayer: MediaPlayer?) {
                    coroutineScope.launch(Dispatchers.Main) {
                        isLoading = false
                        errorMessage = null
                        isPlaying = true
                    }
                }

                override fun error(mediaPlayer: MediaPlayer?) {
                    coroutineScope.launch(Dispatchers.Main) {
                        isLoading = false
                        errorMessage = "Não foi possível conectar ao fluxo de vídeo do canal."
                        isPlaying = false
                    }
                }

                override fun buffering(mediaPlayer: MediaPlayer?, newCache: Float) {
                    if (newCache >= 100f) {
                        coroutineScope.launch(Dispatchers.Main) {
                            isLoading = false
                        }
                    }
                }
            }

            mediaPlayer.events().addMediaPlayerEventListener(eventListener)

            onDispose {
                try {
                    mediaPlayer.events().removeMediaPlayerEventListener(eventListener)
                } catch (_: Throwable) {}
            }
        } else {
            onDispose {}
        }
    }

    // Troca de canais e reconexão não-bloqueante
    LaunchedEffect(streamId, isLibVlcAvailable, activeFormatExtension, retryTrigger) {
        if (isLibVlcAvailable == true && playerComponent != null) {
            isLoading = true
            errorMessage = null

            val mediaPlayer = playerComponent.mediaPlayer()

            withContext(Dispatchers.IO) {
                try {
                    // Parada nativa assíncrona para não travar a thread de interface
                    if (mediaPlayer.status().isPlaying) {
                        mediaPlayer.controls().stop()
                    }

                    // Resolução segura da URL
                    val url = onResolvePlaybackUrl(streamId, activeFormatExtension)

                    if (!url.isNullOrBlank()) {
                        // Preserva aspecto original do vídeo enviado pelo servidor
                        mediaPlayer.video().setAspectRatio(null)
                        mediaPlayer.media().play(url)
                    } else {
                        withContext(Dispatchers.Main) {
                            isLoading = false
                            errorMessage = "URL de streaming indisponível ou credenciais da lista inválidas."
                        }
                    }
                } catch (_: Throwable) {
                    withContext(Dispatchers.Main) {
                        isLoading = false
                        errorMessage = "Falha ao iniciar o reprodutor de vídeo."
                    }
                }
            }
        }
    }

    // Liberação ÚNICA de recursos nativos ao fechar/desmontar o composable da tela
    DisposableEffect(playerComponent) {
        onDispose {
            playerComponent?.let { comp ->
                try {
                    val mp = comp.mediaPlayer()
                    if (mp.status().isPlaying) {
                        mp.controls().stop()
                    }
                    comp.release()
                } catch (_: Throwable) {
                    // Ignora exceções na liberação do player
                }
            }
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(280.dp)
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, TvSurfaceVariant, RoundedCornerShape(14.dp)),
        color = Color.Black,
        shape = RoundedCornerShape(14.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val available = isLibVlcAvailable
            when {
                // Estado 1: LibVLC não encontrada no Windows
                available == false -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = TvSecondaryBlue,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "LibVLC (VLC 64-bit) não encontrada",
                            color = TvTextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Para testar a reprodução nativa de vídeo, instale o VLC Media Player 64-bit no Windows.",
                            color = TvTextSecondary,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Estado 2: Componente Swing e Player NATIVO ativo
                available == true && playerComponent != null -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        SwingPanel(
                            factory = {
                                playerComponent
                            },
                            modifier = Modifier.fillMaxSize()
                        )

                        // Camada de Loading (Carregando o fluxo)
                        if (isLoading) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.7f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(
                                        color = TvSecondaryBlue,
                                        strokeWidth = 3.dp,
                                        modifier = Modifier.size(32.dp)
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = "Conectando ao canal $channelName...",
                                        color = TvTextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        // Camada de Erro de Conexão ou Formato Indisponível
                        if (errorMessage != null && !isLoading) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(TvCardBackground),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = StatusErrorText,
                                        modifier = Modifier.size(32.dp)
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = errorMessage ?: "Falha na reprodução",
                                        color = TvTextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                // Tenta o formato alternativo (.ts se estava em .m3u8 ou vice-versa)
                                                activeFormatExtension = if (activeFormatExtension == "m3u8") "ts" else "m3u8"
                                            },
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TvSecondaryBlue)
                                        ) {
                                            Text(if (activeFormatExtension == "m3u8") "Tentar formato TS" else "Tentar formato HLS", fontSize = 11.sp)
                                        }

                                        OutlinedButton(
                                            onClick = {
                                                isLoading = true
                                                errorMessage = null
                                                retryTrigger++
                                            },
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TvTextPrimary)
                                        ) {
                                            Icon(imageVector = Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Reconectar", fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }

                        // Barra de Controles Rápidos de Áudio e Play/Pause no Rodapé
                        if (!isLoading && errorMessage == null) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .background(Color.Black.copy(alpha = 0.5f))
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                val mp = playerComponent.mediaPlayer()
                                                if (isPlaying) {
                                                    mp.controls().pause()
                                                    isPlaying = false
                                                } else {
                                                    mp.controls().play()
                                                    isPlaying = true
                                                }
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isPlaying) Icons.Default.Tv else Icons.Default.PlayArrow,
                                                contentDescription = "Play/Pause",
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(8.dp))

                                        Text(
                                            text = channelName,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            val mp = playerComponent.mediaPlayer()
                                            isMuted = !isMuted
                                            mp.audio().setMute(isMuted)
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                            contentDescription = "Mute",
                                            tint = if (isMuted) StatusErrorText else Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Estado 3: Checando LibVLC
                else -> {
                    CircularProgressIndicator(
                        color = TvSecondaryBlue,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}
