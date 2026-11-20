package com.lcplayer.windows.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.TvOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcplayer.windows.model.FavoriteContentType
import com.lcplayer.windows.model.FavoriteItem
import com.lcplayer.windows.model.LiveStreamChannelSummary
import com.lcplayer.windows.model.ShortEpgState
import com.lcplayer.windows.model.XtreamCategorySummary
import com.lcplayer.windows.player.ComposeVlcPlayer
import com.lcplayer.windows.ui.theme.StatusErrorText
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
import kotlinx.coroutines.delay

@Composable
fun LiveTvScreen(
    uiState: ActivationUiState,
    onOpenNavSection: (AppNavSection) -> Unit,
    onSelectCategory: (String) -> Unit,
    onRefreshCategories: () -> Unit,
    onSelectStreamChannel: (String) -> Unit,
    onUpdateChannelSearchQuery: (String) -> Unit,
    onRefreshCategoryStreams: (String, String) -> Unit,
    onLoadAllLiveStreams: (Boolean) -> Unit,
    onResolvePlaybackUrl: suspend (String, String) -> String?,
    onToggleFullscreen: () -> Unit,
    onReturnToLists: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showCredentialsModal by remember { mutableStateOf(false) }
    var selectedNavItem by remember { mutableStateOf(TvSideNavItem.LIVE) }
    var infoNoticeMessage by remember { mutableStateOf<String?>(null) }

    val isFullscreen = uiState.isFullscreen

    val activeListSummary = uiState.listSummaries.firstOrNull { it.id == uiState.selectedListId }
    val virtualFavoritesCatId = "__VIRTUAL_FAVORITES__"
    val selectedCategoryObj = uiState.filteredLiveCategories.firstOrNull { it.id == uiState.selectedLiveCategoryId }
    val currentCatId = selectedCategoryObj?.id

    val hasChannelsInMap = currentCatId != null && (currentCatId == virtualFavoritesCatId || uiState.filteredLiveStreamsMap.containsKey(currentCatId))
    val isCategoryLoading = currentCatId != null && currentCatId != virtualFavoritesCatId && uiState.loadingStreamCategoryIds.contains(currentCatId)
    val hasCategoryError = currentCatId != null && currentCatId != virtualFavoritesCatId && uiState.liveStreamsErrorMap.containsKey(currentCatId)

    // Carregamento automático de canais por categoria selecionada (quando não está pesquisando)
    LaunchedEffect(currentCatId, hasChannelsInMap, isCategoryLoading, hasCategoryError) {
        if (currentCatId != null && currentCatId != virtualFavoritesCatId && !hasChannelsInMap && !isCategoryLoading && !hasCategoryError) {
            onSelectCategory(currentCatId)
        } else if (currentCatId == virtualFavoritesCatId && !uiState.hasLoadedAllLiveStreams && !uiState.isLoadingAllLiveStreams) {
            onLoadAllLiveStreams(false)
        }
    }

    val trimmedSearchQuery = uiState.channelSearchQuery.trim()
    val isGlobalSearchActive = trimmedSearchQuery.length >= 2

    // Debounce de 400ms para disparar a busca global de canais ao digitar 2 ou mais caracteres no campo de pesquisa
    LaunchedEffect(uiState.channelSearchQuery) {
        if (trimmedSearchQuery.length >= 2) {
            delay(400) // Debounce de 400ms
            if (!uiState.hasLoadedAllLiveStreams && !uiState.isLoadingAllLiveStreams) {
                onLoadAllLiveStreams(false)
            }
        }
    }

    LaunchedEffect(infoNoticeMessage) {
        if (infoNoticeMessage != null) {
            delay(3000)
            infoNoticeMessage = null
        }
    }

    // Resolve os canais a exibir: se a pesquisa global estiver ativa (2+ caracteres), busca em todos os canais do catálogo global;
    // se for favoritos, exibe os canais favoritados da lista ativa;
    // caso contrário, exibe estritamente os canais da categoria ativamente selecionada.
    val rawDisplayChannels = if (isGlobalSearchActive) {
        if (uiState.hasLoadedAllLiveStreams) {
            uiState.filteredAllLiveStreams
        } else {
            uiState.filteredLiveStreamsMap.values.flatten().distinctBy { it.streamId }
        }
    } else if (uiState.selectedLiveCategoryId == virtualFavoritesCatId) {
        val favoriteIds = uiState.favoritesList
            .filter { it.contentType == FavoriteContentType.LIVE_TV && it.listId == uiState.selectedListId }
            .map { it.contentId }
            .toSet()
        val allAvailable = if (uiState.hasLoadedAllLiveStreams) {
            uiState.filteredAllLiveStreams
        } else {
            uiState.filteredLiveStreamsMap.values.flatten().distinctBy { it.streamId }
        }
        allAvailable.filter { it.streamId in favoriteIds }
    } else {
        uiState.selectedLiveCategoryId?.let { catId ->
            uiState.filteredLiveStreamsMap[catId]
        } ?: emptyList()
    }

    // Aplica o filtro por nome de canal
    val filteredDisplayChannels = if (uiState.channelSearchQuery.isBlank()) {
        rawDisplayChannels
    } else {
        rawDisplayChannels.filter { channel ->
            channel.name.contains(uiState.channelSearchQuery, ignoreCase = true)
        }
    }

    // Resolve o objeto do canal selecionado em qualquer categoria (busca local ou global)
    val currentSelectedChannelObj = uiState.selectedStreamId?.let { streamId ->
        rawDisplayChannels.firstOrNull { it.streamId == streamId }
            ?: uiState.allLiveStreams.firstOrNull { it.streamId == streamId }
            ?: uiState.liveStreamsMap.values.flatten().firstOrNull { it.streamId == streamId }
    }

    // Resolve a categoria original do canal selecionado. NUNCA substitui pela categoria selecionada se for diferente!
    val channelCategoryObj = currentSelectedChannelObj?.categoryId?.let { catId ->
        uiState.liveCategories.firstOrNull { it.id == catId }
    }

    // Resolve o estado de EPG para o canal selecionado
    val currentChannelEpgState = currentSelectedChannelObj?.streamId?.let { streamId ->
        uiState.channelEpgStates[streamId]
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
        if (isFullscreen) {
            // MODO TELA CHEIA REAL (FULLSCREEN): Expande o painel do player para ocupar 100% da janela sem reparenting AWT
            ChannelDetailsPanel(
                selectedCategory = channelCategoryObj,
                selectedChannel = currentSelectedChannelObj,
                epgState = currentChannelEpgState,
                isFullscreen = true,
                onToggleFullscreen = onToggleFullscreen,
                onResolvePlaybackUrl = onResolvePlaybackUrl,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // MODO NORMAL: Layout de 3 colunas e menus
            Box(modifier = Modifier.fillMaxSize()) {
                // Brilho decorativo ambiente azul
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(450.dp)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color(0x180084FF), Color.Transparent)
                            )
                        )
                )

                Row(modifier = Modifier.fillMaxSize()) {
                    // Menu Lateral Expansível da TV
                    TvSideNavRail(
                        selectedItem = selectedNavItem,
                        isRefreshing = uiState.isLoadingLiveCategories || uiState.isCheckingOnline,
                        onSelectItem = { item ->
                            when (item) {
                                TvSideNavItem.HOME -> {
                                    onOpenNavSection(AppNavSection.HOME)
                                }
                                TvSideNavItem.LIVE -> {
                                    selectedNavItem = TvSideNavItem.LIVE
                                }
                                TvSideNavItem.VOD -> {
                                    onOpenNavSection(AppNavSection.VOD)
                                }
                                TvSideNavItem.SERIES -> {
                                    onOpenNavSection(AppNavSection.SERIES)
                                }
                                TvSideNavItem.REFRESH -> {
                                    if (!uiState.isLoadingLiveCategories) {
                                        onRefreshCategories()
                                    }
                                }
                                TvSideNavItem.SETTINGS -> {
                                    onOpenNavSection(AppNavSection.SETTINGS)
                                }
                            }
                        }
                    )

                    // Área de Conteúdo Principal (Lado Direito)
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

                        // FAIXA HORIZONTAL DE BUSCA GLOBAL (Acima dos 3 painéis)
                        GlobalSearchHeaderBar(
                            searchQuery = uiState.channelSearchQuery,
                            onUpdateSearchQuery = onUpdateChannelSearchQuery
                        )

                        // ESTRUTURA RESPONSIVA DE 3 PAINÉIS / COLUNAS WIDESCREEN
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            val availableWidth = maxWidth

                            if (availableWidth >= 1080.dp) {
                                // Modo Widescreen Completo
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    CategoryListPanel(
                                        categories = uiState.filteredLiveCategories,
                                        selectedCategoryId = uiState.selectedLiveCategoryId,
                                        isLoading = uiState.isLoadingLiveCategories,
                                        errorMessage = uiState.liveCategoriesErrorMessage,
                                        onSelectCategory = onSelectCategory,
                                        onRefreshCategories = onRefreshCategories,
                                        modifier = Modifier
                                            .width(250.dp)
                                            .fillMaxHeight()
                                    )

                                    ChannelListPanel(
                                        selectedCategory = selectedCategoryObj,
                                        categoriesList = uiState.filteredLiveCategories,
                                        rawChannels = rawDisplayChannels,
                                        filteredChannels = filteredDisplayChannels,
                                        isLoading = if (isGlobalSearchActive) uiState.isLoadingAllLiveStreams else isCategoryLoading,
                                        errorMessage = if (isGlobalSearchActive) uiState.allLiveStreamsErrorMessage else selectedCategoryObj?.let { uiState.liveStreamsErrorMap[it.id] },
                                        isGlobalSearchActive = isGlobalSearchActive,
                                        hasLoadedAllLiveStreams = uiState.hasLoadedAllLiveStreams,
                                        selectedStreamId = uiState.selectedStreamId,
                                        searchQuery = uiState.channelSearchQuery,
                                        onSelectChannel = onSelectStreamChannel,
                                        onRetryStreams = {
                                            if (isGlobalSearchActive) {
                                                onLoadAllLiveStreams(true)
                                            } else {
                                                selectedCategoryObj?.let { cat ->
                                                    onRefreshCategoryStreams(cat.id, cat.name)
                                                }
                                            }
                                        },
                                        favoritesList = uiState.favoritesList,
                                        selectedListId = uiState.selectedListId,
                                        onToggleFavorite = onToggleFavorite,
                                        modifier = Modifier
                                            .width(340.dp)
                                            .fillMaxHeight()
                                    )

                                    ChannelDetailsPanel(
                                        selectedCategory = channelCategoryObj,
                                        selectedChannel = currentSelectedChannelObj,
                                        epgState = currentChannelEpgState,
                                        isFullscreen = false,
                                        onToggleFullscreen = onToggleFullscreen,
                                        onResolvePlaybackUrl = onResolvePlaybackUrl,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                    )
                                }
                            } else {
                                // Modo Janela Compacta / Responsiva
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CategoryListPanel(
                                        categories = uiState.filteredLiveCategories,
                                        selectedCategoryId = uiState.selectedLiveCategoryId,
                                        isLoading = uiState.isLoadingLiveCategories,
                                        errorMessage = uiState.liveCategoriesErrorMessage,
                                        onSelectCategory = onSelectCategory,
                                        onRefreshCategories = onRefreshCategories,
                                        modifier = Modifier
                                            .weight(0.28f)
                                            .fillMaxHeight()
                                    )

                                    ChannelListPanel(
                                        selectedCategory = selectedCategoryObj,
                                        categoriesList = uiState.filteredLiveCategories,
                                        rawChannels = rawDisplayChannels,
                                        filteredChannels = filteredDisplayChannels,
                                        isLoading = if (isGlobalSearchActive) uiState.isLoadingAllLiveStreams else isCategoryLoading,
                                        errorMessage = if (isGlobalSearchActive) uiState.allLiveStreamsErrorMessage else selectedCategoryObj?.let { uiState.liveStreamsErrorMap[it.id] },
                                        isGlobalSearchActive = isGlobalSearchActive,
                                        hasLoadedAllLiveStreams = uiState.hasLoadedAllLiveStreams,
                                        selectedStreamId = uiState.selectedStreamId,
                                        searchQuery = uiState.channelSearchQuery,
                                        onSelectChannel = onSelectStreamChannel,
                                        onRetryStreams = {
                                            if (isGlobalSearchActive) {
                                                onLoadAllLiveStreams(true)
                                            } else {
                                                selectedCategoryObj?.let { cat ->
                                                    onRefreshCategoryStreams(cat.id, cat.name)
                                                }
                                            }
                                        },
                                        favoritesList = uiState.favoritesList,
                                        selectedListId = uiState.selectedListId,
                                        onToggleFavorite = onToggleFavorite,
                                        modifier = Modifier
                                            .weight(0.36f)
                                            .fillMaxHeight()
                                    )

                                    ChannelDetailsPanel(
                                        selectedCategory = channelCategoryObj,
                                        selectedChannel = currentSelectedChannelObj,
                                        epgState = currentChannelEpgState,
                                        isFullscreen = false,
                                        onToggleFullscreen = onToggleFullscreen,
                                        onResolvePlaybackUrl = onResolvePlaybackUrl,
                                        modifier = Modifier
                                            .weight(0.36f)
                                            .fillMaxHeight()
                                    )
                                }
                            }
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

