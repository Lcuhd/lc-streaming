package com.lcplayer.windows.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WifiOff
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.model.DeviceCredentials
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
import com.lcplayer.windows.ui.theme.TvPrimaryBlue
import com.lcplayer.windows.ui.theme.TvSecondaryBlue
import com.lcplayer.windows.ui.theme.TvSidebarBackground
import com.lcplayer.windows.ui.theme.TvSurface
import com.lcplayer.windows.ui.theme.TvSurfaceVariant
import com.lcplayer.windows.ui.theme.TvTextMuted
import com.lcplayer.windows.ui.theme.TvTextPrimary
import com.lcplayer.windows.ui.theme.TvTextSecondary
import kotlinx.coroutines.delay
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

private fun copyToClipboard(text: String) {
    try {
        val selection = StringSelection(text)
        Toolkit.getDefaultToolkit().systemClipboard.setContents(selection, selection)
    } catch (_: Exception) {}
}

@Composable
fun ActivationScreen(
    uiState: ActivationUiState,
    onCheckStatusOnline: () -> Unit,
    onRetryLoad: () -> Unit,
    modifier: Modifier = Modifier
) {
    var toastMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(2500)
            toastMessage = null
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
            // Cabeçalho com Logo LC Player
            HeaderBrandBar()

            Spacer(modifier = Modifier.height(24.dp))

            if (uiState.storageErrorMessage != null) {
                // Estado de Erro de Leitura do Arquivo Local
                ErrorCard(
                    errorMessage = uiState.storageErrorMessage,
                    onRetry = onRetryLoad
                )
            } else if (uiState.credentials != null) {
                // Conteúdo Principal da Tela de Ativação
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 1100.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    // Coluna Esquerda: Credenciais, Status e Ação de Verificação (65%)
                    Column(
                        modifier = Modifier.weight(1.35f),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        MainCredentialsCard(
                            credentials = uiState.credentials,
                            isCheckingOnline = uiState.isCheckingOnline,
                            isOnlineConfirmed = uiState.isOnlineConfirmed,
                            networkErrorMessage = uiState.networkErrorMessage,
                            onCheckStatusOnline = onCheckStatusOnline,
                            onCopied = { msg -> toastMessage = msg }
                        )
                    }

                    // Coluna Direita: Instruções de Ativação e QR Code Reservado (35%)
                    Column(
                        modifier = Modifier.weight(0.85f),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        InstructionsCard()
                        QrCodePlaceholderCard()
                    }
                }
            }
        }

        // Toast de confirmação visual ao copiar
        AnimatedVisibility(
            visible = toastMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 32.dp)
        ) {
            Surface(
                color = TvSurfaceVariant,
                shape = RoundedCornerShape(24.dp),
                shadowElevation = 8.dp,
                modifier = Modifier.border(1.dp, TvPrimaryBlue.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = Color(0xFF00E676),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = toastMessage ?: "",
                        color = TvTextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun HeaderBrandBar() {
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

@Composable
private fun MainCredentialsCard(
    credentials: DeviceCredentials,
    isCheckingOnline: Boolean,
    isOnlineConfirmed: Boolean,
    networkErrorMessage: String?,
    onCheckStatusOnline: () -> Unit,
    onCopied: (String) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = TvSurface,
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 4.dp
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Ative seu dispositivo",
                        color = TvTextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Informe os dados abaixo no painel do LC Admin para ativar o aplicativo neste computador.",
                        color = TvTextSecondary,
                        fontSize = 13.sp
                    )
                }

                Spacer(modifier = Modifier.width(16.dp))

                // Botão Discreto de Verificação Manual
                OutlinedButton(
                    onClick = onCheckStatusOnline,
                    enabled = !isCheckingOnline,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = TvSecondaryBlue
                    ),
                    modifier = Modifier.border(1.dp, TvPrimaryBlue.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                ) {
                    if (isCheckingOnline) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = TvSecondaryBlue,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Verificando...",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Verificar Status",
                            tint = TvSecondaryBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Verificar status",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Campo Device ID
            CredentialItemBox(
                label = "DEVICE ID",
                value = credentials.deviceId,
                onCopy = {
                    copyToClipboard(credentials.deviceId)
                    onCopied("Device ID copiado para a área de transferência!")
                }
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Campo KEY
            CredentialItemBox(
                label = "CHAVE / KEY",
                value = credentials.key,
                onCopy = {
                    copyToClipboard(credentials.key)
                    onCopied("KEY copiada para a área de transferência!")
                }
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Aviso de Erro de Conexão Online (se houver)
            if (networkErrorMessage != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(StatusErrorBg)
                        .border(1.dp, StatusErrorBorder.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.WifiOff,
                        contentDescription = "Erro de Conexão",
                        tint = StatusErrorText,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Conexão: $networkErrorMessage. Exibindo último status salvo.",
                        color = StatusErrorText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Badge de Status
            StatusBadgeCard(
                status = credentials.status,
                isOnlineConfirmed = isOnlineConfirmed
            )
        }
    }
}

@Composable
private fun CredentialItemBox(
    label: String,
    value: String,
    onCopy: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            color = TvTextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(TvCardBackground)
                .border(1.dp, TvSurfaceVariant, RoundedCornerShape(10.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = value,
                color = TvTextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.sp
            )

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(TvSurfaceVariant)
                    .clickable { onCopy() }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = "Copiar $label",
                    tint = TvSecondaryBlue,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Copiar",
                    color = TvSecondaryBlue,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun StatusBadgeCard(
    status: ActivationStatus,
    isOnlineConfirmed: Boolean
) {
    val (bgColor, borderColor, textColor, icon) = getStatusStyle(status)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(bgColor)
                .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(borderColor.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = status.title,
                    tint = textColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = status.title,
                        color = textColor,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )

                    // Tag de confirmação Online x Cache Salvo
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(TvSurfaceVariant)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = if (isOnlineConfirmed) "Verificado online" else "Último status conhecido",
                            color = if (isOnlineConfirmed) Color(0xFF00E676) else TvTextMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = status.description,
                    color = TvTextSecondary,
                    fontSize = 12.sp
                )
            }
        }
    }
}

private fun getStatusStyle(status: ActivationStatus): Tuple4<Color, Color, Color, ImageVector> {
    return when (status) {
        ActivationStatus.ACTIVE -> Tuple4(StatusActiveBg, StatusActiveBorder, StatusActiveText, Icons.Default.CheckCircle)
        ActivationStatus.WAITING_ACTIVATION -> Tuple4(StatusWaitingBg, StatusWaitingBorder, StatusWaitingText, Icons.Default.HourglassEmpty)
        ActivationStatus.BLOCKED -> Tuple4(StatusBlockedBg, StatusBlockedBorder, StatusBlockedText, Icons.Default.Block)
        ActivationStatus.EXPIRED -> Tuple4(StatusExpiredBg, StatusExpiredBorder, StatusExpiredText, Icons.Default.Schedule)
        ActivationStatus.CONNECTION_ERROR -> Tuple4(StatusErrorBg, StatusErrorBorder, StatusErrorText, Icons.Default.WifiOff)
    }
}

private data class Tuple4<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun InstructionsCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = TvSidebarBackground,
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Text(
                text = "COMO ATIVAR",
                color = TvTextMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            Spacer(modifier = Modifier.height(14.dp))

            val step1Description = buildAnnotatedString {
                withStyle(style = SpanStyle(color = TvTextMuted)) {
                    append("Entre em ")
                }
                withStyle(style = SpanStyle(color = TvTextPrimary, fontWeight = FontWeight.SemiBold)) {
                    append("https://lcstreaming.com.br")
                }
            }

            InstructionStepItem(
                number = "1",
                title = "Acesse o painel web",
                annotatedDescription = step1Description
            )
            Spacer(modifier = Modifier.height(12.dp))
            InstructionStepItem(
                number = "2",
                title = "Cadastre as credenciais",
                description = "Informe o Device ID e a KEY mostrados ao lado."
            )
            Spacer(modifier = Modifier.height(12.dp))
            InstructionStepItem(
                number = "3",
                title = "Liberação automática",
                description = "Após a ativação, suas listas serão carregadas."
            )
        }
    }
}

@Composable
private fun InstructionStepItem(
    number: String,
    title: String,
    description: String? = null,
    annotatedDescription: AnnotatedString? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(TvPrimaryBlue.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
                color = TvSecondaryBlue,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(
                text = title,
                color = TvTextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (annotatedDescription != null) {
                Text(
                    text = annotatedDescription,
                    fontSize = 11.sp
                )
            } else if (description != null) {
                Text(
                    text = description,
                    color = TvTextMuted,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun QrCodePlaceholderCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = TvSidebarBackground,
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "PAREAMENTO RÁPIDO",
                color = TvTextMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Espaço reservado para futuro QR Code
            Box(
                modifier = Modifier
                    .size(150.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(TvCardBackground)
                    .border(1.dp, TvSurfaceVariant, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.QrCode2,
                        contentDescription = "QR Code Placeholder",
                        tint = TvTextMuted,
                        modifier = Modifier.size(54.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "QR Code",
                        color = TvTextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "(Em breve)",
                        color = TvTextMuted,
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ErrorCard(
    errorMessage: String,
    onRetry: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp),
        color = TvSurface,
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 4.dp
    ) {
        Column(
            modifier = Modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = "Erro de Leitura",
                tint = Color(0xFFFF5252),
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Erro no Arquivo de Identidade",
                color = TvTextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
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
                Text("Tentar Novamente")
            }
        }
    }
}
