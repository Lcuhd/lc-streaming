package com.example.ui.activation

import com.example.data.remote.LcPairingApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
class PairingControllerTest {

    private lateinit var server: MockWebServer
    private lateinit var scope: CoroutineScope

    private val deviceId = "AA:BB:CC:DD:EE:FF"
    private val deviceKey = "987654"
    private val installId = "c1f8e4a9-83bc-42d1-9b16-736284a0c841"
    private val pairingUrl =
        "https://painel.lcstreaming.com.br/parear#t=testToken123"

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }

    @After
    fun teardown() {
        scope.cancel()
        server.shutdown()
    }

    private fun createController(
        clock: () -> Long = System::currentTimeMillis
    ): PairingController {
        return PairingController(
            scope = scope,
            apiClient = LcPairingApiClient(
                baseUrl = server.url("/").toString().trimEnd('/')
            ),
            nowMillis = clock
        )
    }

    private fun enqueueToken(expiresAt: String) {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """{"status":"ok","pairing_url":"$pairingUrl","code":"27UQEN","expires_at":"$expiresAt"}"""
                )
        )
    }

    private fun formatUtc(millis: Long): String {
        val formatter = SimpleDateFormat(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            Locale.US
        )
        formatter.timeZone = TimeZone.getTimeZone("UTC")
        return formatter.format(Date(millis))
    }

    private fun request(controller: PairingController) {
        controller.requestToken(
            deviceId = deviceId,
            key = deviceKey,
            platform = "android",
            installId = installId
        )
    }

    @Test
    fun emptyCredentialsDoNotStartPairing() {
        val controller = createController()

        controller.requestToken("", "", "android", "")

        assertFalse(controller.state.value.isLoading)
        assertNull(controller.state.value.pairingUrl)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun stopClearsPairingState() {
        val controller = createController()

        controller.stop()

        assertEquals(PairingUiState(), controller.state.value)
    }

    @Test
    fun validTokenIsReceivedAndDuplicateRequestIsBlocked() = runBlocking {
        val now = System.currentTimeMillis()
        enqueueToken(formatUtc(now + 600_000L))

        val controller = createController { now }

        request(controller)

        withTimeout(5_000L) {
            controller.state.first { it.hasValidToken }
        }

        assertEquals(pairingUrl, controller.state.value.pairingUrl)
        assertEquals("27UQEN", controller.state.value.confirmationCode)
        assertEquals(600L, controller.state.value.remainingSeconds)

        request(controller)

        assertEquals(1, server.requestCount)

        controller.stop()
    }

    @Test
    fun tokenExpiresWithoutAutomaticRenewal() = runBlocking {
        val clock = AtomicLong(System.currentTimeMillis())
        enqueueToken(formatUtc(clock.get() + 600_000L))

        val controller = createController { clock.get() }

        request(controller)

        withTimeout(5_000L) {
            controller.state.first { it.hasValidToken }
        }

        clock.addAndGet(600_001L)

        withTimeout(3_000L) {
            controller.state.first { it.isExpired }
        }

        assertEquals(0L, controller.state.value.remainingSeconds)
        assertNull(controller.state.value.pairingUrl)
        assertNull(controller.state.value.confirmationCode)
        assertEquals(1, server.requestCount)

        controller.stop()
    }

    @Test
    fun stopDiscardsDelayedHttpResponse() = runBlocking {
        val now = System.currentTimeMillis()

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """{"status":"ok","pairing_url":"$pairingUrl","code":"27UQEN","expires_at":"${formatUtc(now + 600_000L)}"}"""
                )
                .setBodyDelay(500, TimeUnit.MILLISECONDS)
        )

        val controller = createController { now }

        request(controller)

        val received = server.takeRequest(5, TimeUnit.SECONDS)
        assertNotNull(received)

        controller.stop()

        delay(800L)

        assertEquals(PairingUiState(), controller.state.value)
    }

    @Test
    fun pollingWaitsTenSecondsBetweenRequests() = runBlocking {
        val now = System.currentTimeMillis()
        enqueueToken(formatUtc(now + 600_000L))

        server.enqueue(
            MockResponse().setBody("""{"status":"not_registered"}""")
        )
        server.enqueue(
            MockResponse().setBody("""{"status":"pending"}""")
        )

        val controller = createController()
        request(controller)

        withTimeout(5_000L) {
            controller.state.first { it.hasValidToken }
        }

        val tokenRequest = server.takeRequest(5, TimeUnit.SECONDS)
        assertNotNull(tokenRequest)
        assertEquals("/api/public/pairing-token", tokenRequest!!.path)

        controller.startPolling(deviceId, deviceKey)

        val first = server.takeRequest(5, TimeUnit.SECONDS)
        assertNotNull(first)
        assertEquals("/api/public/device-status", first!!.path)

        val start = System.nanoTime()
        val second = server.takeRequest(12, TimeUnit.SECONDS)
        val elapsedMillis =
            TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)

        assertNotNull(second)
        assertEquals("/api/public/device-status", second!!.path)
        assertTrue(
            "Polling ocorreu antes de 10 segundos: $elapsedMillis ms",
            elapsedMillis >= 9_000L
        )

        withTimeout(5_000L) {
            controller.state.first {
                it.deviceStatus == com.example.data.remote.PairingDeviceStatus.PENDING
            }
        }

        assertTrue(controller.state.value.isPolling)
        assertEquals(3, server.requestCount)
        controller.stop()
    }

    @Test
    fun pollingSequenceNotRegisteredToPendingToActive() = runBlocking {
        val now = System.currentTimeMillis()
        enqueueToken(formatUtc(now + 600_000L))

        server.enqueue(MockResponse().setBody("""{"status":"not_registered"}"""))
        server.enqueue(MockResponse().setBody("""{"status":"pending"}"""))
        server.enqueue(MockResponse().setBody("""{"status":"active"}"""))

        val controller = createController()
        request(controller)

        withTimeout(5_000L) {
            controller.state.first { it.hasValidToken }
        }

        controller.startPolling(deviceId, deviceKey)

        // Aguarda ate o status atingir PENDING (polling continua ativo)
        withTimeout(25_000L) {
            controller.state.first {
                it.deviceStatus == com.example.data.remote.PairingDeviceStatus.PENDING
            }
        }
        assertTrue(controller.state.value.isPolling)

        // Aguarda ate o status atingir ACTIVE (polling encerra)
        withTimeout(25_000L) {
            controller.state.first {
                it.deviceStatus == com.example.data.remote.PairingDeviceStatus.ACTIVE &&
                    !it.isPolling
            }
        }

        assertEquals(com.example.data.remote.PairingDeviceStatus.ACTIVE, controller.state.value.deviceStatus)
        assertFalse(controller.state.value.isPolling)

        controller.stop()
    }

    @Test
    fun notRegisteredStatusKeepsQrCodeVisible() = runBlocking {
        val now = System.currentTimeMillis()
        enqueueToken(formatUtc(now + 600_000L))

        server.enqueue(MockResponse().setBody("""{"status":"not_registered"}"""))

        val controller = createController { now }
        request(controller)

        withTimeout(5_000L) {
            controller.state.first { it.hasValidToken }
        }

        val initialUrl = controller.state.value.pairingUrl
        val initialCode = controller.state.value.confirmationCode

        controller.startPolling(deviceId, deviceKey)

        delay(1_000L)

        // Garante que NOT_REGISTERED nao oculta o token nem apaga o QR Code
        assertTrue(controller.state.value.hasValidToken)
        assertEquals(initialUrl, controller.state.value.pairingUrl)
        assertEquals(initialCode, controller.state.value.confirmationCode)
        assertNull(controller.state.value.deviceStatus)
        assertTrue(controller.state.value.isPolling)

        controller.stop()
    }

    @Test
    fun terminalStatusesStopPolling() = runBlocking {
        val statuses = listOf("active", "expired", "blocked")

        for (rawStatus in statuses) {
            val now = System.currentTimeMillis()
            enqueueToken(formatUtc(now + 600_000L))
            server.enqueue(
                MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"status":"$rawStatus"}""")
            )

            val controller = createController()
            request(controller)

            withTimeout(5_000L) {
                controller.state.first { it.hasValidToken }
            }

            val previousCount = server.requestCount
            controller.startPolling(deviceId, deviceKey)

            withTimeout(5_000L) {
                controller.state.first {
                    it.deviceStatus != null && !it.isPolling
                }
            }

            assertEquals(
                rawStatus.uppercase(),
                controller.state.value.deviceStatus?.name
            )
            assertEquals(previousCount + 1, server.requestCount)

            controller.startPolling(deviceId, deviceKey)
            assertEquals(previousCount + 1, server.requestCount)

            controller.stop()
        }
    }

    @Test
    fun stopCancelsPollingAndClearsState() = runBlocking {
        val now = System.currentTimeMillis()
        enqueueToken(formatUtc(now + 600_000L))

        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status":"not_registered"}""")
        )

        val controller = createController()
        request(controller)

        withTimeout(5_000L) {
            controller.state.first { it.hasValidToken }
        }

        controller.startPolling(deviceId, deviceKey)

        withTimeout(5_000L) {
            controller.state.first { it.isPolling }
        }

        controller.stop()

        assertEquals(PairingUiState(), controller.state.value)
        assertFalse(controller.state.value.isPolling)
    }
}