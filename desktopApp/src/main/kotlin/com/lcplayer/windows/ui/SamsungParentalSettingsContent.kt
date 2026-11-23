package com.lcplayer.windows.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoLibrary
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
import androidx.compose.ui.window.Dialog
import com.lcplayer.windows.model.XtreamCategorySummary
import com.lcplayer.windows.security.ParentalVerificationResult
import com.lcplayer.windows.ui.theme.*

// Estrutura visual única do LC Player: referência Samsung/Tizen.
// Mantém as operações reais de PIN e proteção fornecidas pelo ViewModel.
private enum class ParentalPinStage {
    NONE, VERIFY_TOGGLE, VERIFY_CONTENT, CHANGE_OLD, CHANGE_NEW,
    CHANGE_CONFIRM, CREATE_NEW, CREATE_CONFIRM
}

private enum class ParentalAfterCreate { TOGGLE, CONTENT, NONE }

@Composable
internal fun SamsungParentalSettingsContent(
    uiState: ActivationUiState,
    onSetParentalPin: (String) -> ParentalVerificationResult,
    onVerifyParentalPin: (String) -> ParentalVerificationResult,
    onChangeParentalPin: (String, String) -> ParentalVerificationResult,
    onSetParentalControlEnabled: (Boolean) -> Unit,
    onToggleProtectedContentKey: (String) -> Unit,
    onLoadCategories: () -> Unit
) {
    var contentOpen by remember(uiState.selectedListId) { mutableStateOf(false) }
    var pinStage by remember(uiState.selectedListId) { mutableStateOf(ParentalPinStage.NONE) }
    var afterCreate by remember(uiState.selectedListId) { mutableStateOf(ParentalAfterCreate.NONE) }
    var pinFirst by remember(uiState.selectedListId) { mutableStateOf("") }
    var oldPin by remember(uiState.selectedListId) { mutableStateOf("") }
    var requestedEnable by remember(uiState.selectedListId) { mutableStateOf(false) }
    var statusMessage by remember(uiState.selectedListId) { mutableStateOf<String?>(null) }
    var pinError by remember(uiState.selectedListId) { mutableStateOf<String?>(null) }

    fun resetModal() {
        pinStage = ParentalPinStage.NONE
        pinFirst = ""
        oldPin = ""
        pinError = null
        afterCreate = ParentalAfterCreate.NONE
    }

    fun errorText(result: ParentalVerificationResult): String = when (result) {
        is ParentalVerificationResult.Incorrect -> "PIN incorreto. Restam ${result.attemptsRemaining} tentativas."
        is ParentalVerificationResult.LockedOut -> "Bloqueado temporariamente. Tente em ${result.remainingSeconds}s."
        is ParentalVerificationResult.InvalidFormat -> result.message
        is ParentalVerificationResult.Success -> ""
    }

    // A sessão de gestão é autorizada pelo ViewModel; nunca apenas por estado visual local.
    LaunchedEffect(uiState.isSettingsUnlocked) {
        if (!uiState.isSettingsUnlocked) contentOpen = false
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(modifier = Modifier.widthIn(max = if (contentOpen) 1000.dp else 650.dp)) {
            Text("Controle dos Pais", color = TvTextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Spacer(Modifier.height(12.dp))

            if (!contentOpen) {
                LcParentalMenuCard(
                    title = "Proteção do Controle dos Pais",
                    subtitle = "Ativar ou desativar a proteção por PIN.",
                    icon = Icons.Default.Lock,
                    status = if (uiState.parentalControlEnabled) "Ativada" else "Desativada",
                    onClick = {
                        statusMessage = null
                        requestedEnable = !uiState.parentalControlEnabled
                        if (uiState.parentalPinConfigured) {
                            pinStage = ParentalPinStage.VERIFY_TOGGLE
                        } else {
                            afterCreate = ParentalAfterCreate.TOGGLE
                            pinStage = ParentalPinStage.CREATE_NEW
                        }
                    }
                )
                LcParentalMenuCard(
                    title = "Alterar PIN",
                    subtitle = "Modificar o PIN numérico de 4 dígitos.",
                    icon = Icons.Default.Key,
                    onClick = {
                        statusMessage = null
                        pinStage = if (uiState.parentalPinConfigured) {
                            ParentalPinStage.CHANGE_OLD
                        } else {
                            afterCreate = ParentalAfterCreate.NONE
                            ParentalPinStage.CREATE_NEW
                        }
                    }
                )
                LcParentalMenuCard(
                    title = "Conteúdo Protegido",
                    subtitle = "Gerenciar categorias e canais protegidos.",
                    icon = Icons.Default.List,
                    onClick = {
                        statusMessage = null
                        if (uiState.selectedListId.isNullOrBlank()) {
                            statusMessage = "Selecione uma lista ativa para gerenciar os conteúdos."
                        } else if (uiState.parentalPinConfigured) {
                            pinStage = ParentalPinStage.VERIFY_CONTENT
                        } else {
                            afterCreate = ParentalAfterCreate.CONTENT
                            pinStage = ParentalPinStage.CREATE_NEW
                        }
                    }
                )
            } else {
                TextButton(onClick = { contentOpen = false }) {
                    Icon(Icons.Default.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Voltar", color = TvSecondaryBlue)
                }
                Spacer(Modifier.height(6.dp))
                Text("Conteúdo Protegido", color = TvTextPrimary, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                if (!uiState.isSettingsUnlocked) {
                    Text("Digite o PIN novamente para gerenciar a proteção.", color = TvTextSecondary, fontSize = 13.sp)
                    Button(onClick = { pinStage = ParentalPinStage.VERIFY_CONTENT }) { Text("Desbloquear") }
                } else {
                    val listId = uiState.selectedListId
                    if (listId.isNullOrBlank()) {
                        Text("Nenhuma lista ativa selecionada.", color = TvTextSecondary)
                    } else {
                        LcProtectedCategorySection(
                            title = "TV ao Vivo", icon = Icons.Default.Tv, type = "live", listId = listId,
                            categories = uiState.liveCategories, protectedKeys = uiState.protectedContentKeys,
                            isLoading = uiState.isLoadingLiveCategories,
                            error = uiState.liveCategoriesErrorMessage, onToggle = onToggleProtectedContentKey, onRetry = onLoadCategories
                        )
                        Spacer(Modifier.height(12.dp))
                        LcProtectedCategorySection(
                            title = "Filmes", icon = Icons.Default.Movie, type = "vod", listId = listId,
                            categories = uiState.vodCategories, protectedKeys = uiState.protectedContentKeys,
                            isLoading = uiState.isLoadingVodCategories,
                            error = uiState.vodCategoriesErrorMessage, onToggle = onToggleProtectedContentKey, onRetry = onLoadCategories
                        )
                        Spacer(Modifier.height(12.dp))
                        LcProtectedCategorySection(
                            title = "Séries", icon = Icons.Default.VideoLibrary, type = "series", listId = listId,
                            categories = uiState.seriesCategories, protectedKeys = uiState.protectedContentKeys,
                            isLoading = uiState.isLoadingSeriesCategories,
                            error = uiState.seriesCategoriesErrorMessage, onToggle = onToggleProtectedContentKey, onRetry = onLoadCategories
                        )
                    }
                }
            }
            if (statusMessage != null) {
                Spacer(Modifier.height(12.dp))
                Text(statusMessage!!, color = TvSecondaryBlue, fontSize = 13.sp)
            }
        }
    }

    if (pinStage != ParentalPinStage.NONE) {
        val stage = pinStage
        val modalTitle = when (stage) {
            ParentalPinStage.VERIFY_TOGGLE, ParentalPinStage.VERIFY_CONTENT -> "Controle dos Pais"
            ParentalPinStage.CHANGE_OLD -> "PIN atual"
            ParentalPinStage.CHANGE_NEW -> "Novo PIN"
            ParentalPinStage.CHANGE_CONFIRM -> "Confirmar novo PIN"
            ParentalPinStage.CREATE_NEW -> "Criar PIN"
            ParentalPinStage.CREATE_CONFIRM -> "Confirmar PIN"
            else -> "Controle dos Pais"
        }
        val modalDescription = when (stage) {
            ParentalPinStage.VERIFY_TOGGLE -> if (requestedEnable) "Digite seu PIN para ativar a proteção." else "Digite seu PIN para desativar a proteção."
            ParentalPinStage.VERIFY_CONTENT -> "Digite seu PIN para gerenciar o conteúdo protegido."
            ParentalPinStage.CHANGE_OLD -> "Digite o PIN atual."
            ParentalPinStage.CHANGE_NEW, ParentalPinStage.CREATE_NEW -> "Digite um novo PIN de 4 dígitos."
            else -> "Repita o novo PIN de 4 dígitos."
        }
        LcParentalNumericPinDialog(
            title = modalTitle,
            description = modalDescription,
            error = pinError,
            onCancel = { resetModal() },
            onConfirm = { pin ->
                pinError = null
                when (stage) {
                    ParentalPinStage.VERIFY_TOGGLE -> {
                        val result = onVerifyParentalPin(pin)
                        if (result is ParentalVerificationResult.Success) {
                            onSetParentalControlEnabled(requestedEnable)
                            resetModal()
                        } else pinError = errorText(result)
                    }
                    ParentalPinStage.VERIFY_CONTENT -> {
                        val result = onVerifyParentalPin(pin)
                        if (result is ParentalVerificationResult.Success) {
                            contentOpen = true
                            resetModal()
                        } else pinError = errorText(result)
                    }
                    ParentalPinStage.CHANGE_OLD -> {
                        val result = onVerifyParentalPin(pin)
                        if (result is ParentalVerificationResult.Success) {
                            oldPin = pin
                            pinStage = ParentalPinStage.CHANGE_NEW
                        } else pinError = errorText(result)
                    }
                    ParentalPinStage.CHANGE_NEW -> {
                        pinFirst = pin
                        pinStage = ParentalPinStage.CHANGE_CONFIRM
                    }
                    ParentalPinStage.CHANGE_CONFIRM -> {
                        if (pinFirst != pin) pinError = "Os dois PINs não coincidem."
                        else {
                            val result = onChangeParentalPin(oldPin, pin)
                            if (result is ParentalVerificationResult.Success) {
                                statusMessage = "PIN alterado com sucesso."
                                resetModal()
                            } else pinError = errorText(result)
                        }
                    }
                    ParentalPinStage.CREATE_NEW -> {
                        pinFirst = pin
                        pinStage = ParentalPinStage.CREATE_CONFIRM
                    }
                    ParentalPinStage.CREATE_CONFIRM -> {
                        if (pinFirst != pin) pinError = "Os dois PINs não coincidem."
                        else {
                            val result = onSetParentalPin(pin)
                            if (result is ParentalVerificationResult.Success) {
                                val verified = onVerifyParentalPin(pin)
                                if (verified is ParentalVerificationResult.Success) {
                                    when (afterCreate) {
                                        ParentalAfterCreate.TOGGLE -> onSetParentalControlEnabled(requestedEnable)
                                        ParentalAfterCreate.CONTENT -> contentOpen = true
                                        ParentalAfterCreate.NONE -> statusMessage = "PIN criado com sucesso."
                                    }
                                    resetModal()
                                } else pinError = errorText(verified)
                            } else pinError = errorText(result)
                        }
                    }
                    else -> Unit
                }
            }
        )
    }
}

@Composable
private fun LcParentalMenuCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    status: String? = null,
    onClick: () -> Unit
) {
    Surface(
        color = Color(0xFF13243B),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Color(0xFF233D5A)),
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier.size(38.dp).background(Color(0xFF205083), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = Color(0xFFB3C1D2), fontSize = 11.sp)
            }
            if (status != null) {
                Surface(color = Color(0xFF1C456B), shape = RoundedCornerShape(20.dp)) {
                    Text(status, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), fontSize = 11.sp, color = Color(0xFFB9DCF5))
                }
            }
        }
    }
}

