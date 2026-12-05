package com.lcplayer.windows.ui

import com.lcplayer.windows.identity.WindowsFavoritesStorage
import com.lcplayer.windows.identity.WindowsIdentityStorage
import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.model.FavoriteContentType
import com.lcplayer.windows.network.WindowsLcAdminApiClient
import com.lcplayer.windows.repository.WindowsDeviceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SeriesFavoritesTest {

    private lateinit var tempDir: File
    private lateinit var mockWebServer: MockWebServer
    private lateinit var identityStorage: WindowsIdentityStorage
    private lateinit var favoritesStorage: WindowsFavoritesStorage
    private lateinit var repository: WindowsDeviceRepository
    private lateinit var viewModel: ActivationViewModel

    private fun setupValidSession(listId: String = "series_list_1", parentalEnabled: Boolean = false, protectedKeys: List<String> = emptyList()) {
        identityStorage.getOrInitializeCredentials()
        identityStorage.updateStatus(ActivationStatus.ACTIVE)
        identityStorage.savePrimaryListId(listId)
        if (parentalEnabled) {
            identityStorage.saveParentalControlEnabled(true)
            identityStorage.saveProtectedContentKeys(protectedKeys)
        }

        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody("""{"status": "active"}"""))
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody("""
            {
                "status": "active",
                "lists": [
                    {"id": "$listId", "title": "Lista $listId", "sourceName": "Servidor Teste", "status": "active"},
                    {"id": "series_list_2", "title": "Lista 2", "sourceName": "Servidor Teste", "status": "active"}
                ]
            }
        """))

        viewModel.initialize()
        assertEquals(listId, viewModel.uiState.value.selectedListId)
    }

    @BeforeTest
    fun setUp() {
        tempDir = File(System.getProperty("java.io.tmpdir"), "lcplayer_series_fav_test_${System.nanoTime()}")
        tempDir.mkdirs()
        tempDir.deleteOnExit()

        mockWebServer = MockWebServer()
        mockWebServer.start()
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        identityStorage = WindowsIdentityStorage(tempDir)
        favoritesStorage = WindowsFavoritesStorage(tempDir)
        val apiClient = WindowsLcAdminApiClient(baseUrl = serverUrl)
        repository = WindowsDeviceRepository(
            identityStorage = identityStorage,
            favoritesStorage = favoritesStorage,
            apiClient = apiClient,
            ioDispatcher = Dispatchers.Unconfined
        )
        viewModel = ActivationViewModel(repository, scope = CoroutineScope(Dispatchers.Unconfined), ioDispatcher = Dispatchers.Unconfined)
    }

    @AfterTest
    fun tearDown() {
        mockWebServer.shutdown()
        tempDir.deleteRecursively()
    }

    @Test
    fun testAddAndRemoveEntireSeriesFavoriteInValidSession() {
        runBlocking {
            setupValidSession("series_list_1")

            viewModel.toggleFavoriteSeries("series_999")

            val favs = repository.getFavoritesForList("series_list_1")
            assertEquals(1, favs.size)
            assertEquals(FavoriteContentType.SERIES, favs[0].contentType)
            assertEquals("series_999", favs[0].contentId)

            viewModel.toggleFavoriteSeries("series_999")
            val favsAfterRemove = repository.getFavoritesForList("series_list_1")
            assertTrue(favsAfterRemove.isEmpty())
        }
    }

    @Test
    fun testNoOperationWhenNoActiveListSelected() {
        runBlocking {
            // Sem sessão válida nem lista selecionada (selectedListId é null)
            viewModel.toggleFavoriteSeries("series_999")

            val favs = favoritesStorage.getAllFavorites()
            assertTrue(favs.isEmpty())
        }
    }

    @Test
    fun testPersistenceAfterStorageRecreation() {
        runBlocking {
            val listId = "series_list_persist"
            val storage = WindowsFavoritesStorage(tempDir)
            storage.addFavorite(listId, FavoriteContentType.SERIES, "s_777")

            val newStorage = WindowsFavoritesStorage(tempDir)
            val loaded = newStorage.getFavoritesForListAndType(listId, FavoriteContentType.SERIES)

            assertEquals(1, loaded.size)
            assertEquals("s_777", loaded[0].contentId)
        }
    }

    @Test
    fun testIsolationByListAndContentType() {
        runBlocking {
            val listA = "series_list_A"
            val listB = "series_list_B"

            repository.addFavorite(listA, FavoriteContentType.SERIES, "series_x")
            repository.addFavorite(listA, FavoriteContentType.VOD, "series_x")
            repository.addFavorite(listB, FavoriteContentType.SERIES, "series_x")

            val favsA = repository.getFavoritesForList(listA)
            assertEquals(2, favsA.size)

            val seriesA = favsA.filter { it.contentType == FavoriteContentType.SERIES }
            assertEquals(1, seriesA.size)

            val seriesB = repository.getFavoritesForList(listB).filter { it.contentType == FavoriteContentType.SERIES }
            assertEquals(1, seriesB.size)
        }
    }

    @Test
    fun testSelectVirtualFavoritesWithoutFavoritesDoesNotTriggerFetch() {
        runBlocking {
            setupValidSession("series_list_empty_favs")

            viewModel.selectSeriesCategory("__VIRTUAL_FAVORITES__")

            assertEquals("__VIRTUAL_FAVORITES__", viewModel.uiState.value.selectedSeriesCategoryId)
            assertFalse(viewModel.uiState.value.isLoadingAllSeriesStreams)
        }
    }

    @Test
    fun testUnavailableContentInSeriesFavoritesIsHandledGracefully() {
        runBlocking {
            setupValidSession("series_list_unavailable")
            repository.addFavorite("series_list_unavailable", FavoriteContentType.SERIES, "s_removed_888")

            viewModel.selectSeriesCategory("__VIRTUAL_FAVORITES__")

            val favsInStorage = repository.getFavoritesForList("series_list_unavailable")
            assertEquals(1, favsInStorage.size)
            assertEquals("s_removed_888", favsInStorage[0].contentId)
        }
    }

    @Test
    fun testListSwitchingDuringAsyncFavoriteOperationDoesNotOverwriteNewListState() {
        runBlocking {
            setupValidSession("series_list_1")

            repository.addFavorite("series_list_1", FavoriteContentType.SERIES, "s_1")
            repository.addFavorite("series_list_2", FavoriteContentType.SERIES, "s_2")

            viewModel.selectListAndOpenHome("series_list_2")
            viewModel.toggleFavoriteSeries("s_extra_2")

            val stateList = viewModel.uiState.value.selectedListId
            assertEquals("series_list_2", stateList)
            assertTrue(viewModel.uiState.value.favoritesList.all { it.listId == "series_list_2" })
        }
    }

    @Test
    fun testSerializedConcurrencyWithMutex() {
        runBlocking {
            setupValidSession("rapid_clicks_series_list")

            val scope = CoroutineScope(Dispatchers.Unconfined)
            val jobs = listOf(
                scope.async { viewModel.toggleFavoriteSeries("series_rapid") },
                scope.async { viewModel.toggleFavoriteSeries("series_rapid") },
                scope.async { viewModel.toggleFavoriteSeries("series_rapid") }
            )
            jobs.awaitAll()

            val favs = repository.getFavoritesForList("rapid_clicks_series_list").filter { it.contentType == FavoriteContentType.SERIES }
            assertEquals(1, favs.size)
            assertEquals("series_rapid", favs[0].contentId)
        }
    }

    @Test
    fun testParentalControlFiltersProtectedAndUnknownSeriesInVirtualFavorites() {
        runBlocking {
            setupValidSession("parental_series_list", parentalEnabled = true, protectedKeys = listOf("parental_series_list:series:category:cat_adult_series"))

            repository.addFavorite("parental_series_list", FavoriteContentType.SERIES, "s_adult_1")
            repository.addFavorite("parental_series_list", FavoriteContentType.SERIES, "s_safe_1")
            repository.addFavorite("parental_series_list", FavoriteContentType.SERIES, "s_unknown_1")

            assertTrue(viewModel.uiState.value.parentalControlEnabled)
            assertFalse(viewModel.uiState.value.isContentUnlocked)

            // Categoria adulta explícita -> protegida
            assertTrue(viewModel.uiState.value.isProtected("series", "cat_adult_series", "s_adult_1"))
            // Categoria livre explícita -> não protegida
            assertFalse(viewModel.uiState.value.isProtected("series", "cat_free_series", "s_safe_1"))
            // Categoria desconhecida (nula ou vazia) quando há chaves protegidas ativas -> protegida de forma conservadora
            assertTrue(viewModel.uiState.value.isProtected("series", null, "s_unknown_1"))
            assertTrue(viewModel.uiState.value.isProtected("series", "", "s_unknown_1"))
        }
    }

    @Test
    fun testEvaluationModeMemoryIsolation() {
        val favStorageMemory = WindowsFavoritesStorage.inMemory()
        val listId = "eval_list_series"

        favStorageMemory.addFavorite(listId, FavoriteContentType.SERIES, "eval_s1")
        val favs = favStorageMemory.getFavoritesForList(listId)
        assertEquals(1, favs.size)
        assertEquals("eval_s1", favs[0].contentId)

        favStorageMemory.closeMemorySession()
    }
}
