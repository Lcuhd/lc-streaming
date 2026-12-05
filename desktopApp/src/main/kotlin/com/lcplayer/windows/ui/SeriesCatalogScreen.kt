package com.lcplayer.windows.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import com.lcplayer.windows.model.ContentProgressItem
import com.lcplayer.windows.model.FavoriteContentType
import com.lcplayer.windows.model.FavoriteItem
import com.lcplayer.windows.model.PlaybackSessionIdentity
import com.lcplayer.windows.model.ProgressContentType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcplayer.windows.model.EpisodeItem
import com.lcplayer.windows.model.SeriesDetails
import com.lcplayer.windows.model.SeriesItem
import com.lcplayer.windows.model.VodDetails
import com.lcplayer.windows.model.VodMovie
import com.lcplayer.windows.model.XtreamCategorySummary
import com.lcplayer.windows.player.ComposeVlcVodPlayer
import com.lcplayer.windows.ui.theme.StatusErrorText
import com.lcplayer.windows.ui.theme.TvBackground
import com.lcplayer.windows.ui.theme.TvCardBackground
import com.lcplayer.windows.ui.theme.TvFocusBorder
import com.lcplayer.windows.ui.theme.TvSecondaryBlue
import com.lcplayer.windows.ui.theme.TvSurface
import com.lcplayer.windows.ui.theme.TvSurfaceVariant
import com.lcplayer.windows.ui.theme.TvTextMuted
import com.lcplayer.windows.ui.theme.TvTextPrimary
import com.lcplayer.windows.ui.theme.TvTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

// Cache em memória para capas de séries
private val seriesCoverCache = ConcurrentHashMap<String, ImageBitmap>()

/**
 * Carrega a capa da série de forma assíncrona no Dispatchers.IO.
 * Armazena a imagem no cache em memória para reaproveitamento no grid e tela de detalhes.
 */