@Composable
private fun LcProtectedCategorySection(
    title: String,
    icon: ImageVector,
    type: String,
    listId: String,
    categories: List<XtreamCategorySummary>,
    protectedKeys: List<String>,
    isLoading: Boolean,
    error: String?,
    onToggle: (String) -> Unit,
    onRetry: () -> Unit
) {
    Surface(
        color = Color(0xFF13243B),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Color(0xFF233D5A)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(icon, contentDescription = null, tint = TvSecondaryBlue, modifier = Modifier.size(20.dp))
                Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)
            }
            when {
                isLoading -> CircularProgressIndicator(modifier = Modifier.size(22.dp), color = TvSecondaryBlue, strokeWidth = 2.dp)
                !error.isNullOrBlank() -> {
                    Text(error, color = Color(0xFFFFB4B4), fontSize = 12.sp)
                    TextButton(onClick = onRetry) { Text("Tentar novamente") }
                }
                categories.isEmpty() -> {
                    Text("Nenhuma categoria disponível nesta lista.", color = TvTextSecondary, fontSize = 12.sp)
                    TextButton(onClick = onRetry) { Text("Atualizar categorias") }
                }
                else -> categories.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        pair.forEach { cat ->
                            val key = "$listId:$type:category:${cat.id}"
                            val checked = protectedKeys.contains(key)
                            Row(
                                modifier = Modifier.weight(1f)
                                    .clickable { onToggle(key) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = cat.name,
                                    modifier = Modifier.weight(1f),
                                    color = TvTextPrimary,
                                    fontSize = 13.sp
                                )
                                Checkbox(
                                    checked = checked, onCheckedChange = null,
                                    colors = CheckboxDefaults.colors(checkedColor = TvSecondaryBlue)
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun LcParentalNumericPinDialog(
    title: String,
    description: String,
    error: String?,
    onCancel: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var pin by remember(title, description) { mutableStateOf("") }
    androidx.compose.ui.window.DialogWindow(onCloseRequest = onCancel, state = androidx.compose.ui.window.rememberDialogState(size = androidx.compose.ui.unit.DpSize(360.dp, 510.dp)), undecorated = true, transparent = true, resizable = false) {
        Surface(
            color = Color(0xFF13243B),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, Color(0xFF2B4866)),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(description, color = Color(0xFFCFD9E6), fontSize = 12.sp)
                OutlinedTextField(
                    value = pin,
                    onValueChange = { value -> if (value.length <= 4 && value.all { it in '0'..'9' }) pin = value },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = TvSecondaryBlue,
                        unfocusedBorderColor = Color(0xFF30506F)
                    )
                )
                val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", "Limpar"))
                rows.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        row.forEach { key ->
                            Button(
                                onClick = {
                                    pin = when (key) {
                                        "⌫" -> pin.dropLast(1)
                                        "Limpar" -> ""
                                        else -> if (pin.length < 4) pin + key else pin
                                    }
                                },
                                modifier = Modifier.weight(1f).height(40.dp),
                                contentPadding = PaddingValues(0.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF204F83)),
                                shape = RoundedCornerShape(7.dp)
                            ) {
                                Text(key, color = Color.White, fontSize = if (key == "Limpar") 12.sp else 15.sp)
                            }
                        }
                    }
                }
                if (error != null) Text(error, color = Color(0xFFFFB4B4), fontSize = 12.sp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { if (pin.length == 4) onConfirm(pin) },
                        enabled = pin.length == 4,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFAD233B)),
                        shape = RoundedCornerShape(8.dp)
                    ) { Text("Confirmar", fontSize = 12.sp) }
                    Button(
                        onClick = onCancel,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF204F83)),
                        shape = RoundedCornerShape(8.dp)
                    ) { Text("Cancelar", fontSize = 12.sp) }
                }
            }
        }
    }
}
