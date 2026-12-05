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

class VodFavoritesTest {

    private lateinit var tempDir: File
    private lateinit var mockWebServer: MockWebServer
    private lateinit var identityStorage: WindowsIdentityStorage
    private lateinit var favoritesStorage: WindowsFavoritesStorage
    private lateinit var repository: WindowsDeviceRepository
    private lateinit var viewModel: ActivationViewModel

    private fun setupValidSession(listId: String = "vod_list_1", parentalEnabled: Boolean = false, protectedKeys: List<String> = emptyList()) {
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
                    {"id": "vod_list_2", "title": "Lista 2", "sourceName": "Servidor Teste", "status": "active"}
                ]
            }
        """))

        viewModel.initialize()
        assertEquals(listId, viewModel.uiState.value.selectedListId)
    }

    @BeforeTest
    fun setUp() {
        tempDir = File(System.getProperty("java.io.tmpdir"), "lcplayer_vod_fav_test_${System.nanoTime()}")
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
    fun testAddAndRemoveVodFavoriteInValidSession() {
        runBlocking {
            setupValidSession("vod_list_1")

            viewModel.toggleFavoriteVod("movie_101")

            val favs = repository.getFavoritesForList("vod_list_1")
            assertEquals(1, favs.size)
            assertEquals(FavoriteContentType.VOD, favs[0].contentType)
            assertEquals("movie_101", favs[0].contentId)

            viewModel.toggleFavoriteVod("movie_101")
            val favsAfterRemove = repository.getFavoritesForList("vod_list_1")
            assertTrue(favsAfterRemove.isEmpty())
        }
    }

    @Test
    fun testNoOperationWhenNoActiveListSelected() {
        runBlocking {
            // Sem sessão válida nem lista selecionada (selectedListId é null)
            viewModel.toggleFavoriteVod("movie_999")

            val favs = favoritesStorage.getAllFavorites()
            assertTrue(favs.isEmpty())
        }
    }

    @Test
    fun testPersistenceAfterStorageRecreation() {
        runBlocking {
            val listId = "vod_list_persist"
            val storage = WindowsFavoritesStorage(tempDir)
            storage.addFavorite(listId, FavoriteContentType.VOD, "m_500")

            val newStorage = WindowsFavoritesStorage(tempDir)
            val loaded = newStorage.getFavoritesForListAndType(listId, FavoriteContentType.VOD)

            assertEquals(1, loaded.size)
            assertEquals("m_500", loaded[0].contentId)
        }
    }

    @Test
    fun testIsolationByListAndContentType() {
        runBlocking {
            val listA = "list_A"
            val listB = "list_B"

            repository.addFavorite(listA, FavoriteContentType.VOD, "content_1")
            repository.addFavorite(listA, FavoriteContentType.LIVE_TV, "content_1")
            repository.addFavorite(listB, FavoriteContentType.VOD, "content_1")

            val favsA = repository.getFavoritesForList(listA)
            assertEquals(2, favsA.size)

            val vodsA = favsA.filter { it.contentType == FavoriteContentType.VOD }
            assertEquals(1, vodsA.size)

            val vodsB = repository.getFavoritesForList(listB).filter { it.contentType == FavoriteContentType.VOD }
            assertEquals(1, vodsB.size)
        }
    }

    @Test
    fun testIdenticalIdsAcrossDifferentTypes() {
        runBlocking {
            val listId = "list_common"
            val sharedId = "common_id_99"

            repository.addFavorite(listId, FavoriteContentType.LIVE_TV, sharedId)
            repository.addFavorite(listId, FavoriteContentType.VOD, sharedId)
            repository.addFavorite(listId, FavoriteContentType.SERIES, sharedId)

            val allFavs = repository.getFavoritesForList(listId)
            assertEquals(3, allFavs.size)

            assertTrue(repository.isFavorite(listId, FavoriteContentType.LIVE_TV, sharedId))
            assertTrue(repository.isFavorite(listId, FavoriteContentType.VOD, sharedId))
            assertTrue(repository.isFavorite(listId, FavoriteContentType.SERIES, sharedId))

            repository.removeFavorite(listId, FavoriteContentType.VOD, sharedId)

            assertTrue(repository.isFavorite(listId, FavoriteContentType.LIVE_TV, sharedId))
            assertFalse(repository.isFavorite(listId, FavoriteContentType.VOD, sharedId))
            assertTrue(repository.isFavorite(listId, FavoriteContentType.SERIES, sharedId))
        }
    }

    @Test
    fun testSelectVirtualFavoritesWithoutFavoritesDoesNotTriggerFetch() {
        runBlocking {
            setupValidSession("list_empty_favs")

            viewModel.selectVodCategory("__VIRTUAL_FAVORITES__")

            assertEquals("__VIRTUAL_FAVORITES__", viewModel.uiState.value.selectedVodCategoryId)
            assertFalse(viewModel.uiState.value.isLoadingAllVodStreams)
        }
    }

    @Test
    fun testUnavailableContentInFavoritesIsHandledGracefully() {
        runBlocking {
            setupValidSession("list_unavailable")
            repository.addFavorite("list_unavailable", FavoriteContentType.VOD, "m_removed_999")

            viewModel.selectVodCategory("__VIRTUAL_FAVORITES__")

            val favsInStorage = repository.getFavoritesForList("list_unavailable")
            assertEquals(1, favsInStorage.size)
            assertEquals("m_removed_999", favsInStorage[0].contentId)
        }
    }

    @Test
    fun testListSwitchingDuringAsyncFavoriteOperationDoesNotOverwriteNewListState() {
        runBlocking {
            setupValidSession("vod_list_1")

            repository.addFavorite("vod_list_1", FavoriteContentType.VOD, "m_1")
            repository.addFavorite("vod_list_2", FavoriteContentType.VOD, "m_2")

            viewModel.selectListAndOpenHome("vod_list_2")
            viewModel.toggleFavoriteVod("m_extra_2")

            val stateList = viewModel.uiState.value.selectedListId
            assertEquals("vod_list_2", stateList)
            assertTrue(viewModel.uiState.value.favoritesList.all { it.listId == "vod_list_2" })
        }
    }

    @Test
    fun testSerializedConcurrencyWithMutex() {
        runBlocking {
            setupValidSession("rapid_list")

            val scope = CoroutineScope(Dispatchers.Unconfined)
            val jobs = listOf(
                scope.async { viewModel.toggleFavoriteVod("movie_rapid") },
                scope.async { viewModel.toggleFavoriteVod("movie_rapid") },
                scope.async { viewModel.toggleFavoriteVod("movie_rapid") }
            )
            jobs.awaitAll()

            val favs = repository.getFavoritesForList("rapid_list").filter { it.contentType == FavoriteContentType.VOD }
            assertEquals(1, favs.size)
            assertEquals("movie_rapid", favs[0].contentId)
        }
    }

    @Test
    fun testParentalControlFiltersProtectedAndUnknownMovieInVirtualFavorites() {
        runBlocking {
            setupValidSession("parental_list", parentalEnabled = true, protectedKeys = listOf("parental_list:vod:category:cat_adult"))

            repository.addFavorite("parental_list", FavoriteContentType.VOD, "m_adult_1")
            repository.addFavorite("parental_list", FavoriteContentType.VOD, "m_safe_1")
            repository.addFavorite("parental_list", FavoriteContentType.VOD, "m_unknown_1")

            assertTrue(viewModel.uiState.value.parentalControlEnabled)
            assertFalse(viewModel.uiState.value.isContentUnlocked)

            // Categoria adulta explícita -> protegida
            assertTrue(viewModel.uiState.value.isProtected("vod", "cat_adult", "m_adult_1"))
            // Categoria livre explícita -> não protegida
            assertFalse(viewModel.uiState.value.isProtected("vod", "cat_free", "m_safe_1"))
            // Categoria desconhecida (nula ou vazia) quando há chaves protegidas ativas -> protegida de forma conservadora
            assertTrue(viewModel.uiState.value.isProtected("vod", null, "m_unknown_1"))
            assertTrue(viewModel.uiState.value.isProtected("vod", "", "m_unknown_1"))
        }
    }

    @Test
    fun testEvaluationModeMemoryIsolation() {
        val favStorageMemory = WindowsFavoritesStorage.inMemory()
        val listId = "eval_list"

        favStorageMemory.addFavorite(listId, FavoriteContentType.VOD, "eval_m1")
        val favs = favStorageMemory.getFavoritesForList(listId)
        assertEquals(1, favs.size)
        assertEquals("eval_m1", favs[0].contentId)

        favStorageMemory.closeMemorySession()
    }
}
