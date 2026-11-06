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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Clear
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
import com.lcplayer.windows.model.SeriesItem
import com.lcplayer.windows.model.XtreamCategorySummary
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
 * Armazena a imagem no cache em memória para reaproveitamento no grid.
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
    onSelectSeries: (String) -> Unit,
    onUpdateSearchQuery: (String) -> Unit,
    onRefreshCategorySeries: (String, String) -> Unit,
    onLoadAllSeries: (Boolean) -> Unit,
    onReturnToLists: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCredentialsModal by remember { mutableStateOf(false) }
    var selectedNavItem by remember { mutableStateOf(TvSideNavItem.SERIES) }
    var infoNoticeMessage by remember { mutableStateOf<String?>(null) }

    val activeListSummary = uiState.listSummaries.firstOrNull { it.id == uiState.selectedListId }
    val selectedCategoryObj = uiState.seriesCategories.firstOrNull { it.id == uiState.selectedSeriesCategoryId }
    val currentCatId = selectedCategoryObj?.id

    val hasSeriesInMap = currentCatId != null && uiState.seriesStreamsMap.containsKey(currentCatId)
    val isCategoryLoading = currentCatId != null && uiState.loadingSeriesCategoryIds.contains(currentCatId)
    val hasCategoryError = currentCatId != null && uiState.seriesStreamsErrorMap.containsKey(currentCatId)

    // Carregamento automático de séries por categoria selecionada
    LaunchedEffect(currentCatId, hasSeriesInMap, isCategoryLoading, hasCategoryError) {
        if (currentCatId != null && !hasSeriesInMap && !isCategoryLoading && !hasCategoryError) {
            onSelectCategory(currentCatId)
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

    LaunchedEffect(infoNoticeMessage) {
        if (infoNoticeMessage != null) {
            delay(3500)
            infoNoticeMessage = null
        }
    }

    // Resolve as séries a exibir
    val rawDisplaySeries = if (isGlobalSearchActive) {
        if (uiState.hasLoadedAllSeriesStreams) {
            uiState.allSeriesStreams
        } else {
            uiState.seriesStreamsMap.values.flatten().distinctBy { it.seriesId }
        }
    } else {
        uiState.selectedSeriesCategoryId?.let { catId ->
            uiState.seriesStreamsMap[catId]
        } ?: emptyList()
    }

    val filteredDisplaySeries = if (uiState.seriesSearchQuery.isBlank()) {
        rawDisplaySeries
    } else {
        rawDisplaySeries.filter { item ->
            item.name.contains(uiState.seriesSearchQuery, ignoreCase = true)
        }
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
                        TvSideNavItem.SERIES -> selectedNavItem = TvSideNavItem.SERIES
                        TvSideNavItem.REFRESH -> {
                            if (!uiState.isLoadingSeriesCategories) {
                                onRefreshCategories()
                            }
                        }
                        TvSideNavItem.SETTINGS -> showCredentialsModal = true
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

                // FAIXA DE BUSCA DE SÉRIES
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

                // CATÁLOGO EM 2 COLUNAS (Categorias + Grid de Capas)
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
                            categories = uiState.seriesCategories,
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
                            onSelectSeries = { seriesId ->
                                onSelectSeries(seriesId)
                                val seriesItem = filteredDisplaySeries.firstOrNull { it.seriesId == seriesId }
                                val nameStr = seriesItem?.name ?: seriesId
                                infoNoticeMessage = "● Série Selecionada: $nameStr (Episódios e Temporadas serão ativados na próxima etapa)"
                            },
                            onRetrySeries = {
                                if (isGlobalSearchActive) {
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
                            text = "Nenhuma série encontrada",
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
                            SeriesCard(
                                series = seriesItem,
                                isSelected = isSelected,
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
