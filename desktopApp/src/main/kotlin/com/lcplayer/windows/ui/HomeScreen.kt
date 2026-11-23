package com.lcplayer.windows.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcplayer.windows.model.ContinueWatchingItem
import com.lcplayer.windows.model.ProgressContentType
import com.lcplayer.windows.model.SeriesItem
import com.lcplayer.windows.model.VodMovie
import com.lcplayer.windows.ui.theme.TvBackground
import com.lcplayer.windows.ui.theme.TvCardBackground
import com.lcplayer.windows.ui.theme.TvFocusBorder
import com.lcplayer.windows.ui.theme.TvPrimaryBlue
import com.lcplayer.windows.ui.theme.TvSecondaryBlue
import com.lcplayer.windows.ui.theme.TvSurface
import com.lcplayer.windows.ui.theme.TvSurfaceVariant
import com.lcplayer.windows.ui.theme.TvTextMuted
import com.lcplayer.windows.ui.theme.TvTextPrimary
import com.lcplayer.windows.ui.theme.TvTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class TvSideNavItem {
    HOME,
    LIVE,
    VOD,
    SERIES,
    REFRESH,
    SETTINGS
}

enum class RecentlyAddedType {
    MOVIE,
    SERIES
}

data class RecentlyAddedItem(
    val id: String,
    val title: String,
    val cover: String?,
    val rating: String?,
    val type: RecentlyAddedType,
    val categoryId: String,
    val containerExtension: String? = "mp4",
    val addedTimestamp: Long
)

// Cache de capas para itens recém adicionados na Home
private val homeCoverCache = ConcurrentHashMap<String, ImageBitmap>()

@Composable
private fun rememberAsyncHomeCover(url: String?): ImageBitmap? {
    if (url.isNullOrBlank()) return null

    var bitmap by remember(url) { mutableStateOf(homeCoverCache[url]) }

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
                                homeCoverCache[url] = composeBitmap
                                bitmap = composeBitmap
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Fallback gracioso para placeholder
                }
            }
        }
    }

    return bitmap
}

/**
 * Converte a string de data/timestamp adicionado retornada pela API Xtream para milissegundos.
 */
