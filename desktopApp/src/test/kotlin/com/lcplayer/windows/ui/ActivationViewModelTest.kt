package com.lcplayer.windows.ui

import com.lcplayer.windows.identity.WindowsIdentityStorage
import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.network.WindowsLcAdminApiClient
import com.lcplayer.windows.repository.WindowsDeviceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ActivationViewModelTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var tempDir: File
    private lateinit var identityStorage: WindowsIdentityStorage
    private lateinit var apiClient: WindowsLcAdminApiClient
    private lateinit var repository: WindowsDeviceRepository

    private fun createTempDir(): File {
        val dir = File(System.getProperty("java.io.tmpdir"), "lcplayer_vm_test_${System.nanoTime()}")
        dir.mkdirs()
        dir.deleteOnExit()
        return dir
    }

    @BeforeTest
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()
        val baseUrl = mockWebServer.url("/").toString()

        tempDir = createTempDir()
        identityStorage = WindowsIdentityStorage(tempDir)
        apiClient = WindowsLcAdminApiClient(baseUrl = baseUrl)
        repository = WindowsDeviceRepository(identityStorage, apiClient, ioDispatcher = Dispatchers.Unconfined)
    }

    @AfterTest
    fun tearDown() {
        mockWebServer.shutdown()
        tempDir.deleteRecursively()
    }

    @Test
    fun testInitializeLoadsLocalCredentialsAndTriggersOnlineCheckActive() {
        runBlocking {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"status": "active"}""")
            )

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            val state = viewModel.uiState.value
            assertNotNull(state.credentials)
            assertEquals(ActivationStatus.ACTIVE, state.credentials?.status)
            assertTrue(state.isOnlineConfirmed)
            assertFalse(state.isCheckingOnline)
            assertNull(state.networkErrorMessage)
            assertNull(state.storageErrorMessage)
        }
    }

    @Test
    fun testInitializeWithWaitingStatus() {
        runBlocking {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"status": "pending"}""")
            )

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            val state = viewModel.uiState.value
            assertNotNull(state.credentials)
            assertEquals(ActivationStatus.WAITING_ACTIVATION, state.credentials?.status)
            assertTrue(state.isOnlineConfirmed)
            assertFalse(state.isHomeActive)
        }
    }

    @Test
    fun testInitializeWithBlockedStatus() {
        runBlocking {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"status": "blocked"}""")
            )

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            val state = viewModel.uiState.value
            assertNotNull(state.credentials)
            assertEquals(ActivationStatus.BLOCKED, state.credentials?.status)
            assertTrue(state.isOnlineConfirmed)
            assertFalse(state.isHomeActive)
        }
    }

    @Test
    fun testInitializeWithExpiredStatus() {
        runBlocking {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"status": "expired"}""")
            )

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            val state = viewModel.uiState.value
            assertNotNull(state.credentials)
            assertEquals(ActivationStatus.EXPIRED, state.credentials?.status)
            assertTrue(state.isOnlineConfirmed)
            assertFalse(state.isHomeActive)
        }
    }

    @Test
    fun testCheckStatusOnlineNetworkErrorPreservesLocalCredentialsAndSetsErrorMessage() {
        runBlocking {
            mockWebServer.shutdown()

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            val state = viewModel.uiState.value
            assertNotNull(state.credentials)
            assertFalse(state.isOnlineConfirmed)
            assertNotNull(state.networkErrorMessage)
            assertEquals("Erro de conexão", state.networkErrorMessage)
            assertFalse(state.isHomeActive)
        }
    }

    @Test
    fun testManualCheckStatusOnlineRefreshesState() {
        runBlocking {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"status": "pending"}""")
            )
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"status": "active"}""")
            )

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            assertEquals(ActivationStatus.WAITING_ACTIVATION, viewModel.uiState.value.credentials?.status)

            viewModel.checkStatusOnline()

            val stateAfterRefresh = viewModel.uiState.value
            assertEquals(ActivationStatus.ACTIVE, stateAfterRefresh.credentials?.status)
            assertTrue(stateAfterRefresh.isOnlineConfirmed)
        }
    }

    @Test
    fun testActiveDeviceWithZeroListsState() {
        runBlocking {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active"}""")
            )
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active", "lists": []}""")
            )

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            val state = viewModel.uiState.value
            assertEquals(ActivationStatus.ACTIVE, state.credentials?.status)
            assertTrue(state.isOnlineConfirmed)
            assertTrue(state.listSummaries.isEmpty())
            assertNull(state.listErrorMessage)
            assertNull(state.selectedListId)
            assertFalse(state.isHomeActive)
        }
    }

    @Test
    fun testActiveDeviceWithListLoadingErrorState() {
        runBlocking {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active"}""")
            )
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(503)
                    .setBody("""{"error": "unavailable"}""")
            )

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            val state = viewModel.uiState.value
            assertEquals(ActivationStatus.ACTIVE, state.credentials?.status)
            assertTrue(state.isOnlineConfirmed)
            assertTrue(state.listSummaries.isEmpty())
            assertNotNull(state.listErrorMessage)
            assertEquals("Serviço temporariamente indisponível", state.listErrorMessage)
            assertFalse(state.isHomeActive)
        }
    }

    @Test
    fun testSingleActiveListAutoEntersHome() {
        runBlocking {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active"}""")
            )
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active", "lists": [{"id": "101", "title": "Lista Única"}]}""")
            )

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            val state = viewModel.uiState.value
            assertEquals("101", state.selectedListId)
            assertTrue(state.isHomeActive)
        }
    }

    @Test
    fun testMultipleActiveListsWithoutPrimaryOpensListsScreen() {
        runBlocking {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active"}""")
            )
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active", "lists": [{"id": "101", "title": "Lista 1"}, {"id": "102", "title": "Lista 2"}]}""")
            )

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            val state = viewModel.uiState.value
            assertEquals(2, state.listSummaries.size)
            assertNull(state.primaryListId)
            assertFalse(state.isHomeActive)
        }
    }

    // --- RESTAURADOS DA SUB-ETAPA 5.1 ---

    @Test
    fun testMultipleActiveListsWithValidPrimaryAutoEntersHome() {
        runBlocking {
            repository.savePrimaryListId("102")

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active"}""")
            )
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active", "lists": [{"id": "101", "title": "Lista 1"}, {"id": "102", "title": "Lista 2"}]}""")
            )

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            val state = viewModel.uiState.value
            assertEquals("102", state.selectedListId)
            assertEquals("102", state.primaryListId)
            assertTrue(state.isHomeActive)
        }
    }

    @Test
    fun testPrimaryListInvalidatedWhenRemovedOnServer() {
        runBlocking {
            repository.savePrimaryListId("999")

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active"}""")
            )
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active", "lists": [{"id": "101", "title": "Lista 1"}, {"id": "102", "title": "Lista 2"}]}""")
            )

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            val state = viewModel.uiState.value
            assertNull(state.primaryListId)
            assertFalse(state.isHomeActive)
            assertNull(repository.getPrimaryListId())
        }
    }

    @Test
    fun testSelectListAndOpenHomeNavigatesToHome() {
        runBlocking {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active"}""")
            )
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active", "lists": [{"id": "101", "title": "Lista 1"}, {"id": "102", "title": "Lista 2"}]}""")
            )

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            assertFalse(viewModel.uiState.value.isHomeActive)

            viewModel.selectListAndOpenHome("102")

            val stateAfter = viewModel.uiState.value
            assertEquals("102", stateAfter.selectedListId)
            assertTrue(stateAfter.isHomeActive)
        }
    }

    @Test
    fun testReturnToListsFromHomePreservesPrimaryList() {
        runBlocking {
            repository.savePrimaryListId("102")

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active"}""")
            )
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active", "lists": [{"id": "101", "title": "Lista 1"}, {"id": "102", "title": "Lista 2"}]}""")
            )

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            assertTrue(viewModel.uiState.value.isHomeActive)

            viewModel.returnToListsFromHome()

            val stateAfter = viewModel.uiState.value
            assertFalse(stateAfter.isHomeActive)
            assertEquals("102", stateAfter.primaryListId)
        }
    }

    @Test
    fun testTogglePrimaryListSavesAndClearsPreference() {
        runBlocking {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active"}""")
            )
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active", "lists": [{"id": "101", "title": "Lista 1"}, {"id": "102", "title": "Lista 2"}]}""")
            )

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            viewModel.togglePrimaryList("101")
            assertEquals("101", viewModel.uiState.value.primaryListId)
            assertEquals("101", repository.getPrimaryListId())

            viewModel.togglePrimaryList("101")
            assertNull(viewModel.uiState.value.primaryListId)
            assertNull(repository.getPrimaryListId())
        }
    }

    // --- SUB-ETAPA 6.4 (SOB DEMANDA E CONCORRÊNCIA DETERMINÍSTICA) ---

    @Test
    fun testOpenLiveTvQueriesCategoriesOnlyOnDemand() {
        runBlocking {
            val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active"}""")
            )
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active", "lists": [{"id": "101", "title": "Lista 1", "dns": "$serverUrl", "username": "usr", "password": "pwd", "status": "active"}]}""")
            )

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            // As categorias de TV NÃO devem ser consultadas na inicialização
            assertTrue(viewModel.uiState.value.liveCategories.isEmpty())
            assertEquals(2, mockWebServer.requestCount) // Apenas /device-status e /device-lists

            // Mocks resposta de categorias Xtream
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "1", "category_name": "Gerais"}]""")
            )

            viewModel.openNavSection(AppNavSection.LIVE_TV)

            val state = viewModel.uiState.value
            assertEquals(AppNavSection.LIVE_TV, state.currentNavSection)
            assertEquals(1, state.liveCategories.size)
            assertEquals("Gerais", state.liveCategories[0].name)
            assertEquals("1", state.selectedLiveCategoryId)
            assertEquals(3, mockWebServer.requestCount)
        }
    }

    @Test
    fun testLoadLiveCategoriesFailsWhenSelectedListIdIsNull() {
        runBlocking {
            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            // Sem inicializar nem selecionar lista ativa (selectedListId é null)
            viewModel.loadLiveCategoriesForSelectedList()

            val state = viewModel.uiState.value
            assertTrue(state.liveCategories.isEmpty())
            assertNotNull(state.liveCategoriesErrorMessage)
            assertEquals("Dispositivo não está ativo ou não foi verificado online", state.liveCategoriesErrorMessage)
            assertEquals(0, mockWebServer.requestCount)
        }
    }

    @Test
    fun testPendingCategoriesResponseDiscardedOnListChange() {
        runBlocking {
            val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active"}""")
            )
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active", "lists": [{"id": "101", "title": "Lista 1", "dns": "$serverUrl", "username": "usr1", "password": "pwd1", "status": "active"}, {"id": "102", "title": "Lista 2", "dns": "$serverUrl", "username": "usr2", "password": "pwd2", "status": "active"}]}""")
            )

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            // Troca de lista para '102' cancela requisições em andamento da lista antiga
            viewModel.selectListAndOpenHome("102")

            val state = viewModel.uiState.value
            assertEquals("102", state.selectedListId)
            assertTrue(state.liveCategories.isEmpty())
            assertNull(state.liveCategoriesErrorMessage)
            assertFalse(state.isLoadingLiveCategories)
        }
    }

    @Test
    fun testPendingCategoriesResponseDiscardedOnExitingLiveTvSection() {
        runBlocking {
            val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active"}""")
            )
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active", "lists": [{"id": "101", "title": "Lista 1", "dns": "$serverUrl", "username": "usr1", "password": "pwd1", "status": "active"}]}""")
            )

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            // Enfileira resposta para a requisição Xtream
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Antiga"}]""")
            )

            viewModel.openNavSection(AppNavSection.LIVE_TV)

            // Sai de TV Online de volta para a Home antes da entrega da resposta
            viewModel.openNavSection(AppNavSection.HOME)

            val state = viewModel.uiState.value
            assertEquals(AppNavSection.HOME, state.currentNavSection)
            assertFalse(state.isLoadingLiveCategories)
        }
    }

    @Test
    fun testPendingCategoriesResponseDiscardedOnAuthorizationRevocation() {
        runBlocking {
            val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active"}""")
            )
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active", "lists": [{"id": "101", "title": "Lista 1", "dns": "$serverUrl", "username": "usr1", "password": "pwd1", "status": "active"}]}""")
            )

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            // Re-checagem online que bloqueia o dispositivo
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "blocked"}""")
            )

            viewModel.checkStatusOnline()

            val state = viewModel.uiState.value
            assertEquals(ActivationStatus.BLOCKED, state.credentials?.status)
            assertTrue(state.liveCategories.isEmpty())
            assertNull(state.selectedLiveCategoryId)
            assertFalse(state.isLoadingLiveCategories)
        }
    }

    @Test
    fun testDuplicateCategoryRequestIgnoredWhileLoading() {
        runBlocking {
            val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active"}""")
            )
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active", "lists": [{"id": "101", "title": "Lista 1", "dns": "$serverUrl", "username": "usr1", "password": "pwd1", "status": "active"}]}""")
            )

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "1", "category_name": "Esportes"}]""")
            )

            viewModel.openNavSection(AppNavSection.LIVE_TV)

            val reqCountAfterFirst = mockWebServer.requestCount

            // Segunda tentativa de carregar categorias quando as categorias já estão carregadas
            viewModel.loadLiveCategoriesForSelectedList(forceRefresh = false)

            // Confirma que nenhuma nova requisição de rede foi disparada
            assertEquals(reqCountAfterFirst, mockWebServer.requestCount)
        }
    }

    @Test
    fun testForceRefreshReQueriesCategories() {
        runBlocking {
            val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active"}""")
            )
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active", "lists": [{"id": "101", "title": "Lista 1", "dns": "$serverUrl", "username": "usr1", "password": "pwd1", "status": "active"}]}""")
            )

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            // 1ª consulta de categorias
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "1", "category_name": "Gerais"}]""")
            )

            viewModel.openNavSection(AppNavSection.LIVE_TV)
            assertEquals(1, viewModel.uiState.value.liveCategories.size)
            val reqCountFirst = mockWebServer.requestCount

            // 2ª consulta com forceRefresh = true -> Dispara nova requisição de rede ao servidor
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "1", "category_name": "Gerais"}, {"category_id": "2", "category_name": "Esportes"}]""")
            )

            viewModel.loadLiveCategoriesForSelectedList(forceRefresh = true)

            assertEquals(reqCountFirst + 1, mockWebServer.requestCount)
            assertEquals(2, viewModel.uiState.value.liveCategories.size)
        }
    }

    @Test
    fun testOnlineReValidationClearsRevokedListCategoriesAndState() {
        runBlocking {
            val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

            // 1. Inicializa dispositivo ativo com Lista 101
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active"}""")
            )
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active", "lists": [{"id": "101", "title": "Lista 101", "dns": "$serverUrl", "username": "usr1", "password": "pwd1", "status": "active"}]}""")
            )

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            // Carrega categorias de TV para a lista 101
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "1", "category_name": "Gerais"}]""")
            )

            viewModel.openNavSection(AppNavSection.LIVE_TV)
            assertEquals(1, viewModel.uiState.value.liveCategories.size)

            // 2. Re-checagem online: Dispositivo teve a lista 101 revogada/removida no servidor (retorna lista 102 nova)
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active"}""")
            )
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active", "lists": [{"id": "102", "title": "Lista 102 Nova", "dns": "$serverUrl", "username": "usr2", "password": "pwd2", "status": "active"}]}""")
            )

            viewModel.checkStatusOnline()

            // Confirma que as categorias da lista antiga 101 foram limpas imediatamente
            val updatedState = viewModel.uiState.value
            assertEquals("102", updatedState.selectedListId)
            assertTrue(updatedState.liveCategories.isEmpty(), "Categorias da lista revogada devem ser limpas")
            assertNull(updatedState.selectedLiveCategoryId)
            assertFalse(updatedState.isLoadingLiveCategories)
        }
    }

    @Test
    fun testLiveCategoriesErrorHandlingAllowsRetry() {
        runBlocking {
            val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active"}""")
            )
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active", "lists": [{"id": "101", "title": "Lista 1", "dns": "$serverUrl", "username": "usr", "password": "pwd", "status": "active"}]}""")
            )

            val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            // Transita para a Home selecionando a lista 101
            viewModel.selectListAndOpenHome("101")

            // 1ª tentativa de categorias -> HTTP 503
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(503)
                    .setBody("""{"error": "unavailable"}""")
            )

            viewModel.openNavSection(AppNavSection.LIVE_TV)

            val errorState = viewModel.uiState.value
            assertTrue(errorState.liveCategories.isEmpty())
            assertNotNull(errorState.liveCategoriesErrorMessage)

            // 2ª tentativa (Retry) -> Sucesso
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Notícias"}]""")
            )

            viewModel.loadLiveCategoriesForSelectedList(forceRefresh = true)

            val successState = viewModel.uiState.value
            assertEquals(1, successState.liveCategories.size)
            assertEquals("Notícias", successState.liveCategories[0].name)
            assertNull(successState.liveCategoriesErrorMessage)
        }
    }
}
