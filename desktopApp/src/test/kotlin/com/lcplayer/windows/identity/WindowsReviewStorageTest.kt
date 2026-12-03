package com.lcplayer.windows.identity

import com.lcplayer.windows.model.*
import java.io.File
import java.nio.file.Files
import kotlin.test.*

class WindowsReviewStorageTest {
    private fun <T> withDirectory(block: (File) -> T): T {
        val directory = Files.createTempDirectory("lc-review-storage-test-").toFile()
        return try { block(directory) } finally { directory.deleteRecursively() }
    }

    private fun snapshot(directory: File): Map<String, List<Byte>> =
        directory.walkTopDown().filter { it.isFile }.associate {
            it.relativeTo(directory).invariantSeparatorsPath to it.readBytes().toList()
        }

    @Test fun identityIsolatedAndClosedWithoutDiskWrites() = withDirectory { directory ->
        val normal = WindowsIdentityStorage(directory)
        val original = normal.getOrInitializeCredentials()
        normal.savePrimaryListId("normal-list")
        val before = snapshot(directory)
        val review = WindowsIdentityStorage.inMemory(original.copy(primaryListId = null), directory)
        assertNull(review.getPrimaryListId())
        review.updateStatus(ActivationStatus.ACTIVE)
        review.savePrimaryListId("review-list")
        review.saveTimeFormat(!original.is24HourFormat)
        assertEquals(ActivationStatus.ACTIVE, review.getOrInitializeCredentials().status)
        assertEquals("review-list", review.getPrimaryListId())
        assertEquals(!original.is24HourFormat, review.is24HourFormat())
        review.closeMemorySession()
        review.closeMemorySession()
        assertFailsWith<IllegalStateException> { review.getOrInitializeCredentials() }
        assertEquals(before, snapshot(directory))
        assertEquals("normal-list", normal.getPrimaryListId())
        assertEquals(original.status, normal.getOrInitializeCredentials().status)
    }

    @Test fun favoritesAreIsolatedEvenWithTheSameListAndContentIds() = withDirectory { directory ->
        val normal = WindowsFavoritesStorage(directory)
        normal.addFavorite("same", FavoriteContentType.VOD, "normal")
        val before = snapshot(directory)
        val review = WindowsFavoritesStorage.inMemory(directory)
        assertTrue(review.getFavoritesForList("same").isEmpty())
        review.addFavorite("same", FavoriteContentType.VOD, "review")
        assertTrue(review.isFavorite("same", FavoriteContentType.VOD, "review"))
        assertFalse(review.removeFavorite("same", FavoriteContentType.VOD, "normal"))
        review.closeMemorySession()
        assertFailsWith<IllegalStateException> { review.getAllFavorites() }
        assertEquals(before, snapshot(directory))
        assertEquals(listOf("normal"), normal.getFavoritesForList("same").map { it.contentId })
    }

    @Test fun progressIsIsolatedEvenWithTheSameListAndContentIds() = withDirectory { directory ->
        val normal = WindowsContentProgressStorage(directory)
        normal.saveProgress("same", ProgressContentType.VOD, "movie", positionMs = 1000, durationMs = 10000)
        val before = snapshot(directory)
        val review = WindowsContentProgressStorage.inMemory(directory)
        assertTrue(review.getProgressForList("same").isEmpty())
        review.saveProgress("same", ProgressContentType.VOD, "movie", positionMs = 5000, durationMs = 10000)
        assertEquals(5000L, review.getProgressForList("same").single().positionMs)
        review.closeMemorySession()
        assertFailsWith<IllegalStateException> { review.getProgressForList("same") }
        assertEquals(before, snapshot(directory))
        assertEquals(1000L, normal.getProgressForList("same").single().positionMs)
    }

    @Test fun memoryOnlyStorageDoesNotCreateDirectoriesOrLockFiles() = withDirectory { directory ->
        val missing = File(directory, "must-not-exist")
        val identity = WindowsIdentityStorage.inMemory(DeviceCredentials("AA:BB:CC:DD:EE:FF", "123456"), missing)
        val favorites = WindowsFavoritesStorage.inMemory(missing)
        val progress = WindowsContentProgressStorage.inMemory(missing)
        identity.saveAutoPlayNextEpisode(false)
        favorites.addFavorite("list", FavoriteContentType.LIVE_TV, "channel")
        progress.saveProgress("list", ProgressContentType.SERIES, "series", "episode", 2000, 10000)
        identity.closeMemorySession()
        favorites.closeMemorySession()
        progress.closeMemorySession()
        assertFalse(missing.exists())
    }
}
