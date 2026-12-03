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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.model.DeviceCredentials
import com.lcplayer.windows.model.DeviceListSummary
import com.lcplayer.windows.ui.theme.StatusActiveBg
import com.lcplayer.windows.ui.theme.StatusActiveBorder
import com.lcplayer.windows.ui.theme.StatusActiveText
import com.lcplayer.windows.ui.theme.StatusBlockedBg
import com.lcplayer.windows.ui.theme.StatusBlockedBorder
import com.lcplayer.windows.ui.theme.StatusBlockedText
import com.lcplayer.windows.ui.theme.StatusErrorBg
import com.lcplayer.windows.ui.theme.StatusErrorBorder
import com.lcplayer.windows.ui.theme.StatusErrorText
import com.lcplayer.windows.ui.theme.StatusExpiredBg
import com.lcplayer.windows.ui.theme.StatusExpiredBorder
import com.lcplayer.windows.ui.theme.StatusExpiredText
import com.lcplayer.windows.ui.theme.StatusWaitingBg
import com.lcplayer.windows.ui.theme.StatusWaitingBorder
import com.lcplayer.windows.ui.theme.StatusWaitingText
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
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

private fun copyToClipboard(text: String) {
    try {
        val selection = StringSelection(text)
        Toolkit.getDefaultToolkit().systemClipboard.setContents(selection, selection)
    } catch (_: Exception) {}
}

