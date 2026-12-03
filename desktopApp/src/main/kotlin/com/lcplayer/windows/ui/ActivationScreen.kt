package com.lcplayer.windows.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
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
import java.awt.image.BufferedImage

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
    onOpenTrialAccess: () -> Unit,
    onFetchPairingToken: () -> Unit,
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
                // Somente apresentacao: estado, credenciais e callbacks originais.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 1180.dp)
                        .padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(36.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(1.05f).padding(top = 34.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        Text(
                            text = "Bem-vindo ao LC Player",
                            color = TvTextPrimary,
                            fontSize = 34.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Box(
                            modifier = Modifier
                                .width(122.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(TvSecondaryBlue, TvPrimaryBlue.copy(alpha = 0.3f))
                                    )
                                )
                        )
                        Text(
                            text = "Configure este dispositivo pelo LC Admin. Use o Device ID e a KEY exibidos ao lado ou escaneie o QR Code de pareamento rápido.",
                            color = TvTextSecondary,
                            fontSize = 15.sp,
                            lineHeight = 23.sp
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(TvSurfaceVariant.copy(alpha = 0.5f))
                                .border(1.dp, TvPrimaryBlue.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = TvSecondaryBlue,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Acesse para ativar: lcstreaming.com.br",
                                color = TvTextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Button(
                            onClick = onCheckStatusOnline,
                            enabled = !uiState.isCheckingOnline,
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = TvPrimaryBlue)
                        ) {
                            if (uiState.isCheckingOnline) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = if (uiState.isCheckingOnline) "VERIFICANDO..." else "VERIFICAR ATIVAÇÃO",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        var showSystemInfoDialog by remember { mutableStateOf(false) }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedButton(
                                onClick = onOpenTrialAccess,
                                modifier = Modifier.weight(1f).height(46.dp),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = TvTextSecondary),
                                border = BorderStroke(1.dp, TvSecondaryBlue)
                            ) {
                                Text("Acesso de avaliação", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }

                            OutlinedButton(
                                onClick = { showSystemInfoDialog = true },
                                modifier = Modifier.weight(1f).height(46.dp),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = TvTextSecondary),
                                border = BorderStroke(1.dp, TvSecondaryBlue)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = null,
                                    tint = TvSecondaryBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Info do Sistema", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        }

                        if (showSystemInfoDialog) {
                            SystemInfoDialog(onDismiss = { showSystemInfoDialog = false })
                        }
                        if (uiState.networkErrorMessage != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(StatusErrorBg)
                                    .border(1.dp, StatusErrorBorder, RoundedCornerShape(9.dp))
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WifiOff,
                                    contentDescription = null,
                                    tint = StatusErrorText,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(9.dp))
                                Text(
                                    text = "Conexão: ${uiState.networkErrorMessage}. Exibindo último status salvo.",
                                    color = StatusErrorText,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        QrCodePairingCard(
                            uiState = uiState,
                            onFetchPairingToken = onFetchPairingToken,
                            onCopied = { message -> toastMessage = message }
                        )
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
                .padding(bottom = 64.dp)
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

        // Indicador de status flutuante (parte inferior central)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            val status = uiState.credentials?.status ?: ActivationStatus.WAITING_ACTIVATION
            val isChecking = uiState.isCheckingOnline

            val (dotColor, statusText) = when {
                isChecking -> Color(0xFF00B0FF) to "Verificando ativação..."
                status == ActivationStatus.ACTIVE -> Color(0xFF00E676) to "Dispositivo ativado com sucesso"
                status == ActivationStatus.WAITING_ACTIVATION -> Color(0xFFFFEA00) to "Aguardando ativação"
                status == ActivationStatus.BLOCKED -> Color(0xFFFF5252) to "Dispositivo bloqueado"
                status == ActivationStatus.EXPIRED -> Color(0xFFFF5252) to "Licença expirada"
                status == ActivationStatus.CONNECTION_ERROR -> Color(0xFFFF5252) to "Falha na conexão com o servidor"
                else -> Color(0xFFFFEA00) to "Aguardando ativação"
            }

            Surface(
                color = TvSidebarBackground,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, TvSurfaceVariant),
                shadowElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Text(
                        text = statusText,
                        color = TvTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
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
            .widthIn(max = 1180.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Mesma logo oficial que ja funciona no loading inicial do Windows.
        Image(
            painter = painterResource("lc_player_logo.png"),
            contentDescription = "LC Player",
            contentScale = ContentScale.Fit,
            modifier = Modifier.width(240.dp).height(76.dp)
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(TvSurfaceVariant.copy(alpha = 0.75f))
                .padding(horizontal = 15.dp, vertical = 8.dp)
        ) {
            Text(
                text = "LC Player · Windows",
                color = TvTextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun QrCodePairingCard(
    uiState: ActivationUiState,
    onFetchPairingToken: () -> Unit,
    onCopied: (String) -> Unit
) {
    var timeLeftSeconds by remember { mutableStateOf(600L) }

    LaunchedEffect(uiState.pairingExpiresAt) {
        if (uiState.pairingExpiresAt > 0) {
            while (true) {
                val diff = (uiState.pairingExpiresAt - System.currentTimeMillis()) / 1000L
                timeLeftSeconds = diff.coerceAtLeast(0L)
                if (timeLeftSeconds <= 0) break
                delay(1000L)
            }
        }
    }

    LaunchedEffect(Unit) {
        if (uiState.pairingUrl == null && !uiState.isLoadingPairing) {
            onFetchPairingToken()
        }
    }

    val minutes = timeLeftSeconds / 60
    val seconds = timeLeftSeconds % 60
    val timeFormatted = String.format("%02d:%02d", minutes, seconds)
    val isExpired = timeLeftSeconds <= 0

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, TvSecondaryBlue.copy(alpha = 0.72f), RoundedCornerShape(22.dp)),
        color = TvSidebarBackground,
        shape = RoundedCornerShape(22.dp),
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(25.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.QrCode2,
                    contentDescription = null,
                    tint = TvSecondaryBlue,
                    modifier = Modifier.size(25.dp)
                )
                Text(
                    text = "PAREAMENTO RÁPIDO",
                    color = TvTextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(17.dp))

            Box(
                modifier = Modifier
                    .size(172.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(TvCardBackground)
                    .border(1.dp, TvSurfaceVariant, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                when {
                    uiState.isLoadingPairing -> {
                        CircularProgressIndicator(modifier = Modifier.size(32.dp), color = TvSecondaryBlue)
                    }
                    uiState.pairingUrl != null && !isExpired -> {
                        val bitmap = remember(uiState.pairingUrl) {
                            generateQrCodeBitmap(uiState.pairingUrl!!)
                        }
                        Image(
                            bitmap = bitmap,
                            contentDescription = "QR Code de Pareamento",
                            modifier = Modifier.fillMaxSize().padding(10.dp)
                        )
                    }
                    else -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Text(
                                text = uiState.pairingErrorMessage ?: "QR Code expirado",
                                color = StatusErrorText,
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center
                            )
                            Button(
                                onClick = onFetchPairingToken,
                                colors = ButtonDefaults.buttonColors(containerColor = TvSecondaryBlue),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text("Gerar novo QR Code", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (uiState.pairingCode != null && !isExpired) {
                Text(
                    text = "Código de confirmação: ${uiState.pairingCode}",
                    color = TvSecondaryBlue,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Validade: $timeFormatted",
                    color = TvTextMuted,
                    fontSize = 11.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            Text(
                text = "Escaneie o código com a câmera do celular para ativar instantaneamente.",
                color = TvTextMuted,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(20.dp))
            CredentialItemBox(
                label = "DEVICE ID",
                value = uiState.credentials?.deviceId ?: "",
                onCopy = {
                    uiState.credentials?.deviceId?.let {
                        copyToClipboard(it)
                        onCopied("Device ID copiado para a área de transferência!")
                    }
                }
            )
            Spacer(modifier = Modifier.height(14.dp))
            CredentialItemBox(
                label = "CHAVE / KEY",
                value = uiState.credentials?.key ?: "",
                onCopy = {
                    uiState.credentials?.key?.let {
                        copyToClipboard(it)
                        onCopied("KEY copiada para a área de transferência!")
                    }
                }
            )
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
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(TvCardBackground)
                .border(1.dp, TvSurfaceVariant, RoundedCornerShape(8.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = value,
                color = TvTextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(TvSurfaceVariant)
                    .clickable { onCopy() }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = "Copiar $label",
                    tint = TvSecondaryBlue,
                    modifier = Modifier.size(12.dp)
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
