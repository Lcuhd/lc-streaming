package com.lcplayer.windows.repository

import com.lcplayer.windows.identity.WindowsIdentityStorage
import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.model.DeviceListModel
import com.lcplayer.windows.model.ListStatus
import com.lcplayer.windows.network.WindowsLcAdminApiClient
import com.lcplayer.windows.network.WindowsLcAdminListsResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WindowsDeviceRepositoryTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var tempDir: File
    private lateinit var identityStorage: WindowsIdentityStorage
    private lateinit var apiClient: WindowsLcAdminApiClient
    private lateinit var repository: WindowsDeviceRepository

    private fun createTempDir(): File {
        val dir = File(System.getProperty("java.io.tmpdir"), "lcplayer_repo_test_${System.nanoTime()}")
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
    fun testGetDeviceCredentialsReusesExistingIdentity() = runBlocking {
        val creds1 = repository.getDeviceCredentials()
        val creds2 = repository.getDeviceCredentials()

        assertEquals(creds1.deviceId, creds2.deviceId)
        assertEquals(creds1.key, creds2.key)
    }

    @Test
    fun testActiveDeviceWithTwoValidLists() = runBlocking {
        val initialCreds = repository.getDeviceCredentials()
        assertEquals(ActivationStatus.WAITING_ACTIVATION, initialCreds.status)

        // 1. Response para /device-status -> active
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status": "active"}""")
        )

        // 2. Response para /device-lists -> 2 listas ativas
        val listsJson = """
        {
          "status": "active",
          "lists": [
            {
              "id": "102",
              "title": "Lista Secundaria",
              "source_name": "Servidor B",
              "dns": "http://servidor-b.com",
              "username": "userB",
              "password": "passB",
              "status": "active",
              "expires_at": "2030-12-31T23:59:59Z",
              "display_order": 2
            },
            {
              "id": "101",
              "title": "Lista Principal",
              "source_name": "Servidor A",
              "dns": "http://servidor-a.com",
              "username": "userA",
              "password": "passA",
              "status": "active",
              "expires_at": null,
              "display_order": 1
            }
          ]
        }
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(listsJson)
        )

        val result = repository.checkDeviceStatusAndListsOnline()

        assertTrue(result is DeviceCheckResult.Success)
        assertEquals(ActivationStatus.ACTIVE, result.activationStatus)
        assertEquals(2, result.listSummaries.size)
        assertNull(result.listErrorMessage)

        // Confirma que /device-status foi chamado exatamente uma vez, seguido por /device-lists
        val req1 = mockWebServer.takeRequest(2, TimeUnit.SECONDS)
        assertNotNull(req1)
        assertEquals("/api/public/device-status", req1.path)

        val req2 = mockWebServer.takeRequest(2, TimeUnit.SECONDS)
        assertNotNull(req2)
        assertEquals("/api/public/device-lists", req2.path)

        // Verifica dados mantidos na camada de dados
        val inMemoryLists = repository.getInMemoryLists()
        assertEquals(2, inMemoryLists.size)
        assertEquals("101", inMemoryLists[0].id)
        assertEquals("userA", inMemoryLists[0].username)

        // Verifica resumos de metadados expostos para a UI
        val summaries = repository.getListSummaries()
        assertEquals(2, summaries.size)
        assertEquals("101", summaries[0].id)
        assertEquals("Lista Principal", summaries[0].title)
        assertEquals("Ilimitado", summaries[0].formattedExpiration)

        // Confirma atualização do status no disco para ACTIVE
        val updatedCreds = repository.getDeviceCredentials()
        assertEquals(ActivationStatus.ACTIVE, updatedCreds.status)
    }

    @Test
    fun testWaitingDeviceNoCallToDeviceLists() = runBlocking {
        repository.getDeviceCredentials()

        // Mocks /device-status com 'pending'
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status": "pending"}""")
        )

        val result = repository.checkDeviceStatusAndListsOnline()

        assertTrue(result is DeviceCheckResult.Success)
        assertEquals(ActivationStatus.WAITING_ACTIVATION, result.activationStatus)
        assertTrue(result.listSummaries.isEmpty())
        assertNull(result.listErrorMessage)

        // Confirma que /device-lists NUNCA foi chamado no servidor simulado
        assertEquals(1, mockWebServer.requestCount)
        val req1 = mockWebServer.takeRequest(2, TimeUnit.SECONDS)
        assertNotNull(req1)
        assertEquals("/api/public/device-status", req1.path)

        assertTrue(repository.getInMemoryLists().isEmpty())
        assertTrue(repository.getListSummaries().isEmpty())
    }

    @Test
    fun testBlockedOrExpiredDeviceListsUnavailable() = runBlocking {
        repository.getDeviceCredentials()

        // Mocks /device-status com 'blocked'
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status": "blocked"}""")
        )

        val result = repository.checkDeviceStatusAndListsOnline()

        assertTrue(result is DeviceCheckResult.Success)
        assertEquals(ActivationStatus.BLOCKED, result.activationStatus)
        assertTrue(result.listSummaries.isEmpty())

        assertEquals(1, mockWebServer.requestCount)
        assertTrue(repository.getInMemoryLists().isEmpty())
        assertTrue(repository.getListSummaries().isEmpty())
    }

    @Test
    fun testActiveStatusInDeviceStatusButBlockedInDeviceListsNoListsProvided() = runBlocking {
        repository.getDeviceCredentials()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status": "active"}""")
        )

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status": "blocked", "lists": [{"id": "1", "title": "Lista 1"}]}""")
        )

        val result = repository.checkDeviceStatusAndListsOnline()

        assertTrue(result is DeviceCheckResult.Success)
        assertEquals(ActivationStatus.BLOCKED, result.activationStatus)
        assertTrue(result.listSummaries.isEmpty())

        assertTrue(repository.getInMemoryLists().isEmpty())
        assertTrue(repository.getListSummaries().isEmpty())
    }

    @Test
    fun testBlockedListDoesNotStoreCredentialsInMemory() = runBlocking {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status": "active"}""")
        )
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status": "active", "lists": [{"id": "1", "title": "Lista Bloqueada", "dns": "http://secret.com", "username": "user", "password": "pass", "status": "blocked", "display_order": 1}]}""")
        )

        val result = repository.checkDeviceStatusAndListsOnline()

        assertTrue(result is DeviceCheckResult.Success)
        assertEquals(1, result.listSummaries.size)
        assertEquals(ListStatus.BLOCKED, result.listSummaries[0].status)

        // Confirma que a lista bloqueada NÃO teve suas credenciais armazenadas na memória
        assertTrue(repository.getInMemoryLists().isEmpty(), "Lista bloqueada não deve manter credenciais em memória no repositório")
    }

    @Test
    fun testHttpOrNetworkFailureDuringInitialDeviceStatusCheckPreservesLocalStorageAndDiscardsLists() = runBlocking {
        val initialCreds = repository.getDeviceCredentials()

        mockWebServer.shutdown() // Força falha I/O na chamada inicial

        val result = repository.checkDeviceStatusAndListsOnline()

        assertTrue(result is DeviceCheckResult.Error)
        assertTrue(result.isNetworkOrTimeout)

        // Preserva o disco e a chave/device ID intactos
        val reloadedCreds = repository.getDeviceCredentials()
        assertEquals(initialCreds.deviceId, reloadedCreds.deviceId)
        assertEquals(initialCreds.key, reloadedCreds.key)
        assertEquals(initialCreds.status, reloadedCreds.status)

        assertTrue(repository.getInMemoryLists().isEmpty())
        assertTrue(repository.getListSummaries().isEmpty())
    }

    @Test
    fun testListLoadingFailureAfterConfirmedActivation() = runBlocking {
        repository.getDeviceCredentials()

        // 1. /device-status -> active (200 OK)
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status": "active"}""")
        )

        // 2. /device-lists -> 503 Service Unavailable
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(503)
                .setBody("""{"error": "unavailable"}""")
        )

        val result = repository.checkDeviceStatusAndListsOnline()

        assertTrue(result is DeviceCheckResult.Success)
        assertEquals(ActivationStatus.ACTIVE, result.activationStatus)
        assertNotNull(result.listErrorMessage)
        assertEquals("Serviço temporariamente indisponível", result.listErrorMessage)

        // O status no disco FOI atualizado para ACTIVE legitimamente
        val updatedCreds = repository.getDeviceCredentials()
        assertEquals(ActivationStatus.ACTIVE, updatedCreds.status)

        // Listas zeradas devido ao erro em /device-lists
        assertTrue(repository.getInMemoryLists().isEmpty())
        assertTrue(repository.getListSummaries().isEmpty())
    }

    @Test
    fun testOldListsDiscardedAfterLossOfAuthorization() = runBlocking {
        // 1ª execução: Ativo com 1 lista
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status": "active"}""")
        )
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status": "active", "lists": [{"id": "1", "title": "Lista 1", "display_order": 1}]}""")
        )

        repository.checkDeviceStatusAndListsOnline()
        assertEquals(1, repository.getInMemoryLists().size)

        // 2ª execução: Dispositivo foi bloqueado no servidor
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status": "blocked"}""")
        )

        repository.checkDeviceStatusAndListsOnline()

        // As listas anteriores DEVEM ser descartadas imediatamente da memória
        assertTrue(repository.getInMemoryLists().isEmpty())
        assertTrue(repository.getListSummaries().isEmpty())
    }

    @Test
    fun testNoSensitiveDataExposedToUiState() = runBlocking {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status": "active"}""")
        )
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status": "active", "lists": [{"id": "1", "title": "Lista 1", "dns": "http://secret.com", "username": "user", "password": "pass", "display_order": 1}]}""")
        )

        repository.checkDeviceStatusAndListsOnline()

        val summary = repository.getListSummaries().first()
        assertEquals("1", summary.id)
        assertEquals("Lista 1", summary.title)
        assertEquals(ListStatus.ACTIVE, summary.status)

        // Confirma via reflexão que DeviceListSummary NÃO possui os campos dns, username ou password
        val fieldNames = summary.javaClass.declaredFields.map { it.name }
        assertFalse(fieldNames.contains("dns"), "DeviceListSummary não deve conter o campo 'dns'")
        assertFalse(fieldNames.contains("username"), "DeviceListSummary não deve conter o campo 'username'")
        assertFalse(fieldNames.contains("password"), "DeviceListSummary não deve conter o campo 'password'")
    }

    @Test
    fun testDeviceCheckResultDoesNotExposeDeviceListModelOrWindowsLcAdminListsResponse() {
        val successClass = DeviceCheckResult.Success::class.java
        val errorClass = DeviceCheckResult.Error::class.java

        val successFields = successClass.declaredFields.map { it.type }
        val errorFields = errorClass.declaredFields.map { it.type }

        val allFields = successFields + errorFields

        for (fieldType in allFields) {
            assertFalse(
                DeviceListModel::class.java.isAssignableFrom(fieldType),
                "DeviceCheckResult não deve expor o modelo 'DeviceListModel'"
            )
            assertFalse(
                WindowsLcAdminListsResponse::class.java.isAssignableFrom(fieldType),
                "DeviceCheckResult não deve expor a resposta 'WindowsLcAdminListsResponse'"
            )
        }
    }
}