@Composable
fun DeviceListsScreen(
    uiState: ActivationUiState,
    onSelectList: (String) -> Unit,
    onTogglePrimaryList: (String) -> Unit,
    onRefreshLists: () -> Unit,
    onOpenTrialAccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCredentialsModal by remember { mutableStateOf(false) }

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
                        colors = listOf(Color(0x1F0084FF), Color.Transparent)
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Cabeçalho com Logo e Ação de Informações do Dispositivo
            HeaderBrandBar(onShowDeviceCredentials = { showCredentialsModal = true })

            Spacer(modifier = Modifier.height(24.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 1100.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Minhas Listas",
                                color = TvTextPrimary,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Selecione uma lista para continuar",
                                color = TvTextSecondary,
                                fontSize = 14.sp
                            )
                        }

                        OutlinedButton(
                            onClick = onRefreshLists,
                            enabled = !uiState.isCheckingOnline,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = TvSecondaryBlue
                            ),
                            modifier = Modifier.border(1.dp, TvPrimaryBlue.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        ) {
                            if (uiState.isCheckingOnline) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = TvSecondaryBlue,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Atualizando...",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Atualizar Listas",
                                    tint = TvSecondaryBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Atualizar",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = onOpenTrialAccess,
                        colors = ButtonDefaults.textButtonColors(contentColor = TvTextSecondary)
                    ) {
                        Text("Acesso de avaliação", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }

                // Banner de Aviso de Erro de Conexão (se houver)
                AnimatedVisibility(visible = uiState.networkErrorMessage != null) {
                    val msg = uiState.networkErrorMessage ?: ""
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(StatusErrorBg)
                            .border(1.dp, StatusErrorBorder.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.WifiOff,
                            contentDescription = "Erro de Rede",
                            tint = StatusErrorText,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Conexão: $msg. Exibindo último status conhecido.",
                            color = StatusErrorText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Estado 1: Erro de Consulta de Listas
                if (uiState.listErrorMessage != null) {
                    ListErrorCard(
                        errorMessage = uiState.listErrorMessage,
                        onRetry = onRefreshLists
                    )
                }
                // Estado 2: Zero listas vinculadas (Sem erros)
                else if (uiState.listSummaries.isEmpty()) {
                    EmptyListsCard(onRefreshLists = onRefreshLists)
                }
                // Estado 3: Cartões Reais de Listas Ativas
                else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(uiState.listSummaries, key = { it.id }) { listSummary ->
                            DeviceListCard(
                                listSummary = listSummary,
                                isSelected = uiState.selectedListId == listSummary.id,
                                isPrimary = uiState.primaryListId == listSummary.id,
                                onSelect = { onSelectList(listSummary.id) },
                                onTogglePrimary = { onTogglePrimaryList(listSummary.id) }
                            )
                        }
                    }
                }
            }
        }

        // Modal de Informações e Dados do Dispositivo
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
private fun HeaderBrandBar(onShowDeviceCredentials: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 1100.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Quadrado azul com letras "LC" em branco centralizadas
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
                        fontFamily = FontFamily.SansSerif,
                        letterSpacing = 0.5.sp
                    )
                }

                // Palavra "Player" em branco ao lado do quadrado
                Text(
                    text = "Player",
                    color = TvTextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.SansSerif,
                    letterSpacing = 0.5.sp
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = "Windows Edition",
                color = TvSecondaryBlue,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Ação para visualizar Dados de Ativação / Dispositivo sem credenciais Xtream
            Surface(
                onClick = onShowDeviceCredentials,
                color = TvSurfaceVariant,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.clip(RoundedCornerShape(10.dp))
            ) {
                Text(
                    text = "Dados do Dispositivo",
                    color = TvSecondaryBlue,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(TvSurfaceVariant)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "v1.0.0",
                    color = TvTextMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun DeviceListCard(
    listSummary: DeviceListSummary,
    isSelected: Boolean,
    isPrimary: Boolean,
    onSelect: () -> Unit,
    onTogglePrimary: () -> Unit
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
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                // Ícone de TV Azul
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(TvPrimaryBlue.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Tv,
                        contentDescription = listSummary.title,
                        tint = TvSecondaryBlue,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Spacer(modifier = Modifier.width(16.dp))

                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = listSummary.title,
                            color = TvTextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )

                        if (isPrimary) {
                            Spacer(modifier = Modifier.width(10.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF37474F))
                                    .border(1.dp, Color(0xFFFFD54F), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = "Lista Principal",
                                        tint = Color(0xFFFFD54F),
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Principal",
                                        color = Color(0xFFFFD54F),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        } else if (isSelected) {
                            Spacer(modifier = Modifier.width(10.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(TvPrimaryBlue)
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Selecionada",
                                        tint = Color.White,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Selecionada",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(
                            text = "Servidor: ${listSummary.sourceName}",
                            color = TvTextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Validade: ${listSummary.formattedExpiration}",
                            color = TvSecondaryBlue,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                // Botão de Estrela para marcar/desmarcar Lista Principal
                IconButton(onClick = onTogglePrimary) {
                    Icon(
                        imageVector = if (isPrimary) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = if (isPrimary) "Remover das principais" else "Definir como principal",
                        tint = if (isPrimary) Color(0xFFFFD54F) else TvTextMuted,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = "Selecionar ${listSummary.title}",
                    tint = if (isSelected) TvSecondaryBlue else TvTextMuted,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun EmptyListsCard(onRefreshLists: () -> Unit) {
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
                contentDescription = "Nenhuma lista",
                tint = TvTextMuted,
                modifier = Modifier.size(54.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Nenhuma lista disponível",
                color = TvTextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Nenhuma lista ativa foi vinculada a este dispositivo no painel do LC Admin.",
                color = TvTextSecondary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = onRefreshLists,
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
private fun ListErrorCard(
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
                text = "Falha ao carregar listas",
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

@Composable
internal fun DeviceCredentialsModalDialog(
    credentials: DeviceCredentials,
    isOnlineConfirmed: Boolean,
    onDismiss: () -> Unit
) {
    // Overlay semitransparente escuro
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.75f))
            .clickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .padding(24.dp)
                .clickable(enabled = false) {}, // Impede fechar ao clicar dentro do diálogo
            color = TvSurface,
            shape = RoundedCornerShape(16.dp),
            shadowElevation = 12.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Dados do Dispositivo",
                        color = TvTextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )

                    OutlinedButton(
                        onClick = onDismiss,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TvSecondaryBlue),
                        modifier = Modifier.border(1.dp, TvPrimaryBlue.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                    ) {
                        Text(
                            text = "Fechar",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Device ID Item
                DialogCredentialBox(
                    label = "DEVICE ID",
                    value = credentials.deviceId
                )

                Spacer(modifier = Modifier.height(12.dp))

                // KEY Item
                DialogCredentialBox(
                    label = "CHAVE / KEY",
                    value = credentials.key
                )

                Spacer(modifier = Modifier.height(18.dp))

                // Badge de Status
                DialogStatusBadge(
                    status = credentials.status,
                    isOnlineConfirmed = isOnlineConfirmed
                )
            }
        }
    }
}

@Composable
private fun DialogCredentialBox(
    label: String,
    value: String
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            color = TvTextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(TvCardBackground)
                .border(1.dp, TvSurfaceVariant, RoundedCornerShape(10.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = value,
                color = TvTextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.sp
            )

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(TvSurfaceVariant)
                    .clickable { copyToClipboard(value) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = "Copiar $label",
                    tint = TvSecondaryBlue,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Copiar",
                    color = TvSecondaryBlue,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun DialogStatusBadge(
    status: ActivationStatus,
    isOnlineConfirmed: Boolean
) {
    val (bgColor, borderColor, textColor, icon) = getStatusStyle(status)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(borderColor.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = status.title,
                tint = textColor,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = status.title,
                    color = textColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(TvSurfaceVariant)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (isOnlineConfirmed) "Verificado online" else "Último status conhecido",
                        color = if (isOnlineConfirmed) Color(0xFF00E676) else TvTextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

private fun getStatusStyle(status: ActivationStatus): StatusStyleTuple {
    return when (status) {
        ActivationStatus.ACTIVE -> StatusStyleTuple(StatusActiveBg, StatusActiveBorder, StatusActiveText, Icons.Default.CheckCircle)
        ActivationStatus.WAITING_ACTIVATION -> StatusStyleTuple(StatusWaitingBg, StatusWaitingBorder, StatusWaitingText, Icons.Default.HourglassEmpty)
        ActivationStatus.BLOCKED -> StatusStyleTuple(StatusBlockedBg, StatusBlockedBorder, StatusBlockedText, Icons.Default.Block)
        ActivationStatus.EXPIRED -> StatusStyleTuple(StatusExpiredBg, StatusExpiredBorder, StatusExpiredText, Icons.Default.Schedule)
        ActivationStatus.CONNECTION_ERROR -> StatusStyleTuple(StatusErrorBg, StatusErrorBorder, StatusErrorText, Icons.Default.WifiOff)
    }
}

private data class StatusStyleTuple(val first: Color, val second: Color, val third: Color, val fourth: ImageVector)
