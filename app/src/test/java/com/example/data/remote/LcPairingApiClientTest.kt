package com.example.data.remote

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class LcPairingApiClientTest {

    private lateinit var server: MockWebServer
    private lateinit var api: LcPairingApiClient

    private val deviceId = "AA:BB:CC:DD:EE:FF"
    private val deviceKey = "987654"

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()

        api = LcPairingApiClient(
            baseUrl = server.url("/").toString().trimEnd('/')
        )
    }

    @After
    fun teardown() {
        server.shutdown()
    }

    @Test
    fun notRegistered() = assertStatus(
        "not_registered",
        PairingDeviceStatus.NOT_REGISTERED
    )

    @Test
    fun pending() = assertStatus(
        "pending",
        PairingDeviceStatus.PENDING
    )

    @Test
    fun active() = assertStatus(
        "active",
        PairingDeviceStatus.ACTIVE
    )

    @Test
    fun expired() = assertStatus(
        "expired",
        PairingDeviceStatus.EXPIRED
    )

    @Test
    fun blocked() = assertStatus(
        "blocked",
        PairingDeviceStatus.BLOCKED
    )

    @Test
    fun unknownStatusIsRejected() {
        enqueueJson("""{"status":"unexpected"}""")

        val result = api.checkPairingDeviceStatus(deviceId, deviceKey)

        assertTrue(result is PairingStatusResult.Error)
        assertEquals(
            "unknown_status",
            (result as PairingStatusResult.Error).errorCode
        )
    }

    @Test
    fun invalidJsonIsRejected() {
        enqueueJson("invalid-json")

        val result = api.checkPairingDeviceStatus(deviceId, deviceKey)

        assertTrue(result is PairingStatusResult.Error)
        assertEquals(
            "invalid_response",
            (result as PairingStatusResult.Error).errorCode
        )
    }

    @Test
    fun rateLimitIsHandled() {
        enqueueJson("""{"error":"too_many_requests"}""", 429)

        val result = api.checkPairingDeviceStatus(deviceId, deviceKey)

        assertTrue(result is PairingStatusResult.Error)

        result as PairingStatusResult.Error

        assertEquals(429, result.httpCode)
        assertEquals("too_many_requests", result.errorCode)
    }

    @Test
    fun statusRequestContainsCredentialsAndApiKey() {
        enqueueJson("""{"status":"not_registered"}""")

        api.checkPairingDeviceStatus(deviceId, deviceKey)

        val request = server.takeRequest(2, TimeUnit.SECONDS)
        assertNotNull(request)

        request!!

        assertEquals("POST", request.method)
        assertEquals("/api/public/device-status", request.path)
        assertEquals("application/json", request.getHeader("Content-Type")?.substringBefore(';'))

        val body = JSONObject(request.body.readUtf8())

        assertEquals(deviceId, body.getString("device_id"))
        assertEquals(deviceKey, body.getString("key"))

        assertFalse(request.getHeader("apikey").isNullOrBlank())
    }

    @Test
    fun tokenSuccessContainsValidDataAndRequest() {
        enqueueJson(
            """{"status":"ok","pairing_url":"https://painel.lcstreaming.com.br/parear#t=testToken123","code":"27UQEN","expires_at":"2026-11-10T12:49:55.123Z"}"""
        )

        val result = api.requestPairingToken(
            deviceId = deviceId,
            key = deviceKey,
            platform = "android",
            installId = "c1f8e4a9-83bc-42d1-9b16-736284a0c841"
        )

        assertTrue(result is PairingTokenResult.Success)
        result as PairingTokenResult.Success

        assertEquals("27UQEN", result.code)
        assertEquals("2026-11-10T12:49:55.123Z", result.expiresAt)
        assertTrue(result.pairingUrl.contains("/parear#t="))

        val request = server.takeRequest(2, TimeUnit.SECONDS)
        assertNotNull(request)
        request!!

        assertEquals("POST", request.method)
        assertEquals("/api/public/pairing-token", request.path)

        val body = JSONObject(request.body.readUtf8())

        assertEquals(deviceId, body.getString("device_id"))
        assertEquals(deviceKey, body.getString("key"))
        assertEquals("android", body.getString("platform"))
        assertEquals(
            "c1f8e4a9-83bc-42d1-9b16-736284a0c841",
            body.getString("install_id")
        )
        assertFalse(request.getHeader("apikey").isNullOrBlank())
    }

    @Test
    fun tokenInvalidRequestIsHandled() =
        assertTokenError(400, "invalid_request")

    @Test
    fun tokenUnauthorizedIsHandled() =
        assertTokenError(401, "unauthorized")

    @Test
    fun tokenPayloadTooLargeIsHandled() =
        assertTokenError(413, "payload_too_large")

    @Test
    fun tokenRateLimitIsHandled() =
        assertTokenError(429, "too_many_requests")

    @Test
    fun tokenUnavailableIsHandled() =
        assertTokenError(503, "unavailable")

    @Test
    fun tokenInvalidResponseIsRejected() {
        enqueueJson("""{"status":"ok","code":"27UQEN"}""")

        val result = api.requestPairingToken(
            deviceId,
            deviceKey,
            "android",
            "c1f8e4a9-83bc-42d1-9b16-736284a0c841"
        )

        assertTrue(result is PairingTokenResult.Error)
        assertEquals(
            "invalid_response",
            (result as PairingTokenResult.Error).errorCode
        )
    }

    private fun assertTokenError(httpCode: Int, errorCode: String) {
        enqueueJson("""{"error":"$errorCode"}""", httpCode)

        val result = api.requestPairingToken(
            deviceId,
            deviceKey,
            "android",
            "c1f8e4a9-83bc-42d1-9b16-736284a0c841"
        )

        assertTrue(result is PairingTokenResult.Error)
        result as PairingTokenResult.Error

        assertEquals(httpCode, result.httpCode)
        assertEquals(errorCode, result.errorCode)
    }
    private fun assertStatus(
        rawStatus: String,
        expected: PairingDeviceStatus
    ) {
        enqueueJson("""{"status":"$rawStatus"}""")

        val result = api.checkPairingDeviceStatus(deviceId, deviceKey)

        assertTrue(result is PairingStatusResult.Success)
        assertEquals(
            expected,
            (result as PairingStatusResult.Success).status
        )
    }

    private fun enqueueJson(body: String, statusCode: Int = 200) {
        server.enqueue(
            MockResponse()
                .setResponseCode(statusCode)
                .setHeader("Content-Type", "application/json")
                .setBody(body)
        )
    }
}