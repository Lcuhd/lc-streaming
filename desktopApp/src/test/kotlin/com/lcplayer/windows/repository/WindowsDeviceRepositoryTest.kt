package com.lcplayer.windows.repository

import com.lcplayer.windows.identity.WindowsIdentityStorage
import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.model.DeviceListModel
import com.lcplayer.windows.model.ListStatus
import com.lcplayer.windows.model.LiveCategoriesResult
import com.lcplayer.windows.model.LiveStreamsResult
import com.lcplayer.windows.model.SeriesCategoriesResult
import com.lcplayer.windows.model.SeriesDetailsResult
import com.lcplayer.windows.model.SeriesStreamsResult
import com.lcplayer.windows.model.ShortEpgFetchResult
import com.lcplayer.windows.model.VodCategoriesResult
import com.lcplayer.windows.model.VodDetailsResult
import com.lcplayer.windows.model.VodStreamsResult
import com.lcplayer.windows.network.WindowsLcAdminApiClient
import com.lcplayer.windows.network.WindowsLcAdminListsResponse
import com.lcplayer.windows.network.XtreamLiveClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
        repository = WindowsDeviceRepository(identityStorage, apiClient, xtreamLiveClient = xtreamClient, ioDispatcher = Dispatchers.Unconfined)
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

    // --- TESTES DA ETAPA 7.2A: RESOLUÇÃO SEGURA DE URLS DE REPRODUÇÃO (PLAYBACK URLS) ---

    @Test
    fun testBuildLiveStreamPlaybackUrlStandardAndCustomExtension() {
        val urlM3u8 = XtreamLiveClient.buildLiveStreamPlaybackUrl(
            dns = "http://servidor-teste.com:8080/",
            username = "usr123",
            password = "pwd123",
            streamId = "5001",
            extension = "m3u8"
        )
        assertEquals("http://servidor-teste.com:8080/live/usr123/pwd123/5001.m3u8", urlM3u8)

        val urlTs = XtreamLiveClient.buildLiveStreamPlaybackUrl(
            dns = "https://play.provider.net",
            username = "usr123",
            password = "pwd123",
            streamId = "5001",
            extension = ".ts"
        )
        assertEquals("https://play.provider.net/live/usr123/pwd123/5001.ts", urlTs)
    }

    @Test
    fun testBuildLiveStreamPlaybackUrlSpacesEncodedAsPercent20AndPreservedCredentials() {
        // Valida que espaços no usuário e na senha são codificados como %20 (e NÃO como +), preservando espaços em credenciais secretas
        val urlSpaces = XtreamLiveClient.buildLiveStreamPlaybackUrl(
            dns = "http://servidor-teste.com",
            username = "user name",
            password = " p a s s ",
            streamId = "5001",
            extension = "m3u8"
        )
        assertEquals("http://servidor-teste.com/live/user%20name/%20p%20a%20s%20s%20/5001.m3u8", urlSpaces)
    }

    @Test
    fun testBuildLiveStreamPlaybackUrlSpecialCharactersEncoding() {
        val urlEncoded = XtreamLiveClient.buildLiveStreamPlaybackUrl(
            dns = "http://servidor-teste.com",
            username = "user@domain.com",
            password = "p#s\$w%rd",
            streamId = "9999",
            extension = "m3u8"
        )
        assertEquals("http://servidor-teste.com/live/user@domain.com/p%23s\$w%25rd/9999.m3u8", urlEncoded)
    }

    @Test
    fun testBuildLiveStreamPlaybackUrlEmptyExtensionOmitsDot() {
        val urlNoExt = XtreamLiveClient.buildLiveStreamPlaybackUrl(
            dns = "http://servidor-teste.com",
            username = "usr123",
            password = "pwd123",
            streamId = "5001",
            extension = ""
        )
        assertEquals("http://servidor-teste.com/live/usr123/pwd123/5001", urlNoExt)
    }

    @Test
    fun testBuildLiveStreamPlaybackUrlRejectsInvalidBaseAddressAndUnsupportedExtension() {
        // Endereços-base inválidos / malformados ou esquemas não HTTP/HTTPS devem retornar null
        assertNull(XtreamLiveClient.buildLiveStreamPlaybackUrl("invalid_url", "usr", "pwd", "5001", "m3u8"))
        assertNull(XtreamLiveClient.buildLiveStreamPlaybackUrl("ftp://server.com", "usr", "pwd", "5001", "m3u8"))
        assertNull(XtreamLiveClient.buildLiveStreamPlaybackUrl("http://", "usr", "pwd", "5001", "m3u8"))

        // Extensões de vídeo não suportadas (aceita apenas "m3u8", "ts" ou "")
        assertNull(XtreamLiveClient.buildLiveStreamPlaybackUrl("http://dns.com", "usr", "pwd", "5001", "mp4"))
        assertNull(XtreamLiveClient.buildLiveStreamPlaybackUrl("http://dns.com", "usr", "pwd", "5001", "mkv"))
        assertNull(XtreamLiveClient.buildLiveStreamPlaybackUrl("http://dns.com", "usr", "pwd", "5001", "m3u8_invalid"))
    }

    @Test
    fun testBuildLiveStreamPlaybackUrlInvalidOrBlankParametersReturnNull() {
        assertNull(XtreamLiveClient.buildLiveStreamPlaybackUrl("", "usr", "pwd", "5001", "m3u8"))
        assertNull(XtreamLiveClient.buildLiveStreamPlaybackUrl("http://dns.com", "", "pwd", "5001", "m3u8"))
        assertNull(XtreamLiveClient.buildLiveStreamPlaybackUrl("http://dns.com", "usr", "", "5001", "m3u8"))
        assertNull(XtreamLiveClient.buildLiveStreamPlaybackUrl("http://dns.com", "usr", "pwd", "   ", "m3u8"))
    }

    @Test
    fun testGetLiveStreamPlaybackUrlWithActiveList() = runBlocking {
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
              "title": "Lista Playback Test",
              "dns": "$serverUrl",
              "username": "usr_active",
              "password": "pwd_active",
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

        val playbackUrl = repository.getLiveStreamPlaybackUrl("101", "7001", "m3u8")
        assertNotNull(playbackUrl)
        assertEquals("$serverUrl/live/usr_active/pwd_active/7001.m3u8", playbackUrl)
    }

    @Test
    fun testGetLiveStreamPlaybackUrlIsolationAndRevocation() = runBlocking {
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
              "title": "Lista Valida",
              "dns": "$serverUrl",
              "username": "usr_valid",
              "password": "pwd_valid",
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

        // 1. Tentar obter URL para ID de lista inexistente retorna null
        assertNull(repository.getLiveStreamPlaybackUrl("invalid_list_999", "7001", "m3u8"))

        // 2. Tentar obter URL com streamId em branco retorna null
        assertNull(repository.getLiveStreamPlaybackUrl("101", "  ", "m3u8"))

        // 3. Simula revogação online
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status": "blocked"}""")
        )

        repository.checkDeviceStatusAndListsOnline()

        // 4. A lista revogada '101' foi limpa e não gera URL de playback
        assertNull(repository.getLiveStreamPlaybackUrl("101", "7001", "m3u8"))
    }

    // --- TESTES DA ETAPA 8.2: REPOSITÓRIO EPG ---

    @Test
    fun testFetchShortEpgForChannelSuccess() = runBlocking {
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
              "title": "Lista EPG Test",
              "dns": "$serverUrl",
              "username": "usr_epg",
              "password": "pwd_epg",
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

        val epgResponseJson = """
        {
          "epg_listings": [
            {
              "id": "100",
              "title": "Telejornal Matutino",
              "start_timestamp": 1700000000,
              "stop_timestamp": 1700003600
            }
          ]
        }
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(epgResponseJson)
        )

        val epgResult = repository.fetchShortEpgForChannel("101", "9001")

        assertTrue(epgResult is ShortEpgFetchResult.Success)
        assertEquals("9001", epgResult.streamId)
        assertNotNull(epgResult.currentProgram)
        assertEquals("Telejornal Matutino", epgResult.currentProgram.title)
    }

    @Test
    fun testFetchShortEpgForChannelRevokedListReturnsError() = runBlocking {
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

        // Passar ID de lista inexistente retorna erro
        val resultInvalid = repository.fetchShortEpgForChannel("invalid_list_999", "9001")
        assertTrue(resultInvalid is ShortEpgFetchResult.Error)
        assertEquals("Lista selecionada não encontrada ou não autorizada", resultInvalid.message)
    }

    // --- TESTES DA ETAPA 9.1: REPOSITÓRIO VOD (FILMES) ---

    @Test
    fun testFetchVodCategoriesForActiveListSuccess() = runBlocking {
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

        val vodCategoriesJson = """
        [
          {"category_id": "1", "category_name": "Ação"},
          {"category_id": "2", "category_name": "Comédia"}
        ]
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(vodCategoriesJson)
        )

        val vodCatResult = repository.fetchVodCategoriesForList("101")

        assertTrue(vodCatResult is VodCategoriesResult.Success)
        assertEquals(2, vodCatResult.categories.size)
        assertEquals("1", vodCatResult.categories[0].id)
        assertEquals("Ação", vodCatResult.categories[0].name)
    }

    @Test
    fun testFetchVodStreamsForCategorySuccess() = runBlocking {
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

        val vodStreamsJson = """
        [
          {"stream_id": "501", "name": "Homem de Ferro", "category_id": "1", "container_extension": "mkv"}
        ]
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(vodStreamsJson)
        )

        val vodStreamsResult = repository.fetchVodStreamsForCategory("101", "1", "Ação")

        assertTrue(vodStreamsResult is VodStreamsResult.Success)
        assertEquals("1", vodStreamsResult.categoryId)
        assertEquals(1, vodStreamsResult.movies.size)
        assertEquals("501", vodStreamsResult.movies[0].streamId)
        assertEquals("Homem de Ferro", vodStreamsResult.movies[0].name)
    }

    @Test
    fun testFetchVodDetailsForMovieSuccess() = runBlocking {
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

        val vodDetailsJson = """
        {
          "info": {
            "name": "Homem de Ferro",
            "plot": "Sinopse do filme Homem de Ferro.",
            "rating": "7.9"
          }
        }
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(vodDetailsJson)
        )

        val detailsResult = repository.fetchVodDetailsForMovie("101", "501")

        assertTrue(detailsResult is VodDetailsResult.Success)
        assertEquals("501", detailsResult.details.streamId)
        assertEquals("Homem de Ferro", detailsResult.details.title)
        assertEquals("Sinopse do filme Homem de Ferro.", detailsResult.details.plot)
    }

    @Test
    fun testGetVodStreamPlaybackUrlWithActiveList() = runBlocking {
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
              "title": "Lista Playback VOD Test",
              "dns": "$serverUrl",
              "username": "usr_vod",
              "password": "pwd_vod",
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

        val playbackUrl = repository.getVodStreamPlaybackUrl("101", "501", "mkv")
        assertNotNull(playbackUrl)
        assertEquals("$serverUrl/movie/usr_vod/pwd_vod/501.mkv", playbackUrl)
    }

    // --- TESTES DA ETAPA 10.1: REPOSITÓRIO SÉRIES ---

    @Test
    fun testFetchSeriesCategoriesForActiveListSuccess() = runBlocking {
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

        val seriesCategoriesJson = """
        [
          {"category_id": "10", "category_name": "Drama"},
          {"category_id": "20", "category_name": "Sci-Fi"}
        ]
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(seriesCategoriesJson)
        )

        val seriesCatResult = repository.fetchSeriesCategoriesForList("101")

        assertTrue(seriesCatResult is SeriesCategoriesResult.Success)
        assertEquals(2, seriesCatResult.categories.size)
        assertEquals("10", seriesCatResult.categories[0].id)
        assertEquals("Drama", seriesCatResult.categories[0].name)
    }

    @Test
    fun testFetchSeriesForCategorySuccess() = runBlocking {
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

        val seriesJson = """
        [
          {"series_id": "801", "name": "Breaking Bad", "category_id": "10", "genre": "Crime, Drama"}
        ]
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(seriesJson)
        )

        val seriesResult = repository.fetchSeriesForCategory("101", "10", "Drama")

        assertTrue(seriesResult is SeriesStreamsResult.Success)
        assertEquals("10", seriesResult.categoryId)
        assertEquals(1, seriesResult.seriesList.size)
        assertEquals("801", seriesResult.seriesList[0].seriesId)
        assertEquals("Breaking Bad", seriesResult.seriesList[0].name)
    }

    @Test
    fun testFetchSeriesDetailsForSeriesSuccess() = runBlocking {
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

        val seriesDetailsJson = """
        {
          "info": {
            "name": "Breaking Bad",
            "plot": "Professores e química."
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
                .setBody(seriesDetailsJson)
        )

        val detailsResult = repository.fetchSeriesDetailsForSeries("101", "801")

        assertTrue(detailsResult is SeriesDetailsResult.Success)
        assertEquals("801", detailsResult.details.seriesId)
        assertEquals("Breaking Bad", detailsResult.details.title)
        assertEquals(1, detailsResult.details.seasons.size)
        assertEquals(1, detailsResult.details.episodesBySeason[1]?.size)
    }

    @Test
    fun testFetchSeriesDetailsForSeriesRevokedAuthorizationFails() = runBlocking {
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

        // Simula revogação da lista no LC Admin na consulta posterior
        val revokedListsJson = """
        {
          "status": "active",
          "lists": []
        }
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status": "active"}""")
        )
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(revokedListsJson)
        )

        repository.checkDeviceStatusAndListsOnline()

        val detailsResult = repository.fetchSeriesDetailsForSeries("101", "801")

        assertTrue(detailsResult is SeriesDetailsResult.Error)
        assertEquals("Lista selecionada não encontrada ou não autorizada", detailsResult.displayMessage)
    }

    @Test
    fun testFetchSeriesDetailsForSeriesCredentialsChangeMidFlightFails() = runBlocking {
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

        // Resposta do get_series_info com delay de 250ms para bloquear no voo
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"info": {"name": "Breaking Bad"}}""")
                .setBodyDelay(250, TimeUnit.MILLISECONDS)
        )

        var detailsResult: SeriesDetailsResult? = null
        val job = launch(Dispatchers.IO) {
            detailsResult = repository.fetchSeriesDetailsForSeries("101", "801")
        }

        // Aguarda 50ms para a requisição HTTP conectar e ficar bloqueada no voo
        delay(50)

        // Simula atualização das credenciais da lista durante o voo
        val changedListsJson = """
        {
          "status": "active",
          "lists": [
            {
              "id": "101",
              "title": "Lista Teste",
              "dns": "$serverUrl",
              "username": "novo_usr",
              "password": "nova_pwd",
              "status": "active"
            }
          ]
        }
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status": "active"}""")
        )
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(changedListsJson)
        )
        repository.checkDeviceStatusAndListsOnline()

        job.join()

        // Valida que o resultado da PRÓPRIA requisição que estava no voo falha e rejeita os dados
        assertNotNull(detailsResult)
        assertTrue(detailsResult is SeriesDetailsResult.Error)
        assertEquals("Autorização da lista foi revogada durante a consulta", (detailsResult as SeriesDetailsResult.Error).displayMessage)
    }

    @Test
    fun testGetSeriesStreamPlaybackUrlWithActiveList() = runBlocking {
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
              "title": "Lista Series Playback Test",
              "dns": "$serverUrl",
              "username": "usr_series",
              "password": "pwd_series",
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

        val playbackUrl = repository.getSeriesStreamPlaybackUrl("101", "ep101", "mkv")
        assertNotNull(playbackUrl)
        assertEquals("$serverUrl/series/usr_series/pwd_series/ep101.mkv", playbackUrl)
    }

    @Test
    fun testGetSeriesStreamPlaybackUrlInactiveOrNonExistentListReturnsNull() = runBlocking {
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
              "title": "Lista Series Playback Test",
              "dns": "$serverUrl",
              "username": "usr_series",
              "password": "pwd_series",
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

        // Lista inexistente ID 999
        val playbackUrlNonExistent = repository.getSeriesStreamPlaybackUrl("999", "ep101", "mkv")
        kotlin.test.assertNull(playbackUrlNonExistent)
    }

    @Test
    fun testGetSeriesStreamPlaybackUrlInactiveListReturnsNull() = runBlocking {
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
              "title": "Lista Inativa Test",
              "dns": "$serverUrl",
              "username": "usr_series",
              "password": "pwd_series",
              "status": "expired"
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

        // Lista inativa com status 'expired'
        val playbackUrlInactive = repository.getSeriesStreamPlaybackUrl("101", "ep101", "mkv")
        kotlin.test.assertNull(playbackUrlInactive)
    }

    @Test
    fun testGetSeriesStreamPlaybackUrlMalformedExtensionReturnsNull() = runBlocking {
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
              "dns": "$serverUrl",
              "username": "usr_series",
              "password": "pwd_series",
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

        // Extensão malformada rejeitada sem fallback silencioso
        val playbackUrlMalformed = repository.getSeriesStreamPlaybackUrl("101", "ep101", "mkv/exe")
        kotlin.test.assertNull(playbackUrlMalformed)
    }

    @Test
    fun testGetSeriesStreamPlaybackUrlInactiveDeviceReturnsNull() = runBlocking {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        // 1. Simula dispositivo ACTIVE com lista 101 ACTIVE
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
              "title": "Lista Series Test",
              "dns": "$serverUrl",
              "username": "usr_series",
              "password": "pwd_series",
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

        // 2. Confirme que a URL de reprodução é gerada corretamente com dispositivo ativo
        val activePlaybackUrl = repository.getSeriesStreamPlaybackUrl("101", "ep101", "mkv")
        assertNotNull(activePlaybackUrl)

        // 3. Altere o status persistido do dispositivo para estado não autorizado via WindowsIdentityStorage sem limpar a lista em memória
        identityStorage.updateStatus(ActivationStatus.EXPIRED)

        // 4. Confirme que a lista 101 continua presente e ativa na memória
        val inMemoryLists = repository.getInMemoryLists()
        assertEquals(1, inMemoryLists.size)
        assertEquals("101", inMemoryLists[0].id)
        assertEquals(ListStatus.ACTIVE, inMemoryLists[0].status)

        // 5. Confirme que getSeriesStreamPlaybackUrl retorna null devido ao status inativo do dispositivo
        val playbackUrlWhenDeviceInactive = repository.getSeriesStreamPlaybackUrl("101", "ep101", "mkv")
        assertNull(playbackUrlWhenDeviceInactive)
    }
}
