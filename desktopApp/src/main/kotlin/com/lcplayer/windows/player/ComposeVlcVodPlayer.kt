package com.lcplayer.windows.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcplayer.windows.model.ContentProgressItem
import com.lcplayer.windows.model.PlaybackSessionIdentity
import com.lcplayer.windows.model.ProgressContentType
import com.lcplayer.windows.model.VodDetails
import com.lcplayer.windows.model.VodMovie
import com.lcplayer.windows.ui.theme.StatusErrorText
import com.lcplayer.windows.ui.theme.TvCardBackground
import com.lcplayer.windows.ui.theme.TvFocusBorder
import com.lcplayer.windows.ui.theme.TvSecondaryBlue
import com.lcplayer.windows.ui.theme.TvSurface
import com.lcplayer.windows.ui.theme.TvSurfaceVariant
import com.lcplayer.windows.ui.theme.TvTextPrimary
import com.lcplayer.windows.ui.theme.TvTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.caprica.vlcj.factory.discovery.NativeDiscovery
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import uk.co.caprica.vlcj.player.base.TrackDescription
import uk.co.caprica.vlcj.player.component.EmbeddedMediaPlayerComponent

/**
 * Componente nativo de reprodução de Filmes VOD e Episódios de Séries no LC Player Windows via VLCJ.
 *
 * Arquitetura e Recursos:
 * 1. SEPARAÇÃO FÍSICA DA BARRA DE CONTROLES (FORA DO AWT CANVAS):
 *    - O SwingPanel do VLCJ ocupa a região superior flexível (weight 1f) tanto no modo janela quanto no modo Fullscreen.
 *    - A barra de controles é exibida fora da superfície nativa AWT, em um container Compose flexível com altura mínima de 92.dp.
 * 2. AUTO-OCULTAMENTO DE CONTROLES (4S INATIVIDADE):
 *    - Os controles aparecem ao iniciar e desaparecem após 4 segundos de inatividade do mouse.
 *    - Reaparecem ao mover ou clicar o mouse.
 *    - Permanecem visíveis quando o vídeo está pausado ou o menu de legendas está aberto.
 * 3. CONTROLADOR DE SESSÃO E PROGRESSO EM REAL-TIME:
 *    - Gerencia e notifica a posição e duração através de VlcPlayerProgressHandler.
 */