private fun parseAddedTimestamp(rawDate: String?): Long {
    if (rawDate.isNullOrBlank()) return 0L
    val clean = rawDate.trim()

    val numericLong = clean.toLongOrNull()
    if (numericLong != null) {
        return if (numericLong < 20000000000L) {
            numericLong * 1000L
        } else {
            numericLong
        }
    }

    return try {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        sdf.parse(clean)?.time ?: 0L
    } catch (_: Exception) {
        try {
            val sdfShort = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            sdfShort.parse(clean)?.time ?: 0L
        } catch (_: Exception) {
            0L
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun HomeScreen(
    uiState: ActivationUiState,
    onOpenNavSection: (AppNavSection) -> Unit,
    onSelectMovieAndShowDetails: (String) -> Unit,
    onSelectSeriesAndShowDetails: (String) -> Unit,
    onLoadHomeData: () -> Unit,
    onReturnToLists: () -> Unit,
    onRefreshLists: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCredentialsModal by remember { mutableStateOf(false) }
    var selectedNavItem by remember { mutableStateOf(TvSideNavItem.HOME) }
    var infoNoticeMessage by remember { mutableStateOf<String?>(null) }

    val activeListSummary = uiState.listSummaries.firstOrNull { it.id == uiState.selectedListId }
    val mainScrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()

    // Solicita o carregamento sob demanda dos catálogos gerais de Filmes e Séries em segundo plano
    LaunchedEffect(uiState.selectedListId, uiState.isOnlineConfirmed) {
        if (uiState.selectedListId != null && uiState.isOnlineConfirmed) {
            onLoadHomeData()
        }
    }

    // Processa e ordena os itens de Filmes VOD e Séries por data de adição real
    val recentlyAddedList = remember(
        uiState.filteredAllVodStreams,
        uiState.filteredVodStreamsMap,
        uiState.filteredAllSeriesStreams,
        uiState.filteredSeriesStreamsMap
    ) {
        val moviesSource = if (uiState.filteredAllVodStreams.isNotEmpty()) {
            uiState.filteredAllVodStreams
        } else {
            uiState.filteredVodStreamsMap.values.flatten().distinctBy { it.streamId }
        }

        val seriesSource = if (uiState.filteredAllSeriesStreams.isNotEmpty()) {
            uiState.filteredAllSeriesStreams
        } else {
            uiState.filteredSeriesStreamsMap.values.flatten().distinctBy { it.seriesId }
        }

        val movieItems = moviesSource.map { movie ->
            RecentlyAddedItem(
                id = movie.streamId,
                title = movie.name,
                cover = movie.streamIcon,
                rating = movie.rating,
                type = RecentlyAddedType.MOVIE,
                categoryId = movie.categoryId,
                containerExtension = movie.containerExtension ?: "mp4",
                addedTimestamp = parseAddedTimestamp(movie.added)
            )
        }

        val seriesItems = seriesSource.map { series ->
            RecentlyAddedItem(
                id = series.seriesId,
                title = series.name,
                cover = series.cover,
                rating = series.rating,
                type = RecentlyAddedType.SERIES,
                categoryId = series.categoryId,
                containerExtension = "mkv",
                addedTimestamp = parseAddedTimestamp(series.lastModified)
            )
        }

        (movieItems + seriesItems)
            .sortedByDescending { it.addedTimestamp }
            .take(20)
    }

    val isHomeLoading = (uiState.isLoadingAllVodStreams && uiState.allVodStreams.isEmpty()) ||
            (uiState.isLoadingAllSeriesStreams && uiState.allSeriesStreams.isEmpty())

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
        // Brilho decorativo ambiente azul no canto superior direito
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(400.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0x1A0084FF), Color.Transparent)
                    )
                )
        )

        Row(modifier = Modifier.fillMaxSize()) {
            // Menu Lateral Expansível da TV (Layout Widescreen Adaptado)
            TvSideNavRail(
                selectedItem = selectedNavItem,
                isRefreshing = uiState.isCheckingOnline || uiState.isRefreshInProgress,
                onSelectItem = { item ->
                    when (item) {
                        TvSideNavItem.HOME -> {
                            selectedNavItem = TvSideNavItem.HOME
                        }
                        TvSideNavItem.LIVE -> {
                            onOpenNavSection(AppNavSection.LIVE_TV)
                        }
                        TvSideNavItem.VOD -> {
                            onOpenNavSection(AppNavSection.VOD)
                        }
                        TvSideNavItem.SERIES -> {
                            onOpenNavSection(AppNavSection.SERIES)
                        }
                        TvSideNavItem.REFRESH -> {
                            if (!uiState.isCheckingOnline && !uiState.isRefreshInProgress) {
                                onRefreshLists()
                            }
                        }
                        TvSideNavItem.SETTINGS -> {
                            onOpenNavSection(AppNavSection.SETTINGS)
                        }
                    }
                }
            )

            // Área de Conteúdo Principal da Home (Lado Direito)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(start = 24.dp, top = 20.dp, end = 28.dp, bottom = 28.dp)
                    .verticalScroll(mainScrollState),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                CompactCategoriesHeaderBar(
                    listTitle = activeListSummary?.title ?: "LC Player",
                    sourceName = activeListSummary?.sourceName ?: "Servidor",
                    isConnected = uiState.isOnlineConfirmed,
                    is24HourFormat = uiState.is24HourFormat,
                    onReturnToLists = onReturnToLists,
                    onShowDeviceCredentials = { showCredentialsModal = true }
                )

                // SEÇÃO 0: CONTINUAR ASSISTINDO (EXIBIDO SOMENTE SE HOUVER ITENS EM ANDAMENTO)
                if (uiState.filteredContinueWatchingList.isNotEmpty()) {
                    ContinueWatchingSection(
                        continueWatchingList = uiState.filteredContinueWatchingList,
                        onItemClick = { item ->
                            if (item.progressItem.contentType == ProgressContentType.VOD) {
                                onSelectMovieAndShowDetails(item.progressItem.contentId)
                            } else {
                                onSelectSeriesAndShowDetails(item.progressItem.contentId)
                            }
                        }
                    )
                }

                // SEÇÃO 1: RECÉM ADICIONADOS (FILMES E SÉRIES MESCLADOS POR DATA REAL)
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Movie,
                                contentDescription = "Recém Adicionados",
                                tint = TvSecondaryBlue,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Recém adicionados",
                                color = TvTextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (isHomeLoading) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    color = TvSecondaryBlue,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Carregando catálogo...",
                                    color = TvTextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        } else if (recentlyAddedList.isNotEmpty()) {
                            Text(
                                text = "Últimos ${recentlyAddedList.size} conteúdos",
                                color = TvTextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }

                    if (recentlyAddedList.isNotEmpty()) {
                        val lazyListState = rememberLazyListState()

                        val canScrollLeft = lazyListState.canScrollBackward
                        val canScrollRight = lazyListState.canScrollForward

                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            LazyRow(
                                state = lazyListState,
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onPointerEvent(PointerEventType.Scroll) { event ->
                                        val changes = event.changes.firstOrNull()
                                        if (changes != null) {
                                            val scrollDelta = changes.scrollDelta
                                            val deltaY = scrollDelta.y
                                            val deltaX = scrollDelta.x
                                            val amount = if (deltaX != 0f) deltaX else deltaY
                                            if (amount != 0f) {
                                                coroutineScope.launch {
                                                    lazyListState.scrollBy(amount * 120f)
                                                }
                                            }
                                        }
                                    }
                            ) {
                                items(recentlyAddedList, key = { "${it.type}_${it.id}" }) { item ->
                                    RecentlyAddedCard(
                                        item = item,
                                        onClick = {
                                            if (item.type == RecentlyAddedType.MOVIE) {
                                                onSelectMovieAndShowDetails(item.id)
                                            } else {
                                                onSelectSeriesAndShowDetails(item.id)
                                            }
                                        }
                                    )
                                }
                            }

                            // Seta Esquerda Discreta para Navegação com Mouse
                            if (canScrollLeft) {
                                IconButton(
                                    onClick = {
                                        coroutineScope.launch {
                                            val targetIndex = (lazyListState.firstVisibleItemIndex - 3).coerceAtLeast(0)
                                            lazyListState.animateScrollToItem(targetIndex)
                                        }
                                    },
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .size(36.dp)
                                        .background(Color.Black.copy(alpha = 0.75f), CircleShape)
                                        .border(1.dp, TvSecondaryBlue, CircleShape)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Rolar para Esquerda",
                                        tint = TvSecondaryBlue,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            // Seta Direita Discreta para Navegação com Mouse
                            if (canScrollRight) {
                                IconButton(
                                    onClick = {
                                        coroutineScope.launch {
                                            val targetIndex = (lazyListState.firstVisibleItemIndex + 3).coerceAtMost(recentlyAddedList.size - 1)
                                            lazyListState.animateScrollToItem(targetIndex)
                                        }
                                    },
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .size(36.dp)
                                        .background(Color.Black.copy(alpha = 0.75f), CircleShape)
                                        .border(1.dp, TvSecondaryBlue, CircleShape)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = "Rolar para Direita",
                                        tint = TvSecondaryBlue,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    } else if (!isHomeLoading) {
                        Surface(
                            color = TvCardBackground,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, TvSurfaceVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Nenhum conteúdo recente encontrado nesta lista",
                                    color = TvTextMuted,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }

        // Notificação Flutuante Discreta no Topo Central (Camada de Sobreposição na Root Box)
        val activeNoticeMessage = uiState.refreshNoticeMessage ?: infoNoticeMessage
        AnimatedVisibility(
            visible = activeNoticeMessage != null,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 16.dp)
        ) {
            val msg = activeNoticeMessage ?: ""
            val isErrorMsg = msg.startsWith("Não foi possível")
            val borderColor = if (isErrorMsg) Color(0xFFFF5252).copy(alpha = 0.6f) else TvSecondaryBlue.copy(alpha = 0.6f)
            val iconTint = if (isErrorMsg) Color(0xFFFF5252) else TvSecondaryBlue

            Surface(
                color = Color(0xFA0B1220),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, borderColor),
                shadowElevation = 10.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (msg == "Atualizando informações...") {
                        CircularProgressIndicator(
                            color = TvSecondaryBlue,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Icon(
                            imageVector = if (isErrorMsg) Icons.Default.Info else Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = msg,
                        color = TvTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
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

/**
 * CARTÃO INDIVIDUAL PARA FAIXA DE RECÉM ADICIONADOS
 */
@Composable
private fun RecentlyAddedCard(
    item: RecentlyAddedItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coverBitmap = rememberAsyncHomeCover(item.cover)

    val badgeBg = if (item.type == RecentlyAddedType.MOVIE) TvSecondaryBlue else Color(0xFF8A2BE2)
    val badgeText = if (item.type == RecentlyAddedType.MOVIE) "FILME" else "SÉRIE"

    Surface(
        modifier = modifier
            .width(140.dp)
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, TvSurfaceVariant, RoundedCornerShape(10.dp))
            .clickable { onClick() },
        color = TvCardBackground,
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
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = if (item.type == RecentlyAddedType.MOVIE) Icons.Default.Movie else Icons.Default.Tv,
                        contentDescription = item.title,
                        tint = TvSecondaryBlue,
                        modifier = Modifier.size(32.dp)
                    )
                }

                // Selo Discreto do Tipo (FILME ou SÉRIE)
                Surface(
                    color = badgeBg,
                    shape = RoundedCornerShape(bottomEnd = 6.dp, topStart = 6.dp),
                    modifier = Modifier.align(Alignment.TopStart)
                ) {
                    Text(
                        text = badgeText,
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                // Selo de Avaliação
                if (!item.rating.isNullOrBlank()) {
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
                                contentDescription = "Nota",
                                tint = Color(0xFFFFD700),
                                modifier = Modifier.size(10.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = item.rating,
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Título do Conteúdo
            Text(
                text = item.title,
                color = TvTextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun TvSideNavRail(
    selectedItem: TvSideNavItem,
    isRefreshing: Boolean,
    onSelectItem: (TvSideNavItem) -> Unit
) {
    var isHovered by remember { mutableStateOf(false) }

    val widthAnimated by animateDpAsState(
        targetValue = if (isHovered) 200.dp else 68.dp,
        label = "SideNavWidthAnimation"
    )

    Column(
        modifier = Modifier
            .width(widthAnimated)
            .fillMaxHeight()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        when (event.type) {
                            PointerEventType.Enter -> isHovered = true
                            PointerEventType.Exit -> isHovered = false
                        }
                    }
                }
            }
            .background(TvCardBackground)
            .border(
                width = 1.dp,
                color = TvSurfaceVariant,
                shape = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp)
            )
            .padding(vertical = 20.dp, horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Marca LC Player no topo do menu lateral
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
        ) {
            Text(
                text = "LC",
                color = TvSecondaryBlue,
                fontSize = 20.sp,
                fontWeight = FontWeight.Black
            )
            if (isHovered) {
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Player",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }

        TvSideNavButton(
            label = "Início",
            icon = Icons.Default.Home,
            isSelected = selectedItem == TvSideNavItem.HOME,
            isExpanded = isHovered,
            onClick = { onSelectItem(TvSideNavItem.HOME) }
        )

        TvSideNavButton(
            label = "TV Ao Vivo",
            icon = Icons.Default.Tv,
            isSelected = selectedItem == TvSideNavItem.LIVE,
            isExpanded = isHovered,
            onClick = { onSelectItem(TvSideNavItem.LIVE) }
        )

        TvSideNavButton(
            label = "Filmes",
            icon = Icons.Default.Movie,
            isSelected = selectedItem == TvSideNavItem.VOD,
            isExpanded = isHovered,
            onClick = { onSelectItem(TvSideNavItem.VOD) }
        )

        TvSideNavButton(
            label = "Séries",
            icon = Icons.Default.VideoLibrary,
            isSelected = selectedItem == TvSideNavItem.SERIES,
            isExpanded = isHovered,
            onClick = { onSelectItem(TvSideNavItem.SERIES) }
        )

        Spacer(modifier = Modifier.weight(1f))

        TvSideNavButton(
            label = if (isRefreshing) "Atualizando..." else "Atualizar",
            icon = Icons.Default.Refresh,
            isSelected = false,
            isExpanded = isHovered,
            isLoading = isRefreshing,
            onClick = { onSelectItem(TvSideNavItem.REFRESH) }
        )

        TvSideNavButton(
            label = "Configurações",
            icon = Icons.Default.Settings,
            isSelected = selectedItem == TvSideNavItem.SETTINGS,
            isExpanded = isHovered,
            onClick = { onSelectItem(TvSideNavItem.SETTINGS) }
        )
    }
}

@Composable
private fun TvSideNavButton(
    label: String,
    icon: ImageVector,
    isSelected: Boolean,
    isExpanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (isSelected) TvPrimaryBlue else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = TvSecondaryBlue,
                    strokeWidth = 2.dp
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (isSelected) Color.White else Color(0xFFA0B0C4),
                    modifier = Modifier.size(22.dp)
                )
            }
            if (isExpanded) {
                Text(
                    text = label,
                    color = if (isSelected) Color.White else Color(0xFFA0B0C4),
                    fontSize = 13.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun CompactCategoriesHeaderBar(
    listTitle: String,
    sourceName: String,
    isConnected: Boolean,
    is24HourFormat: Boolean,
    onReturnToLists: () -> Unit,
    onShowDeviceCredentials: () -> Unit
) {
    var currentTimeText by remember { mutableStateOf("") }
    var currentDateText by remember { mutableStateOf("") }

    LaunchedEffect(is24HourFormat) {
        val dateFormat = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
        val timeFormat = SimpleDateFormat(if (is24HourFormat) "HH:mm:ss" else "hh:mm:ss a", Locale.US)
        while (isActive) {
            val now = Date()
            currentTimeText = timeFormat.format(now)
            currentDateText = dateFormat.format(now)
            delay(1000)
        }
    }

    val statusText = if (isConnected) "● Online" else "● Indisponível"
    val displayServerInfo = if (sourceName.isNotBlank() && sourceName != listTitle) {
        "$sourceName • $listTitle • $statusText"
    } else {
        "$listTitle • $statusText"
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Marca LC Player
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(TvPrimaryBlue),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "LC",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    )
                }

                Text(
                    text = "Player",
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp
                )

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    color = TvSurfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.clickable { onReturnToLists() }
                ) {
                    Text(
                        text = "◄ Minhas Listas",
                        color = TvSecondaryBlue,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            // Data, hora e botão de credenciais do aparelho
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = currentTimeText,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = currentDateText,
                        color = TvTextSecondary,
                        fontSize = 11.sp
                    )
                }

                IconButton(
                    onClick = onShowDeviceCredentials,
                    modifier = Modifier
                        .size(36.dp)
                        .background(TvSurfaceVariant, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = "Credenciais do Dispositivo",
                        tint = TvSecondaryBlue,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Text(
            text = displayServerInfo,
            color = TvTextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun ContinueWatchingSection(
    continueWatchingList: List<ContinueWatchingItem>,
    onItemClick: (ContinueWatchingItem) -> Unit,
    modifier: Modifier = Modifier
){
    if (continueWatchingList.isEmpty()) return

    val lazyListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    val canScrollLeft = lazyListState.canScrollBackward
    val canScrollRight = lazyListState.canScrollForward

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.PlayCircle,
                    contentDescription = "Continuar assistindo",
                    tint = TvSecondaryBlue,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Continuar assistindo",
                    color = TvTextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = "${continueWatchingList.size} ${if (continueWatchingList.size == 1) "conteúdo em andamento" else "conteúdos em andamento"}",
                color = TvTextSecondary,
                fontSize = 11.sp
            )
        }

        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            LazyRow(
                state = lazyListState,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .onPointerEvent(PointerEventType.Scroll) { event ->
                        val changes = event.changes.firstOrNull()
                        if (changes != null) {
                            val scrollDelta = changes.scrollDelta
                            val deltaY = scrollDelta.y
                            val deltaX = scrollDelta.x
                            val amount = if (deltaX != 0f) deltaX else deltaY
                            val canScrollHorizontally = if (amount > 0f) lazyListState.canScrollForward else lazyListState.canScrollBackward
                            if (amount != 0f && canScrollHorizontally) {
                                changes.consume()
                                coroutineScope.launch {
                                    lazyListState.scrollBy(amount * 120f)
                                }
                            }
                        }
                    }
            ) {
                items(
                    items = continueWatchingList,
                    key = { it.progressItem.progressKey }
                ) { item ->
                    ContinueWatchingCard(
                        item = item,
                        onClick = { onItemClick(item) }
                    )
                }
            }

            // Seta Esquerda Discreta para Navegação com Mouse
            if (canScrollLeft) {
                IconButton(
                    onClick = {
                        coroutineScope.launch {
                            val targetIndex = (lazyListState.firstVisibleItemIndex - 3).coerceAtLeast(0)
                            lazyListState.animateScrollToItem(targetIndex)
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(36.dp)
                        .background(Color.Black.copy(alpha = 0.75f), CircleShape)
                        .border(1.dp, TvSecondaryBlue, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Rolar para Esquerda",
                        tint = TvSecondaryBlue,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Seta Direita Discreta para Navegação com Mouse
            if (canScrollRight) {
                IconButton(
                    onClick = {
                        coroutineScope.launch {
                            val targetIndex = (lazyListState.firstVisibleItemIndex + 3).coerceAtMost(continueWatchingList.size - 1)
                            lazyListState.animateScrollToItem(targetIndex)
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(36.dp)
                        .background(Color.Black.copy(alpha = 0.75f), CircleShape)
                        .border(1.dp, TvSecondaryBlue, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Rolar para Direita",
                        tint = TvSecondaryBlue,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ContinueWatchingCard(
    item: ContinueWatchingItem,
    onClick: () -> Unit
) {
    val coverBitmap = rememberAsyncHomeCover(item.coverUrl)

    val remainingMinutes = (item.remainingTimeMs / 60_000L).coerceAtLeast(1L)
    val contentTypeLabel = if (item.progressItem.contentType == ProgressContentType.VOD) "Filme" else "Série"

    Surface(
        modifier = Modifier
            .width(170.dp)
            .height(270.dp)
            .clickable { onClick() },
        shape = RoundedCornerShape(12.dp),
        color = TvCardBackground,
        border = BorderStroke(1.dp, TvSurfaceVariant),
        shadowElevation = 2.dp
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Capa do Conteúdo com Indicador do Tipo
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .background(TvSurface)
            ) {
                if (coverBitmap != null) {
                    Image(
                        bitmap = coverBitmap,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(TvSurface, TvSurfaceVariant)
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Icon(
                                imageVector = if (item.progressItem.contentType == ProgressContentType.VOD) Icons.Default.Movie else Icons.Default.VideoLibrary,
                                contentDescription = null,
                                tint = TvTextMuted,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = item.title,
                                color = TvTextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Gradient escuro na base da imagem para leitura da barra de progresso
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(44.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color(0xCC060A12))
                            )
                        )
                )

                // Badge Discreto de Tipo (Filme / Série) no canto superior esquerdo
                Surface(
                    color = Color(0xCC0A111F),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = contentTypeLabel,
                        color = TvSecondaryBlue,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                // Barra de Progresso Azul na base da imagem da capa
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(Color(0x66141F36))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction = item.progressPercent)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(TvPrimaryBlue, TvSecondaryBlue)
                                )
                            )
                    )
                }
            }

            // Informações do Conteúdo (Título e Tempo Restante)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = item.title,
                    color = TvTextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Faltam $remainingMinutes min",
                        color = TvTextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )

                    Text(
                        text = "${(item.progressPercent * 100).toInt()}%",
                        color = TvSecondaryBlue,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