/**
 * FAIXA HORIZONTAL DE BUSCA GLOBAL (Posicionada acima das 3 colunas)
 */
@Composable
private fun GlobalSearchHeaderBar(
    searchQuery: String,
    onUpdateSearchQuery: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = searchQuery,
        onValueChange = onUpdateSearchQuery,
        textStyle = TextStyle(
            fontSize = 13.sp,
            color = TvTextPrimary,
            fontWeight = FontWeight.Medium
        ),
        placeholder = {
            Text(
                text = "Pesquisar em todos os canais...",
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
            if (searchQuery.isNotEmpty()) {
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
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
    )
}

/**
 * PAINEL 1: Lista Vertical de Categorias Reais
 */
@Composable
private fun CategoryListPanel(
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
            // Cabeçalho do Painel de Categorias
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Categorias",
                        color = TvTextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${categories.size} disponíveis",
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
                            text = "Nenhuma categoria",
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
                                            imageVector = Icons.Default.LiveTv,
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
 * PAINEL 2: Lista de Canais (Por Categoria ou Busca Global)
 */
@Composable
private fun ChannelListPanel(
    selectedCategory: XtreamCategorySummary?,
    categoriesList: List<XtreamCategorySummary>,
    rawChannels: List<LiveStreamChannelSummary>,
    filteredChannels: List<LiveStreamChannelSummary>,
    isLoading: Boolean,
    errorMessage: String?,
    isGlobalSearchActive: Boolean,
    hasLoadedAllLiveStreams: Boolean,
    selectedStreamId: String?,
    searchQuery: String,
    onSelectChannel: (String) -> Unit,
    onRetryStreams: () -> Unit,
    favoritesList: List<FavoriteItem>,
    selectedListId: String?,
    onToggleFavorite: (String) -> Unit,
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
            // Cabeçalho do Painel de Canais
            Column {
                Text(
                    text = if (isGlobalSearchActive) "Busca em Todos os Canais" else (selectedCategory?.name ?: "Canais de TV"),
                    color = TvTextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isLoading) {
                        if (isGlobalSearchActive) "Pesquisando em todos os canais..." else "Carregando canais..."
                    } else {
                        if (isGlobalSearchActive) {
                            "${filteredChannels.size} resultados encontrados"
                        } else if (searchQuery.trim().length == 1) {
                            "${filteredChannels.size} na categoria (digite 2+ caracteres para busca global)"
                        } else {
                            "${filteredChannels.size} canais de ${rawChannels.size}"
                        }
                    },
                    color = TvTextSecondary,
                    fontSize = 11.sp
                )
            }

            when {
                isLoading && filteredChannels.isEmpty() -> {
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
                                text = if (isGlobalSearchActive) "Consultando todos os canais do servidor..." else "Consultando canais no servidor...",
                                color = TvTextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
                errorMessage != null && filteredChannels.isEmpty() -> {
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
                            onClick = onRetryStreams,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TvSecondaryBlue)
                        ) {
                            Text("Tentar novamente", fontSize = 11.sp)
                        }
                    }
                }
                selectedCategory == null && !isGlobalSearchActive -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Selecione uma categoria",
                            color = TvTextMuted,
                            fontSize = 13.sp
                        )
                    }
                }
                isGlobalSearchActive && rawChannels.isEmpty() && hasLoadedAllLiveStreams -> {
                    // Diferencia um catálogo global legitimamente sem canais de uma busca sem correspondências
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.TvOff,
                            contentDescription = null,
                            tint = TvTextMuted,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Nenhum canal no catálogo",
                            color = TvTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "O provedor não retornou canais ao vivo no catálogo geral.",
                            color = TvTextSecondary,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                rawChannels.isEmpty() && !isGlobalSearchActive -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.TvOff,
                            contentDescription = null,
                            tint = TvTextMuted,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Nenhum canal nesta categoria",
                            color = TvTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                filteredChannels.isEmpty() -> {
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
                            text = "Nenhum canal encontrado",
                            color = TvTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (isGlobalSearchActive) {
                                "Nenhum canal corresponde a '$searchQuery' em todas as categorias."
                            } else {
                                "Nenhum canal corresponde a '$searchQuery'"
                            },
                            color = TvTextSecondary,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filteredChannels, key = { it.streamId }) { channel ->
                            val isSelected = channel.streamId == selectedStreamId
                            val bg = if (isSelected) TvSurface else Color.Transparent
                            val border = if (isSelected) TvFocusBorder else TvSurfaceVariant
                            val categoryName = categoriesList.firstOrNull { it.id == channel.categoryId }?.name

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(if (isSelected) 1.5.dp else 1.dp, border, RoundedCornerShape(8.dp))
                                    .clickable { onSelectChannel(channel.streamId) },
                                color = bg,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        // Número do canal
                                        Text(
                                            text = channel.num?.let { "#$it" } ?: "—",
                                            color = if (isSelected) TvSecondaryBlue else TvTextMuted,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            modifier = Modifier.width(32.dp)
                                        )

                                        Spacer(modifier = Modifier.width(6.dp))

                                        // Ícone do Canal (Com fallback alternativo M3)
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(TvPrimaryBlue.copy(alpha = 0.2f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Tv,
                                                contentDescription = channel.name,
                                                tint = TvSecondaryBlue,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(10.dp))

                                        Column(modifier = Modifier.weight(1f)) {
                                            // Nome do Canal
                                            Text(
                                                text = channel.name,
                                                color = if (isSelected) TvTextPrimary else TvTextSecondary,
                                                fontSize = 13.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )

                                            // Selo Discreto da Categoria de Origem na Busca Global
                                            if (isGlobalSearchActive && !categoryName.isNullOrBlank()) {
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Surface(
                                                    color = TvSurfaceVariant,
                                                    shape = RoundedCornerShape(4.dp)
                                                ) {
                                                    Text(
                                                        text = categoryName,
                                                        color = TvTextSecondary,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    val isFav = favoritesList.any {
                                        it.contentType == FavoriteContentType.LIVE_TV &&
                                                it.contentId == channel.streamId &&
                                                it.listId == selectedListId
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(
                                            onClick = { onToggleFavorite(channel.streamId) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                                contentDescription = if (isFav) "Desfavoritar" else "Favoritar",
                                                tint = if (isFav) Color.Red else TvTextSecondary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }

                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = "Selecionado",
                                                tint = TvSecondaryBlue,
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
    }
}

/**
 * PAINEL 3: Área para Detalhes, Player Nativo e Guia de Programação EPG (Etapa 8.3)
 */
@Composable
private fun ChannelDetailsPanel(
    selectedCategory: XtreamCategorySummary?,
    selectedChannel: LiveStreamChannelSummary?,
    epgState: ShortEpgState?,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onResolvePlaybackUrl: suspend (streamId: String, extension: String) -> String?,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    Surface(
        modifier = modifier,
        color = if (isFullscreen) Color.Black else TvCardBackground,
        shape = if (isFullscreen) RoundedCornerShape(0.dp) else RoundedCornerShape(16.dp),
        border = if (isFullscreen) BorderStroke(0.dp, Color.Transparent) else BorderStroke(1.dp, TvSurfaceVariant)
    ) {
        if (selectedChannel != null) {
            if (isFullscreen) {
                // MODO FULLSCREEN REAL: O Player de vídeo ocupa 100% da área sem EPG ou controles adicionais
                ComposeVlcPlayer(
                    streamId = selectedChannel.streamId,
                    channelName = selectedChannel.name,
                    isFullscreen = true,
                    onToggleFullscreen = onToggleFullscreen,
                    onResolvePlaybackUrl = onResolvePlaybackUrl,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // MODO PAINEL NORMAL (3 Colunas com Rolagem de Conteúdo)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(scrollState),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Banner / Insígnia do Canal Selecionado
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(TvPrimaryBlue.copy(alpha = 0.25f))
                                    .border(1.dp, TvFocusBorder, RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.LiveTv,
                                    contentDescription = selectedChannel.name,
                                    tint = TvSecondaryBlue,
                                    modifier = Modifier.size(30.dp)
                                )
                            }

                            Column {
                                Text(
                                    text = selectedChannel.name,
                                    color = TvTextPrimary,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        color = TvSurfaceVariant,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = "Canal #${selectedChannel.num ?: "—"}",
                                            color = TvSecondaryBlue,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }

                                    Surface(
                                        color = TvSurfaceVariant,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = selectedCategory?.name ?: "TV Ao Vivo",
                                            color = TvTextSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // PLAYER NATIVO DE VÍDEO
                        ComposeVlcPlayer(
                            streamId = selectedChannel.streamId,
                            channelName = selectedChannel.name,
                            isFullscreen = false,
                            onToggleFullscreen = onToggleFullscreen,
                            onResolvePlaybackUrl = onResolvePlaybackUrl,
                            modifier = Modifier.fillMaxWidth()
                        )

                        // CARTÃO DE PROGRAMAÇÃO EPG (Etapa 8.3)
                        ChannelEpgCard(epgState = epgState)
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Rodapé de Confirmação de Seleção
                    Text(
                        text = "● Reprodução de TV ao vivo no LC Player Windows",
                        color = TvTextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        } else {
            // Estado quando nenhum canal estiver selecionado
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.Tv,
                        contentDescription = null,
                        tint = TvTextMuted,
                        modifier = Modifier.size(52.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Nenhum canal selecionado",
                        color = TvTextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Selecione um canal na lista ao lado para iniciar a reprodução.",
                        color = TvTextSecondary,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

/**
 * CARTÃO DE PROGRAMAÇÃO EPG (Etapa 8.3)
 * Exibe a programação atual ("AO VIVO AGORA") com barra de progresso e o próximo programa ("A SEGUIR").
 * Utiliza o tema preto e vermelho do LC Player.
 */
@Composable
private fun ChannelEpgCard(
    epgState: ShortEpgState?,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xFF0D121D),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, TvSurfaceVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = "Guia EPG",
                        tint = Color(0xFFE50914),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Guia de Programação (EPG)",
                        color = TvTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (epgState?.isLoading == true) {
                    CircularProgressIndicator(
                        color = Color(0xFFE50914),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            when {
                epgState?.isLoading == true && !epgState.hasEpg -> {
                    Text(
                        text = "Consultando programação do canal...",
                        color = TvTextSecondary,
                        fontSize = 12.sp
                    )
                }
                epgState?.hasEpg == true -> {
                    val curProg = epgState.currentProgram
                    val nextProg = epgState.nextProgram

                    // PROGRAMA ATUAL (AO VIVO AGORA)
                    if (curProg != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = Color(0xFFE50914),
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = "AO VIVO",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }

                                if (curProg.timeRangeFormatted.isNotBlank()) {
                                    Text(
                                        text = curProg.timeRangeFormatted,
                                        color = TvSecondaryBlue,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Text(
                                text = curProg.title,
                                color = TvTextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            // BARRA DE PROGRESSO DO PROGRAMA ATUAL
                            val startTs = curProg.startTimestamp
                            val stopTs = curProg.endTimestamp
                            if (startTs != null && stopTs != null && stopTs > startTs) {
                                val nowSec = System.currentTimeMillis() / 1000L
                                val progress = ((nowSec - startTs).toFloat() / (stopTs - startTs).toFloat()).coerceIn(0f, 1f)

                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp)),
                                    color = Color(0xFFE50914),
                                    trackColor = TvSurfaceVariant
                                )
                            }

                            if (!curProg.description.isNullOrBlank()) {
                                Text(
                                    text = curProg.description,
                                    color = TvTextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // PRÓXIMO PROGRAMA (A SEGUIR)
                    if (nextProg != null) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = TvSurfaceVariant,
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = "A SEGUIR",
                                        color = TvTextSecondary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }

                                if (nextProg.timeRangeFormatted.isNotBlank()) {
                                    Text(
                                        text = nextProg.timeRangeFormatted,
                                        color = TvTextMuted,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }

                            Text(
                                text = nextProg.title,
                                color = TvTextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                else -> {
                    Text(
                        text = "Programação não informada pelo provedor",
                        color = TvTextMuted,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}
