package com.lcplayer.windows.ui

import com.lcplayer.windows.identity.WindowsContentProgressStorage
import com.lcplayer.windows.identity.WindowsIdentityStorage
import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.model.EpisodeItem
import com.lcplayer.windows.model.ProgressContentType
import com.lcplayer.windows.network.WindowsLcAdminApiClient
import com.lcplayer.windows.repository.WindowsDeviceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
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
            repository.savePrimaryListId("101")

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
            assertNull(viewModel.uiState.value.primaryListId)
            assertNull(repository.getPrimaryListId())

            viewModel.togglePrimaryList("101")
            assertEquals("101", viewModel.uiState.value.primaryListId)
            assertEquals("101", repository.getPrimaryListId())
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
            assertTrue(state.loadingStreamCategoryIds.isEmpty())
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

    // --- SUB-ETAPA 6.5A (CANAL REAL DE TV AO VIVO POR CATEGORIA) ---

    @Test
    fun testLoadLiveStreamsForCategoryOnDemandAndCache() {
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

            // Enfileira resposta de categorias para openNavSection(AppNavSection.LIVE_TV)
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Esportes"}]""")
            )

            viewModel.openNavSection(AppNavSection.LIVE_TV)

            // Mocks resposta de canais da categoria 10
            val streamsJson = """
            [
              {"stream_id": "501", "name": "Globo HD", "category_id": "10", "num": 1},
              {"stream_id": "502", "name": "SBT HD", "category_id": "10", "num": 2}
            ]
            """.trimIndent()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(streamsJson)
            )

            viewModel.loadLiveStreamsForCategory("10", "Esportes")

            val state = viewModel.uiState.value
            val channels = state.liveStreamsMap["10"]
            assertNotNull(channels)
            assertEquals(2, channels.size)
            assertEquals("501", channels[0].streamId)
            assertEquals("Globo HD", channels[0].name)
            assertEquals("501", state.selectedStreamId)
            val reqCountFirst = mockWebServer.requestCount

            // 2ª consulta da MESMA categoria sem forceRefresh -> Usa o cache em memória sem requisição HTTP
            viewModel.loadLiveStreamsForCategory("10", "Esportes", forceRefresh = false)
            assertEquals(reqCountFirst, mockWebServer.requestCount)
        }
    }

    @Test
    fun testLoadLiveStreamsForCategoryForceRefreshReQueriesServer() {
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

            // Enfileira categorias para openNavSection
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Esportes"}]""")
            )

            viewModel.openNavSection(AppNavSection.LIVE_TV)

            // Enfileira 1ª resposta de canais
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "501", "name": "Canal 1", "category_id": "10"}]""")
            )

            viewModel.loadLiveStreamsForCategory("10", "Esportes")
            val reqCountFirst = mockWebServer.requestCount

            // Chamada com forceRefresh = true -> Dispara nova chamada de rede ao servidor
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "501", "name": "Canal 1", "category_id": "10"}, {"stream_id": "502", "name": "Canal 2", "category_id": "10"}]""")
            )

            viewModel.loadLiveStreamsForCategory("10", "Esportes", forceRefresh = true)

            assertEquals(reqCountFirst + 1, mockWebServer.requestCount)
            assertEquals(2, viewModel.uiState.value.liveStreamsMap["10"]?.size)
        }
    }

    @Test
    fun testChangingListClearsLoadedStreamsAndCategoriesCache() {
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

            // Seleciona explicitamente a Lista 101 e abre a Home
            viewModel.selectListAndOpenHome("101")

            // Enfileira categorias
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Esportes"}]""")
            )

            viewModel.openNavSection(AppNavSection.LIVE_TV)

            // Enfileira canais da categoria 10
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "501", "name": "Canal 1", "category_id": "10"}]""")
            )

            viewModel.loadLiveStreamsForCategory("10", "Esportes")
            assertFalse(viewModel.uiState.value.liveStreamsMap.isEmpty(), "liveStreamsMap deve conter os canais da lista 101")

            // Troca de lista para '102' -> Limpa todo o cache de canais e categorias da lista anterior
            viewModel.selectListAndOpenHome("102")

            val stateAfterChange = viewModel.uiState.value
            assertEquals("102", stateAfterChange.selectedListId)
            assertTrue(stateAfterChange.liveStreamsMap.isEmpty(), "Cache de canais deve ser zerado ao trocar de lista")
            assertTrue(stateAfterChange.liveCategories.isEmpty())
            assertNull(stateAfterChange.selectedStreamId)
        }
    }

    @Test
    fun testSelectCategoryAndStreamStateUpdates() {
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

            // Enfileira resposta de categorias
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Esportes"}]""")
            )

            viewModel.openNavSection(AppNavSection.LIVE_TV)

            // Enfileira resposta de canais da categoria 10
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "501", "name": "Canal A", "category_id": "10"}, {"stream_id": "502", "name": "Canal B", "category_id": "10"}]""")
            )

            viewModel.loadLiveStreamsForCategory("10", "Esportes")

            // Testa atualização da busca
            viewModel.updateChannelSearchQuery("Globo")
            assertEquals("Globo", viewModel.uiState.value.channelSearchQuery)

            // Tenta selecionar um canal VÁLIDO pertencente à categoria atual ("502")
            viewModel.selectStreamChannel("502")
            assertEquals("502", viewModel.uiState.value.selectedStreamId)

            // Tenta selecionar um canal INVÁLIDO que não pertence à categoria atual ("999")
            viewModel.selectStreamChannel("999")
            assertEquals("502", viewModel.uiState.value.selectedStreamId, "Garante que canais inexistentes na categoria atual são rejeitados")
        }
    }

    @Test
    fun testLoadLiveStreamsPreservesValidExistingStreamSelection() {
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

            // Categorias
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Esportes"}]""")
            )

            viewModel.openNavSection(AppNavSection.LIVE_TV)

            // 1ª carga de canais
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "501", "name": "Canal 1", "category_id": "10"}, {"stream_id": "502", "name": "Canal 2", "category_id": "10"}]""")
            )

            viewModel.loadLiveStreamsForCategory("10", "Esportes")

            // Seleciona o 2º canal ("502")
            viewModel.selectStreamChannel("502")
            assertEquals("502", viewModel.uiState.value.selectedStreamId)

            // 2ª carga (forceRefresh) onde o canal "502" AINDA EXISTE na resposta
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "501", "name": "Canal 1", "category_id": "10"}, {"stream_id": "502", "name": "Canal 2 Atualizado", "category_id": "10"}, {"stream_id": "503", "name": "Canal 3", "category_id": "10"}]""")
            )

            viewModel.loadLiveStreamsForCategory("10", "Esportes", forceRefresh = true)

            // Confirma que a seleção válida do usuário ("502") FOI PRESERVADA
            assertEquals("502", viewModel.uiState.value.selectedStreamId, "A seleção válida do usuário deve ser preservada ao atualizar canais")
        }
    }

    @Test
    fun testCategoryAStreamsResponseWhileOnCategoryBDoesNotOverrideSelectedStreamId() {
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

            // 1. Enfileira resposta para categorias
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Cat A"}, {"category_id": "20", "category_name": "Cat B"}]""")
            )

            // 2. Enfileira resposta de canais para Categoria B (quando selectLiveCategory("20") for chamado)
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "2020", "name": "Canal da Cat B", "category_id": "20"}]""")
            )

            // 3. Enfileira resposta de canais para Categoria A
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "1010", "name": "Canal da Cat A", "category_id": "10"}]""")
            )

            viewModel.openNavSection(AppNavSection.LIVE_TV)

            // Seleciona Categoria B
            viewModel.selectLiveCategory("20")
            assertEquals("20", viewModel.uiState.value.selectedLiveCategoryId)
            assertEquals("2020", viewModel.uiState.value.selectedStreamId)

            // Consulta Categoria A em segundo plano
            viewModel.loadLiveStreamsForCategory("10", "Cat A")

            // Confirma que os canais da Categoria A foram salvos no mapa para a Categoria A,
            // porém o selectedStreamId PERMANECE "2020" pertencendo à Categoria B selecionada
            val state = viewModel.uiState.value
            assertEquals("20", state.selectedLiveCategoryId)
            assertNotNull(state.liveStreamsMap["10"])
            assertEquals("2020", state.selectedStreamId, "O canal da Categoria A não deve sobrescrever o selectedStreamId da Categoria B")
        }
    }

    // --- TESTES DE BUSCA GLOBAL DE CANAIS (SUB-ETAPA 6.5B - FASE 1 REFINADA) ---

    @Test
    fun testLoadAllLiveStreamsForSelectedListOnDemandAndCache() {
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

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Cat 10"}]""")
            )

            viewModel.openNavSection(AppNavSection.LIVE_TV)

            val allStreamsJson = """
            [
              {"stream_id": "1001", "name": "Globo HD", "category_id": "10", "num": 1},
              {"stream_id": "2001", "name": "SporTV HD", "category_id": "20", "num": 2}
            ]
            """.trimIndent()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(allStreamsJson)
            )

            viewModel.loadAllLiveStreamsForSelectedList()

            val state = viewModel.uiState.value
            assertEquals(2, state.allLiveStreams.size)
            assertTrue(state.hasLoadedAllLiveStreams)
            assertEquals("1001", state.allLiveStreams[0].streamId)
            assertEquals("Globo HD", state.allLiveStreams[0].name)
            assertNull(state.allLiveStreamsErrorMessage)
            assertFalse(state.isLoadingAllLiveStreams)

            val reqCountFirst = mockWebServer.requestCount

            // 2ª consulta do catálogo global sem forceRefresh -> Usa o cache em memória
            viewModel.loadAllLiveStreamsForSelectedList(forceRefresh = false)
            assertEquals(reqCountFirst, mockWebServer.requestCount)
        }
    }

    @Test
    fun testLoadAllLiveStreamsForSelectedListForceRefreshReQueriesServer() {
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

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Cat 10"}]""")
            )

            viewModel.openNavSection(AppNavSection.LIVE_TV)

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "1001", "name": "Globo HD", "category_id": "10"}]""")
            )

            viewModel.loadAllLiveStreamsForSelectedList()
            val reqCountFirst = mockWebServer.requestCount

            // Chamada com forceRefresh = true -> Dispara nova chamada de rede ao servidor
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "1001", "name": "Globo HD", "category_id": "10"}, {"stream_id": "2001", "name": "SporTV", "category_id": "20"}]""")
            )

            viewModel.loadAllLiveStreamsForSelectedList(forceRefresh = true)

            assertEquals(reqCountFirst + 1, mockWebServer.requestCount)
            assertEquals(2, viewModel.uiState.value.allLiveStreams.size)
            assertTrue(viewModel.uiState.value.hasLoadedAllLiveStreams)
        }
    }

    @Test
    fun testLoadAllLiveStreamsErrorHandling() {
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

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Cat 10"}]""")
            )

            viewModel.openNavSection(AppNavSection.LIVE_TV)

            // HTTP 503 no catálogo global
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(503)
                    .setBody("""{"error": "unavailable"}""")
            )

            viewModel.loadAllLiveStreamsForSelectedList()

            val errorState = viewModel.uiState.value
            assertTrue(errorState.allLiveStreams.isEmpty())
            assertFalse(errorState.hasLoadedAllLiveStreams)
            assertNotNull(errorState.allLiveStreamsErrorMessage)
            assertFalse(errorState.isLoadingAllLiveStreams)
        }
    }

    @Test
    fun testChangingListClearsAllLiveStreamsCache() {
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

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Cat 10"}]""")
            )

            viewModel.openNavSection(AppNavSection.LIVE_TV)

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "1001", "name": "Canal Lista 1", "category_id": "10"}]""")
            )

            viewModel.loadAllLiveStreamsForSelectedList()
            assertFalse(viewModel.uiState.value.allLiveStreams.isEmpty())

            // Troca de lista para '102' -> Limpa todo o catálogo global da lista anterior
            viewModel.selectListAndOpenHome("102")

            val stateAfterChange = viewModel.uiState.value
            assertEquals("102", stateAfterChange.selectedListId)
            assertTrue(stateAfterChange.allLiveStreams.isEmpty(), "allLiveStreams deve ser zerado ao trocar de lista")
            assertFalse(stateAfterChange.hasLoadedAllLiveStreams)
            assertNull(stateAfterChange.allLiveStreamsErrorMessage)
            assertFalse(stateAfterChange.isLoadingAllLiveStreams)
        }
    }

    @Test
    fun testSimultaneousGlobalRequestsDoNotDuplicate() {
        runBlocking {
            withTimeout(5000) {
                val serverUrl = mockWebServer.url("/").toString().trimEnd('/')
                val globalStreamsRequestCount = AtomicInteger(0)

                mockWebServer.dispatcher = object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse {
                        val path = request.path.orEmpty()
                        return when {
                            path.contains("device-status") -> {
                                MockResponse().setResponseCode(200).setBody("""{"status": "active"}""")
                            }
                            path.contains("device-lists") -> {
                                MockResponse().setResponseCode(200).setBody("""{"status": "active", "lists": [{"id": "101", "title": "L1", "dns": "$serverUrl", "username": "u1", "password": "p1", "status": "active"}]}""")
                            }
                            path.contains("get_live_categories") -> {
                                MockResponse().setResponseCode(200).setBody("""[{"category_id": "10", "category_name": "Cat 10"}]""")
                            }
                            path.contains("action=get_live_streams") && !path.contains("category_id=") -> {
                                globalStreamsRequestCount.incrementAndGet()
                                MockResponse()
                                    .setResponseCode(200)
                                    .setHeader("Content-Type", "application/json")
                                    .setBody("""[{"stream_id": "1001", "name": "Globo HD", "category_id": "10"}]""")
                                    .setBodyDelay(300, TimeUnit.MILLISECONDS)
                            }
                            else -> MockResponse().setResponseCode(404)
                        }
                    }
                }

                val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.IO)
                viewModel.initialize()

                while (!viewModel.uiState.value.isOnlineConfirmed) {
                    delay(50)
                }

                viewModel.openNavSection(AppNavSection.LIVE_TV)

                // 1ª requisição do catálogo global (retida por 300ms de atraso no corpo HTTP)
                viewModel.loadAllLiveStreamsForSelectedList(forceRefresh = true)

                // Aguarda o início e envio da 1ª requisição no OkHttp/MockWebServer
                while (globalStreamsRequestCount.get() == 0) {
                    delay(20)
                }

                assertTrue(viewModel.uiState.value.isLoadingAllLiveStreams)

                // 2ª chamada imediata enquanto a 1ª está em andamento -> Rejeita duplicada sem disparar nova requisição HTTP
                viewModel.loadAllLiveStreamsForSelectedList(forceRefresh = false)

                // Asserção explícita: confirma que EXATAMENTE 1 requisição HTTP global (sem category_id) foi recebida pelo servidor
                assertEquals(1, globalStreamsRequestCount.get(), "Exatamente UMA requisição HTTP do catálogo global deve ser recebida pelo servidor durante as duas chamadas concorrentes")

                delay(400)

                val state = viewModel.uiState.value
                assertEquals(1, state.allLiveStreams.size)
                assertEquals("1001", state.allLiveStreams[0].streamId)
                assertFalse(state.isLoadingAllLiveStreams)
            }
        }
    }

    @Test
    fun testSuccessfullyLoadedEmptyGlobalCatalogIsCached() {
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

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Cat 10"}]""")
            )

            viewModel.openNavSection(AppNavSection.LIVE_TV)

            // Retorna lista VAZIA de canais globais
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[]""")
            )

            viewModel.loadAllLiveStreamsForSelectedList()

            val state = viewModel.uiState.value
            assertTrue(state.allLiveStreams.isEmpty())
            assertTrue(state.hasLoadedAllLiveStreams, "hasLoadedAllLiveStreams deve ser true após resposta 200 vazia")
            assertNull(state.allLiveStreamsErrorMessage)
            val reqCountFirst = mockWebServer.requestCount

            // 2ª consulta do catálogo global vazio sem forceRefresh -> Usa o cache e NÃO faz nova requisição de rede
            viewModel.loadAllLiveStreamsForSelectedList(forceRefresh = false)
            assertEquals(reqCountFirst, mockWebServer.requestCount)
        }
    }

    @Test
    fun testControlledConcurrentPendingGlobalRequestDiscardedOnExitingAndReenteringLiveTv() {
        runBlocking {
            withTimeout(5000) {
                val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

                mockWebServer.dispatcher = object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse {
                        val path = request.path.orEmpty()
                        return when {
                            path.contains("device-status") -> {
                                MockResponse().setResponseCode(200).setBody("""{"status": "active"}""")
                            }
                            path.contains("device-lists") -> {
                                MockResponse().setResponseCode(200).setBody("""{"status": "active", "lists": [{"id": "101", "title": "L1", "dns": "$serverUrl", "username": "u1", "password": "p1", "status": "active"}]}""")
                            }
                            path.contains("get_live_categories") -> {
                                MockResponse().setResponseCode(200).setBody("""[{"category_id": "10", "category_name": "Cat 10"}]""")
                            }
                            path.contains("action=get_live_streams") -> {
                                MockResponse()
                                    .setResponseCode(200)
                                    .setHeader("Content-Type", "application/json")
                                    .setBody("""[{"stream_id": "1001", "name": "Canal Global", "category_id": "10"}]""")
                                    .setBodyDelay(300, TimeUnit.MILLISECONDS)
                            }
                            else -> MockResponse().setResponseCode(404)
                        }
                    }
                }

                val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.IO)
                viewModel.initialize()

                while (!viewModel.uiState.value.isOnlineConfirmed) {
                    delay(50)
                }

                viewModel.openNavSection(AppNavSection.LIVE_TV)

                // Dispara busca global com atraso de 300ms
                viewModel.loadAllLiveStreamsForSelectedList(forceRefresh = true)
                assertTrue(viewModel.uiState.value.isLoadingAllLiveStreams)

                // Sai de TV Online para Home
                viewModel.openNavSection(AppNavSection.HOME)

                // Aguarda a resposta atrasada ser entregue e ser descartada
                delay(400)

                val stateAfterExit = viewModel.uiState.value
                assertEquals(AppNavSection.HOME, stateAfterExit.currentNavSection)
                assertFalse(stateAfterExit.isLoadingAllLiveStreams)
                assertTrue(stateAfterExit.allLiveStreams.isEmpty(), "A resposta global obsoleta deve ser descartada")

                // Re-entra em TV Online e dispara nova busca global
                viewModel.openNavSection(AppNavSection.LIVE_TV)
                viewModel.loadAllLiveStreamsForSelectedList(forceRefresh = true)

                // Confirma que a nova requisição NÃO fica bloqueada e inicia normalmente
                assertTrue(viewModel.uiState.value.isLoadingAllLiveStreams)

                delay(400)

                val stateAfterReentry = viewModel.uiState.value
                assertEquals(AppNavSection.LIVE_TV, stateAfterReentry.currentNavSection)
                assertFalse(stateAfterReentry.isLoadingAllLiveStreams)
                assertEquals(1, stateAfterReentry.allLiveStreams.size)
            }
        }
    }

    @Test
    fun testStaleGlobalResponseDiscardedAfterCategoryForceRefresh() {
        runBlocking {
            withTimeout(5000) {
                val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

                mockWebServer.dispatcher = object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse {
                        val path = request.path.orEmpty()
                        return when {
                            path.contains("device-status") -> {
                                MockResponse().setResponseCode(200).setBody("""{"status": "active"}""")
                            }
                            path.contains("device-lists") -> {
                                MockResponse().setResponseCode(200).setBody("""{"status": "active", "lists": [{"id": "101", "title": "L1", "dns": "$serverUrl", "username": "u1", "password": "p1", "status": "active"}]}""")
                            }
                            path.contains("get_live_categories") -> {
                                MockResponse().setResponseCode(200).setBody("""[{"category_id": "10", "category_name": "Cat 10"}]""")
                            }
                            path.contains("action=get_live_streams") -> {
                                MockResponse()
                                    .setResponseCode(200)
                                    .setHeader("Content-Type", "application/json")
                                    .setBody("""[{"stream_id": "999", "name": "Canal Obsoleto", "category_id": "10"}]""")
                                    .setBodyDelay(300, TimeUnit.MILLISECONDS)
                            }
                            else -> MockResponse().setResponseCode(404)
                        }
                    }
                }

                val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.IO)
                viewModel.initialize()

                while (!viewModel.uiState.value.isOnlineConfirmed) {
                    delay(50)
                }

                viewModel.openNavSection(AppNavSection.LIVE_TV)

                // Inicia busca global retida (300ms de atraso)
                viewModel.loadAllLiveStreamsForSelectedList(forceRefresh = true)
                assertTrue(viewModel.uiState.value.isLoadingAllLiveStreams)

                // Força atualização completa das categorias (que chama invalidateAllStreamsRequests())
                viewModel.loadLiveCategoriesForSelectedList(forceRefresh = true)

                // Estado ANTES de concluir a resposta antiga atrasada:
                val stateBefore = viewModel.uiState.value
                assertTrue(stateBefore.allLiveStreams.isEmpty(), "Catálogo global deve estar limpo após o forceRefresh de categorias")

                // Aguarda a entrega da resposta antiga atrasada
                delay(400)

                // Estado DEPOIS de entregar a resposta antiga atrasada:
                val stateAfter = viewModel.uiState.value
                assertTrue(stateAfter.allLiveStreams.isEmpty(), "A resposta obsoleta do catálogo global NÃO deve reaparecer no cache")
                assertFalse(stateAfter.hasLoadedAllLiveStreams)
                assertFalse(stateAfter.isLoadingAllLiveStreams)
            }
        }
    }

    // --- TESTES DA FASE 2: INTEGRAÇÃO VISUAL DA BUSCA GLOBAL E SELEÇÃO DE CANAIS ---

    @Test
    fun testGlobalSearchAndChannelSelectionAcrossDifferentCategories() {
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

            // 1. Resposta de categorias (Gerais id=10, Esportes id=20)
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Gerais"}, {"category_id": "20", "category_name": "Esportes"}]""")
            )

            viewModel.openNavSection(AppNavSection.LIVE_TV)
            assertEquals("10", viewModel.uiState.value.selectedLiveCategoryId)

            // Resposta de canais locais da Categoria 10
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "1001", "name": "Globo HD", "category_id": "10", "num": 1}]""")
            )

            viewModel.loadLiveStreamsForCategory("10", "Gerais")
            assertEquals("1001", viewModel.uiState.value.selectedStreamId)

            // 2. Resposta do catálogo global de canais (contém canais de diferentes categorias)
            val globalStreamsJson = """
            [
              {"stream_id": "1001", "name": "Globo HD", "category_id": "10", "num": 1},
              {"stream_id": "2001", "name": "SporTV HD", "category_id": "20", "num": 2}
            ]
            """.trimIndent()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(globalStreamsJson)
            )

            viewModel.loadAllLiveStreamsForSelectedList()
            assertEquals(2, viewModel.uiState.value.allLiveStreams.size)

            // Atualiza a busca para "SporTV" (pertencente à Categoria 20) enquanto a Categoria ativamente selecionada é a 10
            viewModel.updateChannelSearchQuery("SporTV")
            assertEquals("SporTV", viewModel.uiState.value.channelSearchQuery)

            // Seleciona o canal encontrado "2001" pertencente à Categoria 20
            viewModel.selectStreamChannel("2001")

            // Confirma que a seleção do canal "2001" da Categoria 20 foi aceita com sucesso durante a busca global
            assertEquals("2001", viewModel.uiState.value.selectedStreamId)

            // 3. Limpa a busca ("")
            viewModel.updateChannelSearchQuery("")

            // Confirma que ao retornar à listagem normal, a Categoria 10 ("Gerais") é mantida,
            // e a seleção no painel direito é restaurada para o canal "1001" pertencente à Categoria 10 ativa
            val stateAfterClear = viewModel.uiState.value
            assertEquals("", stateAfterClear.channelSearchQuery)
            assertEquals("10", stateAfterClear.selectedLiveCategoryId)
            assertEquals("1001", stateAfterClear.selectedStreamId, "A seleção no painel direito deve corresponder à Categoria A ativa após limpar a busca")
        }
    }

    @Test
    fun testClearingSearchQueryPreservesValidSelectionAndCategoryState() {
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

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Gerais"}]""")
            )

            viewModel.openNavSection(AppNavSection.LIVE_TV)

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "1001", "name": "Globo HD", "category_id": "10"}]""")
            )

            viewModel.loadAllLiveStreamsForSelectedList()

            viewModel.updateChannelSearchQuery("Globo")
            viewModel.selectStreamChannel("1001")
            assertEquals("1001", viewModel.uiState.value.selectedStreamId)

            // Limpa o termo de busca
            viewModel.updateChannelSearchQuery("")

            // Confirma que a busca foi limpa e a seleção do canal "1001" FOI PRESERVADA
            assertEquals("", viewModel.uiState.value.channelSearchQuery)
            assertEquals("1001", viewModel.uiState.value.selectedStreamId)
        }
    }

    // --- TESTES DE CONCORRÊNCIA CONTROLADA COM RESPOSTAS RETIDAS (SUB-ETAPA 6.5A) ---

    @Test
    fun testControlledConcurrentCategoryAStreamsResponseWhileOnCategoryB() {
        runBlocking {
            withTimeout(5000) {
                val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

                mockWebServer.dispatcher = object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse {
                        val path = request.path.orEmpty()
                        return when {
                            path.contains("device-status") -> {
                                MockResponse().setResponseCode(200).setBody("""{"status": "active"}""")
                            }
                            path.contains("device-lists") -> {
                                MockResponse().setResponseCode(200).setBody("""{"status": "active", "lists": [{"id": "101", "title": "L1", "dns": "$serverUrl", "username": "u1", "password": "p1", "status": "active"}]}""")
                            }
                            path.contains("get_live_categories") -> {
                                MockResponse().setResponseCode(200).setBody("""[{"category_id": "10", "category_name": "Cat A"}, {"category_id": "20", "category_name": "Cat B"}]""")
                            }
                            path.contains("category_id=10") -> {
                                MockResponse()
                                    .setResponseCode(200)
                                    .setHeader("Content-Type", "application/json")
                                    .setBody("""[{"stream_id": "1001", "name": "Canal Cat A", "category_id": "10"}]""")
                                    .setBodyDelay(300, TimeUnit.MILLISECONDS)
                            }
                            path.contains("category_id=20") -> {
                                MockResponse()
                                    .setResponseCode(200)
                                    .setHeader("Content-Type", "application/json")
                                    .setBody("""[{"stream_id": "2001", "name": "Canal Cat B", "category_id": "20"}]""")
                            }
                            else -> MockResponse().setResponseCode(404)
                        }
                    }
                }

                val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.IO)
                viewModel.initialize()

                // Aguarda confirmação online em background
                while (!viewModel.uiState.value.isOnlineConfirmed) {
                    delay(50)
                }

                viewModel.openNavSection(AppNavSection.LIVE_TV)

                // Aguarda o término do carregamento de categorias em background
                while (viewModel.uiState.value.liveCategories.isEmpty()) {
                    delay(50)
                }

                // Dispara requisição de Cat A que possui atraso no corpo HTTP (300ms)
                viewModel.loadLiveStreamsForCategory("10", "Cat A")

                // Confirma que a requisição de Cat A começou
                assertTrue(viewModel.uiState.value.loadingStreamCategoryIds.contains("10"))

                // Seleciona Cat B (resposta rápida sem atraso)
                viewModel.selectLiveCategory("20")
                delay(100)

                // Estado ANTES de concluir a resposta atrasada de Cat A:
                val stateBefore = viewModel.uiState.value
                assertEquals("20", stateBefore.selectedLiveCategoryId)
                assertEquals("2001", stateBefore.selectedStreamId)

                // Aguarda a resposta atrasada de Cat A ser entregue
                delay(400)

                // Estado DEPOIS da resposta atrasada de Cat A ser entregue:
                val stateAfter = viewModel.uiState.value
                assertEquals("20", stateAfter.selectedLiveCategoryId)
                assertEquals("2001", stateAfter.selectedStreamId, "O canal da Categoria A não deve sobrescrever o canal da Categoria B")
                assertNotNull(stateAfter.liveStreamsMap["10"])
            }
        }
    }

    @Test
    fun testControlledConcurrentStaleStreamsResponseAfterExitingAndReenteringLiveTv() {
        runBlocking {
            withTimeout(5000) {
                val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

                mockWebServer.dispatcher = object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse {
                        val path = request.path.orEmpty()
                        return when {
                            path.contains("device-status") -> {
                                MockResponse().setResponseCode(200).setBody("""{"status": "active"}""")
                            }
                            path.contains("device-lists") -> {
                                MockResponse().setResponseCode(200).setBody("""{"status": "active", "lists": [{"id": "101", "title": "L1", "dns": "$serverUrl", "username": "u1", "password": "p1", "status": "active"}]}""")
                            }
                            path.contains("get_live_categories") -> {
                                MockResponse().setResponseCode(200).setBody("""[{"category_id": "10", "category_name": "Cat 10"}]""")
                            }
                            path.contains("category_id=10") -> {
                                MockResponse()
                                    .setResponseCode(200)
                                    .setHeader("Content-Type", "application/json")
                                    .setBody("""[{"stream_id": "1001", "name": "Canal Antigo", "category_id": "10"}]""")
                                    .setBodyDelay(300, TimeUnit.MILLISECONDS)
                            }
                            else -> MockResponse().setResponseCode(404)
                        }
                    }
                }

                val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.IO)
                viewModel.initialize()

                while (!viewModel.uiState.value.isOnlineConfirmed) {
                    delay(50)
                }

                viewModel.openNavSection(AppNavSection.LIVE_TV)

                // Dispara requisição de canais com atraso de 300ms
                viewModel.loadLiveStreamsForCategory("10", "Cat 10", forceRefresh = true)

                // Sai de TV Online para Home e retorna
                viewModel.openNavSection(AppNavSection.HOME)
                viewModel.openNavSection(AppNavSection.LIVE_TV)

                // Aguarda a entrega da resposta antiga atrasada
                delay(600)

                val state = viewModel.uiState.value
                assertEquals(AppNavSection.LIVE_TV, state.currentNavSection)
                assertFalse(state.isLoadingLiveCategories)
            }
        }
    }

    @Test
    fun testControlledConcurrentStaleStreamsResponseDiscardedAfterCategoryForceRefresh() {
        runBlocking {
            withTimeout(5000) {
                val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

                mockWebServer.dispatcher = object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse {
                        val path = request.path.orEmpty()
                        return when {
                            path.contains("device-status") -> {
                                MockResponse().setResponseCode(200).setBody("""{"status": "active"}""")
                            }
                            path.contains("device-lists") -> {
                                MockResponse().setResponseCode(200).setBody("""{"status": "active", "lists": [{"id": "101", "title": "L1", "dns": "$serverUrl", "username": "u1", "password": "p1", "status": "active"}]}""")
                            }
                            path.contains("get_live_categories") -> {
                                MockResponse().setResponseCode(200).setBody("""[{"category_id": "10", "category_name": "Cat 10"}]""")
                            }
                            path.contains("category_id=10") -> {
                                MockResponse()
                                    .setResponseCode(200)
                                    .setHeader("Content-Type", "application/json")
                                    .setBody("""[{"stream_id": "999", "name": "Canal Obsoleto", "category_id": "10"}]""")
                                    .setBodyDelay(300, TimeUnit.MILLISECONDS)
                            }
                            else -> MockResponse().setResponseCode(404)
                        }
                    }
                }

                val viewModel = ActivationViewModel(repository, ioDispatcher = Dispatchers.IO)
                viewModel.initialize()

                while (!viewModel.uiState.value.isOnlineConfirmed) {
                    delay(50)
                }

                viewModel.openNavSection(AppNavSection.LIVE_TV)

                // Inicia busca retida de canais (300ms de atraso)
                viewModel.loadLiveStreamsForCategory("10", "Cat 10", forceRefresh = true)

                // Força atualização completa das categorias (que chama invalidateAllStreamsRequests())
                viewModel.loadLiveCategoriesForSelectedList(forceRefresh = true)

                // Estado ANTES de concluir a resposta antiga atrasada:
                val stateBefore = viewModel.uiState.value
                assertTrue(stateBefore.liveStreamsMap.isEmpty(), "Cache de canais deve estar limpo após o forceRefresh de categorias")

                // Aguarda a entrega da resposta antiga atrasada
                delay(400)

                // Estado DEPOIS de entregar a resposta antiga atrasada:
                val stateAfter = viewModel.uiState.value
                assertTrue(stateAfter.liveStreamsMap.isEmpty(), "A resposta obsoleta retida NÃO deve reaparecer no cache")
                assertNull(stateAfter.selectedStreamId)
            }
        }
    }

    // --- TESTES DA ETAPA 8.2/8.3: INTEGRAÇÃO DE EPG NO VIEWMODEL ---

    @Test
    fun testLoadEpgForSelectedChannelPopulatesUiState() {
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

            val testScope = CoroutineScope(Dispatchers.Unconfined)
            val viewModel = ActivationViewModel(repository, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Gerais"}]""")
            )
            viewModel.openNavSection(AppNavSection.LIVE_TV)

            // Popula os canais globais
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "1001", "name": "Globo HD", "category_id": "10"}]""")
            )
            viewModel.loadAllLiveStreamsForSelectedList()

            // Enfileira a resposta do EPG ANTES de selecionar o canal
            val epgResponseJson = """
            {
              "epg_listings": [
                {
                  "id": "55",
                  "title": "Jornal da Noite",
                  "description": "Noticiário ao vivo",
                  "start_timestamp": 1700000000,
                  "stop_timestamp": 1700003600,
                  "now_playing": 1
                }
              ]
            }
            """.trimIndent()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(epgResponseJson)
            )

            // A seleção do canal dispara a consulta de EPG para o streamId '1001'
            viewModel.selectStreamChannel("1001")

            val epgState = viewModel.uiState.value.channelEpgStates["1001"]
            assertNotNull(epgState)
            assertTrue(epgState.hasEpg)
            assertNotNull(epgState.currentProgram)
            assertEquals("Jornal da Noite", epgState.currentProgram?.title)
            assertEquals("Noticiário ao vivo", epgState.currentProgram?.description)
        }
    }

    @Test
    fun testLoadEpgForSelectedChannelUsesInMemoryCache() {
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

            val testScope = CoroutineScope(Dispatchers.Unconfined)
            val viewModel = ActivationViewModel(repository, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Gerais"}]""")
            )
            viewModel.openNavSection(AppNavSection.LIVE_TV)

            // Mocks de canais globais
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "1001", "name": "Globo HD", "category_id": "10"}]""")
            )

            viewModel.loadAllLiveStreamsForSelectedList()

            // Enfileira resposta do EPG para a 1ª chamada
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"epg_listings": [{"id": "1", "title": "Programa A"}]}""")
            )

            viewModel.selectStreamChannel("1001")
            val reqCountAfterFirst = mockWebServer.requestCount

            // Segunda chamada de EPG para o mesmo streamId dentro de 15 min deve utilizar o cache em memória sem nova requisição HTTP
            viewModel.loadEpgForSelectedChannel("1001")
            assertEquals(reqCountAfterFirst, mockWebServer.requestCount, "A segunda chamada de EPG deve utilizar o cache em memória")
        }
    }

    // --- TESTES DA ETAPA 9.1: INTEGRAÇÃO VOD (FILMES) NO VIEWMODEL ---

    @Test
    fun testLoadVodCategoriesForSelectedListPopulatesUiState() {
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

            val testScope = CoroutineScope(Dispatchers.Unconfined)
            val viewModel = ActivationViewModel(repository, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "1", "category_name": "Ação"}, {"category_id": "2", "category_name": "Comédia"}]""")
            )

            viewModel.openNavSection(AppNavSection.VOD)

            val state = viewModel.uiState.value
            assertEquals(AppNavSection.VOD, state.currentNavSection)
            assertEquals(2, state.vodCategories.size)
            assertEquals("1", state.selectedVodCategoryId)
            assertEquals("Ação", state.vodCategories[0].name)
        }
    }

    @Test
    fun testLoadVodStreamsForCategoryPopulatesUiState() {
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

            val testScope = CoroutineScope(Dispatchers.Unconfined)
            val viewModel = ActivationViewModel(repository, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "1", "category_name": "Ação"}]""")
            )

            viewModel.openNavSection(AppNavSection.VOD)

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "501", "name": "Matrix", "category_id": "1"}]""")
            )

            viewModel.loadVodStreamsForCategory("1", "Ação")

            val state = viewModel.uiState.value
            val movies = state.vodStreamsMap["1"]
            assertNotNull(movies)
            assertEquals(1, movies.size)
            assertEquals("501", movies[0].streamId)
            assertEquals("Matrix", movies[0].name)
        }
    }

    @Test
    fun testSelectVodMovieAndShowDetailsNavigatesToDetailsAndLoadsVodInfo() {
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

            val testScope = CoroutineScope(Dispatchers.Unconfined)
            val viewModel = ActivationViewModel(repository, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "1", "category_name": "Ação"}]""")
            )
            viewModel.openNavSection(AppNavSection.VOD)

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "501", "name": "Matrix", "category_id": "1"}]""")
            )
            viewModel.loadVodStreamsForCategory("1", "Ação")

            // Enfileira resposta para get_vod_info vod_id=501
            val infoJson = """
            {
              "info": {
                "name": "Matrix",
                "plot": "Neo descobre a verdade sobre a realidade.",
                "director": "Wachowskis",
                "rating": "8.7"
              }
            }
            """.trimIndent()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(infoJson)
            )

            viewModel.selectVodMovieAndShowDetails("501")

            val state = viewModel.uiState.value
            assertTrue(state.isViewingVodDetails)
            assertEquals("501", state.selectedVodStreamId)

            val details = state.vodDetailsMap["501"]
            assertNotNull(details)
            assertEquals("Matrix", details.title)
            assertEquals("Neo descobre a verdade sobre a realidade.", details.plot)

            // Retorna ao catálogo de filmes e valida que a visualização de detalhes é fechada preservando o catálogo
            viewModel.closeVodDetailsAndReturnToCatalog()
            assertFalse(viewModel.uiState.value.isViewingVodDetails)
            assertEquals("501", viewModel.uiState.value.selectedVodStreamId)
        }
    }

    @Test
    fun testStartAndStopPlayingVodMovie() {
        runBlocking {
            val testScope = CoroutineScope(Dispatchers.Unconfined)
            val viewModel = ActivationViewModel(repository, scope = testScope, ioDispatcher = Dispatchers.Unconfined)

            assertFalse(viewModel.uiState.value.isPlayingVodMovie)

            viewModel.startPlayingVodMovie()
            assertTrue(viewModel.uiState.value.isPlayingVodMovie)

            viewModel.stopPlayingVodMovie()
            assertFalse(viewModel.uiState.value.isPlayingVodMovie)
        }
    }

    @Test
    fun testSelectListAndOpenHomePreservesVodStreamsErrorMap() {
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

            val testScope = CoroutineScope(Dispatchers.Unconfined)
            val viewModel = ActivationViewModel(repository, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            viewModel.openNavSection(AppNavSection.VOD)

            // Simula erro de categoria VOD
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(500)
                    .setBody("""{"error": "failure"}""")
            )
            viewModel.loadVodStreamsForCategory("10", "Ação")

            assertNotNull(viewModel.uiState.value.vodStreamsErrorMap["10"])

            // Re-seleciona a mesma lista '101' (isNewList = false)
            viewModel.selectListAndOpenHome("101")

            // Confirma que vodStreamsErrorMap é preservado quando isNewList = false
            assertNotNull(viewModel.uiState.value.vodStreamsErrorMap["10"])
        }
    }

    // --- TESTES DA ETAPA 10.1: INTEGRAÇÃO SÉRIES NO VIEWMODEL ---

    @Test
    fun testLoadSeriesCategoriesForSelectedListPopulatesUiState() {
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

            val testScope = CoroutineScope(Dispatchers.Unconfined)
            val viewModel = ActivationViewModel(repository, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Drama"}, {"category_id": "20", "category_name": "Sci-Fi"}]""")
            )

            viewModel.openNavSection(AppNavSection.SERIES)

            val state = viewModel.uiState.value
            assertEquals(AppNavSection.SERIES, state.currentNavSection)
            assertEquals(2, state.seriesCategories.size)
            assertEquals("10", state.selectedSeriesCategoryId)
            assertEquals("Drama", state.seriesCategories[0].name)
        }
    }

    @Test
    fun testLoadSeriesForCategoryPopulatesUiState() {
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

            val testScope = CoroutineScope(Dispatchers.Unconfined)
            val viewModel = ActivationViewModel(repository, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Drama"}]""")
            )

            viewModel.openNavSection(AppNavSection.SERIES)

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"series_id": "801", "name": "Breaking Bad", "category_id": "10"}]""")
            )

            viewModel.loadSeriesForCategory("10", "Drama")

            val state = viewModel.uiState.value
            val seriesList = state.seriesStreamsMap["10"]
            assertNotNull(seriesList)
            assertEquals(1, seriesList.size)
            assertEquals("801", seriesList[0].seriesId)
            assertEquals("Breaking Bad", seriesList[0].name)
        }
    }

    @Test
    fun testSelectSeriesAndShowDetailsNavigatesToDetailsAndLoadsSeriesInfo() {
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

            val testScope = CoroutineScope(Dispatchers.Unconfined)
            val viewModel = ActivationViewModel(repository, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Drama"}]""")
            )
            viewModel.openNavSection(AppNavSection.SERIES)

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"series_id": "801", "name": "Breaking Bad", "category_id": "10"}]""")
            )
            viewModel.loadSeriesForCategory("10", "Drama")

            // Enfileira a resposta do get_series_info
            val seriesInfoJson = """
            {
              "info": {
                "name": "Breaking Bad",
                "plot": "Sinopse da série."
              },
              "seasons": [
                {"season_number": 1, "name": "Temporada 1"}
              ],
              "episodes": {
                "1": [
                  {"id": "ep101", "episode_num": 1, "title": "Piloto"}
                ]
              }
            }
            """.trimIndent()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(seriesInfoJson)
            )

            viewModel.selectSeriesAndShowDetails("801")

            val state = viewModel.uiState.value
            assertTrue(state.isViewingSeriesDetails)
            assertEquals("801", state.selectedSeriesId)

            val details = state.seriesDetailsMap["801"]
            assertNotNull(details)
            assertEquals("Breaking Bad", details.title)
            assertEquals(1, state.selectedSeasonNumMap["801"])

            // Seleciona um episódio e valida a mensagem
            viewModel.selectEpisode("ep101", "E01 - Piloto")
            assertEquals("ep101", viewModel.uiState.value.selectedEpisodeId)
            assertNotNull(viewModel.uiState.value.episodeNoticeMessage)

            // Retorna ao catálogo
            viewModel.closeSeriesDetailsAndReturnToCatalog()
            assertFalse(viewModel.uiState.value.isViewingSeriesDetails)
            assertEquals("801", viewModel.uiState.value.selectedSeriesId)
        }
    }

    @Test
    fun testLoadSeriesDetailsPreventsDuplicateInFlightRequests() {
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

            val testScope = CoroutineScope(Dispatchers.Unconfined)
            val viewModel = ActivationViewModel(repository, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Drama"}]""")
            )
            viewModel.openNavSection(AppNavSection.SERIES)

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"series_id": "801", "name": "Breaking Bad", "category_id": "10"}]""")
            )
            viewModel.loadSeriesForCategory("10", "Drama")

            val seriesInfoJson = """
            {
              "info": {"name": "Breaking Bad"},
              "seasons": [{"season_number": 1}],
              "episodes": {"1": [{"id": "ep101", "episode_num": 1, "title": "Piloto"}]}
            }
            """.trimIndent()

            // Enfileira com delay de resposta para simular a requisição travada em voo no servidor
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(seriesInfoJson)
                    .setBodyDelay(200, java.util.concurrent.TimeUnit.MILLISECONDS)
            )

            val initialRequestsCount = mockWebServer.requestCount

            // Chama duas vezes concorrentes para a mesma série
            viewModel.selectSeriesAndShowDetails("801")
            viewModel.loadSeriesDetails("801")

            val newRequestsCount = mockWebServer.requestCount
            // Confirma que APENAS 1 requisição HTTP adicional foi enviada ao servidor mock
            assertEquals(initialRequestsCount + 1, newRequestsCount)
        }
    }

    @Test
    fun testSeriesDetailsCacheIsIsolatedByListId() {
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

            val testScope = CoroutineScope(Dispatchers.Unconfined)
            val viewModel = ActivationViewModel(repository, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Drama"}]""")
            )
            viewModel.openNavSection(AppNavSection.SERIES)

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"series_id": "801", "name": "Breaking Bad", "category_id": "10"}]""")
            )
            viewModel.loadSeriesForCategory("10", "Drama")

            val seriesInfoLista1 = """
            {
              "info": {"name": "Breaking Bad Lista 1"},
              "seasons": [{"season_number": 1}],
              "episodes": {"1": [{"id": "ep101", "episode_num": 1, "title": "Piloto 1"}]}
            }
            """.trimIndent()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(seriesInfoLista1)
            )

            viewModel.selectSeriesAndShowDetails("801")
            assertEquals("Breaking Bad Lista 1", viewModel.uiState.value.seriesDetailsMap["801"]?.title)

            // Troca para a Lista 102
            viewModel.selectListAndOpenHome("102")

            // Confirma que o cache da Lista 101 foi limpo e zerado para a nova lista
            assertNull(viewModel.uiState.value.seriesDetailsMap["801"])
        }
    }

    @Test
    fun testStartAndStopPlayingSeriesEpisode() {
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

            val testScope = CoroutineScope(Dispatchers.Unconfined)
            val viewModel = ActivationViewModel(repository, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            val episode = EpisodeItem(
                id = "ep101",
                episodeNum = 1,
                seasonNum = 1,
                title = "Piloto",
                containerExtension = "mkv"
            )

            viewModel.startPlayingSeriesEpisode(episode)

            val state = viewModel.uiState.value
            assertTrue(state.isPlayingSeriesEpisode)
            assertEquals("ep101", state.selectedEpisodeId)
            assertEquals("ep101", state.playingEpisode?.id)

            viewModel.stopPlayingSeriesEpisode()

            val stoppedState = viewModel.uiState.value
            assertFalse(stoppedState.isPlayingSeriesEpisode)
            assertNull(stoppedState.playingEpisode)
        }
    }

    @Test
    fun testResolveSeriesStreamPlaybackUrl() {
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
                    .setBody("""{"status": "active", "lists": [{"id": "101", "title": "Lista 1", "dns": "$serverUrl", "username": "usr_s", "password": "pwd_s", "status": "active"}]}""")
            )

            val testScope = CoroutineScope(Dispatchers.Unconfined)
            val viewModel = ActivationViewModel(repository, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            val playbackUrl = viewModel.resolveSeriesStreamPlaybackUrl("ep101", "mkv")
            assertNotNull(playbackUrl)
            assertEquals("$serverUrl/series/usr_s/pwd_s/ep101.mkv", playbackUrl)
        }
    }

    @Test
    fun testHomeScreenLoadsRecentlyAddedDirectlyWithoutVisitingVodOrSeries() {
        runBlocking {
            val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

            // 1. /device-status
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active"}""")
            )
            // 2. /device-lists
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status": "active", "lists": [{"id": "101", "title": "Lista 1", "dns": "$serverUrl", "username": "usr", "password": "pwd", "status": "active"}]}""")
            )
            // 3. get_vod_streams para a Home
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "501", "name": "Filme Recente 1", "category_id": "1", "added": "1700000000"}]""")
            )
            // 4. get_series para a Home
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"series_id": "801", "name": "Série Recente 1", "category_id": "10", "last_modified": "1700005000"}]""")
            )

            val testScope = CoroutineScope(Dispatchers.Unconfined)
            val viewModel = ActivationViewModel(repository, scope = testScope, ioDispatcher = Dispatchers.Unconfined)

            // Inicialização abre a Home
            viewModel.initialize()

            // Executa o carregamento de dados da Home (simulando a chamada efetuada pela HomeScreen no Compose)
            viewModel.loadAllVodStreamsForSelectedList(forceRefresh = false)
            viewModel.loadAllSeriesForSelectedList(forceRefresh = false)

            val state = viewModel.uiState.value
            assertEquals(AppNavSection.HOME, state.currentNavSection)
            assertTrue(state.hasLoadedAllVodStreams, "Deve carregar Filmes diretamente na Home")
            assertTrue(state.hasLoadedAllSeriesStreams, "Deve carregar Séries diretamente na Home")
            assertEquals(1, state.allVodStreams.size)
            assertEquals(1, state.allSeriesStreams.size)
            assertEquals("Filme Recente 1", state.allVodStreams[0].name)
            assertEquals("Série Recente 1", state.allSeriesStreams[0].name)
        }
    }

    @Test
    fun testSwitchingListClearsPreviousHomeRecentlyAddedAndPreventsStaleData() {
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
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"stream_id": "501", "name": "Filme Lista 1", "category_id": "1", "added": "1700000000"}]""")
            )
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"series_id": "801", "name": "Série Lista 1", "category_id": "10", "last_modified": "1700005000"}]""")
            )

            val testScope = CoroutineScope(Dispatchers.Unconfined)
            val viewModel = ActivationViewModel(repository, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            viewModel.loadAllVodStreamsForSelectedList(forceRefresh = false)
            viewModel.loadAllSeriesForSelectedList(forceRefresh = false)

            assertEquals(1, viewModel.uiState.value.allVodStreams.size)
            assertEquals(1, viewModel.uiState.value.allSeriesStreams.size)

            // Troca para a Lista 102
            viewModel.selectListAndOpenHome("102")

            val newState = viewModel.uiState.value
            assertEquals("102", newState.selectedListId)
            assertTrue(newState.allVodStreams.isEmpty(), "Deve limpar os filmes da lista anterior ao trocar de lista")
            assertTrue(newState.allSeriesStreams.isEmpty(), "Deve limpar as séries da lista anterior ao trocar de lista")
            assertFalse(newState.hasLoadedAllVodStreams)
            assertFalse(newState.hasLoadedAllSeriesStreams)
        }
    }

    @Test
    fun testSelectSeasonAndEpisodeStateManagement() {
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

            val testScope = CoroutineScope(Dispatchers.Unconfined)
            val viewModel = ActivationViewModel(repository, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"category_id": "10", "category_name": "Drama"}]""")
            )
            viewModel.openNavSection(AppNavSection.SERIES)

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"series_id": "801", "name": "Breaking Bad", "category_id": "10"}]""")
            )
            viewModel.loadSeriesForCategory("10", "Drama")

            val seriesInfoJson = """
            {
              "info": {"name": "Breaking Bad"},
              "seasons": [
                {"season_number": 1, "name": "Temporada 1"},
                {"season_number": 2, "name": "Temporada 2"},
                {"season_number": 3, "name": "Temporada 3"}
              ],
              "episodes": {
                "1": [{"id": "ep101", "episode_num": 1, "title": "Piloto T1"}],
                "2": [{"id": "ep201", "episode_num": 1, "title": "Piloto T2"}],
                "3": []
              }
            }
            """.trimIndent()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(seriesInfoJson)
            )

            viewModel.selectSeriesAndShowDetails("801")

            val state = viewModel.uiState.value
            val details = state.seriesDetailsMap["801"]
            assertNotNull(details)
            assertEquals(3, details.seasons.size)

            // Valida temporada inicial e troca de temporada
            assertEquals(1, state.selectedSeasonNumMap["801"])

            viewModel.selectSeason("801", 2)
            assertEquals(2, viewModel.uiState.value.selectedSeasonNumMap["801"])

            // Valida seleção de episódio
            viewModel.selectEpisode("ep201", "E01 • Piloto T2")
            assertEquals("ep201", viewModel.uiState.value.selectedEpisodeId)

            // Troca para Temporada 3 (vazia)
            viewModel.selectSeason("801", 3)
            assertEquals(3, viewModel.uiState.value.selectedSeasonNumMap["801"])
            val season3Episodes = viewModel.uiState.value.seriesDetailsMap["801"]?.episodesBySeason?.get(3)
            assertNotNull(season3Episodes)
            assertTrue(season3Episodes.isEmpty(), "Temporada 3 deve estar vazia sem episódios")
        }
    }

    @Test
    fun testContinueWatchingListIsolationByListId() {
        runBlocking {
            val testTempDir = createTempDir()
            try {
                val testStorage = WindowsContentProgressStorage(testTempDir)
                val testRepo = WindowsDeviceRepository(identityStorage, apiClient, testStorage, ioDispatcher = Dispatchers.Unconfined)

                testRepo.saveContentProgress(
                    listId = "101",
                    contentType = ProgressContentType.VOD,
                    contentId = "m1",
                    positionMs = 10_000,
                    durationMs = 100_000
                )
                testRepo.saveContentProgress(
                    listId = "102",
                    contentType = ProgressContentType.VOD,
                    contentId = "m2",
                    positionMs = 10_000,
                    durationMs = 100_000
                )

                val testScope = CoroutineScope(Dispatchers.Unconfined)
                val viewModel = ActivationViewModel(testRepo, scope = testScope, ioDispatcher = Dispatchers.Unconfined)

                val rawList101 = testRepo.getContentProgressForList("101")
                val items101 = viewModel.processContinueWatchingItems("101", rawList101)

                assertEquals(1, items101.size)
                assertEquals("m1", items101[0].progressItem.contentId)
                assertEquals("101", items101[0].progressItem.listId)

                val rawList102 = testRepo.getContentProgressForList("102")
                val items102 = viewModel.processContinueWatchingItems("102", rawList102)

                assertEquals(1, items102.size)
                assertEquals("m2", items102[0].progressItem.contentId)
                assertEquals("102", items102[0].progressItem.listId)
            } finally {
                testTempDir.deleteRecursively()
            }
        }
    }

    @Test
    fun testContinueWatchingExcludesCompletedItemsBy92PercentRule() {
        runBlocking {
            val testTempDir = createTempDir()
            try {
                val testStorage = WindowsContentProgressStorage(testTempDir)
                val testRepo = WindowsDeviceRepository(identityStorage, apiClient, testStorage, ioDispatcher = Dispatchers.Unconfined)

                // m1: 10% (Em andamento)
                testRepo.saveContentProgress(
                    listId = "101",
                    contentType = ProgressContentType.VOD,
                    contentId = "m1",
                    positionMs = 10_000,
                    durationMs = 100_000
                )
                // m2: 93% (Concluído pela regra de 92%)
                testRepo.saveContentProgress(
                    listId = "101",
                    contentType = ProgressContentType.VOD,
                    contentId = "m2",
                    positionMs = 93_000,
                    durationMs = 100_000
                )
                // m3: Marcado explicitamente como concluído
                testRepo.saveContentProgress(
                    listId = "101",
                    contentType = ProgressContentType.VOD,
                    contentId = "m3",
                    positionMs = 50_000,
                    durationMs = 100_000,
                    forceCompleted = true
                )

                val testScope = CoroutineScope(Dispatchers.Unconfined)
                val viewModel = ActivationViewModel(testRepo, scope = testScope, ioDispatcher = Dispatchers.Unconfined)

                val rawList = testRepo.getContentProgressForList("101")
                val items = viewModel.processContinueWatchingItems("101", rawList)

                assertEquals(1, items.size, "Deve manter apenas o filme em andamento m1")
                assertEquals("m1", items[0].progressItem.contentId)
            } finally {
                testTempDir.deleteRecursively()
            }
        }
    }

    @Test
    fun testContinueWatchingOrdersByUpdatedAtDescending() {
        runBlocking {
            val testTempDir = createTempDir()
            try {
                val testStorage = WindowsContentProgressStorage(testTempDir)
                val testRepo = WindowsDeviceRepository(identityStorage, apiClient, testStorage, ioDispatcher = Dispatchers.Unconfined)

                testRepo.saveContentProgress(
                    listId = "101",
                    contentType = ProgressContentType.VOD,
                    contentId = "m1",
                    positionMs = 10_000,
                    durationMs = 100_000,
                    updatedAt = 1000L
                )
                testRepo.saveContentProgress(
                    listId = "101",
                    contentType = ProgressContentType.VOD,
                    contentId = "m2",
                    positionMs = 10_000,
                    durationMs = 100_000,
                    updatedAt = 3000L
                )
                testRepo.saveContentProgress(
                    listId = "101",
                    contentType = ProgressContentType.VOD,
                    contentId = "m3",
                    positionMs = 10_000,
                    durationMs = 100_000,
                    updatedAt = 2000L
                )

                val testScope = CoroutineScope(Dispatchers.Unconfined)
                val viewModel = ActivationViewModel(testRepo, scope = testScope, ioDispatcher = Dispatchers.Unconfined)

                val rawList = testRepo.getContentProgressForList("101")
                val items = viewModel.processContinueWatchingItems("101", rawList)

                assertEquals(3, items.size)
                assertEquals("m2", items[0].progressItem.contentId, "O mais recente m2 (3000) deve aparecer primeiro")
                assertEquals("m3", items[1].progressItem.contentId, "O intermediário m3 (2000) deve aparecer em segundo")
                assertEquals("m1", items[2].progressItem.contentId, "O mais antigo m1 (1000) deve aparecer por último")
            } finally {
                testTempDir.deleteRecursively()
            }
        }
    }

    @Test
    fun testContinueWatchingSeriesGroupingKeepsMostRecentEpisode() {
        runBlocking {
            val testTempDir = createTempDir()
            try {
                val testStorage = WindowsContentProgressStorage(testTempDir)
                val testRepo = WindowsDeviceRepository(identityStorage, apiClient, testStorage, ioDispatcher = Dispatchers.Unconfined)

                // Série 801 - Episódio ep1 assistido em t=1000
                testRepo.saveContentProgress(
                    listId = "101",
                    contentType = ProgressContentType.SERIES,
                    contentId = "801",
                    episodeId = "ep1",
                    positionMs = 10_000,
                    durationMs = 100_000,
                    updatedAt = 1000L
                )
                // Série 801 - Episódio ep2 assistido em t=5000 (mais recente)
                testRepo.saveContentProgress(
                    listId = "101",
                    contentType = ProgressContentType.SERIES,
                    contentId = "801",
                    episodeId = "ep2",
                    positionMs = 20_000,
                    durationMs = 100_000,
                    updatedAt = 5000L
                )

                val testScope = CoroutineScope(Dispatchers.Unconfined)
                val viewModel = ActivationViewModel(testRepo, scope = testScope, ioDispatcher = Dispatchers.Unconfined)

                val rawList = testRepo.getContentProgressForList("101")
                val items = viewModel.processContinueWatchingItems("101", rawList)

                assertEquals(1, items.size, "Deve manter apenas 1 entrada para a Série 801")
                assertEquals("801", items[0].progressItem.contentId)
                assertEquals("ep2", items[0].progressItem.episodeId, "Deve manter o episódio ep2 com updatedAt mais recente")
            } finally {
                testTempDir.deleteRecursively()
            }
        }
    }

    @Test
    fun testContinueWatchingFallbackWhenMissingInCatalog() {
        runBlocking {
            val testTempDir = createTempDir()
            try {
                val testStorage = WindowsContentProgressStorage(testTempDir)
                val testRepo = WindowsDeviceRepository(identityStorage, apiClient, testStorage, ioDispatcher = Dispatchers.Unconfined)

                testRepo.saveContentProgress(
                    listId = "101",
                    contentType = ProgressContentType.VOD,
                    contentId = "999",
                    positionMs = 10_000,
                    durationMs = 100_000
                )

                val testScope = CoroutineScope(Dispatchers.Unconfined)
                val viewModel = ActivationViewModel(testRepo, scope = testScope, ioDispatcher = Dispatchers.Unconfined)

                val rawList = testRepo.getContentProgressForList("101")
                val items = viewModel.processContinueWatchingItems("101", rawList)

                assertEquals(1, items.size)
                assertEquals("Filme #999", items[0].title, "Deve usar título fallback gracioso quando o filme não estiver no catálogo em memória")
                assertNull(items[0].coverUrl, "Capa deve ser nula no fallback")
            } finally {
                testTempDir.deleteRecursively()
            }
        }
    }

    @Test
    fun testQuickListSwitchingClearsContinueWatchingAndDiscardsStaleResponses() {
        runBlocking {
            val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

            val testTempDir = createTempDir()
            try {
                val testStorage = WindowsContentProgressStorage(testTempDir)
                val testRepo = WindowsDeviceRepository(identityStorage, apiClient, testStorage, ioDispatcher = Dispatchers.Unconfined)

                testRepo.saveContentProgress(
                    listId = "101",
                    contentType = ProgressContentType.VOD,
                    contentId = "m1",
                    positionMs = 10_000,
                    durationMs = 100_000
                )
                testRepo.saveContentProgress(
                    listId = "102",
                    contentType = ProgressContentType.VOD,
                    contentId = "m2",
                    positionMs = 10_000,
                    durationMs = 100_000
                )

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

                val testScope = CoroutineScope(Dispatchers.Unconfined)
                val viewModel = ActivationViewModel(testRepo, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
                viewModel.initialize()

                viewModel.selectListAndOpenHome("101")
                assertEquals("101", viewModel.uiState.value.selectedListId)

                // Troca rápida para a Lista 102
                viewModel.selectListAndOpenHome("102")

                val stateAfterSwitch = viewModel.uiState.value
                assertEquals("102", stateAfterSwitch.selectedListId)

                assertTrue(
                    stateAfterSwitch.continueWatchingList.isEmpty() || stateAfterSwitch.continueWatchingList.all { it.progressItem.listId == "102" },
                    "Troca de lista deve limpar a lista de continuar assistindo da lista anterior imediatamente"
                )
            } finally {
                testTempDir.deleteRecursively()
            }
        }
    }

    @Test
    fun testCatalogMetadataUpdateRefreshesContinueWatchingTitles() {
        runBlocking {
            val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

            val testTempDir = createTempDir()
            try {
                val testStorage = WindowsContentProgressStorage(testTempDir)
                val testRepo = WindowsDeviceRepository(identityStorage, apiClient, testStorage, ioDispatcher = Dispatchers.Unconfined)

                testRepo.saveContentProgress(
                    listId = "101",
                    contentType = ProgressContentType.VOD,
                    contentId = "501",
                    positionMs = 10_000,
                    durationMs = 100_000
                )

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
                mockWebServer.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setBody("""[{"stream_id": "501", "name": "Inception", "stream_icon": "http://img/501.jpg", "category_id": "1"}]""")
                )

                val testScope = CoroutineScope(Dispatchers.Unconfined)
                val viewModel = ActivationViewModel(testRepo, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
                viewModel.initialize()

                viewModel.refreshContinueWatchingList()
                assertEquals("Filme #501", viewModel.uiState.value.continueWatchingList.firstOrNull()?.title)

                // Carrega catálogo de filmes em segundo plano
                viewModel.loadAllVodStreamsForSelectedList(forceRefresh = false)

                val stateAfterCatalog = viewModel.uiState.value
                val item = stateAfterCatalog.continueWatchingList.firstOrNull()
                assertNotNull(item)
                assertEquals("Inception", item.title, "O título deve ser atualizado para 'Inception' após o carregamento do catálogo")
                assertEquals("http://img/501.jpg", item.coverUrl, "A URL da capa deve ser atualizada do catálogo em memória")
            } finally {
                testTempDir.deleteRecursively()
            }
        }
    }

    @Test
    fun testSeriesCatalogMetadataUpdateRefreshesContinueWatchingTitles() {
        runBlocking {
            val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

            val testTempDir = createTempDir()
            try {
                val testStorage = WindowsContentProgressStorage(testTempDir)
                val testRepo = WindowsDeviceRepository(identityStorage, apiClient, testStorage, ioDispatcher = Dispatchers.Unconfined)

                testRepo.saveContentProgress(
                    listId = "101",
                    contentType = ProgressContentType.SERIES,
                    contentId = "801",
                    episodeId = "ep101",
                    positionMs = 10_000,
                    durationMs = 100_000
                )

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
                mockWebServer.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setBody("""[{"series_id": "801", "name": "Breaking Bad", "cover": "http://img/801.jpg", "category_id": "10"}]""")
                )

                val testScope = CoroutineScope(Dispatchers.Unconfined)
                val viewModel = ActivationViewModel(testRepo, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
                viewModel.initialize()

                viewModel.refreshContinueWatchingList()
                assertEquals("Série #801", viewModel.uiState.value.continueWatchingList.firstOrNull()?.title)

                // Carrega catálogo de séries em segundo plano
                viewModel.loadAllSeriesForSelectedList(forceRefresh = false)

                val stateAfterCatalog = viewModel.uiState.value
                val item = stateAfterCatalog.continueWatchingList.firstOrNull()
                assertNotNull(item)
                assertEquals("Breaking Bad", item.title, "O título da série deve ser atualizado para 'Breaking Bad' após o carregamento do catálogo")
                assertEquals("http://img/801.jpg", item.coverUrl, "A URL da capa da série deve ser atualizada do catálogo em memória")
            } finally {
                testTempDir.deleteRecursively()
            }
        }
    }

    @Test
    fun testDeterministicDelayedProgressResponseIsDiscardedOnListSwitchAndSameList() {
        runBlocking {
            val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

            val testTempDir = createTempDir()
            try {
                val testStorage = WindowsContentProgressStorage(testTempDir)

                var delayFirstCall = false
                var deferredResponse: kotlinx.coroutines.CompletableDeferred<List<com.lcplayer.windows.model.ContentProgressItem>>? = null

                val testRepo = object : WindowsDeviceRepository(identityStorage, apiClient, testStorage, ioDispatcher = Dispatchers.Unconfined) {
                    override suspend fun getContentProgressForList(listId: String): List<com.lcplayer.windows.model.ContentProgressItem> {
                        if (delayFirstCall && listId == "101") {
                            delayFirstCall = false
                            val deferred = kotlinx.coroutines.CompletableDeferred<List<com.lcplayer.windows.model.ContentProgressItem>>()
                            deferredResponse = deferred
                            return deferred.await()
                        }
                        return super.getContentProgressForList(listId)
                    }
                }

                testRepo.saveContentProgress(
                    listId = "101",
                    contentType = ProgressContentType.VOD,
                    contentId = "m101",
                    positionMs = 10_000,
                    durationMs = 100_000
                )
                testRepo.saveContentProgress(
                    listId = "102",
                    contentType = ProgressContentType.VOD,
                    contentId = "m102",
                    positionMs = 10_000,
                    durationMs = 100_000
                )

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

                val testScope = CoroutineScope(Dispatchers.Unconfined)
                val viewModel = ActivationViewModel(testRepo, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
                viewModel.initialize()

                // CENÁRIO 1: Consulta 1 para Lista 101 fica pausada aguardando o deferred
                delayFirstCall = true
                viewModel.selectListAndOpenHome("101")
                assertNotNull(deferredResponse, "Consulta da Lista 101 deve estar pausada")

                // Usuário muda imediatamente para Lista 102 (Consulta 2 completa no ato)
                viewModel.selectListAndOpenHome("102")

                val stateList102 = viewModel.uiState.value
                assertEquals("102", stateList102.selectedListId)
                assertEquals("m102", stateList102.continueWatchingList.firstOrNull()?.progressItem?.contentId)

                // Agora a Consulta 1 atrasada da Lista 101 finalmente responde
                deferredResponse?.complete(listOf(
                    com.lcplayer.windows.model.ContentProgressItem(
                        listId = "101",
                        contentType = ProgressContentType.VOD,
                        contentId = "m101",
                        positionMs = 10_000,
                        durationMs = 100_000,
                        completed = false
                    )
                ))

                // Confirma que a resposta atrasada da Lista 101 foi DESCARTADA e não sobrescreveu os dados da Lista 102
                val stateAfterLateResponse = viewModel.uiState.value
                assertEquals("102", stateAfterLateResponse.selectedListId)
                assertEquals("m102", stateAfterLateResponse.continueWatchingList.firstOrNull()?.progressItem?.contentId, "Resposta atrasada da Lista 101 não deve sobrescrever a Lista 102")

                // CENÁRIO 2: Requisição antiga atrasada dentro da MESMA lista
                delayFirstCall = true
                viewModel.selectListAndOpenHome("101") // Req 1 para 101 pausada no deferredResponse
                val lateDeferred = deferredResponse
                assertNotNull(lateDeferred, "Req 1 deve estar pausada")

                // Desativa o delay para que a Req 2 complete na hora
                delayFirstCall = false
                val futureTime = System.currentTimeMillis() + 100000L
                testRepo.saveContentProgress(
                    listId = "101",
                    contentType = ProgressContentType.VOD,
                    contentId = "m101_novo",
                    positionMs = 20_000,
                    durationMs = 100_000,
                    updatedAt = futureTime
                )
                viewModel.refreshContinueWatchingList() // Req 2 completa

                assertEquals("m101_novo", viewModel.uiState.value.continueWatchingList.firstOrNull()?.progressItem?.contentId)

                // Agora a Req 1 antiga e obsoleta responde
                lateDeferred.complete(listOf(
                    com.lcplayer.windows.model.ContentProgressItem(
                        listId = "101",
                        contentType = ProgressContentType.VOD,
                        contentId = "m101_antigo",
                        positionMs = 1_000,
                        durationMs = 100_000,
                        completed = false
                    )
                ))

                // Confirma que a Req 1 antiga foi DESCARTADA e NÃO sobrescreveu a Req 2 mais recente na mesma lista
                assertEquals("m101_novo", viewModel.uiState.value.continueWatchingList.firstOrNull()?.progressItem?.contentId, "Resposta antiga fora de ordem na mesma lista deve ser descartada")
            } finally {
                testTempDir.deleteRecursively()
            }
        }
    }

    @Test
    fun testContinueWatchingLimitsTo12MostRecentItems() {
        runBlocking {
            val testTempDir = createTempDir()
            try {
                val testStorage = WindowsContentProgressStorage(testTempDir)
                val testRepo = WindowsDeviceRepository(identityStorage, apiClient, testStorage, ioDispatcher = Dispatchers.Unconfined)

                // Salva 15 filmes em andamento para a mesma lista com timestamps de 100 a 1500
                for (i in 1..15) {
                    testRepo.saveContentProgress(
                        listId = "101",
                        contentType = ProgressContentType.VOD,
                        contentId = "movie_$i",
                        positionMs = 10_000,
                        durationMs = 100_000,
                        updatedAt = (i * 100).toLong()
                    )
                }

                val testScope = CoroutineScope(Dispatchers.Unconfined)
                val viewModel = ActivationViewModel(testRepo, scope = testScope, ioDispatcher = Dispatchers.Unconfined)

                val rawList = testRepo.getContentProgressForList("101")
                assertEquals(15, rawList.size, "O armazenamento deve preservar todos os 15 registros de progresso")

                val items = viewModel.processContinueWatchingItems("101", rawList)

                assertEquals(12, items.size, "A apresentação deve limitar exatamente aos 12 conteúdos em andamento mais recentes")
                assertEquals("movie_15", items[0].progressItem.contentId, "O item com updatedAt mais recente (1500) deve ser o primeiro")
                assertEquals("movie_4", items[11].progressItem.contentId, "O 12º item deve corresponder ao movie_4 (400)")
                assertFalse(items.any { it.progressItem.contentId == "movie_1" }, "movie_1 (100) deve ser omitido da apresentação")
                assertFalse(items.any { it.progressItem.contentId == "movie_2" }, "movie_2 (200) deve ser omitido da apresentação")
                assertFalse(items.any { it.progressItem.contentId == "movie_3" }, "movie_3 (300) deve ser omitido da apresentação")
            } finally {
                testTempDir.deleteRecursively()
            }
        }
    }

    @Test
    fun testRefreshListsWithNoticeSuccessShowsSuccessMessage() {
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

            val testScope = CoroutineScope(Dispatchers.Unconfined)
            val viewModel = ActivationViewModel(repository, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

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

            viewModel.triggerRefreshWithNotice()

            val state = viewModel.uiState.value
            assertTrue(state.isOnlineConfirmed)
            assertEquals("Informações atualizadas com sucesso!", state.refreshNoticeMessage)
            assertFalse(state.isRefreshInProgress)
            assertFalse(state.isCheckingOnline)
        }
    }

    @Test
    fun testRefreshListsWithNoticeErrorShowsErrorMessageEvenIfPreviouslyConfirmed() {
        runBlocking {
            val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

            // 1. Inicializa com sucesso primeiro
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

            val testScope = CoroutineScope(Dispatchers.Unconfined)
            val viewModel = ActivationViewModel(repository, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()
            assertTrue(viewModel.uiState.value.isOnlineConfirmed)

            // 2. Agora o servidor falha com HTTP 503
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(503)
                    .setBody("""{"error": "unavailable"}""")
            )

            viewModel.triggerRefreshWithNotice()

            val state = viewModel.uiState.value
            assertFalse(state.isOnlineConfirmed, "isOnlineConfirmed deve ser falso após falha na nova tentativa")
            assertEquals("Não foi possível atualizar. Tente novamente.", state.refreshNoticeMessage, "Deve exibir mensagem de erro e NUNCA de falso sucesso")
            assertFalse(state.isRefreshInProgress)
            assertFalse(state.isCheckingOnline)
        }
    }

    @Test
    fun testRefreshListsWithNoticeDelayedResponseBlocksRepeatedClicksAndShowsSuccessOnCompletion() {
        runBlocking {
            var useDeferred = false
            val pendingDeferred = kotlinx.coroutines.CompletableDeferred<com.lcplayer.windows.repository.DeviceCheckResult>()

            val testRepo = object : WindowsDeviceRepository(identityStorage, apiClient, ioDispatcher = Dispatchers.Unconfined) {
                override suspend fun checkDeviceStatusAndListsOnline(): com.lcplayer.windows.repository.DeviceCheckResult {
                    if (useDeferred) {
                        return pendingDeferred.await()
                    }
                    return super.checkDeviceStatusAndListsOnline()
                }
            }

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

            val testScope = CoroutineScope(Dispatchers.Unconfined)
            val viewModel = ActivationViewModel(testRepo, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()

            // 1. Dispara a atualização atrasada -> O repositório vai suspender aguardando o pendingDeferred
            useDeferred = true
            val firstStarted = viewModel.triggerRefreshWithNotice()
            assertTrue(firstStarted, "Primeiro disparo de atualização deve ter sucesso")

            // 2. Comprova que a mensagem "Atualizando informações..." está visível enquanto aguarda a resposta
            val stateDuringWait = viewModel.uiState.value
            assertTrue(stateDuringWait.isRefreshInProgress, "isRefreshInProgress deve ser true enquanto a chamada está pendente")
            assertTrue(stateDuringWait.isCheckingOnline, "isCheckingOnline deve ser true enquanto a chamada está pendente")
            assertEquals("Atualizando informações...", stateDuringWait.refreshNoticeMessage)

            // 3. Tenta disparar segundo clique enquanto a primeira atualização está pendente -> Comprova bloqueio imediato!
            val secondAttemptStarted = viewModel.triggerRefreshWithNotice()
            assertFalse(secondAttemptStarted, "Segundo clique enquanto a consulta está pendente deve ser bloqueado imediatamente")

            // 4. Agora completa a resposta pendente com Sucesso
            pendingDeferred.complete(
                com.lcplayer.windows.repository.DeviceCheckResult.Success(
                    activationStatus = ActivationStatus.ACTIVE,
                    displayMessage = "Sucesso",
                    listSummaries = emptyList()
                )
            )

            // 5. Comprova que SOMENTE AGORA a mensagem muda para sucesso confirmado
            val stateAfterCompletion = viewModel.uiState.value
            assertTrue(stateAfterCompletion.isOnlineConfirmed)
            assertEquals("Informações atualizadas com sucesso!", stateAfterCompletion.refreshNoticeMessage)
            assertFalse(stateAfterCompletion.isRefreshInProgress)
            assertFalse(stateAfterCompletion.isCheckingOnline)
        }
    }

    @Test
    fun testRefreshListsWithNoticeDelayedResponseFailureShowsErrorEvenIfPreviouslyOnline() {
        runBlocking {
            var useDeferred = false
            val pendingDeferred = kotlinx.coroutines.CompletableDeferred<com.lcplayer.windows.repository.DeviceCheckResult>()

            val testRepo = object : WindowsDeviceRepository(identityStorage, apiClient, ioDispatcher = Dispatchers.Unconfined) {
                override suspend fun checkDeviceStatusAndListsOnline(): com.lcplayer.windows.repository.DeviceCheckResult {
                    if (useDeferred) {
                        return pendingDeferred.await()
                    }
                    return super.checkDeviceStatusAndListsOnline()
                }
            }

            val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

            // 1. Inicializa em estado online confirmado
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

            val testScope = CoroutineScope(Dispatchers.Unconfined)
            val viewModel = ActivationViewModel(testRepo, scope = testScope, ioDispatcher = Dispatchers.Unconfined)
            viewModel.initialize()
            assertTrue(viewModel.uiState.value.isOnlineConfirmed)

            // 2. Prepara atualização atrasada que vai falhar
            useDeferred = true
            val refreshStarted = viewModel.triggerRefreshWithNotice()
            assertTrue(refreshStarted)

            // Durante a espera, estado é "Atualizando informações..."
            assertEquals("Atualizando informações...", viewModel.uiState.value.refreshNoticeMessage)

            // Libera a resposta como Erro HTTP 503
            pendingDeferred.complete(
                com.lcplayer.windows.repository.DeviceCheckResult.Error(
                    httpCode = 503,
                    displayMessage = "Serviço indisponível",
                    isNetworkOrTimeout = true
                )
            )

            // Comprova que o estado anterior isOnlineConfirmed=true NÃO gera falso sucesso
            val stateAfterError = viewModel.uiState.value
            assertFalse(stateAfterError.isOnlineConfirmed, "isOnlineConfirmed deve ser falso após erro na atualização")
            assertEquals("Não foi possível atualizar. Tente novamente.", stateAfterError.refreshNoticeMessage, "Deve exibir mensagem de erro real e jamais falso sucesso")
            assertFalse(stateAfterError.isRefreshInProgress)
            assertFalse(stateAfterError.isCheckingOnline)
        }
    }
}
