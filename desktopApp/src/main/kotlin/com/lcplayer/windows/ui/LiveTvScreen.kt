package com.lcplayer.windows.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcplayer.windows.model.XtreamCategorySummary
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
    onReturnToLists: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCredentialsModal by remember { mutableStateOf(false) }
    var selectedNavItem by remember { mutableStateOf(TvSideNavItem.LIVE) }
    var infoNoticeMessage by remember { mutableStateOf<String?>(null) }

    // Representa EXCLUSIVAMENTE a lista efetivamente selecionada (sem fallback automático)
    val activeListSummary = uiState.listSummaries.firstOrNull { it.id == uiState.selectedListId }

    LaunchedEffect(infoNoticeMessage) {
        if (infoNoticeMessage != null) {
            delay(3000)
            infoNoticeMessage = null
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
                            infoNoticeMessage = "Seção em breve: Filmes VOD"
                        }
                        TvSideNavItem.SERIES -> {
                            infoNoticeMessage = "Seção em breve: Séries"
                        }
                        TvSideNavItem.REFRESH -> {
                            if (!uiState.isLoadingLiveCategories) {
                                onRefreshCategories()
                            }
                        }
                        TvSideNavItem.SETTINGS -> {
                            showCredentialsModal = true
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
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                CompactCategoriesHeaderBar(
                    listTitle = activeListSummary?.title ?: "LC Player",
                    sourceName = activeListSummary?.sourceName ?: "Servidor",
                    isConnected = uiState.isOnlineConfirmed,
                    onReturnToLists = onReturnToLists,
                    onShowDeviceCredentials = { showCredentialsModal = true }
                )

                // Barra de Título e Ação de Atualizar Categorias
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "TV Online",
                            color = TvTextPrimary,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Categorias de TV ao vivo do provedor",
                            color = TvTextSecondary,
                            fontSize = 14.sp
                        )
                    }

                    OutlinedButton(
                        onClick = onRefreshCategories,
                        enabled = !uiState.isLoadingLiveCategories,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = TvSecondaryBlue
                        ),
                        modifier = Modifier.border(1.dp, TvPrimaryBlue.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                    ) {
                        if (uiState.isLoadingLiveCategories) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = TvSecondaryBlue,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Carregando...",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Atualizar Categorias",
                                tint = TvSecondaryBlue,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Atualizar Categorias",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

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

                // Conteúdo Principal: Estado de Carregamento, Erro, Vazio ou Grade de Categorias
                when {
                    uiState.isLoadingLiveCategories -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(
                                    color = TvSecondaryBlue,
                                    strokeWidth = 3.dp,
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(
                                    text = "Consultando categorias de TV ao vivo no servidor...",
                                    color = TvTextSecondary,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                    uiState.liveCategoriesErrorMessage != null -> {
                        LiveCategoriesErrorCard(
                            errorMessage = uiState.liveCategoriesErrorMessage,
                            onRetry = onRefreshCategories
                        )
                    }
                    uiState.liveCategories.isEmpty() -> {
                        EmptyCategoriesCard(onRefresh = onRefreshCategories)
                    }
                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 250.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(uiState.liveCategories, key = { it.id }) { category ->
                                LiveCategoryCard(
                                    category = category,
                                    isSelected = uiState.selectedLiveCategoryId == category.id,
                                    onSelect = {
                                        onSelectCategory(category.id)
                                        infoNoticeMessage = "Categoria '${category.name}' selecionada. Canais serão carregados na próxima etapa."
                                    }
                                )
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

@Composable
private fun LiveCategoryCard(
    category: XtreamCategorySummary,
    isSelected: Boolean,
    onSelect: () -> Unit
) {
    val borderColor = if (isSelected) TvFocusBorder else TvSurfaceVariant
    val cardBg = if (isSelected) TvSurface else TvCardBackground

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .border(if (isSelected) 2.dp else 1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable { onSelect() },
        color = cardBg,
        shape = RoundedCornerShape(14.dp),
        shadowElevation = if (isSelected) 6.dp else 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(TvPrimaryBlue.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.LiveTv,
                        contentDescription = category.name,
                        tint = TvSecondaryBlue,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column {
                    Text(
                        text = category.name,
                        color = TvTextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isSelected) {
                        Text(
                            text = "Selecionada",
                            color = TvSecondaryBlue,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = if (isSelected) TvSecondaryBlue else TvTextMuted,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun EmptyCategoriesCard(onRefresh: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = TvSurface,
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(40.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.Tv,
                contentDescription = "Nenhuma categoria",
                tint = TvTextMuted,
                modifier = Modifier.size(52.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Nenhuma categoria de TV encontrada",
                color = TvTextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "O servidor do provedor não retornou categorias de TV ao vivo para esta lista.",
                color = TvTextSecondary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = onRefresh,
                colors = ButtonDefaults.buttonColors(containerColor = TvPrimaryBlue)
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Verificar novamente")
            }
        }
    }
}

@Composable
private fun LiveCategoriesErrorCard(
    errorMessage: String,
    onRetry: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = TvSurface,
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(36.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = "Erro de Consulta",
                tint = StatusErrorText,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Falha ao carregar categorias de TV",
                color = TvTextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = errorMessage,
                color = TvTextSecondary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(containerColor = TvPrimaryBlue)
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Tentar novamente")
            }
        }
    }
}
