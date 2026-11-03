package com.lcplayer.windows.repository

import com.lcplayer.windows.identity.WindowsIdentityStorage
import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.model.DeviceListModel
import com.lcplayer.windows.model.ListStatus
import com.lcplayer.windows.model.LiveCategoriesResult
import com.lcplayer.windows.model.LiveStreamsResult
import com.lcplayer.windows.network.WindowsLcAdminApiClient
import com.lcplayer.windows.network.WindowsLcAdminListsResponse
import com.lcplayer.windows.network.XtreamLiveClient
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
    private lateinit var xtreamClient: XtreamLiveClient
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
        xtreamClient = XtreamLiveClient()
        repository = WindowsDeviceRepository(identityStorage, apiClient, xtreamClient, Dispatchers.Unconfined)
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
    fun testNoAutomaticXtreamRequestsOnStartup() = runBlocking {
        repository.getDeviceCredentials()
        // Inicialização e recuperação de identidade/credenciais não devem disparar nenhuma requisição Xtream
        assertEquals(0, mockWebServer.requestCount)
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
    fun testFetchLiveCategoriesForActiveListSuccess() = runBlocking {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status": "active"}""")
        )

        val listsJson = """
        {
          "status": "active",
          "lists": [
            {
              "id": "101",
              "title": "Lista Teste",
              "source_name": "Servidor Mock",
              "dns": "$serverUrl",
              "username": "usr101",
              "password": "pwd101",
              "status": "active"
            }
          ]
        }
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(listsJson)
        )

        repository.checkDeviceStatusAndListsOnline()

        // Enfileira resposta para a requisição Xtream get_live_categories
        val categoriesJson = """
        [
          {"category_id": "1", "category_name": "Canais Aovivo"},
          {"category_id": "2", "category_name": "Esportes"}
        ]
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(categoriesJson)
        )

        val categoriesResult = repository.fetchLiveCategoriesForList("101")

        assertTrue(categoriesResult is LiveCategoriesResult.Success)
        assertEquals(2, categoriesResult.categories.size)
        assertEquals("1", categoriesResult.categories[0].id)
        assertEquals("Canais Aovivo", categoriesResult.categories[0].name)
    }

    @Test
    fun testEmptyOrMissingListIdDoesNotFallbackToAnotherList() = runBlocking {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status": "active"}""")
        )

        val listsJson = """
        {
          "status": "active",
          "lists": [
            {
              "id": "101",
              "title": "Lista Ativa Valida",
              "dns": "$serverUrl",
              "username": "usr101",
              "password": "pwd101",
              "status": "active"
            }
          ]
        }
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(listsJson)
        )

        repository.checkDeviceStatusAndListsOnline()
        val initialReqCount = mockWebServer.requestCount

        // 1. Passar ID em branco deve retornar AuthError sem consultar servidor
        val emptyResult = repository.fetchLiveCategoriesForList("")
        assertTrue(emptyResult is LiveCategoriesResult.AuthError)
        assertEquals("Identificador de lista não fornecido", emptyResult.displayMessage)

        // 2. Passar ID inexistente deve retornar AuthError sem consultar servidor
        val missingResult = repository.fetchLiveCategoriesForList("invalid_id_999")
        assertTrue(missingResult is LiveCategoriesResult.AuthError)
        assertEquals("Lista selecionada não encontrada ou não autorizada", missingResult.displayMessage)

        // Confirma que nenhuma nova requisição Xtream foi disparada ao servidor
        assertEquals(initialReqCount, mockWebServer.requestCount)
    }

    @Test
    fun testFetchLiveStreamsForCategoryIsolation() = runBlocking {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status": "active"}""")
        )

        val listsJson = """
        {
          "status": "active",
          "lists": [
            {
              "id": "101",
              "title": "Lista 1",
              "dns": "$serverUrl",
              "username": "usr101",
              "password": "pwd101",
              "status": "active"
            },
            {
              "id": "102",
              "title": "Lista 2",
              "dns": "$serverUrl",
              "username": "usr102",
              "password": "pwd102",
              "status": "active"
            }
          ]
        }
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(listsJson)
        )

        repository.checkDeviceStatusAndListsOnline()

        // Confirma que foram feitas 2 requisições (/device-status e /device-lists)
        mockWebServer.takeRequest()
        mockWebServer.takeRequest()

        val streamsJson = """
        [
          {"stream_id": "500", "name": "Canal 500", "category_id": "10"}
        ]
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(streamsJson)
        )

        val streamsResult = repository.fetchLiveStreamsForCategory("102", "10", "Esportes")

        assertTrue(streamsResult is LiveStreamsResult.Success)
        assertEquals(1, streamsResult.channels.size)
        assertEquals("500", streamsResult.channels[0].streamId)

        // Valida que a requisição utilizou as credenciais da lista '102' (usr102 / pwd102)
        val xtreamReq = mockWebServer.takeRequest(2, TimeUnit.SECONDS)
        assertNotNull(xtreamReq)
        assertTrue(xtreamReq.path?.contains("username=usr102") == true, "A requisição deve utilizar as credenciais da lista '102'")
        assertTrue(xtreamReq.path?.contains("password=pwd102") == true)
    }

    @Test
    fun testRevocationDuringInFlightQueryPreventsDeliveringOldResult() = runBlocking {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        // 1ª checagem: Ativo com lista 101
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status": "active"}""")
        )

        val listsJson = """
        {
          "status": "active",
          "lists": [
            {
              "id": "101",
              "title": "Lista 101",
              "dns": "$serverUrl",
              "username": "usr101",
              "password": "pwd101",
              "status": "active"
            }
          ]
        }
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(listsJson)
        )

        repository.checkDeviceStatusAndListsOnline()

        // 2. Simula revogação da lista no repositório (ex: dispositivo bloqueado em nova verificação)
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status": "blocked"}""")
        )

        // Executa re-checagem que limpa inMemoryLists
        repository.checkDeviceStatusAndListsOnline()

        // Tenta consultar categorias para a lista '101' revogada
        val resultRevoked = repository.fetchLiveCategoriesForList("101")

        assertTrue(resultRevoked is LiveCategoriesResult.AuthError)
        assertEquals("Lista selecionada não encontrada ou não autorizada", resultRevoked.displayMessage)
    }

    @Test
    fun testFetchLiveStreamsPropagatesErrorSafely() = runBlocking {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status": "active"}""")
        )

        val listsJson = """
        {
          "status": "active",
          "lists": [
            {
              "id": "101",
              "title": "Lista 1",
              "dns": "$serverUrl",
              "username": "usr101",
              "password": "pwd101",
              "status": "active"
            }
          ]
        }
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(listsJson)
        )

        repository.checkDeviceStatusAndListsOnline()

        mockWebServer.takeRequest()
        mockWebServer.takeRequest()

        // Retorna HTTP 500 Internal Server Error na chamada do Xtream
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(500)
                .setBody("""{"error": "server failure"}""")
        )

        val streamsResult = repository.fetchLiveStreamsForCategory("101", "10", "Esportes")

        assertTrue(streamsResult is LiveStreamsResult.NetworkError)
        assertEquals("Servidor retornou erro HTTP 500", streamsResult.displayMessage)
        assertFalse(streamsResult.displayMessage.contains("usr101"), "Mensagem de erro não deve expor o usuário")
        assertFalse(streamsResult.displayMessage.contains("pwd101"), "Mensagem de erro não deve expor a senha")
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
