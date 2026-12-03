package com.lcplayer.windows.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcplayer.windows.ui.theme.*

@Composable
internal fun TrialAccessDialog(
    onDismiss: () -> Unit,
    onOpenReview: (deviceId: String, key: String, parentalPin: String?, onComplete: () -> Unit) -> Unit,
    isLoading: Boolean,
    errorMessage: String?,
    pinRequired: Boolean,
    onVerifyPinForReview: (pin: String, onComplete: () -> Unit) -> Unit
) {
    var deviceIdInput by remember { mutableStateOf("") }
    var keyInput by remember { mutableStateOf("") }
    var pinInput by remember { mutableStateOf("") }
    var isAuthenticating by remember { mutableStateOf(false) }

    val handleDismiss = {
        deviceIdInput = ""
        keyInput = ""
        pinInput = ""
        isAuthenticating = false
        onDismiss()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.75f))
            .clickable(enabled = false) {},
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .padding(24.dp)
                .clickable(enabled = false) {},
            color = TvCardBackground,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, TvFocusBorder),
            shadowElevation = 12.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Acesso de avaliação",
                    color = TvTextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )

                if (!pinRequired) {
                    Text(
                        text = "Insira as credenciais temporárias de avaliação fornecidas.",
                        color = TvTextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )

                    OutlinedTextField(
                        value = deviceIdInput,
                        onValueChange = { deviceIdInput = it },
                        label = { Text("Device ID (ex: AA:BB:CC:DD:EE:FF)") },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(fontSize = 14.sp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TvSecondaryBlue,
                            unfocusedBorderColor = TvSurfaceVariant,
                            focusedLabelColor = TvSecondaryBlue,
                            unfocusedLabelColor = TvTextSecondary,
                            focusedTextColor = TvTextPrimary,
                            unfocusedTextColor = TvTextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth().height(62.dp)
                    )

                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        label = { Text("KEY (6 dígitos)") },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(fontSize = 14.sp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TvSecondaryBlue,
                            unfocusedBorderColor = TvSurfaceVariant,
                            focusedLabelColor = TvSecondaryBlue,
                            unfocusedLabelColor = TvTextSecondary,
                            focusedTextColor = TvTextPrimary,
                            unfocusedTextColor = TvTextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth().height(62.dp)
                    )
                } else {
                    Text(
                        text = "Controle dos Pais ativo. Digite o PIN parental para prosseguir com a avaliação.",
                        color = TvTextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )

                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 4 && it.all { c -> c.isDigit() }) pinInput = it },
                        label = { Text("PIN Parental (4 dígitos)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        textStyle = LocalTextStyle.current.copy(fontSize = 14.sp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TvSecondaryBlue,
                            unfocusedBorderColor = TvSurfaceVariant,
                            focusedLabelColor = TvSecondaryBlue,
                            unfocusedLabelColor = TvTextSecondary,
                            focusedTextColor = TvTextPrimary,
                            unfocusedTextColor = TvTextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth().height(62.dp)
                    )
                }

                if (errorMessage != null) {
                    Text(text = errorMessage, color = StatusErrorText, fontSize = 12.sp, textAlign = TextAlign.Center)
                }

                if (isLoading || isAuthenticating) {
                    Box(modifier = Modifier.fillMaxWidth().height(36.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), color = TvSecondaryBlue)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = handleDismiss,
                        modifier = Modifier.weight(1f).height(46.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TvTextSecondary),
                        border = BorderStroke(1.dp, TvSurfaceVariant),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Cancelar")
                    }

                    Button(
                        onClick = {
                            if (isAuthenticating || isLoading) return@Button
                            isAuthenticating = true
                            if (!pinRequired) {
                                onOpenReview(deviceIdInput.trim(), keyInput.trim(), null) {
                                    isAuthenticating = false
                                }
                            } else {
                                onVerifyPinForReview(pinInput.trim()) {
                                    isAuthenticating = false
                                }
                            }
                        },
                        modifier = Modifier.weight(1f).height(46.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = TvSecondaryBlue),
                        enabled = !isLoading && !isAuthenticating,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Acessar", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
