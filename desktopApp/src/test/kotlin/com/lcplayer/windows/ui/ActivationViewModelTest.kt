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
        repository = WindowsDeviceRepository(identityStorage, apiClient, Dispatchers.Unconfined)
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
            assertFalse(state.isHomeActive) // Exibe tela Minhas Listas com estado vazio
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
            assertFalse(state.isHomeActive) // Exibe tela Minhas Listas com erro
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
            assertTrue(state.isHomeActive, "Com exatamente 1 lista ativa, deve entrar automaticamente na Home")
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
            assertFalse(state.isHomeActive, "Com 2+ listas e sem principal salva, deve abrir Minhas Listas")
        }
    }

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
            assertTrue(state.isHomeActive, "Com preferência principal válida, deve abrir automaticamente a Home")
        }
    }

    @Test
    fun testPrimaryListInvalidatedWhenRemovedOnServer() {
        runBlocking {
            repository.savePrimaryListId("999") // ID inexistente no servidor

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
            assertNull(state.primaryListId, "Preferência inválida deve ser anulada")
            assertFalse(state.isHomeActive, "Preferência removida deve solicitar escolha em Minhas Listas")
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
            assertEquals("102", stateAfter.primaryListId) // Mantém preferência salva intacta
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
}
