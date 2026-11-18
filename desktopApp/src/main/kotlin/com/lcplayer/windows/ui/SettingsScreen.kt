package com.lcplayer.windows.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcplayer.windows.ui.theme.*
import kotlinx.coroutines.delay
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

enum class SettingsCategory(
    val title: String,
    val description: String,
    val icon: ImageVector
) {
    GENERAL("Geral", "Preferências gerais do aplicativo e interface", Icons.Default.Settings),
    PLAYBACK("Reprodução", "Opções de reprodução, hardware e decodificação", Icons.Default.PlayArrow),
    ACCOUNT("Conta e Listas", "Gerenciamento de listas Xtream e sessão", Icons.AutoMirrored.Filled.List),
    DEVICE("Dispositivo", "Identificação, Device ID e KEY", Icons.Default.Tv),
    MAINTENANCE("Manutenção e Sobre", "Versão 0.1.0 e informações do sistema", Icons.Default.Info)
}

@Composable
fun SettingsScreen(
    uiState: ActivationUiState,
    onOpenNavSection: (AppNavSection) -> Unit,
    onReturnToLists: () -> Unit,
    onSetTimeFormat: (Boolean) -> Unit,
    onSetAutoPlayNextEpisode: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedCategory by remember { mutableStateOf(SettingsCategory.GENERAL) }

    Row(modifier = modifier.fillMaxSize().background(TvBackground)) {
        // Sidebar Contextual de Configurações
        Surface(
            color = TvCardBackground,
            shape = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp),
            border = BorderStroke(1.dp, TvSurfaceVariant),
            modifier = Modifier
                .width(260.dp)
                .fillMaxHeight()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 20.dp, horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Botão Voltar (Retorna à navegação principal do app, ex: Início)
                SettingsSidebarButton(
                    label = "Voltar",
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    isSelected = false,
                    onClick = { onOpenNavSection(AppNavSection.HOME) }
                )

                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = TvSurfaceVariant, thickness = 1.dp)
                Spacer(modifier = Modifier.height(8.dp))

                // As 6 Categorias na Sidebar Vertical
                SettingsCategory.entries.forEach { category ->
                    SettingsSidebarButton(
                        label = category.title,
                        icon = category.icon,
                        isSelected = selectedCategory == category,
                        onClick = { selectedCategory = category }
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                // Acesso rápido à troca de lista
                SettingsSidebarButton(
                    label = "Trocar de Lista",
                    icon = Icons.Default.SwapHoriz,
                    isSelected = false,
                    onClick = onReturnToLists
                )
            }
        }

        // Área Principal de Conteúdo à Direita
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Cabeçalho da Categoria Selecionada
            Column {
                Text(
                    text = selectedCategory.title,
                    color = TvTextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = selectedCategory.description,
                    color = TvTextSecondary,
                    fontSize = 13.sp
                )
            }

            HorizontalDivider(color = TvSurfaceVariant, thickness = 1.dp)

            // Conteúdo Correspondente à Categoria Selecionada
            Box(modifier = Modifier.fillMaxSize()) {
                when (selectedCategory) {
                    SettingsCategory.GENERAL -> {
                        GeneralSettingsContent(uiState = uiState, onSetTimeFormat = onSetTimeFormat)
                    }
                    SettingsCategory.PLAYBACK -> {
                        PlaybackSettingsContent(uiState = uiState, onSetAutoPlayNextEpisode = onSetAutoPlayNextEpisode)
                    }
                    SettingsCategory.DEVICE -> {
                        DeviceSettingsContent(uiState = uiState)
                    }
                    SettingsCategory.MAINTENANCE -> {
                        MaintenanceSettingsContent()
                    }
                    else -> {
                        UnderDevelopmentContent(category = selectedCategory)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSidebarButton(
    label: String,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (isSelected) TvSecondaryBlue.copy(alpha = 0.2f) else Color.Transparent,
        shape = RoundedCornerShape(8.dp),
        border = if (isSelected) BorderStroke(1.dp, TvSecondaryBlue) else null,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected) TvSecondaryBlue else TvTextSecondary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                color = if (isSelected) TvSecondaryBlue else TvTextPrimary,
                fontSize = 13.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

@Composable
private fun GeneralSettingsContent(
    uiState: ActivationUiState,
    onSetTimeFormat: (Boolean) -> Unit
) {
    Surface(
        color = TvCardBackground,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, TvSurfaceVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Schedule,
                    contentDescription = null,
                    tint = TvSecondaryBlue,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Formato de Hora",
                    color = TvTextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = "Escolha o formato de exibição dos horários na programação (EPG) e guias do aplicativo.",
                color = TvTextSecondary,
                fontSize = 13.sp
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                TimeFormatOptionCard(
                    title = "24 horas (Padrão)",
                    subtitle = "Ex: 14:30",
                    isSelected = uiState.is24HourFormat,
                    onClick = { onSetTimeFormat(true) },
                    modifier = Modifier.weight(1f)
                )

                TimeFormatOptionCard(
                    title = "12 horas (AM/PM)",
                    subtitle = "Ex: 02:30 PM",
                    isSelected = !uiState.is24HourFormat,
                    onClick = { onSetTimeFormat(false) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun PlaybackSettingsContent(
    uiState: ActivationUiState,
    onSetAutoPlayNextEpisode: (Boolean) -> Unit
) {
    Surface(
        color = TvCardBackground,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, TvSurfaceVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = TvSecondaryBlue,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Próximo episódio automático",
                    color = TvTextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = "Iniciar automaticamente o próximo episódio de séries assim que o atual for concluído.",
                color = TvTextSecondary,
                fontSize = 13.sp
            )

            Spacer(modifier = Modifier.height(4.dp))

            Surface(
                color = TvSurface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, TvSurfaceVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSetAutoPlayNextEpisode(!uiState.autoPlayNextEpisode) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Reproduzir próximo episódio",
                            color = TvTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (uiState.autoPlayNextEpisode) "Ativado (Padrão)" else "Desativado",
                            color = if (uiState.autoPlayNextEpisode) TvSecondaryBlue else TvTextSecondary,
                            fontSize = 12.sp
                        )
                    }

                    Switch(
                        checked = uiState.autoPlayNextEpisode,
                        onCheckedChange = { onSetAutoPlayNextEpisode(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = TvSecondaryBlue,
                            uncheckedThumbColor = TvTextSecondary,
                            uncheckedTrackColor = TvSurfaceVariant
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun TimeFormatOptionCard(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (isSelected) TvSecondaryBlue.copy(alpha = 0.2f) else TvSurface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (isSelected) TvSecondaryBlue else TvSurfaceVariant),
        modifier = modifier
            .height(80.dp)
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = title,
                    color = if (isSelected) TvSecondaryBlue else TvTextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = TvTextSecondary,
                    fontSize = 12.sp
                )
            }

            RadioButton(
                selected = isSelected,
                onClick = onClick,
                colors = RadioButtonDefaults.colors(selectedColor = TvSecondaryBlue)
            )
        }
    }
}

@Composable
private fun DeviceSettingsContent(uiState: ActivationUiState) {
    Surface(
        color = TvCardBackground,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, TvSurfaceVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Tv,
                    contentDescription = null,
                    tint = TvSecondaryBlue,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Identificação e Credenciais do Dispositivo",
                    color = TvTextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            val credentials = uiState.credentials
            if (credentials != null) {
                CopyableInfoRow(label = "Device ID", value = credentials.deviceId)
                CopyableInfoRow(label = "KEY", value = credentials.key)
                InfoRow(label = "Status", value = credentials.status.name)
                InfoRow(label = "Lista Principal ID", value = credentials.primaryListId ?: "Nenhuma")
            } else {
                Text(
                    text = "Nenhuma credencial ativa no momento.",
                    color = TvTextSecondary,
                    fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
private fun MaintenanceSettingsContent() {
    Surface(
        color = TvCardBackground,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, TvSurfaceVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = TvSecondaryBlue,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Sobre o LC Player Windows",
                    color = TvTextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            InfoRow(label = "Versão", value = "0.1.0 Beta")
            InfoRow(label = "Motor de Reprodução", value = "LibVLC / VLCJ (64-bit)")
            InfoRow(label = "Arquitetura", value = "Compose Multiplatform (Desktop)")
        }
    }
}

@Composable
private fun UnderDevelopmentContent(category: SettingsCategory) {
    Surface(
        color = TvCardBackground,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, TvSurfaceVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = category.icon,
                contentDescription = null,
                tint = TvSecondaryBlue,
                modifier = Modifier.size(48.dp)
            )
            Text(
                text = "${category.title} está em desenvolvimento",
                color = TvTextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "As preferências e recursos desta categoria estarão disponíveis em atualizações futuras.",
                color = TvTextSecondary,
                fontSize = 13.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}

@Composable
private fun CopyableInfoRow(label: String, value: String) {
    var copiedRecently by remember { mutableStateOf(false) }

    LaunchedEffect(copiedRecently) {
        if (copiedRecently) {
            delay(2000L)
            copiedRecently = false
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = TvTextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (copiedRecently) {
                Text(
                    text = "Copiado!",
                    color = TvSecondaryBlue,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Surface(
                color = TvSurface,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, TvSurfaceVariant),
                modifier = Modifier.clickable {
                    try {
                        val selection = StringSelection(value)
                        Toolkit.getDefaultToolkit().systemClipboard.setContents(selection, selection)
                        copiedRecently = true
                    } catch (_: Exception) {}
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = value,
                        color = TvTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Copiar $label",
                        tint = TvSecondaryBlue,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = TvTextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
        Surface(
            color = TvSurface,
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, TvSurfaceVariant)
        ) {
            Text(
                text = value,
                color = TvTextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}
