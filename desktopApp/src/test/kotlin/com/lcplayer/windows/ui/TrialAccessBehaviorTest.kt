package com.lcplayer.windows.ui

import com.lcplayer.windows.repository.WindowsReviewAccessResult
import com.lcplayer.windows.repository.WindowsReviewAuthenticator
import com.lcplayer.windows.network.WindowsLcAdminResponse
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class TrialAccessBehaviorTest {

    @Test
    fun testAuthenticatorRejectsBlankCredentials() = runBlocking {
        val authenticator = WindowsReviewAuthenticator(
            checkStatus = { _, _ -> WindowsLcAdminResponse.Error(400, "Bad") },
            fetchLists = { _, _ -> com.lcplayer.windows.network.WindowsLcAdminListsResponse.Error(400, "Bad") }
        )

        val result = authenticator.authenticate("", "")
        assertTrue(result is WindowsReviewAccessResult.Rejected)
        assertEquals("Informe Device ID e KEY.", result.displayMessage)
    }
}
