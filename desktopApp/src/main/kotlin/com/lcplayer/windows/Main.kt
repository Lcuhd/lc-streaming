package com.lcplayer.windows

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import com.lcplayer.windows.identity.IdentityCorruptedException
import com.lcplayer.windows.identity.IdentityStorageException
import com.lcplayer.windows.identity.WindowsIdentityStorage
import com.lcplayer.windows.model.DeviceCredentials
import com.lcplayer.windows.ui.ActivationScreen
import com.lcplayer.windows.ui.theme.LCPlayerTheme

fun main() = application {
    val identityStorage = remember { WindowsIdentityStorage() }

    var credentials by remember { mutableStateOf<DeviceCredentials?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun loadIdentity() {
        try {
            errorMessage = null
            credentials = identityStorage.getOrInitializeCredentials()
        } catch (e: IdentityCorruptedException) {
            credentials = null
            errorMessage = "O arquivo de identidade salvo (%APPDATA%\\LCPlayer\\identity.json) está corrompido ou com formato inválido. Por razões de segurança, os dados existentes não foram sobrescritos."
        } catch (e: IdentityStorageException) {
            credentials = null
            errorMessage = "Falha de acesso ao armazenamento de identidade do sistema (%APPDATA%\\LCPlayer). Verifique as permissões da pasta."
        } catch (e: Exception) {
            credentials = null
            errorMessage = "Erro inesperado ao inicializar a identidade do dispositivo."
        }
    }

    remember { loadIdentity() }

    Window(
        onCloseRequest = ::exitApplication,
        title = "LC Player",
        state = WindowState(size = DpSize(1280.dp, 720.dp))
    ) {
        LCPlayerTheme {
            ActivationScreen(
                credentials = credentials,
                errorMessage = errorMessage,
                onRetryLoad = { loadIdentity() }
            )
        }
    }
}
