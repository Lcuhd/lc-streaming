package com.lcplayer.windows

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import com.lcplayer.windows.identity.WindowsIdentityStorage
import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.network.WindowsLcAdminApiClient
import com.lcplayer.windows.repository.WindowsDeviceRepository
import com.lcplayer.windows.ui.ActivationScreen
import com.lcplayer.windows.ui.ActivationUiState
import com.lcplayer.windows.ui.ActivationViewModel
import com.lcplayer.windows.ui.DeviceListsScreen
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
            MainAppContent(
                uiState = uiState,
                onCheckStatusOnline = { viewModel.checkStatusOnline() },
                onRetryLoad = { viewModel.initialize() },
                onSelectList = { listId -> viewModel.selectList(listId) }
            )
        }
    }
}

@Composable
private fun MainAppContent(
    uiState: ActivationUiState,
    onCheckStatusOnline: () -> Unit,
    onRetryLoad: () -> Unit,
    onSelectList: (String) -> Unit
) {
    // Permite entrada na tela Minhas Listas quando o dispositivo for ativado online (ACTIVE)
    val isDeviceActiveOnline = uiState.isOnlineConfirmed &&
            uiState.credentials?.status == ActivationStatus.ACTIVE

    if (isDeviceActiveOnline) {
        DeviceListsScreen(
            uiState = uiState,
            onSelectList = onSelectList,
            onRefreshLists = onCheckStatusOnline
        )
    } else {
        ActivationScreen(
            uiState = uiState,
            onCheckStatusOnline = onCheckStatusOnline,
            onRetryLoad = onRetryLoad
        )
    }
}
