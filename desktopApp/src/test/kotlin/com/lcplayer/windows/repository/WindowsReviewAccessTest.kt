package com.lcplayer.windows.repository

import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.model.DeviceListModel
import com.lcplayer.windows.model.ListStatus
import com.lcplayer.windows.network.WindowsLcAdminListsResponse
import com.lcplayer.windows.network.WindowsLcAdminResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class WindowsReviewAccessTest {
    private fun status(value: ActivationStatus = ActivationStatus.ACTIVE) =
        WindowsLcAdminResponse.Success(200, value.name, value, "ok")
    private fun list(id: String, state: ListStatus = ListStatus.ACTIVE) =
        DeviceListModel(id, "Lista $id", "Fonte", "https://example.invalid", "test-user", "test-secret", state)
    private fun lists(vararg items: DeviceListModel, state: ActivationStatus = ActivationStatus.ACTIVE) =
        WindowsLcAdminListsResponse.Success(200, state.name, state, items.toList(), "ok")

    @Test fun blankCredentialsNeverCallServer() = runBlocking {
        val auth = WindowsReviewAuthenticator({ _, _ -> error("unexpected status call") }, { _, _ -> error("unexpected lists call") })
        // Assertion also distinguishes rejected validation from a caught error.
        val result = assertIs<WindowsReviewAccessResult.Rejected>(auth.authenticate(" ", "secret"))
        assertEquals("Informe Device ID e KEY.", result.displayMessage)
    }

    @Test fun inactiveDeviceNeverFetchesLists() = runBlocking {
        var listCalls = 0
        val auth = WindowsReviewAuthenticator({ _, _ -> status(ActivationStatus.BLOCKED) }, { _, _ -> listCalls++; lists(list("a")) })
        assertIs<WindowsReviewAccessResult.Rejected>(auth.authenticate("id", "key"))
        assertEquals(0, listCalls)
    }

    @Test fun rejectsRevokedDeviceAndMissingLists() = runBlocking {
        val revoked = WindowsReviewAuthenticator({ _, _ -> status() }, { _, _ -> lists(list("a"), state = ActivationStatus.EXPIRED) })
        assertIs<WindowsReviewAccessResult.Rejected>(revoked.authenticate("id", "key"))
        val empty = WindowsReviewAuthenticator({ _, _ -> status() }, { _, _ -> lists(list("a", ListStatus.BLOCKED), list("b").copy(password = "")) })
        assertIs<WindowsReviewAccessResult.Rejected>(empty.authenticate("id", "key"))
        Unit
    }

    @Test fun onlyAuthorizedListsAreAvailableAndClosingClearsThem() = runBlocking {
        val auth = WindowsReviewAuthenticator({ id, key ->
            assertEquals("review-id", id); assertEquals("review-key", key); status()
        }, { id, key ->
            assertEquals("review-id", id); assertEquals("review-key", key)
            lists(list("a"), list("b", ListStatus.EXPIRED), list("c").copy(dns = ""), list("d"), list("d", ListStatus.BLOCKED))
        })
        val session = assertIs<WindowsReviewAccessResult.Granted>(auth.authenticate(" review-id ", " review-key ")).session
        assertEquals(listOf("a"), session.listSummaries().map { it.id })
        assertNotNull(session.authorizedList("a"))
        assertNull(session.authorizedList("b"))
        assertNull(session.authorizedList("d"))
        assertFalse(session.listSummaries().toString().contains("test-secret"))
        session.close()
        session.close()
        assertTrue(session.listSummaries().isEmpty())
        assertNull(session.authorizedList("a"))
    }

    @Test fun failedAuthenticationDoesNotExposeTechnicalDetails() = runBlocking {
        val auth = WindowsReviewAuthenticator({ _, _ -> throw IllegalStateException("private-key") }, { _, _ -> lists() })
        val result = assertIs<WindowsReviewAccessResult.Rejected>(auth.authenticate("id", "private-key"))
        assertFalse(result.displayMessage.contains("private-key"))
    }

    @Test fun cancellationPropagates() = runBlocking {
        val auth = WindowsReviewAuthenticator({ _, _ -> throw CancellationException("cancelled") }, { _, _ -> lists() })
        assertFailsWith<CancellationException> { auth.authenticate("id", "key") }
        Unit
    }
}
