package com.lcplayer.windows.repository

internal sealed class WindowsReviewRepositoryResult {
    class Granted(val repository: WindowsDeviceRepository) : WindowsReviewRepositoryResult()
    data class Rejected(val displayMessage: String) : WindowsReviewRepositoryResult()
    object PinRequired : WindowsReviewRepositoryResult()
}
