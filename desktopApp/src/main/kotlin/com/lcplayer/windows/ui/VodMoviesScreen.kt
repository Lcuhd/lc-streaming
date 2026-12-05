package com.lcplayer.windows.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MovieFilter
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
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
import com.lcplayer.windows.model.ContentProgressItem
import com.lcplayer.windows.model.FavoriteContentType
import com.lcplayer.windows.model.FavoriteItem
import com.lcplayer.windows.model.PlaybackSessionIdentity
import com.lcplayer.windows.model.ProgressContentType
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

// Cache em memória para capas de filmes VOD para exibição instantânea
private val vodPosterCache = ConcurrentHashMap<String, ImageBitmap>()

/**
 * Carrega a capa do filme VOD de forma assíncrona no Dispatchers.IO.
 * Armazena a imagem no cache em memória para reaproveitamento no grid e na tela de detalhes.
 */
@Composable
private fun rememberAsyncVodPoster(url: String?): ImageBitmap? {
    if (url.isNullOrBlank()) return null

    var bitmap by remember(url) { mutableStateOf(vodPosterCache[url]) }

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
                                vodPosterCache[url] = composeBitmap
                                bitmap = composeBitmap
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Fallback gracioso para placeholder se a URL da imagem falhar ou expirar
                }
            }
        }
    }

    return bitmap
}

