package com.lcplayer.windows.ui

import com.lcplayer.windows.identity.WindowsIdentityStorage
import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.network.WindowsLcAdminApiClient
import com.lcplayer.windows.repository.WindowsDeviceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.io.File
import kotlin.test.*

class ActivationAutoCheckTest {

    private lateinit var tempDir: File
    private lateinit var identityStorage: WindowsIdentityStorage
    private lateinit var mockWebServer: MockWebServer

    @BeforeTest
    fun setUp() {
        tempDir = File(System.getProperty("java.io.tmpdir"), "lcplayer_autocheck_test_${System.nanoTime()}")
        tempDir.mkdirs()
        tempDir.deleteOnExit()
        identityStorage = WindowsIdentityStorage(tempDir)

        mockWebServer = MockWebServer()
        mockWebServer.start()
    }

    @AfterTest
    fun tearDown() {
        try {
            mockWebServer.shutdown()
        } catch (_: Exception) {}
        tempDir.deleteRecursively()
    }

    @Test
    fun testRealAutoCheckTransitionFromPendingToActive() {
        runBlocking {
            System.setProperty("supabase.publishable.key", "test_key")

            val initialCreds = identityStorage.getOrInitializeCredentials()
            val originalDeviceId = initialCreds.deviceId
            val originalKey = initialCreds.key

            // Response 1: device status check returns pending (tick 1 at 5s)
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"status": "pending"}""")
            )
            // Response 2: auto-check polling returns active (tick 2 at 10s)
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"status": "active"}""")
            )
            // Response 3: fetch device lists returns 1 active list (tick 2 at 10s)
            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"status": "active", "lists": [{"id": "list-1", "title": "Lista 1", "source_name": "Servidor", "dns": "http://test", "username": "u", "password": "p", "status": "active"}]}""")
            )

            val apiClient = WindowsLcAdminApiClient(baseUrl = mockWebServer.url("/").toString())
            val testRepo = WindowsDeviceRepository(identityStorage = identityStorage, apiClient = apiClient)

            val testVm = ActivationViewModel(testRepo, scope = CoroutineScope(Dispatchers.IO), ioDispatcher = Dispatchers.IO)

            try {
                testVm.loadCredentialsSync()
                assertEquals(ActivationStatus.WAITING_ACTIVATION, testVm.uiState.value.credentials?.status)

                // Start real automatic polling
                testVm.startAutoCheckIfNeeded()

                // Await automatic polling execution (tick 1 at ~5s, tick 2 at ~10s) with 25s timeout
                withTimeout(25000) {
                    while (testVm.uiState.value.credentials?.status != ActivationStatus.ACTIVE) {
                        delay(100)
                    }
                }

                val finalState = testVm.uiState.value
                assertEquals(ActivationStatus.ACTIVE, finalState.credentials?.status)
                assertTrue(finalState.isOnlineConfirmed)
                assertFalse(finalState.isCheckingOnline)
                assertEquals(1, finalState.listSummaries.size)
                assertTrue(finalState.isHomeActive)
                assertEquals("list-1", finalState.selectedListId)
                assertEquals(originalDeviceId, finalState.credentials?.deviceId)
                assertEquals(originalKey, finalState.credentials?.key)
            } finally {
                testVm.stopAutoCheck()
                System.clearProperty("supabase.publishable.key")
            }
        }
    }
}
