package com.lcplayer.windows.repository

import com.lcplayer.windows.identity.WindowsIdentityStorage
import com.lcplayer.windows.identity.WindowsContentProgressStorage
import com.lcplayer.windows.identity.WindowsFavoritesStorage
import com.lcplayer.windows.model.*
import com.lcplayer.windows.network.WindowsLcAdminListsResponse
import com.lcplayer.windows.network.WindowsLcAdminResponse
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.*

class WindowsReviewRepositoryTest {
    private fun authenticator(active: () -> Boolean = { true }) = WindowsReviewAuthenticator(
        { _, _ ->
            val status = if (active()) ActivationStatus.ACTIVE else ActivationStatus.WAITING_ACTIVATION
            WindowsLcAdminResponse.Success(200, status.name, status, "test")
        },
        { _, _ -> WindowsLcAdminListsResponse.Success(200, "active", ActivationStatus.ACTIVE,
            listOf(DeviceListModel("test-list", "Test", "Test", "https://example.invalid", "user", "secret")), "test") }
    )

    @Test fun separateRepositoryAndRevocation() = runBlocking {
        val dir = Files.createTempDirectory("lc-review-repo-").toFile()
        try {
            val storage = WindowsIdentityStorage(dir)
            val original = storage.getOrInitializeCredentials()
            val normal = WindowsDeviceRepository(identityStorage = storage,
                progressStorage = WindowsContentProgressStorage(dir), favoritesStorage = WindowsFavoritesStorage(dir))
            var active = true
            val auth = authenticator { active }
            val result = assertIs<WindowsReviewRepositoryResult.Granted>(normal.openReviewRepository("AA:BB:CC:DD:EE:FF", "123456", authenticator = auth))
            val review = result.repository
            try {
                assertNotSame(normal, review)
                assertEquals(original, normal.getDeviceCredentials())
                assertTrue(normal.getListSummaries().isEmpty())
                assertEquals("test-list", review.getListSummaries().single().id)
                assertEquals(ActivationStatus.ACTIVE, review.getDeviceCredentials().status)
                assertNotNull(review.getSeriesStreamPlaybackUrl("test-list", "1"))
                review.savePrimaryListId("test-list")
                review.addFavorite("test-list", FavoriteContentType.VOD, "1")
                assertTrue(normal.getFavoritesForList("test-list").isEmpty())
                assertEquals(original.primaryListId, normal.getPrimaryListId())
                active = false
                assertIs<DeviceCheckResult.Error>(review.checkDeviceStatusAndListsOnline())
                assertTrue(review.getListSummaries().isEmpty())
                assertNull(review.getVodStreamPlaybackUrl("test-list", "1"))
                assertEquals(original, normal.getDeviceCredentials())
            } finally { review.closeReviewRepository() }
            assertTrue(review.getListSummaries().isEmpty())
            assertIs<DeviceCheckResult.Error>(review.checkDeviceStatusAndListsOnline())
        } finally { dir.deleteRecursively() }
    }

    @Test fun parentalPinRequiredBeforeNetwork() = runBlocking {
        val dir = Files.createTempDirectory("lc-review-parental-").toFile()
        try {
            val storage = WindowsIdentityStorage(dir)
            val normal = WindowsDeviceRepository(identityStorage = storage,
                progressStorage = WindowsContentProgressStorage(dir), favoritesStorage = WindowsFavoritesStorage(dir))
            normal.setParentalPin("1234")
            normal.saveParentalControlEnabled(true)
            var calls = 0
            val auth = authenticator { calls++; true }
            assertIs<WindowsReviewRepositoryResult.PinRequired>(normal.openReviewRepository("AA:BB:CC:DD:EE:FF", "123456", authenticator = auth))
            assertIs<WindowsReviewRepositoryResult.Rejected>(normal.openReviewRepository("AA:BB:CC:DD:EE:FF", "123456", "0000", auth))
            assertEquals(0, calls)
            val review = assertIs<WindowsReviewRepositoryResult.Granted>(normal.openReviewRepository("AA:BB:CC:DD:EE:FF", "123456", "1234", auth)).repository
            try { assertTrue(review.getDeviceCredentials().parentalControlEnabled) }
            finally { review.closeReviewRepository() }
            assertTrue(normal.getDeviceCredentials().parentalControlEnabled)
        } finally { dir.deleteRecursively() }
    }
}
