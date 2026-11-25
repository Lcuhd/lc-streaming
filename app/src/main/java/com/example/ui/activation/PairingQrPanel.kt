package com.example.ui.activation

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun PairingQrPanel(
    state: PairingUiState,
    onGenerate: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            if (isTvDevice(androidx.compose.ui.platform.LocalContext.current)) 4.dp else 10.dp
        )
    ) {
        val showDeviceStatusView = state.deviceStatus != null &&
            state.deviceStatus != com.example.data.remote.PairingDeviceStatus.NOT_REGISTERED

        when {
            state.isLoading -> {
                CircularProgressIndicator()
                Text("Gerando código seguro...", color = Color.White)
            }

            showDeviceStatusView -> {
                val message = when (state.deviceStatus) {
                    com.example.data.remote.PairingDeviceStatus.PENDING ->
                        "Dispositivo cadastrado. Aguardando ativação."
                    com.example.data.remote.PairingDeviceStatus.ACTIVE ->
                        "Dispositivo ativado com sucesso!"
                    com.example.data.remote.PairingDeviceStatus.EXPIRED ->
                        "A ativação do dispositivo está vencida."
                    com.example.data.remote.PairingDeviceStatus.BLOCKED ->
                        "Este dispositivo está bloqueado."
                    else ->
                        "Aguardando cadastro do dispositivo."
                }

                Text(
                    text = message,
                    color = if (
                        state.deviceStatus ==
                        com.example.data.remote.PairingDeviceStatus.ACTIVE
                    ) Color(0xFF8FE0AC) else Color.White,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
            state.hasValidToken -> {
                val url = state.pairingUrl.orEmpty()
                val qrResult = remember(url) {
                    runCatching { PairingQrCode.generate(url) }
                }

                qrResult.onSuccess { bitmap ->
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "QR Code de pareamento",
                        modifier = Modifier
                            .size(196.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White)
                            .padding(6.dp)
                    )
                }

                if (qrResult.isFailure) {
                    Text(
                        "Não foi possível exibir o QR Code.",
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                }

                Text(
                    "Código: ${state.confirmationCode.orEmpty()}",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )

                val minutes = state.remainingSeconds / 60
                val seconds = state.remainingSeconds % 60
                Text(
                    "Expira em %02d:%02d".format(minutes, seconds),
                    color = Color(0xFF8CC5FF),
                    fontSize = 12.sp
                )

                Text(
                    "Escaneie com o celular para cadastrar este dispositivo.",
                    color = Color(0xFFB0BED0),
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center
                )
            }

            else -> {
                Text(
                    if (state.isExpired)
                        "Código expirado. Gere um novo para continuar."
                    else
                        "Cadastre este dispositivo pelo celular.",
                    color = Color(0xFFB0BED0),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(2.dp))

                Button(onClick = onGenerate) {
                    Text(
                        if (state.isExpired) "Gerar novo QR Code"
                        else "Gerar QR Code"
                    )
                }
            }
        }

        state.errorCode?.let {
            Text(
                text = "Falha no pareamento: $it",
                color = Color(0xFFFFADAD),
                fontSize = 11.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}