package com.lcplayer.windows.network

import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.model.DeviceListModel
import com.lcplayer.windows.model.ListStatus
import com.lcplayer.windows.model.formatAppExpiration
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WindowsLcAdminApiClientTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var apiClient: WindowsLcAdminApiClient

    @BeforeTest
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()
        val baseUrl = mockWebServer.url("/").toString()
        apiClient = WindowsLcAdminApiClient(baseUrl = baseUrl)
    }

    @AfterTest
    fun tearDown() {
        mockWebServer.shutdown()
    }

    @Test
    fun testCheckDeviceStatusSuccessActive() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status": "active"}""")
        )

        val response = apiClient.checkDeviceStatus("AA:BB:CC:DD:EE:FF", "728491")

        assertTrue(response is WindowsLcAdminResponse.Success)
        assertEquals(200, response.httpCode)
        assertEquals(ActivationStatus.ACTIVE, response.activationStatus)
        assertEquals("Dispositivo ativado", response.displayMessage)

        val recordedRequest = mockWebServer.takeRequest(2, TimeUnit.SECONDS)
        assertNotNull(recordedRequest)
        assertEquals("POST", recordedRequest.method)
        assertEquals("/api/public/device-status", recordedRequest.path)

        val requestJson = JSONObject(recordedRequest.body.readUtf8())
        assertEquals("AA:BB:CC:DD:EE:FF", requestJson.getString("device_id"))
        assertEquals("728491", requestJson.getString("key"))
    }

    @Test
    fun testCheckDeviceStatusSuccessActiveVariants() {
        for (statusValue in listOf("active", "ativo")) {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"status": "$statusValue"}""")
            )

            val response = apiClient.checkDeviceStatus("AA:BB:CC:DD:EE:FF", "728491")
            assertTrue(response is WindowsLcAdminResponse.Success)
            assertEquals(ActivationStatus.ACTIVE, response.activationStatus)
            assertEquals("Dispositivo ativado", response.displayMessage)
        }
    }

    @Test
    fun testCheckDeviceStatusNonActiveStatusValuesDoNotGrantActiveStatus() {
        for (nonActiveValue in listOf("ok", "success", "1")) {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"status": "$nonActiveValue"}""")
            )

            val response = apiClient.checkDeviceStatus("AA:BB:CC:DD:EE:FF", "728491")
            assertTrue(response is WindowsLcAdminResponse.Success)
            assertEquals(
                ActivationStatus.WAITING_ACTIVATION,
                response.activationStatus,
                "O valor '$nonActiveValue' não deve resultar em ACTIVE"
            )
            assertEquals("Aguardando ativação", response.displayMessage)
        }
    }

    @Test
    fun testCheckDeviceStatusSuccessWaiting() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status": "pending"}""")
        )

        val response = apiClient.checkDeviceStatus("AA:BB:CC:DD:EE:FF", "728491")

        assertTrue(response is WindowsLcAdminResponse.Success)
        assertEquals(ActivationStatus.WAITING_ACTIVATION, response.activationStatus)
        assertEquals("Aguardando ativação", response.displayMessage)
    }

    @Test
    fun testCheckDeviceStatusSuccessBlocked() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status": "blocked"}""")
        )

        val response = apiClient.checkDeviceStatus("AA:BB:CC:DD:EE:FF", "728491")

        assertTrue(response is WindowsLcAdminResponse.Success)
        assertEquals(ActivationStatus.BLOCKED, response.activationStatus)
        assertEquals("Dispositivo bloqueado", response.displayMessage)
    }

    @Test
    fun testCheckDeviceStatusSuccessExpired() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status": "expired"}""")
        )

        val response = apiClient.checkDeviceStatus("AA:BB:CC:DD:EE:FF", "728491")

        assertTrue(response is WindowsLcAdminResponse.Success)
        assertEquals(ActivationStatus.EXPIRED, response.activationStatus)
        assertEquals("Acesso vencido", response.displayMessage)
    }

    @Test
    fun testCheckDeviceStatusUnknownStatusDefaultsToWaiting() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status": "STATUS_DESCONHECIDO"}""")
        )

        val response = apiClient.checkDeviceStatus("AA:BB:CC:DD:EE:FF", "728491")

        assertTrue(response is WindowsLcAdminResponse.Success)
        assertEquals(ActivationStatus.WAITING_ACTIVATION, response.activationStatus)
    }

    @Test
    fun testCheckDeviceStatusMalformedJsonReturnsError() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{ CORRUPTED JSON }""")
        )

        val response = apiClient.checkDeviceStatus("AA:BB:CC:DD:EE:FF", "728491")

        assertTrue(response is WindowsLcAdminResponse.Error)
        assertEquals(200, response.httpCode)
        assertEquals("Resposta do servidor inválida", response.displayMessage)
    }

    @Test
    fun testCheckDeviceStatusHttp400ReturnsError() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"error": "bad_request"}""")
        )

        val response = apiClient.checkDeviceStatus("AA:BB:CC:DD:EE:FF", "728491")

        assertTrue(response is WindowsLcAdminResponse.Error)
        assertEquals(400, response.httpCode)
        assertEquals("Erro na verificação", response.displayMessage)
    }

    @Test
    fun testCheckDeviceStatusHttp401ReturnsError() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"error": "unauthorized"}""")
        )

        val response = apiClient.checkDeviceStatus("AA:BB:CC:DD:EE:FF", "728491")

        assertTrue(response is WindowsLcAdminResponse.Error)
        assertEquals(401, response.httpCode)
        assertEquals("Erro de autorização", response.displayMessage)
    }

    @Test
    fun testCheckDeviceStatusHttp429ReturnsError() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(429)
                .setBody("""{"error": "too_many_requests"}""")
        )

        val response = apiClient.checkDeviceStatus("AA:BB:CC:DD:EE:FF", "728491")

        assertTrue(response is WindowsLcAdminResponse.Error)
        assertEquals(429, response.httpCode)
        assertEquals("Muitas tentativas. Tente novamente.", response.displayMessage)
    }

    @Test
    fun testCheckDeviceStatusHttp503ReturnsError() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(503)
                .setBody("""{"error": "service_unavailable"}""")
        )

        val response = apiClient.checkDeviceStatus("AA:BB:CC:DD:EE:FF", "728491")

        assertTrue(response is WindowsLcAdminResponse.Error)
        assertEquals(503, response.httpCode)
        assertEquals("Serviço temporariamente indisponível", response.displayMessage)
    }

    @Test
    fun testCheckDeviceStatusNetworkExceptionReturnsError() {
        mockWebServer.shutdown() // Força falha de conexão I/O

        val response = apiClient.checkDeviceStatus("AA:BB:CC:DD:EE:FF", "728491")

        assertTrue(response is WindowsLcAdminResponse.Error)
        assertTrue(response.isNetworkOrTimeout)
        assertEquals("Erro de conexão", response.displayMessage)
    }

    // --- TESTES DE LISTAS (fetchDeviceLists) ---

    @Test
    fun testListStatusFromStringUnknownValuesReturnUnknown() {
        assertEquals(ListStatus.ACTIVE, ListStatus.fromString("active"))
        assertEquals(ListStatus.ACTIVE, ListStatus.fromString("ativo"))
        assertEquals(ListStatus.ACTIVE, ListStatus.fromString("ativa"))
        assertEquals(ListStatus.BLOCKED, ListStatus.fromString("blocked"))
        assertEquals(ListStatus.BLOCKED, ListStatus.fromString("bloqueado"))
        assertEquals(ListStatus.EXPIRED, ListStatus.fromString("expired"))

        // Status desconhecidos DEVEM resultar em UNKNOWN e NUNCA em ACTIVE
        assertEquals(ListStatus.UNKNOWN, ListStatus.fromString("DESCONHECIDO"))
        assertEquals(ListStatus.UNKNOWN, ListStatus.fromString("invalid_status"))
        assertEquals(ListStatus.UNKNOWN, ListStatus.fromString(""))
        assertEquals(ListStatus.UNKNOWN, ListStatus.fromString(null))
    }

    @Test
    fun testFetchDeviceListsSuccessWithMultipleListsAndSorting() {
        val mockResponseBody = """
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
                .setBody(mockResponseBody)
        )

        val response = apiClient.fetchDeviceLists("AA:BB:CC:DD:EE:FF", "728491")

        assertTrue(response is WindowsLcAdminListsResponse.Success)
        assertEquals(200, response.httpCode)
        assertEquals(ActivationStatus.ACTIVE, response.deviceStatus)
        assertEquals(2, response.lists.size)

        // Verifica que foram ordenadas por display_order (101 primeiro, depois 102)
        assertEquals("101", response.lists[0].id)
        assertEquals("Lista Principal", response.lists[0].title)
        assertEquals("Ilimitado", response.lists[0].formattedExpiration)

        assertEquals("102", response.lists[1].id)
        assertEquals("Lista Secundaria", response.lists[1].title)
        assertEquals("31/12/2030", response.lists[1].formattedExpiration)

        val recordedRequest = mockWebServer.takeRequest(2, TimeUnit.SECONDS)
        assertNotNull(recordedRequest)
        assertEquals("POST", recordedRequest.method)
        assertEquals("/api/public/device-lists", recordedRequest.path)
    }

    @Test
    fun testFetchDeviceListsSuccessEmptyListsArray() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status": "active", "lists": []}""")
        )

        val response = apiClient.fetchDeviceLists("AA:BB:CC:DD:EE:FF", "728491")

        assertTrue(response is WindowsLcAdminListsResponse.Success)
        assertEquals(ActivationStatus.ACTIVE, response.deviceStatus)
        assertTrue(response.lists.isEmpty())
        assertEquals("Nenhuma lista configurada", response.displayMessage)
    }

    @Test
    fun testFetchDeviceListsMissingOrNullListsFieldReturnsError() {
        // Teste 1: campo 'lists' ausente no JSON
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status": "active"}""")
        )
        val resp1 = apiClient.fetchDeviceLists("AA:BB:CC:DD:EE:FF", "728491")
        assertTrue(resp1 is WindowsLcAdminListsResponse.Error)
        assertEquals("Erro ao carregar listas", resp1.displayMessage)

        // Teste 2: campo 'lists' é null
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status": "active", "lists": null}""")
        )
        val resp2 = apiClient.fetchDeviceLists("AA:BB:CC:DD:EE:FF", "728491")
        assertTrue(resp2 is WindowsLcAdminListsResponse.Error)
        assertEquals("Erro ao carregar listas", resp2.displayMessage)

        // Teste 3: campo 'lists' não é um JSONArray (ex: string)
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status": "active", "lists": "not_an_array"}""")
        )
        val resp3 = apiClient.fetchDeviceLists("AA:BB:CC:DD:EE:FF", "728491")
        assertTrue(resp3 is WindowsLcAdminListsResponse.Error)
        assertEquals("Erro ao carregar listas", resp3.displayMessage)
    }

    @Test
    fun testFetchDeviceListsInvalidItemTypeInListsReturnsError() {
        // Elemento no array 'lists' não é um JSONObject (ex: string simples)
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status": "active", "lists": ["string_item_in_array"]}""")
        )

        val response = apiClient.fetchDeviceLists("AA:BB:CC:DD:EE:FF", "728491")

        assertTrue(response is WindowsLcAdminListsResponse.Error)
        assertEquals("Erro ao carregar listas", response.displayMessage)
    }

    @Test
    fun testFetchDeviceListsMissingOrBlankIdInListReturnsError() {
        // Cenário 1: ID ausente
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status": "active", "lists": [{"title": "Lista Sem ID"}]}""")
        )
        val resp1 = apiClient.fetchDeviceLists("AA:BB:CC:DD:EE:FF", "728491")
        assertTrue(resp1 is WindowsLcAdminListsResponse.Error)
        assertEquals("Erro ao carregar listas", resp1.displayMessage)

        // Cenário 2: ID em branco ""
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status": "active", "lists": [{"id": "   ", "title": "Lista ID Vazio"}]}""")
        )
        val resp2 = apiClient.fetchDeviceLists("AA:BB:CC:DD:EE:FF", "728491")
        assertTrue(resp2 is WindowsLcAdminListsResponse.Error)
        assertEquals("Erro ao carregar listas", resp2.displayMessage)

        // Cenário 3: ID nulo
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status": "active", "lists": [{"id": null, "title": "Lista ID Nulo"}]}""")
        )
        val resp3 = apiClient.fetchDeviceLists("AA:BB:CC:DD:EE:FF", "728491")
        assertTrue(resp3 is WindowsLcAdminListsResponse.Error)
        assertEquals("Erro ao carregar listas", resp3.displayMessage)
    }

    @Test
    fun testFetchDeviceListsStatusContractVariants() {
        for (okVariant in listOf("active", "ativo", "ok", "success", "1")) {
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"status": "$okVariant", "lists": []}""")
            )

            val response = apiClient.fetchDeviceLists("AA:BB:CC:DD:EE:FF", "728491")
            assertTrue(response is WindowsLcAdminListsResponse.Success)
            assertEquals(ActivationStatus.ACTIVE, response.deviceStatus)
        }
    }

    @Test
    fun testFormatAppExpirationRules() {
        assertEquals("Ilimitado", formatAppExpiration(null))
        assertEquals("Ilimitado", formatAppExpiration(""))
        assertEquals("Ilimitado", formatAppExpiration("   "))
        assertEquals("Ilimitado", formatAppExpiration("INVALID_DATE"))
        assertEquals("Ilimitado", formatAppExpiration("2099-12-31T23:59:59Z")) // > 10 anos no futuro
        assertEquals("31/12/2028", formatAppExpiration("2028-12-31T23:59:59Z"))
    }

    @Test
    fun testDeviceListModelToStringMasksCredentials() {
        val list = DeviceListModel(
            id = "1",
            title = "Lista Teste",
            sourceName = "Servidor",
            dns = "http://supersecret.com:8080",
            username = "secret_user",
            password = "secret_password",
            status = ListStatus.ACTIVE,
            displayOrder = 1
        )

        val str = list.toString()

        assertTrue(str.contains("dns='***'"))
        assertTrue(str.contains("username='***'"))
        assertTrue(str.contains("password='***'"))
        assertFalse(str.contains("secret_user"))
        assertFalse(str.contains("secret_password"))
        assertFalse(str.contains("supersecret.com"))
    }

    @Test
    fun testFetchDeviceListsHttp400ReturnsError() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"error": "bad_request"}""")
        )

        val response = apiClient.fetchDeviceLists("AA:BB:CC:DD:EE:FF", "728491")

        assertTrue(response is WindowsLcAdminListsResponse.Error)
        assertEquals(400, response.httpCode)
        assertEquals("Erro ao carregar listas", response.displayMessage)
    }

    @Test
    fun testFetchDeviceListsHttp401ReturnsError() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"error": "unauthorized"}""")
        )

        val response = apiClient.fetchDeviceLists("AA:BB:CC:DD:EE:FF", "728491")

        assertTrue(response is WindowsLcAdminListsResponse.Error)
        assertEquals(401, response.httpCode)
        assertEquals("Erro de conexão", response.displayMessage)
    }

    @Test
    fun testFetchDeviceListsHttp429ReturnsError() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(429)
                .setBody("""{"error": "too_many_requests"}""")
        )

        val response = apiClient.fetchDeviceLists("AA:BB:CC:DD:EE:FF", "728491")

        assertTrue(response is WindowsLcAdminListsResponse.Error)
        assertEquals(429, response.httpCode)
        assertEquals("Muitas tentativas. Tente novamente em alguns instantes.", response.displayMessage)
    }

    @Test
    fun testFetchDeviceListsHttp503ReturnsError() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(503)
                .setBody("""{"error": "service_unavailable"}""")
        )

        val response = apiClient.fetchDeviceLists("AA:BB:CC:DD:EE:FF", "728491")

        assertTrue(response is WindowsLcAdminListsResponse.Error)
        assertEquals(503, response.httpCode)
        assertEquals("Serviço temporariamente indisponível", response.displayMessage)
    }

    @Test
    fun testFetchDeviceListsNetworkExceptionReturnsError() {
        mockWebServer.shutdown()

        val response = apiClient.fetchDeviceLists("AA:BB:CC:DD:EE:FF", "728491")

        assertTrue(response is WindowsLcAdminListsResponse.Error)
        assertTrue(response.isNetworkOrTimeout)
        assertEquals("Erro de conexão", response.displayMessage)
    }

    @Test
    fun testFetchDeviceListsMalformedJsonReturnsError() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{ CORRUPTED JSON }""")
        )

        val response = apiClient.fetchDeviceLists("AA:BB:CC:DD:EE:FF", "728491")

        assertTrue(response is WindowsLcAdminListsResponse.Error)
        assertEquals("Erro ao carregar listas", response.displayMessage)
    }
}
