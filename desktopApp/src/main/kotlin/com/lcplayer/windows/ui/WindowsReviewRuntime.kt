package com.lcplayer.windows.ui

import com.lcplayer.windows.repository.WindowsDeviceRepository
import com.lcplayer.windows.repository.WindowsReviewRepositoryResult

/** A UI deve manter a instancia normal separada e descartar esta ao encerrar. */
internal sealed class WindowsReviewRuntimeResult {
    class Granted(val viewModel: ActivationViewModel) : WindowsReviewRuntimeResult()
    data class Rejected(val displayMessage: String) : WindowsReviewRuntimeResult()
    object PinRequired : WindowsReviewRuntimeResult()
}

internal suspend fun openWindowsReviewRuntime(
    normalRepository: WindowsDeviceRepository,
    deviceId: String,
    key: String,
    parentalPin: String? = null
): WindowsReviewRuntimeResult = when (val result = normalRepository.openReviewRepository(deviceId, key, parentalPin)) {
    is WindowsReviewRepositoryResult.Granted -> {
        val viewModel = ActivationViewModel(result.repository)
        try {
            viewModel.initializeReviewSession()
            WindowsReviewRuntimeResult.Granted(viewModel)
        } catch (e: Exception) {
            viewModel.closeReviewSession()
            if (e is kotlinx.coroutines.CancellationException) throw e
            WindowsReviewRuntimeResult.Rejected("Nao foi possivel iniciar a avaliacao.")
        }
    }
    is WindowsReviewRepositoryResult.Rejected -> WindowsReviewRuntimeResult.Rejected(result.displayMessage)
    WindowsReviewRepositoryResult.PinRequired -> WindowsReviewRuntimeResult.PinRequired
}
