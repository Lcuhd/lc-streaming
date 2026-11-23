package com.lcplayer.windows

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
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
import com.lcplayer.windows.ui.theme.LCPlayerTheme
import com.lcplayer.windows.ui.theme.StatusErrorText
import com.lcplayer.windows.ui.theme.TvSecondaryBlue
import com.lcplayer.windows.ui.theme.TvSurfaceVariant
import com.lcplayer.windows.ui.theme.TvTextPrimary
import com.lcplayer.windows.ui.theme.TvTextSecondary
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip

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

    val uiState by viewModel.uiState.collectAsState()

    val windowState = rememberWindowState(size = DpSize(1280.dp, 720.dp))

    // Atualização reativa da propriedade windowState.placement para alternar o modo tela cheia do Windows
    LaunchedEffect(uiState.isFullscreen) {
        windowState.placement = if (uiState.isFullscreen) {
            WindowPlacement.Fullscreen
        } else {
            WindowPlacement.Floating
        }
    }

    Window(
        onCloseRequest = ::exitApplication,
        title = "LC Player",
        state = windowState,
        undecorated = true, // FIXO E PERMANENTE DESDE A INICIALIZAÇÃO (NUNCA ALTERADO EM TEMPO DE EXECUÇÃO)
        onPreviewKeyEvent = { false }
    ) {
        // Define a cor de fundo do frame nativo AWT para preto escuro (#040810), integrando ao tema do LC Player
        window.background = java.awt.Color(0x04, 0x08, 0x10)

        LCPlayerTheme {
            Column(modifier = Modifier.fillMaxSize().background(Color(0xFF040810))) {
                // Exibe a barra de título customizada escura APENAS no modo janela (!uiState.isFullscreen)
                if (!uiState.isFullscreen) {
                    CustomTitleBar(
                        title = "LC Player",
                        windowState = windowState,
                        onCloseRequest = ::exitApplication
                    )
                }

                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    MainAppContent(
                        uiState = uiState,
                        viewModel = viewModel,
                        onCheckStatusOnline = { viewModel.checkStatusOnline() },
                        onRetryLoad = { viewModel.initialize() },
                        onSelectListAndOpenHome = { listId -> viewModel.selectListAndOpenHome(listId) },
                        onTogglePrimaryList = { listId -> viewModel.togglePrimaryList(listId) },
                        onReturnToListsFromHome = { viewModel.returnToListsFromHome() },
                        onOpenNavSection = { section -> viewModel.openNavSection(section) },
                        onSelectLiveCategory = { categoryId -> viewModel.selectLiveCategory(categoryId) },
                        onRefreshLiveCategories = { viewModel.loadLiveCategoriesForSelectedList(forceRefresh = true) },
                        onSelectStreamChannel = { streamId -> viewModel.selectStreamChannel(streamId) },
                        onUpdateChannelSearchQuery = { query -> viewModel.updateChannelSearchQuery(query) },
                        onRefreshCategoryStreams = { catId, catName -> viewModel.loadLiveStreamsForCategory(catId, catName, forceRefresh = true) },
                        onLoadAllLiveStreams = { forceRefresh -> viewModel.loadAllLiveStreamsForSelectedList(forceRefresh) },
                        onResolvePlaybackUrl = { streamId, ext -> viewModel.resolveLiveStreamPlaybackUrl(streamId, ext) },
                        onToggleFullscreen = { viewModel.toggleFullscreen() }
                    )

                    if (uiState.isPromptingPinForPlayback) {
                        com.lcplayer.windows.ui.ParentalPlaybackPromptDialog(
                            onVerifyPin = { pin -> viewModel.verifyPinForProtectedPlayback(pin) },
                            onCancel = { viewModel.cancelProtectedPlaybackPrompt() }
                        )
                    }
                }
            }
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
    onCloseRequest: () -> Unit
) {
    WindowDraggableArea {
        Surface(
            color = Color(0xFF070C16),
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .border(BorderStroke(1.dp, TvSurfaceVariant))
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
                        tint = TvSecondaryBlue,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = title,
                        color = TvTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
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
                text = "Preparando seu conte\u00FAdo...",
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
    onToggleFullscreen: () -> Unit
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
                        }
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
                        }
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
                onRefreshLists = { viewModel.triggerRefreshWithNotice() }
            )
        }
    } else {
        ActivationScreen(
            uiState = uiState,
            onCheckStatusOnline = { viewModel.triggerRefreshWithNotice() },
            onRetryLoad = onRetryLoad
        )
    }
}
