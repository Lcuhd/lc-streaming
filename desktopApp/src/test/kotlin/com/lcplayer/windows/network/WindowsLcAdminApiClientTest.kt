package com.lcplayer.windows.network

import com.lcplayer.windows.model.ActivationStatus
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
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
}