@Composable
private fun rememberAsyncSeriesCover(url: String?): ImageBitmap? {
    if (url.isNullOrBlank()) return null

    var bitmap by remember(url) { mutableStateOf(seriesCoverCache[url]) }

    if (bitmap == null) {
        LaunchedEffect(url) {
            withContext(Dispatchers.IO) {
                try {
                    val client = OkHttpClient.Builder()
                        .connectTimeout(8, TimeUnit.SECONDS)
                        .readTimeout(10, TimeUnit.SECONDS)
                        .followRedirects(true)
                        .build()

                    val request = Request.Builder()
                        .url(url)
                        .addHeader("User-Agent", "LCPlayer/1.0 (Windows Desktop)")
                        .build()

                    client.newCall(request).execute().use { response ->
                        if (response.isSuccessful) {
                            val bytes = response.body?.bytes()
                            if (bytes != null && bytes.isNotEmpty()) {
                                val skiaImg = org.jetbrains.skia.Image.makeFromEncoded(bytes)
                                val composeBitmap = skiaImg.toComposeImageBitmap()
                                seriesCoverCache[url] = composeBitmap
                                bitmap = composeBitmap
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Fallback gracioso para placeholder se a URL falhar
                }
            }
        }
    }

    return bitmap
}

@Composable
fun SeriesCatalogScreen(
    uiState: ActivationUiState,
    onOpenNavSection: (AppNavSection) -> Unit,
    onSelectCategory: (String) -> Unit,
    onRefreshCategories: () -> Unit,
    onSelectSeriesAndShowDetails: (String) -> Unit,
    onCloseDetailsAndReturnToCatalog: () -> Unit,
    onSelectSeason: (String, Int) -> Unit,
    onSelectEpisode: (String, String) -> Unit,
    onStartPlayingEpisode: (EpisodeItem) -> Unit,
    onStopPlayingEpisode: () -> Unit,
    onResolveSeriesPlaybackUrl: suspend (episodeId: String, extension: String?) -> String?,
    onToggleFullscreen: () -> Unit,
    onUpdateSearchQuery: (String) -> Unit,
    onRefreshCategorySeries: (String, String) -> Unit,
    onLoadAllSeries: (Boolean) -> Unit,
    onReturnToLists: () -> Unit,
    onSaveSessionProgress: ((session: PlaybackSessionIdentity, positionMs: Long, durationMs: Long, forceCompleted: Boolean, updatedAt: Long) -> Unit)? = null,
    onLoadSessionProgress: (suspend (session: PlaybackSessionIdentity) -> ContentProgressItem?)? = null,
    onPlayNextSeriesEpisode: ((seriesId: String, currentEpisodeId: String) -> Unit)? = null,
    onToggleFavorite: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showCredentialsModal by remember { mutableStateOf(false) }
    var selectedNavItem by remember { mutableStateOf(TvSideNavItem.SERIES) }
    var infoNoticeMessage by remember { mutableStateOf<String?>(null) }

    val activeListSummary = uiState.listSummaries.firstOrNull { it.id == uiState.selectedListId }
    val selectedCategoryObj = uiState.filteredSeriesCategories.firstOrNull { it.id == uiState.selectedSeriesCategoryId }
    val currentCatId = selectedCategoryObj?.id
    val virtualFavoritesCatId = "__VIRTUAL_FAVORITES__"

    val hasSeriesInMap = currentCatId != null && (currentCatId == virtualFavoritesCatId || uiState.filteredSeriesStreamsMap.containsKey(currentCatId))
    val isCategoryLoading = currentCatId != null && currentCatId != virtualFavoritesCatId && uiState.loadingSeriesCategoryIds.contains(currentCatId)
    val hasCategoryError = currentCatId != null && currentCatId != virtualFavoritesCatId && uiState.seriesStreamsErrorMap.containsKey(currentCatId)

    // Carregamento automático de séries por categoria selecionada
    LaunchedEffect(currentCatId, hasSeriesInMap, isCategoryLoading, hasCategoryError) {
        if (currentCatId != null && currentCatId != virtualFavoritesCatId && !hasSeriesInMap && !isCategoryLoading && !hasCategoryError) {
            onSelectCategory(currentCatId)
        } else if (currentCatId == virtualFavoritesCatId && !uiState.hasLoadedAllSeriesStreams && !uiState.isLoadingAllSeriesStreams) {
            onSelectCategory(virtualFavoritesCatId)
        }
    }

    val trimmedSearchQuery = uiState.seriesSearchQuery.trim()
    val isGlobalSearchActive = trimmedSearchQuery.length >= 2

    // Debounce de 400ms para disparar a busca global de séries
    LaunchedEffect(uiState.seriesSearchQuery) {
        if (trimmedSearchQuery.length >= 2) {
            delay(400)
            if (!uiState.hasLoadedAllSeriesStreams && !uiState.isLoadingAllSeriesStreams) {
                onLoadAllSeries(false)
            }
        }
    }

    // Exibe avisos de episódios selecionados ou notificações do sistema
    val displayNoticeMsg = uiState.episodeNoticeMessage ?: infoNoticeMessage
    LaunchedEffect(displayNoticeMsg) {
        if (displayNoticeMsg != null) {
            delay(4000)
            infoNoticeMessage = null
        }
    }

    // Resolve as séries a exibir
    val rawDisplaySeries = if (isGlobalSearchActive) {
        if (uiState.hasLoadedAllSeriesStreams) {
            uiState.filteredAllSeriesStreams
        } else {
            uiState.filteredSeriesStreamsMap.values.flatten().distinctBy { it.seriesId }
        }
    } else if (uiState.selectedSeriesCategoryId == virtualFavoritesCatId) {
        val favoriteIds = uiState.favoritesList
            .filter { it.contentType == FavoriteContentType.SERIES && it.listId == uiState.selectedListId }
            .map { it.contentId }
            .toSet()
        val allAvailable = if (uiState.hasLoadedAllSeriesStreams) {
            uiState.filteredAllSeriesStreams
        } else {
            uiState.filteredSeriesStreamsMap.values.flatten().distinctBy { it.seriesId }
        }
        val favoriteSeries = allAvailable.filter { it.seriesId in favoriteIds }
        if (!uiState.parentalControlEnabled || uiState.isContentUnlocked) {
            favoriteSeries
        } else {
            favoriteSeries.filter { series ->
                !uiState.isProtected("series", series.categoryId, series.seriesId)
            }
        }
    } else {
        uiState.selectedSeriesCategoryId?.let { catId ->
            uiState.filteredSeriesStreamsMap[catId]
        } ?: emptyList()
    }

    val filteredDisplaySeries = if (uiState.seriesSearchQuery.isBlank()) {
        rawDisplaySeries
    } else {
        rawDisplaySeries.filter { item ->
            item.name.contains(uiState.seriesSearchQuery, ignoreCase = true)
        }
    }

    val currentSelectedSeriesObj = uiState.selectedSeriesId?.let { seriesId ->
        rawDisplaySeries.firstOrNull { it.seriesId == seriesId }
            ?: uiState.allSeriesStreams.firstOrNull { it.seriesId == seriesId }
            ?: uiState.seriesStreamsMap.values.flatten().firstOrNull { it.seriesId == seriesId }
    }

    val seriesCategoryObj = currentSelectedSeriesObj?.categoryId?.let { catId ->
        uiState.seriesCategories.firstOrNull { it.id == catId }
    }

    val seriesDetailsObj = uiState.selectedSeriesId?.let { seriesId ->
        uiState.seriesDetailsMap[seriesId]
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF040810),
                        TvBackground,
                        Color(0xFF03060C)
                    )
                )
            )
    ) {
        val activeEpisodeToPlay = uiState.playingEpisode
        if (uiState.isPlayingSeriesEpisode && activeEpisodeToPlay != null) {
            // MODO DE REPRODUÇÃO REAL DE EPISÓDIO DE SÉRIE VIA VLCJ (Etapa 10.3B)
            val listId = uiState.selectedListId ?: ""
            val seriesId = uiState.selectedSeriesId ?: ""
            val episodeSessionIdentity = remember(listId, seriesId, activeEpisodeToPlay.id) {
                PlaybackSessionIdentity(
                    listId = listId,
                    contentType = ProgressContentType.SERIES,
                    contentId = seriesId,
                    episodeId = activeEpisodeToPlay.id
                )
            }

            val episodeTitleStr = "E${activeEpisodeToPlay.episodeNum} • ${activeEpisodeToPlay.title}"
            val episodeCover = activeEpisodeToPlay.image ?: currentSelectedSeriesObj?.cover ?: seriesDetailsObj?.cover

            val episodeMovieAdapter = VodMovie(
                streamId = activeEpisodeToPlay.id,
                name = episodeTitleStr,
                streamIcon = episodeCover,
                containerExtension = activeEpisodeToPlay.containerExtension ?: "mkv",
                categoryId = currentSelectedSeriesObj?.categoryId ?: ""
            )
            val episodeDetailsAdapter = VodDetails(
                streamId = activeEpisodeToPlay.id,
                title = episodeTitleStr,
                movieImage = episodeCover,
                plot = activeEpisodeToPlay.plot,
                rating = activeEpisodeToPlay.rating,
                duration = activeEpisodeToPlay.duration,
                containerExtension = activeEpisodeToPlay.containerExtension ?: "mkv"
            )

            val currentSeriesId = currentSelectedSeriesObj?.seriesId ?: seriesDetailsObj?.seriesId ?: episodeSessionIdentity.contentId

            ComposeVlcVodPlayer(
                movie = episodeMovieAdapter,
                details = episodeDetailsAdapter,
                sessionIdentity = episodeSessionIdentity,
                isFullscreen = uiState.isFullscreen,
                onToggleFullscreen = onToggleFullscreen,
                onBackToDetails = onStopPlayingEpisode,
                onResolvePlaybackUrl = { epId, ext ->
                    onResolveSeriesPlaybackUrl(epId, ext ?: "mkv")
                },
                onSaveSessionProgress = { session, pos, dur, completed, timestamp ->
                    onSaveSessionProgress?.invoke(session, pos, dur, completed, timestamp)
                },
                onLoadSessionProgress = { session ->
                    onLoadSessionProgress?.invoke(session)
                },
                onMediaFinishedAndPlayNext = {
                    onPlayNextSeriesEpisode?.invoke(currentSeriesId, activeEpisodeToPlay.id)
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // MODO NAVEGAÇÃO DE SÉRIES (CATÁLOGO OU DETALHES DA SÉRIE)
            Box(modifier = Modifier.fillMaxSize()) {
                // Brilho decorativo ambiente azul
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(450.dp)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color(0x1A0084FF), Color.Transparent)
                            )
                        )
                )

                Row(modifier = Modifier.fillMaxSize()) {
                    // Menu Lateral Expansível da TV
                    TvSideNavRail(
                        selectedItem = selectedNavItem,
                        isRefreshing = uiState.isLoadingSeriesCategories || uiState.isCheckingOnline,
                        onSelectItem = { item ->
                            when (item) {
                                TvSideNavItem.HOME -> onOpenNavSection(AppNavSection.HOME)
                                TvSideNavItem.LIVE -> onOpenNavSection(AppNavSection.LIVE_TV)
                                TvSideNavItem.VOD -> onOpenNavSection(AppNavSection.VOD)
                                TvSideNavItem.SERIES -> {
                                    if (uiState.isViewingSeriesDetails) {
                                        onCloseDetailsAndReturnToCatalog()
                                    } else {
                                        selectedNavItem = TvSideNavItem.SERIES
                                    }
                                }
                                TvSideNavItem.REFRESH -> {
                                    if (!uiState.isLoadingSeriesCategories) {
                                        onRefreshCategories()
                                    }
                                }
                                TvSideNavItem.SETTINGS -> onOpenNavSection(AppNavSection.SETTINGS)
                            }
                        }
                    )

                    // Área de Conteúdo Principal
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(start = 24.dp, top = 20.dp, end = 28.dp, bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        CompactCategoriesHeaderBar(
                            listTitle = activeListSummary?.title ?: "LC Player",
                            sourceName = activeListSummary?.sourceName ?: "Servidor",
                            isConnected = uiState.isOnlineConfirmed,
                            is24HourFormat = uiState.is24HourFormat,
                            onReturnToLists = onReturnToLists,
                            onShowDeviceCredentials = { showCredentialsModal = true }
                        )

                        // Mensagem Informativa Temporária
                        AnimatedVisibility(visible = displayNoticeMsg != null) {
                            val msg = displayNoticeMsg ?: ""
                            Surface(
                                color = TvSurfaceVariant,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, TvSecondaryBlue.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = TvSecondaryBlue,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = msg,
                                        color = TvTextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        if (uiState.isViewingSeriesDetails && currentSelectedSeriesObj != null) {
                            val isFav = uiState.favoritesList.any {
                                it.contentType == FavoriteContentType.SERIES &&
                                it.listId == uiState.selectedListId &&
                                it.contentId == currentSelectedSeriesObj.seriesId
                            }
                            // MODO TELA PRÓPRIA DE DETALHES DA SÉRIE (Etapa 10.2)
                            val activeSeasonNum = uiState.selectedSeriesId?.let { sId ->
                                uiState.selectedSeasonNumMap[sId]
                            } ?: seriesDetailsObj?.seasons?.firstOrNull()?.seasonNumber ?: 1

                            SeriesDetailsFullView(
                                series = currentSelectedSeriesObj,
                                categoryObj = seriesCategoryObj,
                                details = seriesDetailsObj,
                                selectedSeasonNum = activeSeasonNum,
                                selectedEpisodeId = uiState.selectedEpisodeId,
                                isLoadingDetails = uiState.isLoadingSeriesDetails,
                                errorMessage = uiState.seriesDetailsErrorMessage,
                                isPlayingEpisode = uiState.isPlayingSeriesEpisode,
                                isFav = isFav,
                                onToggleFavorite = { onToggleFavorite(currentSelectedSeriesObj.seriesId) },
                                onBackToCatalog = onCloseDetailsAndReturnToCatalog,
                                onSelectSeason = { seasonNum ->
                                    uiState.selectedSeriesId?.let { sId ->
                                        onSelectSeason(sId, seasonNum)
                                    }
                                },
                                onSelectEpisode = { epId, epTitle ->
                                    onSelectEpisode(epId, epTitle)
                                },
                                onStartPlayingEpisode = onStartPlayingEpisode,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                        } else {
                            // MODO CATÁLOGO EM 2 COLUNAS (Categorias + Grid de Capas)
                            OutlinedTextField(
                                value = uiState.seriesSearchQuery,
                                onValueChange = onUpdateSearchQuery,
                                textStyle = TextStyle(
                                    fontSize = 13.sp,
                                    color = TvTextPrimary,
                                    fontWeight = FontWeight.Medium
                                ),
                                placeholder = {
                                    Text(
                                        text = "Pesquisar séries no catálogo...",
                                        fontSize = 13.sp,
                                        color = TvTextMuted,
                                        fontWeight = FontWeight.Medium
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = "Buscar",
                                        tint = TvSecondaryBlue,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                trailingIcon = {
                                    if (uiState.seriesSearchQuery.isNotEmpty()) {
                                        IconButton(
                                            onClick = { onUpdateSearchQuery("") },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Clear,
                                                contentDescription = "Limpar busca",
                                                tint = TvTextMuted,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = TvFocusBorder,
                                    unfocusedBorderColor = TvSurfaceVariant,
                                    focusedContainerColor = TvCardBackground,
                                    unfocusedContainerColor = TvCardBackground,
                                    focusedTextColor = TvTextPrimary,
                                    unfocusedTextColor = TvTextPrimary
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                            )

                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    // Coluna 1: Categorias de Séries
                                    SeriesCategoryListPanel(
                                        categories = uiState.filteredSeriesCategories,
                                        selectedCategoryId = uiState.selectedSeriesCategoryId,
                                        isLoading = uiState.isLoadingSeriesCategories,
                                        errorMessage = uiState.seriesCategoriesErrorMessage,
                                        onSelectCategory = onSelectCategory,
                                        onRefreshCategories = onRefreshCategories,
                                        modifier = Modifier
                                            .width(260.dp)
                                            .fillMaxHeight()
                                    )

                                    // Coluna 2: Grid de Capas do Catálogo de Séries
                                    SeriesCatalogGridPanel(
                                        selectedCategory = selectedCategoryObj,
                                        rawSeriesList = rawDisplaySeries,
                                        filteredSeriesList = filteredDisplaySeries,
                                        isLoading = if (isGlobalSearchActive) uiState.isLoadingAllSeriesStreams else isCategoryLoading,
                                        errorMessage = if (isGlobalSearchActive) uiState.allSeriesStreamsErrorMessage else selectedCategoryObj?.let { uiState.seriesStreamsErrorMap[it.id] },
                                        isGlobalSearchActive = isGlobalSearchActive,
                                        selectedSeriesId = uiState.selectedSeriesId,
                                        favoritesList = uiState.favoritesList,
                                        listId = uiState.selectedListId.orEmpty(),
                                        onToggleFavorite = onToggleFavorite,
                                        onSelectSeries = { seriesId ->
                                            onSelectSeriesAndShowDetails(seriesId)
                                        },
                                        onRetrySeries = {
                                            if (isGlobalSearchActive || selectedCategoryObj?.id == "__VIRTUAL_FAVORITES__") {
                                                onLoadAllSeries(true)
                                            } else {
                                                selectedCategoryObj?.let { cat ->
                                                    onRefreshCategorySeries(cat.id, cat.name)
                                                }
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                    )
                                }
                            }
                        }
                    }
                }

                // Modal de Informações do Dispositivo
                if (showCredentialsModal && uiState.credentials != null) {
                    DeviceCredentialsModalDialog(
                        credentials = uiState.credentials,
                        isOnlineConfirmed = uiState.isOnlineConfirmed,
                        onDismiss = { showCredentialsModal = false }
                    )
                }
            }
        }
    }
}

/**
 * PAINEL 1: Lista de Categorias de Séries
 */
@Composable
private fun SeriesCategoryListPanel(
    categories: List<XtreamCategorySummary>,
    selectedCategoryId: String?,
    isLoading: Boolean,
    errorMessage: String?,
    onSelectCategory: (String) -> Unit,
    onRefreshCategories: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = TvCardBackground,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, TvSurfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Categorias de Séries",
                        color = TvTextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${categories.size} categorias",
                        color = TvTextSecondary,
                        fontSize = 11.sp
                    )
                }

                IconButton(
                    onClick = onRefreshCategories,
                    enabled = !isLoading,
                    modifier = Modifier.size(32.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            color = TvSecondaryBlue,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Atualizar Categorias",
                            tint = TvSecondaryBlue,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            when {
                isLoading && categories.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            color = TvSecondaryBlue,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                errorMessage != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = StatusErrorText,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = errorMessage,
                            color = TvTextSecondary,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = onRefreshCategories,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TvSecondaryBlue)
                        ) {
                            Text("Tentar novamente", fontSize = 11.sp)
                        }
                    }
                }
                categories.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Nenhuma categoria de série",
                            color = TvTextMuted,
                            fontSize = 13.sp
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(categories, key = { it.id }) { cat ->
                            val isSelected = cat.id == selectedCategoryId
                            val bg = if (isSelected) TvSurface else Color.Transparent
                            val border = if (isSelected) TvFocusBorder else TvSurfaceVariant

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(if (isSelected) 1.5.dp else 1.dp, border, RoundedCornerShape(10.dp))
                                    .clickable { onSelectCategory(cat.id) },
                                color = bg,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.VideoLibrary,
                                            contentDescription = null,
                                            tint = if (isSelected) TvSecondaryBlue else TvTextMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = cat.name,
                                            color = if (isSelected) TvTextPrimary else TvTextSecondary,
                                            fontSize = 13.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Icon(
                                        imageVector = Icons.Default.ChevronRight,
                                        contentDescription = null,
                                        tint = if (isSelected) TvSecondaryBlue else TvTextMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * PAINEL 2: Catálogo de Séries em Grid
 */
@Composable
private fun SeriesCatalogGridPanel(
    selectedCategory: XtreamCategorySummary?,
    rawSeriesList: List<SeriesItem>,
    filteredSeriesList: List<SeriesItem>,
    isLoading: Boolean,
    errorMessage: String?,
    isGlobalSearchActive: Boolean,
    selectedSeriesId: String?,
    favoritesList: List<FavoriteItem> = emptyList(),
    listId: String = "",
    onToggleFavorite: (String) -> Unit = {},
    onSelectSeries: (String) -> Unit,
    onRetrySeries: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = TvCardBackground,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, TvSurfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                Text(
                    text = if (isGlobalSearchActive) "Busca em Todas as Séries" else (selectedCategory?.name ?: "Catálogo de Séries"),
                    color = TvTextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isLoading) {
                        "Carregando catálogo de séries..."
                    } else {
                        "${filteredSeriesList.size} séries de ${rawSeriesList.size} disponíveis"
                    },
                    color = TvTextSecondary,
                    fontSize = 11.sp
                )
            }

            when {
                isLoading && filteredSeriesList.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(
                                color = TvSecondaryBlue,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Consultando catálogo no servidor...",
                                color = TvTextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
                errorMessage != null && filteredSeriesList.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = StatusErrorText,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = errorMessage,
                            color = TvTextSecondary,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = onRetrySeries,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TvSecondaryBlue)
                        ) {
                            Text("Tentar novamente", fontSize = 11.sp)
                        }
                    }
                }
                filteredSeriesList.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.SearchOff,
                            contentDescription = null,
                            tint = TvTextMuted,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (selectedCategory?.id == "__VIRTUAL_FAVORITES__") "Nenhuma série favoritada nesta lista" else "Nenhuma série encontrada",
                            color = TvTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 135.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(filteredSeriesList, key = { it.seriesId }) { seriesItem ->
                            val isSelected = seriesItem.seriesId == selectedSeriesId
                            val isFav = favoritesList.any {
                                it.contentType == FavoriteContentType.SERIES &&
                                it.listId == listId &&
                                it.contentId == seriesItem.seriesId
                            }
                            SeriesCard(
                                series = seriesItem,
                                isSelected = isSelected,
                                isFav = isFav,
                                onToggleFavorite = { onToggleFavorite(seriesItem.seriesId) },
                                onClick = { onSelectSeries(seriesItem.seriesId) }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * CARTÃO INDIVIDUAL DE SÉRIE
 */
@Composable
private fun SeriesCard(
    series: SeriesItem,
    isSelected: Boolean,
    isFav: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (isSelected) TvSurface else TvCardBackground
    val border = if (isSelected) TvFocusBorder else TvSurfaceVariant
    val coverBitmap = rememberAsyncSeriesCover(series.cover)

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .border(if (isSelected) 1.5.dp else 1.dp, border, RoundedCornerShape(10.dp))
            .clickable { onClick() },
        color = bg,
        shape = RoundedCornerShape(10.dp)
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Container do Poster / Capa (Proporção 2:3)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF141A28)),
                contentAlignment = Alignment.Center
            ) {
                if (coverBitmap != null) {
                    Image(
                        bitmap = coverBitmap,
                        contentDescription = series.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.Tv,
                            contentDescription = series.name,
                            tint = TvSecondaryBlue,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                // Botão de Favorito no Canto Superior Esquerdo
                Surface(
                    color = Color.Black.copy(alpha = 0.7f),
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(4.dp)
                        .clickable { onToggleFavorite() }
                ) {
                    Icon(
                        imageVector = if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = if (isFav) "Remover dos Favoritos" else "Adicionar aos Favoritos",
                        tint = if (isFav) Color(0xFFFF4D4D) else Color.White,
                        modifier = Modifier
                            .padding(6.dp)
                            .size(16.dp)
                    )
                }

                // Selo de Avaliação
                if (!series.rating.isNullOrBlank()) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.8f),
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = "Avaliação",
                                tint = Color(0xFFFFD700),
                                modifier = Modifier.size(10.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = series.rating,
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Título da Série
            Text(
                text = series.name,
                color = if (isSelected) TvTextPrimary else TvTextSecondary,
                fontSize = 12.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            // Gênero / Tag
            if (!series.genre.isNullOrBlank()) {
                Surface(
                    color = TvSurfaceVariant,
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = series.genre,
                        color = TvTextMuted,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }
}

/**
 * TELA PRÓPRIA DE DETALHES DA SÉRIE SELECIONADA (Etapa 10.2)
 * Exibe temporadas, episódios agrupados por temporada obtidos via get_series_info e sinopse.
 */
@Composable
private fun SeriesDetailsFullView(
    series: SeriesItem,
    categoryObj: XtreamCategorySummary?,
    details: SeriesDetails?,
    selectedSeasonNum: Int,
    selectedEpisodeId: String?,
    isLoadingDetails: Boolean,
    errorMessage: String?,
    isPlayingEpisode: Boolean = false,
    isFav: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    onBackToCatalog: () -> Unit,
    onSelectSeason: (Int) -> Unit,
    onSelectEpisode: (String, String) -> Unit,
    onStartPlayingEpisode: (EpisodeItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val seasonScrollState = rememberScrollState()

    val coverUrl = details?.cover ?: series.cover
    val coverBitmap = rememberAsyncSeriesCover(coverUrl)

    val seasonsList = details?.seasons.orEmpty()
    val episodesForSeason = details?.episodesBySeason?.get(selectedSeasonNum).orEmpty()

    Surface(
        modifier = modifier,
        color = TvCardBackground,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, TvSurfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Barra Superior da Tela de Detalhes (Botão Voltar ao Catálogo)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    color = TvSurfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.clickable { onBackToCatalog() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Voltar",
                            tint = TvSecondaryBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "◄ Voltar ao Catálogo de Séries",
                            color = TvSecondaryBlue,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (isLoadingDetails) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            color = TvSecondaryBlue,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Carregando temporadas e episódios...",
                            color = TvTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            // Área Principal de Detalhes Widescreen (Capa + Informações + Temporadas + Episódios)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState),
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                // Cartaz / Capa da Série (Lado Esquerdo, ~240dp x 360dp)
                Box(
                    modifier = Modifier
                        .width(240.dp)
                        .height(360.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF141A28)),
                    contentAlignment = Alignment.Center
                ) {
                    if (coverBitmap != null) {
                        Image(
                            bitmap = coverBitmap,
                            contentDescription = series.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.Tv,
                                contentDescription = series.name,
                                tint = TvSecondaryBlue,
                                modifier = Modifier.size(54.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Sem Capa",
                                color = TvTextMuted,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                // Informações Detalhadas, Temporadas e Episódios (Lado Direito)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Título da Série
                    Text(
                        text = details?.title ?: series.name,
                        color = TvTextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )

                    // Faixa de Badges e Metadados (Avaliação, Ano, Gênero, Total de Temporadas)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val ratingVal = details?.rating ?: series.rating
                        if (!ratingVal.isNullOrBlank()) {
                            Surface(
                                color = TvSurfaceVariant,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = "Nota",
                                        tint = Color(0xFFFFD700),
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = ratingVal,
                                        color = TvTextPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        val relDate = details?.releaseDate ?: series.releaseDate
                        if (!relDate.isNullOrBlank()) {
                            Surface(
                                color = TvSurfaceVariant,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = relDate,
                                    color = TvTextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        val genreStr = details?.genre ?: series.genre
                        if (!genreStr.isNullOrBlank()) {
                            Surface(
                                color = TvSurfaceVariant,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = genreStr,
                                    color = TvSecondaryBlue,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        if (seasonsList.isNotEmpty()) {
                            Surface(
                                color = TvSurfaceVariant,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "${seasonsList.size} temporadas",
                                    color = TvTextMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    // Sinopse / Plot da Série
                    val plotStr = details?.plot ?: series.plot
                    if (!plotStr.isNullOrBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Sinopse",
                                color = TvTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = plotStr,
                                color = TvTextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            )
                        }
                    }

                    // Botão Destaque Azul "Assistir Série" restrito estritamente à temporada selecionada
                    val targetEpisodeToPlay = remember(selectedEpisodeId, selectedSeasonNum, episodesForSeason) {
                        if (episodesForSeason.isEmpty()) {
                            null
                        } else {
                            val matchingSelectedInCurrentSeason = selectedEpisodeId?.let { sId ->
                                episodesForSeason.firstOrNull { it.id == sId }
                            }
                            matchingSelectedInCurrentSeason ?: episodesForSeason.firstOrNull()
                        }
                    }

                    val isPlayButtonEnabled = !isLoadingDetails && !isPlayingEpisode && targetEpisodeToPlay != null

                    val buttonLabel = if (targetEpisodeToPlay != null) {
                        "Assistir S${targetEpisodeToPlay.seasonNum}:E${targetEpisodeToPlay.episodeNum} • ${targetEpisodeToPlay.title}"
                    } else {
                        "Assistir Série"
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (isPlayButtonEnabled && targetEpisodeToPlay != null) {
                                    onSelectEpisode(targetEpisodeToPlay.id, "E${targetEpisodeToPlay.episodeNum} • ${targetEpisodeToPlay.title}")
                                    onStartPlayingEpisode(targetEpisodeToPlay)
                                }
                            },
                            enabled = isPlayButtonEnabled,
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isPlayButtonEnabled) TvSecondaryBlue else TvSurfaceVariant,
                                contentColor = if (isPlayButtonEnabled) Color.White else TvTextMuted,
                                disabledContainerColor = TvSurfaceVariant,
                                disabledContentColor = TvTextMuted
                            ),
                            border = BorderStroke(1.dp, if (isPlayButtonEnabled) TvFocusBorder else TvSurfaceVariant),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(44.dp)
                        ) {
                            if (isLoadingDetails) {
                                CircularProgressIndicator(
                                    color = TvTextMuted,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Carregando episódios...",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Assistir Série",
                                    tint = if (isPlayButtonEnabled) Color.White else TvTextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = buttonLabel,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onToggleFavorite,
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = TvSurfaceVariant,
                                contentColor = if (isFav) Color(0xFFFF4D4D) else TvTextPrimary
                            ),
                            border = BorderStroke(1.dp, if (isFav) Color(0xFFFF4D4D) else TvSurfaceVariant),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(44.dp)
                        ) {
                            Icon(
                                imageVector = if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = if (isFav) "Remover dos Favoritos" else "Adicionar aos Favoritos",
                                tint = if (isFav) Color(0xFFFF4D4D) else TvTextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isFav) "Favoritada" else "Favorito",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // SELEÇÃO DE TEMPORADAS (CHIPS SCROLLABLE)
                    if (seasonsList.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Temporadas",
                                color = TvTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(seasonScrollState),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                seasonsList.forEach { season ->
                                    val isSelected = season.seasonNumber == selectedSeasonNum
                                    val bg = if (isSelected) TvSecondaryBlue else TvSurfaceVariant
                                    val textColor = if (isSelected) Color.White else TvTextPrimary

                                    Surface(
                                        color = bg,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.clickable { onSelectSeason(season.seasonNumber) }
                                    ) {
                                        Text(
                                            text = "${season.name} (${season.episodeCount})",
                                            color = textColor,
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // LISTAGEM DOS EPISÓDIOS DA TEMPORADA SELECIONADA
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Episódios (${episodesForSeason.size})",
                            color = TvTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )

                        when {
                            isLoadingDetails && episodesForSeason.isEmpty() -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(100.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        color = TvSecondaryBlue,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            errorMessage != null && episodesForSeason.isEmpty() -> {
                                Row(
                                    modifier = Modifier.padding(vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = StatusErrorText,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = errorMessage,
                                        color = TvTextSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            episodesForSeason.isEmpty() -> {
                                Text(
                                    text = "Nenhum episódio encontrado nesta temporada.",
                                    color = TvTextMuted,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                            else -> {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    episodesForSeason.forEach { episode ->
                                        val isSelected = episode.id == selectedEpisodeId
                                        EpisodeCard(
                                            episode = episode,
                                            isSelected = isSelected,
                                            onClick = {
                                                onSelectEpisode(episode.id, "E${episode.episodeNum} • ${episode.title}")
                                                onStartPlayingEpisode(episode)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * CARTÃO INDIVIDUAL DE EPISÓDIO
 */
@Composable
private fun EpisodeCard(
    episode: EpisodeItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (isSelected) TvSurface else TvCardBackground
    val border = if (isSelected) TvFocusBorder else TvSurfaceVariant
    val thumbBitmap = rememberAsyncSeriesCover(episode.image)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .border(if (isSelected) 1.5.dp else 1.dp, border, RoundedCornerShape(10.dp))
            .clickable { onClick() },
        color = bg,
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Thumb / Capa do Episódio (16:9)
            Box(
                modifier = Modifier
                    .size(width = 100.dp, height = 60.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF141A28)),
                contentAlignment = Alignment.Center
            ) {
                if (thumbBitmap != null) {
                    Image(
                        bitmap = thumbBitmap,
                        contentDescription = episode.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = episode.title,
                        tint = TvSecondaryBlue,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            // Título, Número e Metadados do Episódio
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "E${episode.episodeNum} • ${episode.title}",
                        color = if (isSelected) TvSecondaryBlue else TvTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (!episode.duration.isNullOrBlank()) {
                        Text(
                            text = episode.duration,
                            color = TvTextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                if (!episode.plot.isNullOrBlank()) {
                    Text(
                        text = episode.plot,
                        color = TvTextSecondary,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Botão "Assistir Episódio"
            OutlinedButton(
                onClick = onClick,
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = TvSecondaryBlue,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.height(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Assistir Episódio",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Assistir",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
