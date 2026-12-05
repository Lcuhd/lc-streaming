package com.lcplayer.windows.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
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
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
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
 * Arquitetura e Diretrizes de Estabilidade:
 * 1. SEPARAÇÃO FÍSICA DA BARRAS DE CONTROLE (FORA DO AWT CANVAS):
 *    - O SwingPanel do VLCJ ocupa toda a área disponível no modo Fullscreen ou a região superior (weight 1f) no modo normal.
 *    - A barra de controles (Play/Pause, Nome do Canal, Mute/Unmute e Botão de Tela Cheia) é exibida exclusivamente no modo normal (!isFullscreen) em uma Surface Compose separada de 48.dp.
 * 2. ESTABILIDADE DE CONTAINER E ANULAÇÃO DE JANELAS ÓRFÃS:
 *    - Mantém a mesma instância do `EmbeddedMediaPlayerComponent` no mesmo nó da árvore durante toda a sessão.
 *    - Não move o `SwingPanel` entre containers diferentes, impedindo que o AWT recrie o handle nativo (HWND) ou abra janelas flutuantes desconectadas.
 * 3. TELA CHEIA REAL (FULLSCREEN IMERSIVO):
 *    - Em modo fullscreen, oculta completamente barras, bordas, arredondamentos e rodapés, deixando 100% da superfície para o vídeo nativo.
 *    - Captura a tecla ESC (`Key.Escape`) via `focusRequester` e `onPreviewKeyEvent`.
 * 4. FALLBACK AUTOMÁTICO PARA .TS:
 *    - Tenta inicialmente em .m3u8; em caso de erro, comuta automaticamente para .ts antes de exibir falha.
 */