@Composable
fun ComposeVlcVodPlayer(
    movie: VodMovie,
    details: VodDetails? = null,
    sessionIdentity: PlaybackSessionIdentity? = null,
    isFullscreen: Boolean = false,
    onToggleFullscreen: () -> Unit = {},
    onBackToDetails: () -> Unit = {},
    onResolvePlaybackUrl: suspend (streamId: String, extension: String?) -> String?,
    onSaveSessionProgress: ((session: PlaybackSessionIdentity, positionMs: Long, durationMs: Long, forceCompleted: Boolean, updatedAt: Long) -> Unit)? = null,
    onLoadSessionProgress: suspend (session: PlaybackSessionIdentity) -> ContentProgressItem? = { null },
    onMediaFinishedAndPlayNext: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var isLibVlcAvailable by remember { mutableStateOf<Boolean?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var retryTrigger by remember { mutableStateOf(0) }
    var isMuted by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }
    var hasTriggeredAutoPlay by remember(sessionIdentity, movie.streamId) { mutableStateOf(false) }

    var currentTimeMs by remember { mutableStateOf(0L) }
    var totalDurationMs by remember { mutableStateOf(0L) }
    var isUserSeeking by remember { mutableStateOf(false) }

    // Auto-ocultamento dos controles
    var isControlsVisible by remember { mutableStateOf(true) }
    var lastInteractionTime by remember { mutableStateOf(System.currentTimeMillis()) }

    // Legendas manuais (VLCJ Subpictures API)
    var isSubtitleMenuOpen by remember { mutableStateOf(false) }
    var subtitleTracks by remember { mutableStateOf<List<TrackDescription>>(emptyList()) }
    var selectedSubtitleTrackId by remember { mutableStateOf(-1) }

    val activeSession = sessionIdentity ?: remember(movie.streamId) {
        PlaybackSessionIdentity(
            listId = "",
            contentType = ProgressContentType.VOD,
            contentId = movie.streamId
        )
    }

    var savedProgressItem by remember(activeSession) { mutableStateOf<ContentProgressItem?>(null) }
    var resumeState by remember(activeSession) { mutableStateOf(ResumeState.LOADING) }
    var progressLoadCompleted by remember(activeSession) { mutableStateOf(false) }
    var resumeController by remember(activeSession) { mutableStateOf<VodResumeController?>(null) }

    val currentOnSaveSessionProgress = rememberUpdatedState(onSaveSessionProgress)
    val currentResumeState = rememberUpdatedState(resumeState)

    fun isSaveAuthorized(currentPos: Long): Boolean {
        val ctrl = resumeController ?: return false
        return ctrl.isSaveAuthorized(currentPos)
    }

    val progressHandler = remember(activeSession) {
        VlcPlayerProgressHandler(
            session = activeSession,
            onSaveProgress = { session, pos, dur, completed, timestamp ->
                if (isSaveAuthorized(pos)) {
                    currentOnSaveSessionProgress.value?.invoke(session, pos, dur, completed, timestamp)
                } else {
                    println("[LCPlayer VodPlayer] onSaveProgress blocked by authorization guard for session $session at pos $pos")
                }
            }
        )
    }

    val coroutineScope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }

    val movieTitle = details?.title ?: movie.name
    val extension = details?.containerExtension ?: movie.containerExtension ?: "mp4"

    // Foco inicial do teclado para captura de atalhos no Compose
    LaunchedEffect(Unit) {
        try {
            focusRequester.requestFocus()
        } catch (_: Throwable) {}
    }

    LaunchedEffect(isFullscreen) {
        try {
            focusRequester.requestFocus()
        } catch (_: Throwable) {}
    }

    // Função thread-safe para atualização de estado do Compose a partir de eventos AWT
    fun triggerUserInteraction() {
        val now = System.currentTimeMillis()
        coroutineScope.launch(Dispatchers.Main) {
            lastInteractionTime = now
            if (!isControlsVisible) {
                isControlsVisible = true
            }
        }
    }

    // Timer de auto-ocultamento dos controles (4 segundos de inatividade enquanto reproduz)
    LaunchedEffect(isControlsVisible, isPlaying, isUserSeeking, isSubtitleMenuOpen, lastInteractionTime) {
        if (isControlsVisible && isPlaying && !isUserSeeking && !isSubtitleMenuOpen) {
            delay(4000)
            isControlsVisible = false
        }
    }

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

    fun getCurrentPlayerPosition(): Long {
        val comp = playerComponent ?: return currentTimeMs
        return try {
            val t = comp.mediaPlayer().status().time()
            if (t > 0L) t else currentTimeMs
        } catch (_: Throwable) {
            currentTimeMs
        }
    }

    fun safeOnPause() {
        val pos = getCurrentPlayerPosition()
        if (isSaveAuthorized(pos)) {
            progressHandler.onPause(pos, totalDurationMs)
        } else {
            println("[LCPlayer VodPlayer] onPause blocked: resumption pending or loading (state=${currentResumeState.value}, pos=$pos)")
        }
    }

    fun safeOnPlayerExit() {
        val pos = getCurrentPlayerPosition()
        if (isSaveAuthorized(pos)) {
            progressHandler.onPlayerExit(pos, totalDurationMs)
        } else {
            println("[LCPlayer VodPlayer] onPlayerExit blocked: resumption pending or loading (state=${currentResumeState.value}, pos=$pos)")
        }
    }

    // Captura restrita de eventos de mouse no videoSurfaceComponent do VLCJ e na janela ativa do LC Player
    DisposableEffect(playerComponent) {
        val comp = playerComponent
        if (comp != null) {
            val mouseAdapter = object : java.awt.event.MouseAdapter() {
                override fun mouseMoved(e: java.awt.event.MouseEvent?) {
                    triggerUserInteraction()
                }

                override fun mouseDragged(e: java.awt.event.MouseEvent?) {
                    triggerUserInteraction()
                }

                override fun mouseClicked(e: java.awt.event.MouseEvent?) {
                    triggerUserInteraction()
                }

                override fun mousePressed(e: java.awt.event.MouseEvent?) {
                    triggerUserInteraction()
                }
            }

            val videoCanvas = try {
                (comp as Any).javaClass.getMethod("videoSurfaceComponent").invoke(comp) as? java.awt.Component ?: comp
            } catch (_: Throwable) {
                comp
            }

            val awtEventListener = java.awt.event.AWTEventListener { event ->
                if (event is java.awt.event.MouseEvent) {
                    when (event.id) {
                        java.awt.event.MouseEvent.MOUSE_MOVED,
                        java.awt.event.MouseEvent.MOUSE_DRAGGED,
                        java.awt.event.MouseEvent.MOUSE_PRESSED,
                        java.awt.event.MouseEvent.MOUSE_RELEASED,
                        java.awt.event.MouseEvent.MOUSE_CLICKED -> {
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
                                    triggerUserInteraction()
                                }
                            }
                        }
                    }
                }
            }

            try {
                videoCanvas.addMouseMotionListener(mouseAdapter)
                videoCanvas.addMouseListener(mouseAdapter)
            } catch (_: Throwable) {}

            try {
                java.awt.Toolkit.getDefaultToolkit().addAWTEventListener(
                    awtEventListener,
                    java.awt.AWTEvent.MOUSE_EVENT_MASK or java.awt.AWTEvent.MOUSE_MOTION_EVENT_MASK
                )
            } catch (_: Throwable) {}

            onDispose {
                try {
                    videoCanvas.removeMouseMotionListener(mouseAdapter)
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

    var lastEscHandledTime by remember { mutableStateOf(0L) }

    // Função unificada com proteção contra duplicidade para tratamento do ESC
    fun handleEscKey(): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastEscHandledTime < 400L) {
            return true
        }
        lastEscHandledTime = now

        return if (isSubtitleMenuOpen) {
            isSubtitleMenuOpen = false
            true
        } else if (isFullscreen) {
            onToggleFullscreen()
            true
        } else {
            onBackToDetails()
            true
        }
    }

    // Captura restrita de eventos de teclado (ESC, Espaço, Setas) no Toolkit AWT quando o Canvas nativo possui o foco OS no Fullscreen
    DisposableEffect(playerComponent) {
        val comp = playerComponent
        if (comp != null) {
            val videoCanvas = try {
                (comp as Any).javaClass.getMethod("videoSurfaceComponent").invoke(comp) as? java.awt.Component ?: comp
            } catch (_: Throwable) {
                comp
            }

            val awtKeyListener = java.awt.event.AWTEventListener { event ->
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
                            triggerUserInteraction()

                            coroutineScope.launch(Dispatchers.Main) {
                                when (event.keyCode) {
                                    java.awt.event.KeyEvent.VK_ESCAPE -> {
                                        handleEscKey()
                                    }
                                    java.awt.event.KeyEvent.VK_SPACE -> {
                                        try {
                                            val mp = comp.mediaPlayer()
                                            if (isPlaying) {
                                                mp.controls().pause()
                                                isPlaying = false
                                                safeOnPause()
                                            } else {
                                                mp.controls().play()
                                                isPlaying = true
                                            }
                                        } catch (_: Throwable) {}
                                    }
                                    java.awt.event.KeyEvent.VK_LEFT -> {
                                        try {
                                            val newTime = (currentTimeMs - 10000L).coerceAtLeast(0L)
                                            currentTimeMs = newTime
                                            comp.mediaPlayer().controls().setTime(newTime)
                                            progressHandler?.onSeekFinished(newTime, totalDurationMs)
                                        } catch (_: Throwable) {}
                                    }
                                    java.awt.event.KeyEvent.VK_RIGHT -> {
                                        try {
                                            val targetMax = if (totalDurationMs > 0) totalDurationMs else currentTimeMs + 10000L
                                            val newTime = (currentTimeMs + 10000L).coerceAtMost(targetMax)
                                            currentTimeMs = newTime
                                            comp.mediaPlayer().controls().setTime(newTime)
                                            progressHandler?.onSeekFinished(newTime, totalDurationMs)
                                        } catch (_: Throwable) {}
                                    }
                                }
                            }
                        }
                    }
                }
            }

            try {
                java.awt.Toolkit.getDefaultToolkit().addAWTEventListener(
                    awtKeyListener,
                    java.awt.AWTEvent.KEY_EVENT_MASK
                )
            } catch (_: Throwable) {}

            onDispose {
                try {
                    java.awt.Toolkit.getDefaultToolkit().removeAWTEventListener(awtKeyListener)
                } catch (_: Throwable) {}
            }
        } else {
            onDispose {}
        }
    }

    // Registro determinístico do ouvinte de eventos do VLCJ e legendas
    DisposableEffect(playerComponent, activeSession) {
        val comp = playerComponent
        if (comp != null) {
            val mediaPlayer = comp.mediaPlayer()
            val boundSession = activeSession
            val targetStreamId = boundSession.episodeId?.takeIf { it.isNotBlank() } ?: boundSession.contentId

            val eventListener = object : MediaPlayerEventAdapter() {
                override fun playing(mediaPlayer: MediaPlayer?) {
                    coroutineScope.launch(Dispatchers.Main) {
                        if (activeSession == boundSession && movie.streamId == targetStreamId) {
                            isLoading = false
                            errorMessage = null
                            isPlaying = true

                            val ctrl = resumeController
                            if (ctrl != null) {
                                ctrl.onPlaying()
                                resumeState = ctrl.resumeState
                                val targetPos = ctrl.resumePositionMs

                                if (ctrl.resumeState == ResumeState.PENDING_SEEK && targetPos > 0L) {
                                    try {
                                        comp.mediaPlayer().controls().setTime(targetPos)
                                        println("[LCPlayer VodPlayer] Requested async resume seek to target=$targetPos ms")

                                        coroutineScope.launch {
                                            delay(3000)
                                            val currentCtrl = resumeController
                                            if (currentCtrl != null && currentCtrl.resumeState == ResumeState.PENDING_SEEK) {
                                                currentCtrl.onTimeoutFallback()
                                                resumeState = currentCtrl.resumeState
                                                println("[LCPlayer VodPlayer] Resume seek timeout/fallback triggered. Checkpoint protected.")
                                            }
                                        }
                                    } catch (e: Throwable) {
                                        println("[LCPlayer VodPlayer] Failed to apply resume seek: ${e.message}")
                                        ctrl.onTimeoutFallback()
                                        resumeState = ctrl.resumeState
                                    }
                                }
                            }

                            // Força a ativação e desmutagem do dispositivo de áudio do LibVLC após a abertura da mídia
                            try {
                                comp.mediaPlayer().audio().setMute(isMuted)
                                comp.mediaPlayer().audio().setVolume(100)
                            } catch (_: Throwable) {}

                            // Detecta as faixas de legendas disponíveis no VLCJ após o carregamento da mídia
                            try {
                                val tracks = mediaPlayer?.subpictures()?.trackDescriptions() ?: emptyList()
                                subtitleTracks = tracks
                                selectedSubtitleTrackId = mediaPlayer?.subpictures()?.track() ?: -1
                            } catch (_: Throwable) {}
                        }
                    }
                }

                override fun timeChanged(mediaPlayer: MediaPlayer?, newTime: Long) {
                    coroutineScope.launch(Dispatchers.Main) {
                        if (activeSession == boundSession && movie.streamId == targetStreamId && !isUserSeeking) {
                            val ctrl = resumeController
                            if (ctrl == null || !ctrl.progressLoadCompleted) {
                                return@launch
                            }

                            val authorized = ctrl.onTimeChanged(newTime)
                            resumeState = ctrl.resumeState

                            if (!authorized) {
                                return@launch
                            }

                            currentTimeMs = newTime
                            if (isSaveAuthorized(newTime)) {
                                progressHandler.onTimeChanged(newTime, totalDurationMs, isPlaying, isUserSeeking)
                            }
                        }
                    }
                }

                override fun lengthChanged(mediaPlayer: MediaPlayer?, newLength: Long) {
                    coroutineScope.launch(Dispatchers.Main) {
                        if (activeSession == boundSession && movie.streamId == targetStreamId) {
                            totalDurationMs = newLength
                        }
                    }
                }

                override fun finished(mediaPlayer: MediaPlayer?) {
                    coroutineScope.launch(Dispatchers.Main) {
                        if (activeSession == boundSession && movie.streamId == targetStreamId) {
                            isPlaying = false
                            progressHandler.onMediaFinished(totalDurationMs)

                            if (activeSession.contentType == ProgressContentType.SERIES && !hasTriggeredAutoPlay && onMediaFinishedAndPlayNext != null) {
                                hasTriggeredAutoPlay = true
                                onMediaFinishedAndPlayNext()
                            }
                        }
                    }
                }

                override fun error(mediaPlayer: MediaPlayer?) {
                    coroutineScope.launch(Dispatchers.Main) {
                        if (activeSession == boundSession && movie.streamId == targetStreamId) {
                            isLoading = false
                            errorMessage = "Não foi possível reproduzir o vídeo do filme."
                            isPlaying = false
                        }
                    }
                }
            }

            mediaPlayer.events().addMediaPlayerEventListener(eventListener)

            onDispose {
                try {
                    mediaPlayer.events().removeMediaPlayerEventListener(eventListener)
                } catch (_: Throwable) {}

                if (boundSession.listId.isNotBlank() && boundSession.contentId.isNotBlank()) {
                    safeOnPlayerExit()
                }
            }
        } else {
            onDispose {}
        }
    }

    // Resolução e início da reprodução no VLCJ
    LaunchedEffect(activeSession, isLibVlcAvailable, retryTrigger) {
        if (isLibVlcAvailable == true && playerComponent != null) {
            isLoading = true
            errorMessage = null
            currentTimeMs = 0L
            totalDurationMs = 0L
            subtitleTracks = emptyList()
            selectedSubtitleTrackId = -1
            isSubtitleMenuOpen = false
            resumeState = ResumeState.LOADING
            progressLoadCompleted = false

            // 1. Recupera o progresso ANTES de iniciar a reprodução (padrão Android)
            val savedItem = withContext(Dispatchers.IO) {
                try {
                    onLoadSessionProgress(activeSession)
                } catch (_: Throwable) {
                    null
                }
            }
            savedProgressItem = savedItem
            val controller = VodResumeController(savedItem)
            resumeController = controller
            progressLoadCompleted = controller.progressLoadCompleted
            resumeState = controller.resumeState

            val mediaPlayer = playerComponent.mediaPlayer()

            withContext(Dispatchers.IO) {
                try {
                    if (mediaPlayer.status().isPlaying) {
                        mediaPlayer.controls().stop()
                    }

                    val url = onResolvePlaybackUrl(movie.streamId, extension)

                    if (!url.isNullOrBlank()) {
                        mediaPlayer.video().setAspectRatio(null)
                        try {
                            mediaPlayer.audio().setMute(isMuted)
                            mediaPlayer.audio().setVolume(100)
                        } catch (_: Throwable) {}
                        mediaPlayer.media().play(url)
                    } else {
                        withContext(Dispatchers.Main) {
                            isLoading = false
                            errorMessage = "URL do filme indisponível ou credenciais da lista inválidas."
                        }
                    }
                } catch (_: Throwable) {
                    withContext(Dispatchers.Main) {
                        isLoading = false
                        errorMessage = "Falha ao iniciar o reprodutor VOD de vídeo."
                    }
                }
            }
        }
    }

    DisposableEffect(playerComponent) {
        onDispose {
            playerComponent?.let { comp ->
                try {
                    val mp = comp.mediaPlayer()
                    if (mp.status().isPlaying) {
                        mp.controls().stop()
                    }
                    comp.release()
                } catch (_: Throwable) {}
            }
        }
    }

    val containerShape = if (isFullscreen) RoundedCornerShape(0.dp) else RoundedCornerShape(14.dp)
    val containerBorder = if (isFullscreen) BorderStroke(0.dp, Color.Transparent) else BorderStroke(1.dp, TvSurfaceVariant)

    val shouldShowControls = isControlsVisible || !isPlaying || isUserSeeking || isSubtitleMenuOpen

    Surface(
        modifier = modifier
            .then(
                if (isFullscreen) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier
                        .fillMaxWidth()
                        .height(480.dp)
                }
            )
            .clip(containerShape)
            .border(containerBorder, containerShape)
            .focusRequester(focusRequester)
            .focusable()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Move || event.type == PointerEventType.Press || event.type == PointerEventType.Enter) {
                            triggerUserInteraction()
                        }
                    }
                }
            }
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown) {
                    triggerUserInteraction()

                    when (keyEvent.key) {
                        Key.Escape -> {
                            handleEscKey()
                        }
                        Key.Spacebar -> {
                            playerComponent?.let { comp ->
                                try {
                                    val mp = comp.mediaPlayer()
                                    if (isPlaying) {
                                        mp.controls().pause()
                                        isPlaying = false
                                        safeOnPause()
                                    } else {
                                        mp.controls().play()
                                        isPlaying = true
                                    }
                                } catch (_: Throwable) {}
                            }
                            true
                        }
                        Key.DirectionLeft -> {
                            // Retroceder 10 segundos
                            playerComponent?.let { comp ->
                                try {
                                    val newTime = (currentTimeMs - 10000L).coerceAtLeast(0L)
                                    currentTimeMs = newTime
                                    comp.mediaPlayer().controls().setTime(newTime)
                                    progressHandler?.onSeekFinished(newTime, totalDurationMs)
                                } catch (_: Throwable) {}
                            }
                            true
                        }
                        Key.DirectionRight -> {
                            // Avançar 10 segundos
                            playerComponent?.let { comp ->
                                try {
                                    val targetMax = if (totalDurationMs > 0) totalDurationMs else currentTimeMs + 10000L
                                    val newTime = (currentTimeMs + 10000L).coerceAtMost(targetMax)
                                    currentTimeMs = newTime
                                    comp.mediaPlayer().controls().setTime(newTime)
                                    progressHandler?.onSeekFinished(newTime, totalDurationMs)
                                } catch (_: Throwable) {}
                            }
                            true
                        }
                        else -> false
                    }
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
                                text = "Instale o VLC Media Player 64-bit no Windows para assistir aos filmes.",
                                color = TvTextSecondary,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                available == true && playerComponent != null -> {
                    // 1. ÁREA DE VÍDEO DO FILME (Ocupa weight(1f) tanto no modo janela quanto no Fullscreen, garantindo espaço para a barra inferior quando visível)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        SwingPanel(
                            factory = { playerComponent },
                            modifier = Modifier.fillMaxSize()
                        )

                        // Camada de Loading
                        if (isLoading) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.75f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(
                                        color = TvSecondaryBlue,
                                        strokeWidth = 3.dp,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = "Carregando $movieTitle...",
                                        color = TvTextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        // Camada de Erro
                        if (errorMessage != null && !isLoading) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(TvCardBackground),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = StatusErrorText,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = errorMessage ?: "Falha na reprodução do filme",
                                        color = TvTextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedButton(
                                            onClick = onBackToDetails,
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TvSecondaryBlue)
                                        ) {
                                            Text("Voltar aos detalhes", fontSize = 12.sp)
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
                                            Text("Tentar novamente", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2. CONTROLES VOD COM AUTO-OCULTAMENTO FORA DO AWT CANVAS (MODO JANELA E FULLSCREEN)
                    AnimatedVisibility(
                        visible = shouldShowControls,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .wrapContentHeight()
                        ) {
                            // MENU DE LEGENDAS (CC) EXIBIDO NA ÁREA COMPOSE FORA DO CANVAS NATIVO
                            AnimatedVisibility(visible = isSubtitleMenuOpen) {
                                Surface(
                                    color = Color(0xFF0E1420),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, TvFocusBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Legendas (CC)",
                                                color = TvTextPrimary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )

                                            IconButton(
                                                onClick = { isSubtitleMenuOpen = false },
                                                modifier = Modifier.size(20.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = "Fechar",
                                                    tint = TvTextSecondary,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }

                                        // Opção: Desativadas
                                        val isOffSelected = selectedSubtitleTrackId == -1
                                        Surface(
                                            color = if (isOffSelected) TvSurface else Color.Transparent,
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    try {
                                                        playerComponent.mediaPlayer().subpictures().setTrack(-1)
                                                        selectedSubtitleTrackId = -1
                                                    } catch (_: Throwable) {}
                                                    isSubtitleMenuOpen = false
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = "Desativadas",
                                                    color = if (isOffSelected) TvSecondaryBlue else TvTextPrimary,
                                                    fontSize = 12.sp,
                                                    fontWeight = if (isOffSelected) FontWeight.Bold else FontWeight.Medium
                                                )
                                                if (isOffSelected) {
                                                    Icon(
                                                        imageVector = Icons.Default.Check,
                                                        contentDescription = null,
                                                        tint = TvSecondaryBlue,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                            }
                                        }

                                        val availableTracks = subtitleTracks.filter { it.id() != -1 }
                                        if (availableTracks.isEmpty()) {
                                            Text(
                                                text = "Nenhuma legenda disponível",
                                                color = TvTextSecondary,
                                                fontSize = 11.sp,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                            )
                                        } else {
                                            availableTracks.forEach { track ->
                                                val isTrackSelected = selectedSubtitleTrackId == track.id()
                                                val trackName = track.description()?.ifBlank { "Faixa ${track.id()}" } ?: "Faixa ${track.id()}"

                                                Surface(
                                                    color = if (isTrackSelected) TvSurface else Color.Transparent,
                                                    shape = RoundedCornerShape(6.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            try {
                                                                playerComponent.mediaPlayer().subpictures().setTrack(track.id())
                                                                selectedSubtitleTrackId = track.id()
                                                            } catch (_: Throwable) {}
                                                            isSubtitleMenuOpen = false
                                                        }
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Text(
                                                            text = trackName,
                                                            color = if (isTrackSelected) TvSecondaryBlue else TvTextPrimary,
                                                            fontSize = 12.sp,
                                                            fontWeight = if (isTrackSelected) FontWeight.Bold else FontWeight.Medium
                                                        )
                                                        if (isTrackSelected) {
                                                            Icon(
                                                                imageVector = Icons.Default.Check,
                                                                contentDescription = null,
                                                                tint = TvSecondaryBlue,
                                                                modifier = Modifier.size(14.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // BARRA DE CONTROLES INFERIOR RESERVADA (FORA DO AWT CANVAS)
                            Surface(
                                color = TvCardBackground,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .wrapContentHeight()
                                    .heightIn(min = 92.dp)
                                    .border(1.dp, TvSurfaceVariant)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    // Linha 1: Barra de Progresso / Seek Slider VOD
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Slider(
                                            value = currentTimeMs.toFloat(),
                                            onValueChange = { newTime ->
                                                isUserSeeking = true
                                                triggerUserInteraction()
                                                currentTimeMs = newTime.toLong()
                                            },
                                            onValueChangeFinished = {
                                                isUserSeeking = false
                                                triggerUserInteraction()
                                                try {
                                                    playerComponent.mediaPlayer().controls().setTime(currentTimeMs)
                                                    progressHandler?.onSeekFinished(currentTimeMs, totalDurationMs)
                                                } catch (_: Throwable) {}
                                            },
                                            valueRange = 0f..(totalDurationMs.coerceAtLeast(1L).toFloat()),
                                            colors = SliderDefaults.colors(
                                                thumbColor = TvSecondaryBlue,
                                                activeTrackColor = TvSecondaryBlue,
                                                inactiveTrackColor = TvSurfaceVariant
                                            ),
                                            modifier = Modifier.weight(1f)
                                        )

                                        Spacer(modifier = Modifier.width(12.dp))

                                        Text(
                                            text = "${formatTimeMs(currentTimeMs)} / ${formatTimeMs(totalDurationMs)}",
                                            color = TvTextSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }

                                    // Linha 2: Botões de Ação (Voltar, -10s, Play/Pause, +10s, Título, CC, Mute, Fullscreen)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            OutlinedButton(
                                                onClick = onBackToDetails,
                                                colors = ButtonDefaults.outlinedButtonColors(contentColor = TvSecondaryBlue),
                                                modifier = Modifier.height(32.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                                    contentDescription = "Voltar aos Detalhes",
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("◄ Voltar aos Detalhes", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }

                                            Spacer(modifier = Modifier.width(8.dp))

                                            // Botão -10s
                                            IconButton(
                                                onClick = {
                                                    triggerUserInteraction()
                                                    try {
                                                        val newTime = (currentTimeMs - 10000L).coerceAtLeast(0L)
                                                        currentTimeMs = newTime
                                                        playerComponent.mediaPlayer().controls().setTime(newTime)
                                                        progressHandler?.onSeekFinished(newTime, totalDurationMs)
                                                    } catch (_: Throwable) {}
                                                },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Replay10,
                                                    contentDescription = "Voltar 10s",
                                                    tint = TvSecondaryBlue,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }

                                            // Botão Play/Pause
                                            IconButton(
                                                onClick = {
                                                    triggerUserInteraction()
                                                    val mp = playerComponent.mediaPlayer()
                                                    if (isPlaying) {
                                                        mp.controls().pause()
                                                        isPlaying = false
                                                        safeOnPause()
                                                    } else {
                                                        mp.controls().play()
                                                        isPlaying = true
                                                    }
                                                },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                    contentDescription = "Play/Pause",
                                                    tint = TvSecondaryBlue,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }

                                            // Botão +10s
                                            IconButton(
                                                onClick = {
                                                    triggerUserInteraction()
                                                    try {
                                                        val targetMax = if (totalDurationMs > 0) totalDurationMs else currentTimeMs + 10000L
                                                        val newTime = (currentTimeMs + 10000L).coerceAtMost(targetMax)
                                                        currentTimeMs = newTime
                                                        playerComponent.mediaPlayer().controls().setTime(newTime)
                                                        progressHandler?.onSeekFinished(newTime, totalDurationMs)
                                                    } catch (_: Throwable) {}
                                                },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Forward10,
                                                    contentDescription = "Avançar 10s",
                                                    tint = TvSecondaryBlue,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }

                                            Spacer(modifier = Modifier.width(8.dp))

                                            Text(
                                                text = movieTitle,
                                                color = TvTextPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            // Botão de Legendas (CC)
                                            IconButton(
                                                onClick = {
                                                    triggerUserInteraction()
                                                    try {
                                                        subtitleTracks = playerComponent.mediaPlayer().subpictures().trackDescriptions() ?: emptyList()
                                                    } catch (_: Throwable) {}
                                                    isSubtitleMenuOpen = !isSubtitleMenuOpen
                                                },
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .background(if (selectedSubtitleTrackId != -1) TvSecondaryBlue.copy(alpha = 0.3f) else Color.Transparent, CircleShape)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.ClosedCaption,
                                                    contentDescription = "Legendas (CC)",
                                                    tint = if (selectedSubtitleTrackId != -1) TvSecondaryBlue else TvTextPrimary,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }

                                            Spacer(modifier = Modifier.width(4.dp))

                                            IconButton(
                                                onClick = {
                                                    triggerUserInteraction()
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

                                            IconButton(
                                                onClick = {
                                                    triggerUserInteraction()
                                                    onToggleFullscreen()
                                                },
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
                    }
                }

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

private fun formatTimeMs(timeMs: Long): String {
    if (timeMs <= 0) return "00:00"
    val totalSec = timeMs / 1000
    val seconds = totalSec % 60
    val minutes = (totalSec / 60) % 60
    val hours = totalSec / 3600
    return if (hours > 0) {
        String.format("%02d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}
