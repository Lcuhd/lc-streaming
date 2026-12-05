package com.lcplayer.windows

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.window.application
import com.lcplayer.windows.identity.WindowsIdentityStorage
import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.network.WindowsLcAdminApiClient
import com.lcplayer.windows.repository.WindowsDeviceRepository
import com.lcplayer.windows.ui.ActivationScreen
import com.lcplayer.windows.ui.ActivationUiState
import com.lcplayer.windows.ui.ActivationViewModel
import com.lcplayer.windows.ui.AppNavSection
import com.lcplayer.windows.ui.DeviceListsScreen
import com.lcplayer.windows.ui.HomeScreen
import com.lcplayer.windows.ui.LiveTvScreen
import com.lcplayer.windows.ui.SeriesCatalogScreen
import com.lcplayer.windows.ui.SettingsScreen
import com.lcplayer.windows.ui.VodMoviesScreen
import com.lcplayer.windows.ui.openWindowsReviewRuntime
import com.lcplayer.windows.ui.WindowsReviewRuntimeResult
import com.lcplayer.windows.ui.TrialAccessDialog
import com.lcplayer.windows.ui.theme.LCPlayerTheme
import com.lcplayer.windows.ui.theme.StatusErrorText
import com.lcplayer.windows.ui.theme.TvSecondaryBlue
import com.lcplayer.windows.ui.theme.TvSurfaceVariant
import com.lcplayer.windows.ui.theme.TvTextPrimary
import com.lcplayer.windows.ui.theme.TvTextSecondary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun main() = application {
    remember {
        System.getProperty("compose.application.resources.dir")
            ?.let { java.io.File(it, "vlc") }
            ?.takeIf {
                it.resolve("libvlc.dll").isFile &&
                        it.resolve("libvlccore.dll").isFile &&
                        it.resolve("plugins").isDirectory
            }
            ?.let {
                System.setProperty("jna.library.path", it.absolutePath)
            }
    }
    val repository = remember {
        val identityStorage = WindowsIdentityStorage()
        val apiClient = WindowsLcAdminApiClient()
        WindowsDeviceRepository(identityStorage, apiClient)
    }

    val viewModel = remember { ActivationViewModel(repository) }
    remember { viewModel.initialize() }

    var reviewViewModel by remember { mutableStateOf<ActivationViewModel?>(null) }
    var isTrialModalVisible by remember { mutableStateOf(false) }
    var trialErrorMessage by remember { mutableStateOf<String?>(null) }
    var trialIsLoading by remember { mutableStateOf(false) }
    var trialPinRequired by remember { mutableStateOf(false) }
    var pendingTrialDeviceId by remember { mutableStateOf("") }
    var pendingTrialKey by remember { mutableStateOf("") }
    var reviewJob by remember { mutableStateOf<Job?>(null) }

    val activeViewModel = reviewViewModel ?: viewModel
    val activeUiState by activeViewModel.uiState.collectAsState()

    val runReview: (String, String, String?) -> Unit = { dId, k, pin ->
        trialIsLoading = true
        trialErrorMessage = null
        reviewJob?.cancel()
        reviewJob = CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            try {
                when (val res = openWindowsReviewRuntime(repository, dId, k, pin)) {
                    is WindowsReviewRuntimeResult.Granted -> {
                        withContext(Dispatchers.Main) {
                            if (isActive) {
                                reviewViewModel = res.viewModel
                                isTrialModalVisible = false
                                trialIsLoading = false
                                trialPinRequired = false
                                trialErrorMessage = null
                                pendingTrialDeviceId = ""
                                pendingTrialKey = ""
                            } else {
                                res.viewModel.closeReviewSession()
                            }
                        }
                    }
                    is WindowsReviewRuntimeResult.Rejected -> {
                        withContext(Dispatchers.Main) {
                            if (isActive) {
                                trialErrorMessage = res.displayMessage
                                trialIsLoading = false
                            }
                        }
                    }
                    is WindowsReviewRuntimeResult.PinRequired -> {
                        withContext(Dispatchers.Main) {
                            if (isActive) {
                                pendingTrialDeviceId = dId
                                pendingTrialKey = k
                                trialPinRequired = true
                                trialIsLoading = false
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    trialIsLoading = false
                }
            }
        }
    }

    val windowState = rememberWindowState(size = DpSize(1280.dp, 720.dp))
    var previousPlacement by remember { mutableStateOf(WindowPlacement.Floating) }

    // Atualização reativa da propriedade windowState.placement para alternar o modo tela cheia do Windows
    LaunchedEffect(activeUiState.isFullscreen) {
        if (activeUiState.isFullscreen) {
            if (windowState.placement != WindowPlacement.Fullscreen) {
                previousPlacement = windowState.placement
            }
            windowState.placement = WindowPlacement.Fullscreen
        } else {
            if (windowState.placement == WindowPlacement.Fullscreen) {
                windowState.placement = if (previousPlacement == WindowPlacement.Maximized) {
                    WindowPlacement.Maximized
                } else {
                    WindowPlacement.Floating
                }
            }
        }
    }

    Window(
        onCloseRequest = {
            reviewJob?.cancel()
            reviewViewModel?.closeReviewSession()
            exitApplication()
        },
        title = if (reviewViewModel != null) "LC Player — Avaliação" else "LC Player",
        state = windowState,
        undecorated = true, // FIXO E PERMANENTE DESDE A INICIALIZAÇÃO (NUNCA ALTERADO EM TEMPO DE EXECUÇÃO)
        onPreviewKeyEvent = { false }
    ) {
        // Define a cor de fundo do frame nativo AWT para preto escuro (#040810), integrando ao tema do LC Player
        window.background = java.awt.Color(0x04, 0x08, 0x10)

        LCPlayerTheme {
            Column(modifier = Modifier.fillMaxSize().background(Color(0xFF040810))) {
                // Exibe a barra de título customizada escura APENAS no modo janela (!activeUiState.isFullscreen)
                if (!activeUiState.isFullscreen) {
                    CustomTitleBar(
                        title = if (reviewViewModel != null) "LC Player — Avaliação" else "LC Player",
                        windowState = windowState,
                        onCloseRequest = {
                            reviewJob?.cancel()
                            reviewViewModel?.closeReviewSession()
                            exitApplication()
                        },
                        isReviewActive = reviewViewModel != null,
                        onEndReview = {
                            reviewJob?.cancel()
                            reviewViewModel?.closeReviewSession()
                            reviewViewModel = null
                            pendingTrialDeviceId = ""
                            pendingTrialKey = ""
                        }
                    )
                }

                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    MainAppContent(
                        uiState = activeUiState,
                        viewModel = activeViewModel,
                        onCheckStatusOnline = { activeViewModel.checkStatusOnline() },
                        onRetryLoad = { activeViewModel.initialize() },
                        onSelectListAndOpenHome = { listId -> activeViewModel.selectListAndOpenHome(listId) },
                        onTogglePrimaryList = { listId -> activeViewModel.togglePrimaryList(listId) },
                        onReturnToListsFromHome = { activeViewModel.returnToListsFromHome() },
                        onOpenNavSection = { section -> activeViewModel.openNavSection(section) },
                        onSelectLiveCategory = { categoryId -> activeViewModel.selectLiveCategory(categoryId) },
                        onRefreshLiveCategories = { activeViewModel.loadLiveCategoriesForSelectedList(forceRefresh = true) },
                        onSelectStreamChannel = { streamId -> activeViewModel.selectStreamChannel(streamId) },
                        onUpdateChannelSearchQuery = { query -> activeViewModel.updateChannelSearchQuery(query) },
                        onRefreshCategoryStreams = { catId, catName -> activeViewModel.loadLiveStreamsForCategory(catId, catName, forceRefresh = true) },
                        onLoadAllLiveStreams = { forceRefresh -> activeViewModel.loadAllLiveStreamsForSelectedList(forceRefresh) },
                        onResolvePlaybackUrl = { streamId, ext -> activeViewModel.resolveLiveStreamPlaybackUrl(streamId, ext) },
                        onToggleFullscreen = { activeViewModel.toggleFullscreen() },
                        onOpenTrialAccess = { isTrialModalVisible = true }
                    )

                    if (activeUiState.isPromptingPinForPlayback) {
                        com.lcplayer.windows.ui.ParentalPlaybackPromptDialog(
                            onVerifyPin = { pin -> activeViewModel.verifyPinForProtectedPlayback(pin) },
                            onCancel = { activeViewModel.cancelProtectedPlaybackPrompt() }
                        )
                    }

                    if (isTrialModalVisible) {
                        TrialAccessDialog(
                            onDismiss = {
                                reviewJob?.cancel()
                                isTrialModalVisible = false
                                trialErrorMessage = null
                                trialPinRequired = false
                                trialIsLoading = false
                                pendingTrialDeviceId = ""
                                pendingTrialKey = ""
                            },
                            onOpenReview = { dId, k, pin, onComplete ->
                                runReview(dId, k, pin)
                                onComplete()
                            },
                            isLoading = trialIsLoading,
                            errorMessage = trialErrorMessage,
                            pinRequired = trialPinRequired,
                            onVerifyPinForReview = { pin, onComplete ->
                                runReview(pendingTrialDeviceId, pendingTrialKey, pin)
                                onComplete()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StartupLoadingScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF040810), Color(0xFF0B1930), Color(0xFF040810))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Image(
                painter = painterResource("lc_player_logo.png"),
                contentDescription = "Logo LC Player",
                modifier = Modifier.width(280.dp).height(110.dp),
                contentScale = ContentScale.Fit
            )
            Text(
                text = "LC Player",
                color = TvTextPrimary,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Preparando seu conteúdo...",
                color = TvTextSecondary,
                fontSize = 15.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            CircularProgressIndicator(
                modifier = Modifier.size(28.dp),
                color = TvSecondaryBlue,
                strokeWidth = 2.dp
            )
        }
    }
}

/**
 * Barra de Título Customizada Escura (Modo Janela) integrada à identidade visual do LC Player.
 */
@Composable
private fun FrameWindowScope.CustomTitleBar(
    title: String,
    windowState: WindowState,
    onCloseRequest: () -> Unit,
    isReviewActive: Boolean = false,
    onEndReview: (() -> Unit)? = null
) {
    WindowDraggableArea {
        Surface(
            color = if (isReviewActive) Color(0xFF1A0A0A) else Color(0xFF070C16),
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .border(BorderStroke(1.dp, if (isReviewActive) Color(0xFFFF5252).copy(alpha = 0.5f) else TvSurfaceVariant))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Título e Ícone da Aplicação
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Tv,
                        contentDescription = null,
                        tint = if (isReviewActive) Color(0xFFFF5252) else TvSecondaryBlue,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = title,
                        color = if (isReviewActive) Color(0xFFFF5252) else TvTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (isReviewActive && onEndReview != null) {
                        Spacer(modifier = Modifier.width(12.dp))
                        Surface(
                            color = Color(0xFFFF5252).copy(alpha = 0.2f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, Color(0xFFFF5252)),
                            modifier = Modifier.clickable { onEndReview() }
                        ) {
                            Text(
                                text = "Encerrar avaliação",
                                color = Color(0xFFFF5252),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                // Botões do Controle de Janela (Minimizar, Maximizar / Restaurar, Fechar)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Minimizar
                    IconButton(
                        onClick = { windowState.isMinimized = true },
                        modifier = Modifier.size(28.dp).pointerHoverIcon(PointerIcon.Hand)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Remove,
                            contentDescription = "Minimizar",
                            tint = TvTextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }

                    // Maximizar / Restaurar
                    IconButton(
                        onClick = {
                            windowState.placement = if (windowState.placement == WindowPlacement.Maximized) {
                                WindowPlacement.Floating
                            } else {
                                WindowPlacement.Maximized
                            }
                        },
                        modifier = Modifier.size(28.dp).pointerHoverIcon(PointerIcon.Hand)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CropSquare,
                            contentDescription = "Maximizar / Restaurar",
                            tint = TvTextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }

                    // Fechar
                    IconButton(
                        onClick = onCloseRequest,
                        modifier = Modifier.size(28.dp).pointerHoverIcon(PointerIcon.Hand)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Fechar",
                            tint = StatusErrorText,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MainAppContent(
    uiState: ActivationUiState,
    viewModel: ActivationViewModel,
    onCheckStatusOnline: () -> Unit,
    onRetryLoad: () -> Unit,
    onSelectListAndOpenHome: (String) -> Unit,
    onTogglePrimaryList: (String) -> Unit,
    onReturnToListsFromHome: () -> Unit,
    onOpenNavSection: (AppNavSection) -> Unit,
    onSelectLiveCategory: (String) -> Unit,
    onRefreshLiveCategories: () -> Unit,
    onSelectStreamChannel: (String) -> Unit,
    onUpdateChannelSearchQuery: (String) -> Unit,
    onRefreshCategoryStreams: (String, String) -> Unit,
    onLoadAllLiveStreams: (Boolean) -> Unit,
    onResolvePlaybackUrl: suspend (String, String) -> String?,
    onToggleFullscreen: () -> Unit,
    onOpenTrialAccess: () -> Unit
) {
    // Permite entrada na navegação quando o dispositivo for ativado online (ACTIVE)
    val isDeviceActiveOnline = uiState.isOnlineConfirmed &&
            uiState.credentials?.status == ActivationStatus.ACTIVE

    // Durante a validacao inicial, nunca exibir MAC/KEY temporariamente.
    // Em caso de erro, a ActivationScreen continua apresentando a mensagem e a acao de retry.
    val isWaitingForInitialCheck = uiState.isLoadingLocal ||
        (uiState.credentials != null &&
            !uiState.isOnlineConfirmed &&
            uiState.storageErrorMessage == null &&
            uiState.networkErrorMessage == null)

    if (isWaitingForInitialCheck) {
        StartupLoadingScreen()
    } else if (isDeviceActiveOnline) {
        if (uiState.isHomeActive) {
            when (uiState.currentNavSection) {
                AppNavSection.LIVE_TV -> {
                    LiveTvScreen(
                        uiState = uiState,
                        onOpenNavSection = onOpenNavSection,
                        onSelectCategory = onSelectLiveCategory,
                        onRefreshCategories = onRefreshLiveCategories,
                        onSelectStreamChannel = onSelectStreamChannel,
                        onUpdateChannelSearchQuery = onUpdateChannelSearchQuery,
                        onRefreshCategoryStreams = onRefreshCategoryStreams,
                        onLoadAllLiveStreams = onLoadAllLiveStreams,
                        onResolvePlaybackUrl = onResolvePlaybackUrl,
                        onToggleFullscreen = onToggleFullscreen,
                        onReturnToLists = onReturnToListsFromHome,
                        onToggleFavorite = { streamId -> viewModel.toggleFavoriteLiveChannel(streamId) }
                    )
                }
                AppNavSection.VOD -> {
                    VodMoviesScreen(
                        uiState = uiState,
                        onOpenNavSection = onOpenNavSection,
                        onSelectCategory = { catId -> viewModel.selectVodCategory(catId) },
                        onRefreshCategories = { viewModel.loadVodCategoriesForSelectedList(forceRefresh = true) },
                        onSelectMovieAndShowDetails = { streamId -> viewModel.selectVodMovieAndShowDetails(streamId) },
                        onCloseDetailsAndReturnToCatalog = { viewModel.closeVodDetailsAndReturnToCatalog() },
                        onStartPlayingMovie = { viewModel.startPlayingVodMovie() },
                        onStopPlayingMovie = { viewModel.stopPlayingVodMovie() },
                        onResolveVodPlaybackUrl = { streamId, ext -> viewModel.resolveVodStreamPlaybackUrl(streamId, ext) },
                        onToggleFullscreen = { viewModel.toggleFullscreen() },
                        onUpdateSearchQuery = { query -> viewModel.updateVodSearchQuery(query) },
                        onRefreshCategoryStreams = { catId, catName -> viewModel.loadVodStreamsForCategory(catId, catName, forceRefresh = true) },
                        onLoadAllVodStreams = { forceRefresh -> viewModel.loadAllVodStreamsForSelectedList(forceRefresh) },
                        onReturnToLists = onReturnToListsFromHome,
                        onSaveSessionProgress = { session, pos, dur, completed, timestamp ->
                            viewModel.saveSessionProgress(session, pos, dur, completed, timestamp)
                        },
                        onLoadSessionProgress = { session ->
                            viewModel.getSessionProgress(session)
                        },
                        onToggleFavorite = { streamId -> viewModel.toggleFavoriteVod(streamId) }
                    )
                }
                AppNavSection.SERIES -> {
                    SeriesCatalogScreen(
                        uiState = uiState,
                        onOpenNavSection = onOpenNavSection,
                        onSelectCategory = { catId -> viewModel.selectSeriesCategory(catId) },
                        onRefreshCategories = { viewModel.loadSeriesCategoriesForSelectedList(forceRefresh = true) },
                        onSelectSeriesAndShowDetails = { seriesId -> viewModel.selectSeriesAndShowDetails(seriesId) },
                        onCloseDetailsAndReturnToCatalog = { viewModel.closeSeriesDetailsAndReturnToCatalog() },
                        onSelectSeason = { seriesId, seasonNum -> viewModel.selectSeason(seriesId, seasonNum) },
                        onSelectEpisode = { episodeId, epTitle -> viewModel.selectEpisode(episodeId, epTitle) },
                        onStartPlayingEpisode = { episode -> viewModel.startPlayingSeriesEpisode(episode) },
                        onStopPlayingEpisode = { viewModel.stopPlayingSeriesEpisode() },
                        onResolveSeriesPlaybackUrl = { episodeId, ext -> viewModel.resolveSeriesStreamPlaybackUrl(episodeId, ext) },
                        onToggleFullscreen = { viewModel.toggleFullscreen() },
                        onUpdateSearchQuery = { query -> viewModel.updateSeriesSearchQuery(query) },
                        onRefreshCategorySeries = { catId, catName -> viewModel.loadSeriesForCategory(catId, catName, forceRefresh = true) },
                        onLoadAllSeries = { forceRefresh -> viewModel.loadAllSeriesForSelectedList(forceRefresh) },
                        onReturnToLists = onReturnToListsFromHome,
                        onSaveSessionProgress = { session, pos, dur, completed, timestamp ->
                            viewModel.saveSessionProgress(session, pos, dur, completed, timestamp)
                        },
                        onLoadSessionProgress = { session ->
                            viewModel.getSessionProgress(session)
                        },
                        onPlayNextSeriesEpisode = { seriesId, epId ->
                            viewModel.playNextSeriesEpisode(seriesId, epId)
                        },
                        onToggleFavorite = { seriesId -> viewModel.toggleFavoriteSeries(seriesId) }
                    )
                }
                AppNavSection.SETTINGS -> {
                    SettingsScreen(
                        uiState = uiState,
                        onOpenNavSection = onOpenNavSection,
                        onReturnToLists = onReturnToListsFromHome,
                        onSetTimeFormat = { is24h -> viewModel.setTimeFormat(is24h) },
                        onSetAutoPlayNextEpisode = { enabled -> viewModel.setAutoPlayNextEpisode(enabled) },
                        onSetParentalPin = { pin -> viewModel.setParentalPin(pin) },
                        onVerifyParentalPin = { pin -> viewModel.unlockSettingsSession(pin) },
                        onChangeParentalPin = { old, new -> viewModel.changeParentalPin(old, new) },
                        onSetParentalControlEnabled = { enabled -> viewModel.setParentalControlEnabled(enabled) },
                        onToggleProtectedContentKey = { key -> viewModel.toggleProtectedContentKey(key) },
                        onLoadParentalCategories = { viewModel.loadParentalCategoriesIfNeeded() }
                    )
                }
                else -> {
                    HomeScreen(
                        uiState = uiState,
                        onOpenNavSection = onOpenNavSection,
                        onSelectMovieAndShowDetails = { vodId ->
                            viewModel.openNavSection(AppNavSection.VOD)
                            viewModel.selectVodMovieAndShowDetails(vodId)
                        },
                        onSelectSeriesAndShowDetails = { seriesId ->
                            viewModel.openNavSection(AppNavSection.SERIES)
                            viewModel.selectSeriesAndShowDetails(seriesId)
                        },
                        onLoadHomeData = {
                            viewModel.loadAllVodStreamsForSelectedList(forceRefresh = false)
                            viewModel.loadAllSeriesForSelectedList(forceRefresh = false)
                        },
                        onReturnToLists = onReturnToListsFromHome,
                        onRefreshLists = { viewModel.triggerRefreshWithNotice() }
                    )
                }
            }
        } else {
            DeviceListsScreen(
                uiState = uiState,
                onSelectList = onSelectListAndOpenHome,
                onTogglePrimaryList = onTogglePrimaryList,
                onRefreshLists = { viewModel.triggerRefreshWithNotice() },
                onOpenTrialAccess = onOpenTrialAccess
            )
        }
    } else {
        ActivationScreen(
            uiState = uiState,
            onCheckStatusOnline = { viewModel.triggerRefreshWithNotice() },
            onRetryLoad = onRetryLoad,
            onOpenTrialAccess = onOpenTrialAccess,
            onFetchPairingToken = { viewModel.fetchPairingToken() }
        )
    }
}