@Composable
fun VodMoviesScreen(
    uiState: ActivationUiState,
    onOpenNavSection: (AppNavSection) -> Unit,
    onSelectCategory: (String) -> Unit,
    onRefreshCategories: () -> Unit,
    onSelectMovieAndShowDetails: (String) -> Unit,
    onCloseDetailsAndReturnToCatalog: () -> Unit,
    onStartPlayingMovie: () -> Unit,
    onStopPlayingMovie: () -> Unit,
    onResolveVodPlaybackUrl: suspend (streamId: String, extension: String?) -> String?,
    onToggleFullscreen: () -> Unit,
    onUpdateSearchQuery: (String) -> Unit,
    onRefreshCategoryStreams: (String, String) -> Unit,
    onLoadAllVodStreams: (Boolean) -> Unit,
    onReturnToLists: () -> Unit,
    onSaveSessionProgress: ((session: PlaybackSessionIdentity, positionMs: Long, durationMs: Long, forceCompleted: Boolean, updatedAt: Long) -> Unit)? = null,
    onLoadSessionProgress: (suspend (session: PlaybackSessionIdentity) -> ContentProgressItem?)? = null,
    onToggleFavorite: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showCredentialsModal by remember { mutableStateOf(false) }
    var selectedNavItem by remember { mutableStateOf(TvSideNavItem.VOD) }
    var infoNoticeMessage by remember { mutableStateOf<String?>(null) }

    val activeListSummary = uiState.listSummaries.firstOrNull { it.id == uiState.selectedListId }
    val selectedCategoryObj = uiState.filteredVodCategories.firstOrNull { it.id == uiState.selectedVodCategoryId }
    val currentCatId = selectedCategoryObj?.id
    val virtualFavoritesCatId = "__VIRTUAL_FAVORITES__"

    val hasMoviesInMap = currentCatId != null && (currentCatId == virtualFavoritesCatId || uiState.filteredVodStreamsMap.containsKey(currentCatId))
    val isCategoryLoading = currentCatId != null && currentCatId != virtualFavoritesCatId && uiState.loadingVodCategoryIds.contains(currentCatId)
    val hasCategoryError = currentCatId != null && currentCatId != virtualFavoritesCatId && uiState.vodStreamsErrorMap.containsKey(currentCatId)

    // Carregamento automático de filmes por categoria selecionada
    LaunchedEffect(currentCatId, hasMoviesInMap, isCategoryLoading, hasCategoryError) {
        if (currentCatId != null && currentCatId != virtualFavoritesCatId && !hasMoviesInMap && !isCategoryLoading && !hasCategoryError) {
            onSelectCategory(currentCatId)
        } else if (currentCatId == virtualFavoritesCatId && !uiState.hasLoadedAllVodStreams && !uiState.isLoadingAllVodStreams) {
            onSelectCategory(virtualFavoritesCatId)
        }
    }

    val trimmedSearchQuery = uiState.vodSearchQuery.trim()
    val isGlobalSearchActive = trimmedSearchQuery.length >= 2

    // Debounce de 400ms para disparar a busca global de filmes ao digitar 2 ou mais caracteres
    LaunchedEffect(uiState.vodSearchQuery) {
        if (trimmedSearchQuery.length >= 2) {
            delay(400)
            if (!uiState.hasLoadedAllVodStreams && !uiState.isLoadingAllVodStreams) {
                onLoadAllVodStreams(false)
            }
        }
    }

    LaunchedEffect(infoNoticeMessage) {
        if (infoNoticeMessage != null) {
            delay(3000)
            infoNoticeMessage = null
        }
    }

    // Resolve os filmes a exibir
    val rawDisplayMovies = if (isGlobalSearchActive) {
        if (uiState.hasLoadedAllVodStreams) {
            uiState.filteredAllVodStreams
        } else {
            uiState.filteredVodStreamsMap.values.flatten().distinctBy { it.streamId }
        }
    } else if (uiState.selectedVodCategoryId == virtualFavoritesCatId) {
        val favoriteIds = uiState.favoritesList
            .filter { it.contentType == FavoriteContentType.VOD && it.listId == uiState.selectedListId }
            .map { it.contentId }
            .toSet()
        val allAvailable = if (uiState.hasLoadedAllVodStreams) {
            uiState.filteredAllVodStreams
        } else {
            uiState.filteredVodStreamsMap.values.flatten().distinctBy { it.streamId }
        }
        val favoriteMovies = allAvailable.filter { it.streamId in favoriteIds }
        if (!uiState.parentalControlEnabled || uiState.isContentUnlocked) {
            favoriteMovies
        } else {
            favoriteMovies.filter { movie ->
                !uiState.isProtected("vod", movie.categoryId, movie.streamId)
            }
        }
    } else {
        uiState.selectedVodCategoryId?.let { catId ->
            uiState.filteredVodStreamsMap[catId]
        } ?: emptyList()
    }

    val filteredDisplayMovies = if (uiState.vodSearchQuery.isBlank()) {
        rawDisplayMovies
    } else {
        rawDisplayMovies.filter { movie ->
            movie.name.contains(uiState.vodSearchQuery, ignoreCase = true)
        }
    }

    val currentSelectedMovieObj = uiState.selectedVodStreamId?.let { streamId ->
        rawDisplayMovies.firstOrNull { it.streamId == streamId }
            ?: uiState.allVodStreams.firstOrNull { it.streamId == streamId }
            ?: uiState.vodStreamsMap.values.flatten().firstOrNull { it.streamId == streamId }
    }

    val movieCategoryObj = currentSelectedMovieObj?.categoryId?.let { catId ->
        uiState.vodCategories.firstOrNull { it.id == catId }
    }

    val vodDetailsObj = uiState.selectedVodStreamId?.let { streamId ->
        uiState.vodDetailsMap[streamId]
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
        if (uiState.isPlayingVodMovie && currentSelectedMovieObj != null) {
            val listId = uiState.selectedListId ?: ""
            val movieSessionIdentity = remember(listId, currentSelectedMovieObj.streamId) {
                PlaybackSessionIdentity(
                    listId = listId,
                    contentType = ProgressContentType.VOD,
                    contentId = currentSelectedMovieObj.streamId,
                    episodeId = null
                )
            }

            ComposeVlcVodPlayer(
                movie = currentSelectedMovieObj,
                details = vodDetailsObj,
                sessionIdentity = movieSessionIdentity,
                isFullscreen = uiState.isFullscreen,
                onToggleFullscreen = onToggleFullscreen,
                onBackToDetails = onStopPlayingMovie,
                onResolvePlaybackUrl = onResolveVodPlaybackUrl,
                onSaveSessionProgress = { session, pos, dur, completed, timestamp ->
                    onSaveSessionProgress?.invoke(session, pos, dur, completed, timestamp)
                },
                onLoadSessionProgress = { session ->
                    onLoadSessionProgress?.invoke(session) ?: null
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // MODO NAVEGAÇÃO (CATÁLOGO OU DETALHES)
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
                        isRefreshing = uiState.isLoadingVodCategories || uiState.isCheckingOnline,
                        onSelectItem = { item ->
                            when (item) {
                                TvSideNavItem.HOME -> onOpenNavSection(AppNavSection.HOME)
                                TvSideNavItem.LIVE -> onOpenNavSection(AppNavSection.LIVE_TV)
                                TvSideNavItem.VOD -> {
                                    if (uiState.isViewingVodDetails) {
                                        onCloseDetailsAndReturnToCatalog()
                                    } else {
                                        selectedNavItem = TvSideNavItem.VOD
                                    }
                                }
                                TvSideNavItem.SERIES -> onOpenNavSection(AppNavSection.SERIES)
                                TvSideNavItem.REFRESH -> {
                                    if (!uiState.isLoadingVodCategories) {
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
                        AnimatedVisibility(visible = infoNoticeMessage != null) {
                            val msg = infoNoticeMessage ?: ""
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

                        if (uiState.isViewingVodDetails && currentSelectedMovieObj != null) {
                            val isFav = uiState.favoritesList.any {
                                it.contentType == FavoriteContentType.VOD &&
                                it.listId == uiState.selectedListId &&
                                it.contentId == currentSelectedMovieObj.streamId
                            }
                            // MODO TELA PRÓPRIA DE DETALHES DO FILME (Etapa 9.2)
                            VodMovieDetailsFullView(
                                movie = currentSelectedMovieObj,
                                categoryObj = movieCategoryObj,
                                details = vodDetailsObj,
                                isLoadingDetails = uiState.isLoadingVodDetails,
                                errorMessage = uiState.vodDetailsErrorMessage,
                                isPlayingMovie = uiState.isPlayingVodMovie,
                                isFav = isFav,
                                onToggleFavorite = { onToggleFavorite(currentSelectedMovieObj.streamId) },
                                onBackToCatalog = onCloseDetailsAndReturnToCatalog,
                                onPlayClick = onStartPlayingMovie,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                        } else {
                            // MODO CATÁLOGO EM 2 COLUNAS (Categorias + Grid de Capas)
                            OutlinedTextField(
                                value = uiState.vodSearchQuery,
                                onValueChange = onUpdateSearchQuery,
                                textStyle = TextStyle(
                                    fontSize = 13.sp,
                                    color = TvTextPrimary,
                                    fontWeight = FontWeight.Medium
                                ),
                                placeholder = {
                                    Text(
                                        text = "Pesquisar filmes no catálogo...",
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
                                    if (uiState.vodSearchQuery.isNotEmpty()) {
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
                                    // Coluna 1: Categorias VOD
                                    VodCategoryListPanel(
                                        categories = uiState.filteredVodCategories,
                                        selectedCategoryId = uiState.selectedVodCategoryId,
                                        isLoading = uiState.isLoadingVodCategories,
                                        errorMessage = uiState.vodCategoriesErrorMessage,
                                        onSelectCategory = onSelectCategory,
                                        onRefreshCategories = onRefreshCategories,
                                        modifier = Modifier
                                            .width(260.dp)
                                            .fillMaxHeight()
                                    )

                                    // Coluna 2: Grid de Capas do Catálogo de Filmes
                                    VodCatalogGridPanel(
                                        selectedCategory = selectedCategoryObj,
                                        rawMovies = rawDisplayMovies,
                                        filteredMovies = filteredDisplayMovies,
                                        isLoading = if (isGlobalSearchActive) uiState.isLoadingAllVodStreams else isCategoryLoading,
                                        errorMessage = if (isGlobalSearchActive) uiState.allVodStreamsErrorMessage else selectedCategoryObj?.let { uiState.vodStreamsErrorMap[it.id] },
                                        isGlobalSearchActive = isGlobalSearchActive,
                                        selectedStreamId = uiState.selectedVodStreamId,
                                        favoritesList = uiState.favoritesList,
                                        listId = uiState.selectedListId.orEmpty(),
                                        onToggleFavorite = onToggleFavorite,
                                        onSelectMovie = { streamId ->
                                            onSelectMovieAndShowDetails(streamId)
                                        },
                                        onRetryVod = {
                                            if (isGlobalSearchActive || selectedCategoryObj?.id == "__VIRTUAL_FAVORITES__") {
                                                onLoadAllVodStreams(true)
                                            } else {
                                                selectedCategoryObj?.let { cat ->
                                                    onRefreshCategoryStreams(cat.id, cat.name)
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
 * PAINEL 1: Lista de Categorias de Filmes VOD
 */
@Composable
private fun VodCategoryListPanel(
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
                        text = "Categorias VOD",
                        color = TvTextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${categories.size} de filmes",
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
                            text = "Nenhuma categoria de filme",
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
                                            imageVector = Icons.Default.Movie,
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
 * PAINEL 2: Catálogo de Filmes em Grid
 */
@Composable
private fun VodCatalogGridPanel(
    selectedCategory: XtreamCategorySummary?,
    rawMovies: List<VodMovie>,
    filteredMovies: List<VodMovie>,
    isLoading: Boolean,
    errorMessage: String?,
    isGlobalSearchActive: Boolean,
    selectedStreamId: String?,
    favoritesList: List<FavoriteItem> = emptyList(),
    listId: String = "",
    onToggleFavorite: (String) -> Unit = {},
    onSelectMovie: (String) -> Unit,
    onRetryVod: () -> Unit,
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
                    text = if (isGlobalSearchActive) "Busca em Todos os Filmes" else (selectedCategory?.name ?: "Catálogo de Filmes"),
                    color = TvTextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isLoading) {
                        "Carregando catálogo de filmes..."
                    } else {
                        "${filteredMovies.size} filmes de ${rawMovies.size} disponíveis"
                    },
                    color = TvTextSecondary,
                    fontSize = 11.sp
                )
            }

            when {
                isLoading && filteredMovies.isEmpty() -> {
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
                errorMessage != null && filteredMovies.isEmpty() -> {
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
                            onClick = onRetryVod,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TvSecondaryBlue)
                        ) {
                            Text("Tentar novamente", fontSize = 11.sp)
                        }
                    }
                }
                filteredMovies.isEmpty() -> {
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
                            text = if (selectedCategory?.id == "__VIRTUAL_FAVORITES__") "Nenhum filme favoritado nesta lista" else "Nenhum filme encontrado",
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
                        items(filteredMovies, key = { it.streamId }) { movie ->
                            val isSelected = movie.streamId == selectedStreamId
                            val isFav = favoritesList.any {
                                it.contentType == FavoriteContentType.VOD &&
                                it.listId == listId &&
                                it.contentId == movie.streamId
                            }
                            VodMovieCard(
                                movie = movie,
                                isSelected = isSelected,
                                isFav = isFav,
                                onToggleFavorite = { onToggleFavorite(movie.streamId) },
                                onClick = { onSelectMovie(movie.streamId) }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * CARTÃO INDIVIDUAL DE FILME VOD
 */
@Composable
private fun VodMovieCard(
    movie: VodMovie,
    isSelected: Boolean,
    isFav: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (isSelected) TvSurface else TvCardBackground
    val border = if (isSelected) TvFocusBorder else TvSurfaceVariant
    val posterBitmap = rememberAsyncVodPoster(movie.streamIcon)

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
            // Container do Poster / Capa (Proporção Pôster 2:3)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF141A28)),
                contentAlignment = Alignment.Center
            ) {
                if (posterBitmap != null) {
                    Image(
                        bitmap = posterBitmap,
                        contentDescription = movie.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.MovieFilter,
                            contentDescription = movie.name,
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
                if (!movie.rating.isNullOrBlank()) {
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
                                text = movie.rating,
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Título do Filme
            Text(
                text = movie.name,
                color = if (isSelected) TvTextPrimary else TvTextSecondary,
                fontSize = 12.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            // Extensão do Arquivo (.mp4 / .mkv)
            Surface(
                color = TvSurfaceVariant,
                shape = RoundedCornerShape(4.dp)
            ) {
                Text(
                    text = movie.containerExtension?.uppercase() ?: "MP4",
                    color = TvTextMuted,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
        }
    }
}

/**
 * TELA PRÓPRIA DE DETALHES DO FILME SELECIONADO (Etapa 9.2)
 * Exibe as informações completas obtidas via get_vod_info e o botão azul "Assistir Filme".
 */
@Composable
private fun VodMovieDetailsFullView(
    movie: VodMovie,
    categoryObj: XtreamCategorySummary?,
    details: VodDetails?,
    isLoadingDetails: Boolean,
    errorMessage: String?,
    isPlayingMovie: Boolean = false,
    isFav: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    onBackToCatalog: () -> Unit,
    onPlayClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val posterUrl = details?.movieImage ?: movie.streamIcon
    val posterBitmap = rememberAsyncVodPoster(posterUrl)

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
                            text = "◄ Voltar ao Catálogo de Filmes",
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
                            text = "Carregando sinopse e detalhes...",
                            color = TvTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            // Área Principal de Detalhes Widescreen (Poster + Informações)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState),
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                // Cartaz / Poster do Filme (Lado Esquerdo, ~240dp x 360dp)
                Box(
                    modifier = Modifier
                        .width(240.dp)
                        .height(360.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF141A28)),
                    contentAlignment = Alignment.Center
                ) {
                    if (posterBitmap != null) {
                        Image(
                            bitmap = posterBitmap,
                            contentDescription = movie.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.MovieFilter,
                                contentDescription = movie.name,
                                tint = TvSecondaryBlue,
                                modifier = Modifier.size(54.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Sem Cartaz",
                                color = TvTextMuted,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                // Informações Detalhadas Reais (Lado Direito)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Título do Filme
                    Text(
                        text = details?.title ?: movie.name,
                        color = TvTextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )

                    // Faixa de Badges e Metadados (Avaliação, Ano, Duração, Gênero)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val ratingVal = details?.rating ?: movie.rating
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

                        val relDate = details?.releaseDate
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

                        val dur = details?.duration
                        if (!dur.isNullOrBlank()) {
                            Surface(
                                color = TvSurfaceVariant,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = dur,
                                    color = TvTextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Surface(
                            color = TvSurfaceVariant,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = categoryObj?.name ?: "Filme VOD",
                                color = TvSecondaryBlue,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }

                        Surface(
                            color = TvSurfaceVariant,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = ".${(details?.containerExtension ?: movie.containerExtension ?: "mp4").uppercase()}",
                                color = TvTextMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Botão Destaque Azul "Assistir Filme" e Botão Favorito
                    val isButtonEnabled = !isLoadingDetails && !isPlayingMovie

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (isButtonEnabled) {
                                    onPlayClick()
                                }
                            },
                            enabled = isButtonEnabled,
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isButtonEnabled) TvSecondaryBlue else TvSurfaceVariant,
                                contentColor = if (isButtonEnabled) Color.White else TvTextMuted,
                                disabledContainerColor = TvSurfaceVariant,
                                disabledContentColor = TvTextMuted
                            ),
                            border = BorderStroke(1.dp, if (isButtonEnabled) TvFocusBorder else TvSurfaceVariant),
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
                                    text = "Carregando...",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Assistir Filme",
                                    tint = if (isButtonEnabled) Color.White else TvTextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Assistir Filme",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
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
                                text = if (isFav) "Favoritado" else "Favorito",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Sinopse / Plot
                    val plotStr = details?.plot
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

                    // Gênero / Direção / Elenco
                    val genreStr = details?.genre
                    val directorStr = details?.director
                    val castStr = details?.cast
                    if (!genreStr.isNullOrBlank() || !directorStr.isNullOrBlank() || !castStr.isNullOrBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (!genreStr.isNullOrBlank()) {
                                Text(
                                    text = "Gênero: $genreStr",
                                    color = TvTextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            if (!directorStr.isNullOrBlank()) {
                                Text(
                                    text = "Direção: $directorStr",
                                    color = TvTextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            if (!castStr.isNullOrBlank()) {
                                Text(
                                    text = "Elenco: $castStr",
                                    color = TvTextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Aviso Informativo
                    Surface(
                        color = Color(0xFF121824),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, TvSurfaceVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = TvSecondaryBlue,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Módulo VOD — Seleção e detalhes de filmes ativados no LC Player Windows. Clique em 'Assistir Filme' para iniciar a reprodução.",
                                color = TvTextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}
