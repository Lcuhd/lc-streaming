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
import com.lcplayer.windows.ui.HomeScreen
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
                onSelectListAndOpenHome = { listId -> viewModel.selectListAndOpenHome(listId) },
                onTogglePrimaryList = { listId -> viewModel.togglePrimaryList(listId) },
                onReturnToListsFromHome = { viewModel.returnToListsFromHome() }
            )
        }
    }
}

@Composable
private fun MainAppContent(
    uiState: ActivationUiState,
    onCheckStatusOnline: () -> Unit,
    onRetryLoad: () -> Unit,
    onSelectListAndOpenHome: (String) -> Unit,
    onTogglePrimaryList: (String) -> Unit,
    onReturnToListsFromHome: () -> Unit
) {
    // Permite entrada na navegação quando o dispositivo for ativado online (ACTIVE)
    val isDeviceActiveOnline = uiState.isOnlineConfirmed &&
            uiState.credentials?.status == ActivationStatus.ACTIVE

    if (isDeviceActiveOnline) {
        if (uiState.isHomeActive) {
            HomeScreen(
                uiState = uiState,
                onReturnToLists = onReturnToListsFromHome,
                onRefreshLists = onCheckStatusOnline
            )
        } else {
            DeviceListsScreen(
                uiState = uiState,
                onSelectList = onSelectListAndOpenHome,
                onTogglePrimaryList = onTogglePrimaryList,
                onRefreshLists = onCheckStatusOnline
            )
        }
    } else {
        ActivationScreen(
            uiState = uiState,
            onCheckStatusOnline = onCheckStatusOnline,
            onRetryLoad = onRetryLoad
        )
    }
}
