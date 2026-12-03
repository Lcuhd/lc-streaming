package com.lcplayer.windows.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.lcplayer.windows.ui.theme.*

@Composable
internal fun SystemInfoDialog(
    onDismiss: () -> Unit
) {
    val osName = System.getProperty("os.name") ?: "Desconhecido"
    val osVersion = System.getProperty("os.version") ?: "Desconhecido"
    val osArch = System.getProperty("os.arch") ?: "Desconhecido"

    val runtime = Runtime.getRuntime()
    val maxMemoryMb = runtime.maxMemory() / (1024 * 1024)
    val freeMemoryMb = runtime.freeMemory() / (1024 * 1024)
    val totalMemoryMb = runtime.totalMemory() / (1024 * 1024)
    val usedMemoryMb = totalMemoryMb - freeMemoryMb

    Dialog(onCloseRequest = onDismiss) {
        Surface(
            color = TvCardBackground,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, TvFocusBorder),
            modifier = Modifier.width(420.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Informações do Sistema",
                    color = TvTextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )

                Surface(
                    color = TvSurface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, TvSurfaceVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        InfoRow(label = "LC Player", value = "0.1.0 Beta (Windows)")
                        InfoRow(label = "Sistema Operacional", value = osName)
                        InfoRow(label = "Versão do Windows", value = osVersion)
                        InfoRow(label = "Arquitetura", value = osArch)
                        InfoRow(label = "Memória RAM JVM (Usada/Total)", value = "$usedMemoryMb MB / $totalMemoryMb MB (Max: $maxMemoryMb MB)")
                        InfoRow(label = "Motor de Reprodução", value = "LibVLC / VLCJ (64-bit)")
                    }
                }

                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = TvSecondaryBlue),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Fechar", color = Color.White, fontWeight = FontWeight.Bold)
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
        Text(text = label, color = TvTextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Text(text = value, color = TvTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
    }
}
