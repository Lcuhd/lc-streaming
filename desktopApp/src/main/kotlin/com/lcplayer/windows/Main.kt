package com.lcplayer.windows

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import com.lcplayer.windows.identity.WindowsIdentityStorage
import com.lcplayer.windows.network.WindowsLcAdminApiClient
import com.lcplayer.windows.repository.WindowsDeviceRepository
import com.lcplayer.windows.ui.ActivationScreen
import com.lcplayer.windows.ui.ActivationViewModel
import com.lcplayer.windows.ui.theme.LCPlayerTheme

fun main() = application {
    val repository = remember {
        val identityStorage = WindowsIdentityStorage()
        val apiClient = WindowsLcAdminApiClient()
        WindowsDeviceRepository(identityStorage, apiClient)
    }

    val viewModel = remember { ActivationViewModel(repository) }
    remember { viewModel.initialize() }

    val uiState by viewModel.uiState.collectAsState()

    Window(
        onCloseRequest = ::exitApplication,
        title = "LC Player",
        state = WindowState(size = DpSize(1280.dp, 720.dp))
    ) {
        LCPlayerTheme {
            ActivationScreen(
                uiState = uiState,
                onCheckStatusOnline = { viewModel.checkStatusOnline() },
                onRetryLoad = { viewModel.initialize() }
            )
        }
    }
}
