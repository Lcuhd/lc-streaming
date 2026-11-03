package com.lcplayer.windows.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoLibrary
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcplayer.windows.ui.theme.TvBackground
import com.lcplayer.windows.ui.theme.TvCardBackground
import com.lcplayer.windows.ui.theme.TvPrimaryBlue
import com.lcplayer.windows.ui.theme.TvSecondaryBlue
import com.lcplayer.windows.ui.theme.TvSurfaceVariant
import com.lcplayer.windows.ui.theme.TvTextPrimary
import com.lcplayer.windows.ui.theme.TvTextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class TvSideNavItem {
    HOME,
    LIVE,
    VOD,
    SERIES,
    REFRESH,
    SETTINGS
}

@Composable
fun HomeScreen(
    uiState: ActivationUiState,
    onReturnToLists: () -> Unit,
    onRefreshLists: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCredentialsModal by remember { mutableStateOf(false) }
    var selectedNavItem by remember { mutableStateOf(TvSideNavItem.HOME) }
    var infoNoticeMessage by remember { mutableStateOf<String?>(null) }

    val activeListSummary = uiState.listSummaries.firstOrNull { it.id == uiState.selectedListId }
        ?: uiState.listSummaries.firstOrNull()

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
            // Menu Lateral Expansível da TV (Layout Widescreen Adaptado)
            TvSideNavRail(
                selectedItem = selectedNavItem,
                isRefreshing = uiState.isCheckingOnline,
                onSelectItem = { item ->
                    when (item) {
                        TvSideNavItem.HOME -> {
                            selectedNavItem = TvSideNavItem.HOME
                        }
                        TvSideNavItem.LIVE -> {
                            // Mantém Início selecionado; exibe aviso temporário sem simular navegação falsa
                            infoNoticeMessage = "Seção em breve: TV Online"
                        }
                        TvSideNavItem.VOD -> {
                            // Mantém Início selecionado; exibe aviso temporário sem simular navegação falsa
                            infoNoticeMessage = "Seção em breve: Filmes VOD"
                        }
                        TvSideNavItem.SERIES -> {
                            // Mantém Início selecionado; exibe aviso temporário sem simular navegação falsa
                            infoNoticeMessage = "Seção em breve: Séries"
                        }
                        TvSideNavItem.REFRESH -> {
                            if (!uiState.isCheckingOnline) {
                                onRefreshLists()
                            }
                        }
                        TvSideNavItem.SETTINGS -> {
                            showCredentialsModal = true
                        }
                    }
                }
            )

            // Área de Conteúdo Principal da Home (Lado Direito)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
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

                // Área Central Limpa: Preparada exclusivamente para receber as seções Recentes e Continuar Assistindo quando houver dados reais carregados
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
private fun TvSideNavRail(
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
            label = "TV Online",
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
private fun CompactCategoriesHeaderBar(
    listTitle: String,
    sourceName: String,
    isConnected: Boolean,
    onReturnToLists: () -> Unit,
    onShowDeviceCredentials: () -> Unit
) {
    var currentTimeText by remember { mutableStateOf("") }
    var currentDateText by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val dateFormat = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
        val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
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

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(TvSurfaceVariant)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Windows",
                        color = TvSecondaryBlue,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Lado Direito: Ações e Relógio/Data
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Botão Trocar Sinal
                OutlinedButton(
                    onClick = onReturnToLists,
                    modifier = Modifier.border(1.dp, TvPrimaryBlue.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                ) {
                    Icon(
                        imageVector = Icons.Default.SwapHoriz,
                        contentDescription = "Trocar de Lista",
                        tint = TvSecondaryBlue,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Trocar Sinal",
                        color = TvSecondaryBlue,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Botão Dados do Dispositivo
                Surface(
                    onClick = onShowDeviceCredentials,
                    color = TvSurfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.clip(RoundedCornerShape(10.dp))
                ) {
                    Text(
                        text = "Dispositivo",
                        color = TvSecondaryBlue,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }

                // Relógio e Data Monospace
                Column(horizontalAlignment = Alignment.End) {
                    if (currentTimeText.isNotBlank()) {
                        Text(
                            text = currentTimeText,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }

                    if (currentDateText.isNotBlank()) {
                        Text(
                            text = currentDateText,
                            color = TvTextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }

        // Subcabeçalho de Contexto (Servidor • Lista • Status)
        Text(
            text = displayServerInfo,
            color = TvTextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
