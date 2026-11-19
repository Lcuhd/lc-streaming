package com.lcplayer.windows.identity

import com.lcplayer.windows.model.FavoriteContentType
import java.io.File
import kotlin.test.*

class WindowsFavoritesStorageTest {

    private lateinit var tempDir: File
    private lateinit var storage: WindowsFavoritesStorage

    @BeforeTest
    fun setUp() {
        tempDir = File(System.getProperty("java.io.tmpdir"), "lcplayer_favorites_${System.nanoTime()}")
        tempDir.mkdirs()
        tempDir.deleteOnExit()
        storage = WindowsFavoritesStorage(tempDir)
    }

    @AfterTest
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun testAddAndRetrieveFavorites() {
        storage.addFavorite("list1", FavoriteContentType.LIVE_TV, "ch_101")
        storage.addFavorite("list1", FavoriteContentType.VOD, "movie_202")
        storage.addFavorite("list1", FavoriteContentType.SERIES, "series_303")

        val list1Favorites = storage.getFavoritesForList("list1")
        assertEquals(3, list1Favorites.size)

        val vodFavorites = storage.getFavoritesForListAndType("list1", FavoriteContentType.VOD)
        assertEquals(1, vodFavorites.size)
        assertEquals("movie_202", vodFavorites[0].contentId)

        assertTrue(storage.isFavorite("list1", FavoriteContentType.LIVE_TV, "ch_101"))
        assertFalse(storage.isFavorite("list1", FavoriteContentType.LIVE_TV, "ch_999"))
    }

    @Test
    fun testDuplicationPrevention() {
        storage.addFavorite("list1", FavoriteContentType.VOD, "movie_100")
        storage.addFavorite("list1", FavoriteContentType.VOD, "movie_100") // duplicate add

        val favorites = storage.getFavoritesForList("list1")
        assertEquals(1, favorites.size)
    }

    @Test
    fun testRemovalOfFavorite() {
        storage.addFavorite("list1", FavoriteContentType.LIVE_TV, "ch_1")
        assertTrue(storage.isFavorite("list1", FavoriteContentType.LIVE_TV, "ch_1"))

        val removed = storage.removeFavorite("list1", FavoriteContentType.LIVE_TV, "ch_1")
        assertTrue(removed)
        assertFalse(storage.isFavorite("list1", FavoriteContentType.LIVE_TV, "ch_1"))

        // Removing non-existent returns false
        assertFalse(storage.removeFavorite("list1", FavoriteContentType.LIVE_TV, "ch_999"))
    }

    @Test
    fun testListIsolation() {
        storage.addFavorite("list1", FavoriteContentType.VOD, "movie_abc")
        storage.addFavorite("list2", FavoriteContentType.VOD, "movie_abc") // Same contentId, different listId

        val list1Favs = storage.getFavoritesForList("list1")
        val list2Favs = storage.getFavoritesForList("list2")

        assertEquals(1, list1Favs.size)
        assertEquals("list1", list1Favs[0].listId)

        assertEquals(1, list2Favs.size)
        assertEquals("list2", list2Favs[0].listId)
    }

    @Test
    fun testCorruptedFileHandling() {
        val favoritesFile = File(tempDir, "favorites.json")
        favoritesFile.writeText("   ") // blank content

        assertFailsWith<FavoritesCorruptedException> {
            storage.getFavoritesForList("list1")
        }

        // Invalid JSON
        favoritesFile.writeText("{ invalid json }")
        assertFailsWith<FavoritesCorruptedException> {
            storage.getFavoritesForList("list1")
        }
    }

    @Test
    fun testPersistenceAfterRestart() {
        storage.addFavorite("list_pers", FavoriteContentType.SERIES, "series_99")

        val restartedStorage = WindowsFavoritesStorage(tempDir)
        assertTrue(restartedStorage.isFavorite("list_pers", FavoriteContentType.SERIES, "series_99"))
    }
}
