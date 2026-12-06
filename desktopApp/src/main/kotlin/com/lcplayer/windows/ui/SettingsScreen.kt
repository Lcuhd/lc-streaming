package com.lcplayer.windows.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcplayer.windows.model.XtreamCategorySummary
import com.lcplayer.windows.security.*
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
    PARENTAL("Controle dos Pais", "Proteção por PIN e restrição de conteúdo", Icons.Default.Lock),
    DEVICE("Dispositivo", "Identificação, Device ID e KEY", Icons.Default.Tv),
    MAINTENANCE("Manutenção", "Opções de diagnóstico e manutenção do sistema", Icons.Default.Build),
    ABOUT("Sobre o LCPlayer", "Informações do aplicativo, versão e licenças", Icons.Default.Info)
}

@Composable
fun SettingsScreen(
    uiState: ActivationUiState,
    onOpenNavSection: (AppNavSection) -> Unit,
    onReturnToLists: () -> Unit,
    onSetTimeFormat: (Boolean) -> Unit,
    onSetAutoPlayNextEpisode: (Boolean) -> Unit,
    onSetParentalPin: (String) -> ParentalVerificationResult,
    onVerifyParentalPin: (String) -> ParentalVerificationResult,
    onChangeParentalPin: (String, String) -> ParentalVerificationResult,
    onSetParentalControlEnabled: (Boolean) -> Unit,
    onToggleProtectedContentKey: (String) -> Unit,
    onLoadParentalCategories: () -> Unit,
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

                // Categorias visíveis na Sidebar Vertical (Manutenção oculta para futuras versões)
                SettingsCategory.entries.filter { it != SettingsCategory.MAINTENANCE }.forEach { category ->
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
                    text = if (selectedCategory == SettingsCategory.PARENTAL) "Configurações" else selectedCategory.title,
                    color = TvTextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (selectedCategory == SettingsCategory.PARENTAL) "Preferências e gerenciamento do aplicativo." else selectedCategory.description,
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
                    SettingsCategory.PARENTAL -> {
                        ParentalSettingsContent(
                            uiState = uiState,
                            onSetParentalPin = onSetParentalPin,
                            onVerifyParentalPin = onVerifyParentalPin,
                            onChangeParentalPin = onChangeParentalPin,
                            onSetParentalControlEnabled = onSetParentalControlEnabled,
                            onToggleProtectedContentKey = onToggleProtectedContentKey,
                            onLoadCategories = onLoadParentalCategories
                        )
                    }
                    SettingsCategory.DEVICE -> {
                        DeviceSettingsContent(uiState = uiState)
                    }
                    SettingsCategory.MAINTENANCE -> {
                        MaintenanceSettingsContent()
                    }
                    SettingsCategory.ABOUT -> {
                        AboutAppContent()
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
        color = if (isSelected) TvSecondaryBlue.copy(alpha = 0.2f) else TvCardBackground,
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
private fun ParentalSettingsContent(
    uiState: ActivationUiState,
    onSetParentalPin: (String) -> ParentalVerificationResult,
    onVerifyParentalPin: (String) -> ParentalVerificationResult,
    onChangeParentalPin: (String, String) -> ParentalVerificationResult,
    onSetParentalControlEnabled: (Boolean) -> Unit,
    onToggleProtectedContentKey: (String) -> Unit,
    onLoadCategories: () -> Unit
) {
    SamsungParentalSettingsContent(
        uiState = uiState,
        onSetParentalPin = onSetParentalPin,
        onVerifyParentalPin = onVerifyParentalPin,
        onChangeParentalPin = onChangeParentalPin,
        onSetParentalControlEnabled = onSetParentalControlEnabled,
        onToggleProtectedContentKey = onToggleProtectedContentKey,
        onLoadCategories = onLoadCategories
    )
}
@Composable
private fun LegacyParentalSettingsContent(
    uiState: ActivationUiState,
    onSetParentalPin: (String) -> ParentalVerificationResult,
    onVerifyParentalPin: (String) -> ParentalVerificationResult,
    onChangeParentalPin: (String, String) -> ParentalVerificationResult,
    onSetParentalControlEnabled: (Boolean) -> Unit,
    onToggleProtectedContentKey: (String) -> Unit,
    onLoadCategories: () -> Unit
) {
    var isUnlocked by remember { mutableStateOf(false) }
    var unlockPinInput by remember { mutableStateOf("") }

    var pinInput by remember { mutableStateOf("") }
    var confirmPinInput by remember { mutableStateOf("") }
    var oldPinInput by remember { mutableStateOf("") }
    var testPinInput by remember { mutableStateOf("") }

    var mode by remember { mutableStateOf("MANAGE") }

    var errorMessage by remember { mutableStateOf<String?>(null) }
    var successMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(isUnlocked, uiState.parentalPinConfigured) {
        if (!uiState.parentalPinConfigured || isUnlocked) {
            onLoadCategories()
        }
    }

    Surface(
        color = TvCardBackground,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, TvSurfaceVariant),
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = TvSecondaryBlue,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Controle dos Pais",
                    color = TvTextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (!uiState.parentalPinConfigured) {
                Text(
                    text = "Proteja o acesso a conteúdos restritos cadastrando um PIN numérico de 4 dígitos.",
                    color = TvTextSecondary,
                    fontSize = 13.sp
                )

                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { if (it.length <= 4 && it.all { c -> c.isDigit() }) pinInput = it },
                    label = { Text("Novo PIN (4 dígitos)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = TvSecondaryBlue,
                        unfocusedBorderColor = TvSurfaceVariant,
                        focusedLabelColor = TvSecondaryBlue,
                        unfocusedLabelColor = TvTextSecondary,
                        focusedTextColor = TvTextPrimary,
                        unfocusedTextColor = TvTextPrimary
                    )
                )

                OutlinedTextField(
                    value = confirmPinInput,
                    onValueChange = { if (it.length <= 4 && it.all { c -> c.isDigit() }) confirmPinInput = it },
                    label = { Text("Confirmar PIN (4 dígitos)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = TvSecondaryBlue,
                        unfocusedBorderColor = TvSurfaceVariant,
                        focusedLabelColor = TvSecondaryBlue,
                        unfocusedLabelColor = TvTextSecondary,
                        focusedTextColor = TvTextPrimary,
                        unfocusedTextColor = TvTextPrimary
                    )
                )

                if (errorMessage != null) {
                    Text(text = errorMessage!!, color = StatusErrorText, fontSize = 12.sp)
                }
                if (successMessage != null) {
                    Text(text = successMessage!!, color = TvSecondaryBlue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        errorMessage = null
                        successMessage = null
                        if (pinInput.length != 4) {
                            errorMessage = "O PIN deve conter exatamente 4 dígitos."
                            return@Button
                        }
                        if (pinInput != confirmPinInput) {
                            errorMessage = "Os PINs informados não coincidem."
                            return@Button
                        }
                        val res = onSetParentalPin(pinInput)
                        when (res) {
                            is ParentalVerificationResult.Success -> {
                                successMessage = "PIN parental criado com sucesso!"
                                pinInput = ""
                                confirmPinInput = ""
                            }
                            is ParentalVerificationResult.InvalidFormat -> {
                                errorMessage = res.message
                            }
                            else -> {
                                errorMessage = "Erro ao salvar o PIN."
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TvSecondaryBlue),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Criar PIN", color = Color.White, fontWeight = FontWeight.Bold)
                }
            } else if (!isUnlocked) {
                Text(
                    text = "Insira seu PIN para desbloquear e gerenciar o Controle dos Pais.",
                    color = TvTextSecondary,
                    fontSize = 13.sp
                )

                OutlinedTextField(
                    value = unlockPinInput,
                    onValueChange = { if (it.length <= 4 && it.all { c -> c.isDigit() }) unlockPinInput = it },
                    label = { Text("Digite seu PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = TvSecondaryBlue,
                        unfocusedBorderColor = TvSurfaceVariant,
                        focusedLabelColor = TvSecondaryBlue,
                        unfocusedLabelColor = TvTextSecondary,
                        focusedTextColor = TvTextPrimary,
                        unfocusedTextColor = TvTextPrimary
                    )
                )

                if (errorMessage != null) {
                    Text(text = errorMessage!!, color = StatusErrorText, fontSize = 12.sp)
                }

                Button(
                    onClick = {
                        errorMessage = null
                        if (unlockPinInput.length != 4) {
                            errorMessage = "O PIN deve conter exatamente 4 dígitos."
                            return@Button
                        }
                        val res = onVerifyParentalPin(unlockPinInput)
                        when (res) {
                            is ParentalVerificationResult.Success -> {
                                isUnlocked = true
                                unlockPinInput = ""
                            }
                            is ParentalVerificationResult.Incorrect -> {
                                errorMessage = "PIN incorreto. Restam ${res.attemptsRemaining} tentativas."
                            }
                            is ParentalVerificationResult.LockedOut -> {
                                errorMessage = "Bloqueado temporariamente por excesso de tentativas. Tente em ${res.remainingSeconds}s."
                            }
                            else -> {
                                errorMessage = "PIN incorreto."
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TvSecondaryBlue),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Desbloquear", color = Color.White, fontWeight = FontWeight.Bold)
                }
            } else {
                Surface(
                    color = TvSurface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, TvSurfaceVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = "Ativar Controle dos Pais", color = TvTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text(text = "Ocultar conteúdo protegido em todo o aplicativo", color = TvTextSecondary, fontSize = 12.sp)
                            }
                            Switch(
                                checked = uiState.parentalControlEnabled,
                                onCheckedChange = { onSetParentalControlEnabled(it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = TvSecondaryBlue,
                                    uncheckedThumbColor = TvTextSecondary,
                                    uncheckedTrackColor = TvSurfaceVariant
                                )
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(
                                onClick = { mode = "CHANGE"; errorMessage = null; successMessage = null; oldPinInput = ""; pinInput = ""; confirmPinInput = "" },
                                colors = ButtonDefaults.buttonColors(containerColor = TvSecondaryBlue),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text("Alterar PIN", color = Color.White)
                            }
                            OutlinedButton(
                                onClick = { mode = "TEST"; errorMessage = null; successMessage = null; testPinInput = "" },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = TvSecondaryBlue),
                                border = BorderStroke(1.dp, TvSecondaryBlue),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text("Testar PIN")
                            }
                        }
                    }
                }

                if (mode == "CHANGE") {
                    Text(text = "Para alterar o PIN, informe o PIN atual e o novo PIN de 4 dígitos.", color = TvTextSecondary, fontSize = 13.sp)

                    OutlinedTextField(
                        value = oldPinInput,
                        onValueChange = { if (it.length <= 4 && it.all { c -> c.isDigit() }) oldPinInput = it },
                        label = { Text("PIN Atual") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = TvSecondaryBlue, unfocusedBorderColor = TvSurfaceVariant, focusedLabelColor = TvSecondaryBlue, unfocusedLabelColor = TvTextSecondary, focusedTextColor = TvTextPrimary, unfocusedTextColor = TvTextPrimary)
                    )
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 4 && it.all { c -> c.isDigit() }) pinInput = it },
                        label = { Text("Novo PIN (4 dígitos)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = TvSecondaryBlue, unfocusedBorderColor = TvSurfaceVariant, focusedLabelColor = TvSecondaryBlue, unfocusedLabelColor = TvTextSecondary, focusedTextColor = TvTextPrimary, unfocusedTextColor = TvTextPrimary)
                    )
                    OutlinedTextField(
                        value = confirmPinInput,
                        onValueChange = { if (it.length <= 4 && it.all { c -> c.isDigit() }) confirmPinInput = it },
                        label = { Text("Confirmar Novo PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = TvSecondaryBlue, unfocusedBorderColor = TvSurfaceVariant, focusedLabelColor = TvSecondaryBlue, unfocusedLabelColor = TvTextSecondary, focusedTextColor = TvTextPrimary, unfocusedTextColor = TvTextPrimary)
                    )

                    if (errorMessage != null) {
                        Text(text = errorMessage!!, color = StatusErrorText, fontSize = 12.sp)
                    }
                    if (successMessage != null) {
                        Text(text = successMessage!!, color = TvSecondaryBlue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = {
                                errorMessage = null
                                successMessage = null
                                if (oldPinInput.length != 4 || pinInput.length != 4) {
                                    errorMessage = "Os PINs devem conter exatamente 4 dígitos."
                                    return@Button
                                }
                                if (pinInput != confirmPinInput) {
                                    errorMessage = "O novo PIN e a confirmação não coincidem."
                                    return@Button
                                }
                                val res = onChangeParentalPin(oldPinInput, pinInput)
                                when (res) {
                                    is ParentalVerificationResult.Success -> {
                                        successMessage = "PIN alterado com sucesso!"
                                        oldPinInput = ""
                                        pinInput = ""
                                        confirmPinInput = ""
                                        mode = "MANAGE"
                                    }
                                    is ParentalVerificationResult.Incorrect -> {
                                        errorMessage = "PIN atual incorreto. Restam ${res.attemptsRemaining} tentativas."
                                    }
                                    is ParentalVerificationResult.LockedOut -> {
                                        errorMessage = "Bloqueado temporariamente. Tente em ${res.remainingSeconds}s."
                                    }
                                    else -> {
                                        errorMessage = "Falha ao alterar o PIN."
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = TvSecondaryBlue),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Salvar Novo PIN")
                        }
                        OutlinedButton(
                            onClick = { mode = "MANAGE" },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TvTextSecondary),
                            border = BorderStroke(1.dp, TvSurfaceVariant),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Cancelar")
                        }
                    }
                } else if (mode == "TEST") {
                    Text(text = "Teste a verificação informando seu PIN parental.", color = TvTextSecondary, fontSize = 13.sp)
                    OutlinedTextField(
                        value = testPinInput,
                        onValueChange = { if (it.length <= 4 && it.all { c -> c.isDigit() }) testPinInput = it },
                        label = { Text("Digite o PIN para testar") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = TvSecondaryBlue, unfocusedBorderColor = TvSurfaceVariant, focusedLabelColor = TvSecondaryBlue, unfocusedLabelColor = TvTextSecondary, focusedTextColor = TvTextPrimary, unfocusedTextColor = TvTextPrimary)
                    )

                    if (errorMessage != null) {
                        Text(text = errorMessage!!, color = StatusErrorText, fontSize = 12.sp)
                    }
                    if (successMessage != null) {
                        Text(text = successMessage!!, color = TvSecondaryBlue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = {
                                errorMessage = null
                                successMessage = null
                                if (testPinInput.length != 4) {
                                    errorMessage = "O PIN deve conter exatamente 4 dígitos."
                                    return@Button
                                }
                                val res = onVerifyParentalPin(testPinInput)
                                when (res) {
                                    is ParentalVerificationResult.Success -> {
                                        successMessage = "PIN verificado com sucesso!"
                                    }
                                    is ParentalVerificationResult.Incorrect -> {
                                        errorMessage = "PIN incorreto. Restam ${res.attemptsRemaining} tentativas."
                                    }
                                    is ParentalVerificationResult.LockedOut -> {
                                        errorMessage = "Sistema bloqueado temporariamente. Aguarde ${res.remainingSeconds}s."
                                    }
                                    else -> {
                                        errorMessage = "PIN incorreto."
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = TvSecondaryBlue),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Verificar PIN")
                        }
                        OutlinedButton(
                            onClick = { mode = "MANAGE" },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TvTextSecondary),
                            border = BorderStroke(1.dp, TvSurfaceVariant),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Voltar")
                        }
                    }
                } else {
                    val listId = uiState.selectedListId ?: ""

                    CategoryProtectionSection(
                        title = "📺 TV ao Vivo — Categorias",
                        categories = uiState.liveCategories,
                        contentType = "live",
                        listId = listId,
                        protectedKeys = uiState.protectedContentKeys,
                        onToggle = onToggleProtectedContentKey
                    )

                    CategoryProtectionSection(
                        title = "🎬 Filmes (VOD) — Categorias",
                        categories = uiState.vodCategories,
                        contentType = "vod",
                        listId = listId,
                        protectedKeys = uiState.protectedContentKeys,
                        onToggle = onToggleProtectedContentKey
                    )

                    CategoryProtectionSection(
                        title = "📺 Séries — Categorias",
                        categories = uiState.seriesCategories,
                        contentType = "series",
                        listId = listId,
                        protectedKeys = uiState.protectedContentKeys,
                        onToggle = onToggleProtectedContentKey
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryProtectionSection(
    title: String,
    categories: List<XtreamCategorySummary>,
    contentType: String,
    listId: String,
    protectedKeys: List<String>,
    onToggle: (String) -> Unit
) {
    Surface(
        color = TvSurface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, TvSurfaceVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = title, color = TvTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            if (categories.isEmpty()) {
                Text(text = "Nenhuma categoria carregada para esta seção. Acesse a seção correspondente para carregar as categorias.", color = TvTextSecondary, fontSize = 12.sp)
            } else {
                categories.forEach { cat ->
                    val key = "$listId:$contentType:category:${cat.id}"
                    val isProtected = protectedKeys.contains(key) || protectedKeys.contains(cat.id) || protectedKeys.contains("$contentType:${cat.id}")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggle(key) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = cat.name, color = if (isProtected) TvSecondaryBlue else TvTextPrimary, fontSize = 13.sp)
                        Checkbox(
                            checked = isProtected,
                            onCheckedChange = { onToggle(key) },
                            colors = CheckboxDefaults.colors(checkedColor = TvSecondaryBlue)
                        )
                    }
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
                    imageVector = Icons.Default.Build,
                    contentDescription = null,
                    tint = TvSecondaryBlue,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Diagnóstico e Manutenção do Sistema",
                    color = TvTextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = "Informações de manutenção e estado do sistema.",
                color = TvTextSecondary,
                fontSize = 13.sp
            )
        }
    }
}

@Composable
private fun AboutAppContent(
    modifier: Modifier = Modifier
) {
    Surface(
        color = TvCardBackground,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, TvSurfaceVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Cabeçalho com Logo do LCPlayer
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Image(
                    painter = painterResource("lc_player_logo.png"),
                    contentDescription = "LC Player Logo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.width(180.dp).height(56.dp)
                )
                Surface(
                    color = TvSurfaceVariant,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "LC Player • Windows",
                        color = TvSecondaryBlue,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            HorizontalDivider(color = TvSurfaceVariant, thickness = 1.dp)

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

            HorizontalDivider(color = TvSurfaceVariant, thickness = 1.dp)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Agradecimentos e Licenciamento",
                    color = TvTextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Agradecemos à Caprica Software Limited pela gentil doação da licença VLCJ utilizada no LCPlayer para Windows.",
                    color = TvTextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Normal,
                    lineHeight = 18.sp
                )
            }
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

@Composable
internal fun ParentalPlaybackPromptDialog(
    onVerifyPin: (String) -> ParentalVerificationResult,
    onCancel: () -> Unit
) {
    var pinInput by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    androidx.compose.ui.window.Dialog(onCloseRequest = onCancel) {
        Surface(
            color = TvCardBackground,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, TvFocusBorder),
            modifier = Modifier.width(360.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = TvSecondaryBlue,
                    modifier = Modifier.size(36.dp)
                )

                Text(
                    text = "Conteúdo Protegido",
                    color = TvTextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = "Digite o PIN parental para acessar este conteúdo.",
                    color = TvTextSecondary,
                    fontSize = 13.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )

                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { if (it.length <= 4 && it.all { c -> c.isDigit() }) pinInput = it },
                    label = { Text("PIN (4 dígitos)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = TvSecondaryBlue,
                        unfocusedBorderColor = TvSurfaceVariant,
                        focusedLabelColor = TvSecondaryBlue,
                        unfocusedLabelColor = TvTextSecondary,
                        focusedTextColor = TvTextPrimary,
                        unfocusedTextColor = TvTextPrimary
                    )
                )

                if (errorMessage != null) {
                    Text(text = errorMessage!!, color = StatusErrorText, fontSize = 12.sp)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onCancel,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TvTextSecondary)
                    ) {
                        Text("Cancelar")
                    }

                    Button(
                        onClick = {
                            errorMessage = null
                            if (pinInput.length != 4) {
                                errorMessage = "O PIN deve conter 4 dígitos."
                                return@Button
                            }
                            val res = onVerifyPin(pinInput)
                            when (res) {
                                is ParentalVerificationResult.Success -> {}
                                is ParentalVerificationResult.Incorrect -> {
                                    errorMessage = "PIN incorreto. Restam ${res.attemptsRemaining} tentativas."
                                }
                                is ParentalVerificationResult.LockedOut -> {
                                    errorMessage = "Bloqueado temporariamente. Tente em ${res.remainingSeconds}s."
                                }
                                else -> {
                                    errorMessage = "PIN incorreto."
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = TvSecondaryBlue)
                    ) {
                        Text("Desbloquear", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