@Composable
fun ComposeVlcPlayer(
    streamId: String,
    channelName: String,
    isFullscreen: Boolean = false,
    onToggleFullscreen: () -> Unit = {},
    onResolvePlaybackUrl: suspend (streamId: String, extension: String) -> String?,
    modifier: Modifier = Modifier
) {
    var isLibVlcAvailable by remember { mutableStateOf<Boolean?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var activeFormatExtension by remember { mutableStateOf("m3u8") }
    var hasAttemptedTsFallback by remember { mutableStateOf(false) }
    var retryTrigger by remember { mutableStateOf(0) }
    var isMuted by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }

    val coroutineScope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }

    // Garante foco do teclado para captura da tecla ESC no modo tela cheia
    LaunchedEffect(isFullscreen) {
        if (isFullscreen) {
            try {
                focusRequester.requestFocus()
            } catch (_: Throwable) {}
        }
    }

    // Reseta o controle de formato e fallback automático ao trocar de canal
    LaunchedEffect(streamId) {
        activeFormatExtension = "m3u8"
        hasAttemptedTsFallback = false
    }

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

    // Instanciação segura e ESTÁVEL do componente nativo SOMENTE quando a LibVLC for detectada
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

    // Registro e remoção determinística do ouvinte de eventos da LibVLC com Fallback Automático
    DisposableEffect(playerComponent, streamId) {
        val comp = playerComponent
        if (comp != null) {
            val mediaPlayer = comp.mediaPlayer()
            val boundStreamId = streamId

            val eventListener = object : MediaPlayerEventAdapter() {
                override fun playing(mediaPlayer: MediaPlayer?) {
                    coroutineScope.launch(Dispatchers.Main) {
                        if (streamId == boundStreamId) {
                            isLoading = false
                            errorMessage = null
                            isPlaying = true
                        }
                    }
                }

                override fun error(mediaPlayer: MediaPlayer?) {
                    coroutineScope.launch(Dispatchers.Main) {
                        if (streamId == boundStreamId) {
                            if (!hasAttemptedTsFallback && activeFormatExtension == "m3u8") {
                                // FALLBACK AUTOMÁTICO PARA MPEG-TS (.ts)
                                hasAttemptedTsFallback = true
                                activeFormatExtension = "ts"
                                isLoading = true
                                errorMessage = null
                            } else {
                                // Ambos os formatos (.m3u8 e .ts) falharam
                                isLoading = false
                                errorMessage = "Não foi possível conectar ao fluxo de vídeo do canal."
                                isPlaying = false
                            }
                        }
                    }
                }

                override fun buffering(mediaPlayer: MediaPlayer?, newCache: Float) {
                    if (newCache >= 100f) {
                        coroutineScope.launch(Dispatchers.Main) {
                            if (streamId == boundStreamId) {
                                isLoading = false
                            }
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

                    // Resolve a URL de reprodução direta no formato ativo sem expor credenciais
                    val url = onResolvePlaybackUrl(streamId, activeFormatExtension)

                    if (!url.isNullOrBlank()) {
                        // Preserva aspecto original do vídeo enviado pelo servidor
                        mediaPlayer.video().setAspectRatio(null)
                        mediaPlayer.media().play(url)
                    } else {
                        withContext(Dispatchers.Main) {
                            if (!hasAttemptedTsFallback && activeFormatExtension == "m3u8") {
                                // Tenta o formato .ts caso a resolução .m3u8 retorne nula
                                hasAttemptedTsFallback = true
                                activeFormatExtension = "ts"
                            } else {
                                isLoading = false
                                errorMessage = "URL de streaming indisponível ou credenciais da lista inválidas."
                            }
                        }
                    }
                } catch (_: Throwable) {
                    withContext(Dispatchers.Main) {
                        if (!hasAttemptedTsFallback && activeFormatExtension == "m3u8") {
                            hasAttemptedTsFallback = true
                            activeFormatExtension = "ts"
                        } else {
                            isLoading = false
                            errorMessage = "Falha ao iniciar o reprodutor de vídeo."
                        }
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

    val currentOnToggleFullscreen = rememberUpdatedState(onToggleFullscreen)
    var lastEscHandledTime by remember { mutableStateOf(0L) }

    fun handleEscKey(): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastEscHandledTime < 400L) {
            return true
        }
        lastEscHandledTime = now

        if (isFullscreen) {
            currentOnToggleFullscreen.value()
            return true
        }
        return false
    }

    // Captura restrita de eventos de teclado (ESC) e mouse (duplo clique) no Toolkit AWT quando o Canvas nativo possui foco
    DisposableEffect(playerComponent, isFullscreen) {
        val comp = playerComponent
        if (comp != null) {
            val videoCanvas = try {
                (comp as Any).javaClass.getMethod("videoSurfaceComponent").invoke(comp) as? java.awt.Component ?: comp
            } catch (_: Throwable) {
                comp
            }

            val mouseAdapter = object : java.awt.event.MouseAdapter() {
                override fun mouseClicked(e: java.awt.event.MouseEvent?) {
                    if (e != null && e.clickCount == 2 && javax.swing.SwingUtilities.isLeftMouseButton(e)) {
                        currentOnToggleFullscreen.value()
                    }
                }
            }

            val awtEventListener = java.awt.event.AWTEventListener { event ->
                if (event is java.awt.event.KeyEvent && event.id == java.awt.event.KeyEvent.KEY_PRESSED) {
                    val src = event.source as? java.awt.Component
                    if (src != null) {
                        val playerWindow = try {
                            javax.swing.SwingUtilities.getWindowAncestor(comp)
                        } catch (_: Throwable) {
                            null
                        }

                        val eventWindow = try {
                            javax.swing.SwingUtilities.getWindowAncestor(src)
                        } catch (_: Throwable) {
                            null
                        }

                        val isDescendant = try {
                            src == comp || src == videoCanvas || javax.swing.SwingUtilities.isDescendingFrom(src, comp)
                        } catch (_: Throwable) {
                            false
                        }

                        val isTargetWindow = if (playerWindow != null) {
                            (eventWindow == playerWindow) || isDescendant
                        } else {
                            isDescendant
                        }

                        if (isTargetWindow) {
                            if (event.keyCode == java.awt.event.KeyEvent.VK_ESCAPE) {
                                handleEscKey()
                            }
                        }
                    }
                }
            }

            try {
                videoCanvas.addMouseListener(mouseAdapter)
            } catch (_: Throwable) {}

            try {
                java.awt.Toolkit.getDefaultToolkit().addAWTEventListener(
                    awtEventListener,
                    java.awt.AWTEvent.KEY_EVENT_MASK
                )
            } catch (_: Throwable) {}

            onDispose {
                try {
                    videoCanvas.removeMouseListener(mouseAdapter)
                } catch (_: Throwable) {}

                try {
                    java.awt.Toolkit.getDefaultToolkit().removeAWTEventListener(awtEventListener)
                } catch (_: Throwable) {}
            }
        } else {
            onDispose {}
        }
    }

    val containerShape = if (isFullscreen) RoundedCornerShape(0.dp) else RoundedCornerShape(14.dp)
    val containerBorder = if (isFullscreen) BorderStroke(0.dp, Color.Transparent) else BorderStroke(1.dp, TvSurfaceVariant)

    Surface(
        modifier = modifier
            .then(
                if (isFullscreen) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                }
            )
            .clip(containerShape)
            .border(containerBorder, containerShape)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.Escape && isFullscreen) {
                    onToggleFullscreen()
                    true
                } else {
                    false
                }
            },
        color = Color.Black,
        shape = containerShape
    ) {
        val available = isLibVlcAvailable
        Column(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            when {
                // Estado 1: LibVLC não encontrada no Windows
                available == false -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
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
                }

                // Estado 2: Componente Swing e Player NATIVO ativo
                available == true && playerComponent != null -> {
                    // 1. ÁREA DE VÍDEO (SwingPanel com AWT Canvas em container isolado)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (isFullscreen) Modifier.fillMaxSize() else Modifier.weight(1f))
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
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
                                                // Alternância manual de formato (.ts x .m3u8)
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
                    }

                    // 2. BARRA DE CONTROLES SEPARADA FISICAMENTE DO CONTAINER DO VÍDEO (Exibida APENAS no modo normal / !isFullscreen)
                    if (!isFullscreen) {
                        Surface(
                            color = TvCardBackground,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .border(1.dp, TvSurfaceVariant)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp),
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
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isPlaying) Icons.Default.Tv else Icons.Default.PlayArrow,
                                            contentDescription = "Play/Pause",
                                            tint = TvSecondaryBlue,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))

                                    Text(
                                        text = channelName,
                                        color = TvTextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            val mp = playerComponent.mediaPlayer()
                                            isMuted = !isMuted
                                            mp.audio().setMute(isMuted)
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                            contentDescription = "Mute",
                                            tint = if (isMuted) StatusErrorText else TvSecondaryBlue,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(6.dp))

                                    // BOTÃO DE TELA CHEIA (FULLSCREEN REAL)
                                    IconButton(
                                        onClick = onToggleFullscreen,
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                            contentDescription = if (isFullscreen) "Sair da Tela Cheia (Esc)" else "Tela Cheia",
                                            tint = TvSecondaryBlue,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Estado 3: Checando LibVLC
                else -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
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
}
