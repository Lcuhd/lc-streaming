package com.lcplayer.windows.repository

import com.lcplayer.windows.identity.WindowsIdentityStorage
import com.lcplayer.windows.model.ActivationStatus
import com.lcplayer.windows.network.WindowsLcAdminApiClient
import com.lcplayer.windows.network.WindowsLcAdminResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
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
    fun testGetDeviceCredentialsReusesExistingIdentity() {
        runBlocking {
            val creds1 = repository.getDeviceCredentials()
            val creds2 = repository.getDeviceCredentials()

            assertEquals(creds1.deviceId, creds2.deviceId)
            assertEquals(creds1.key, creds2.key)
        }
    }

    @Test
    fun testCheckDeviceStatusOnlineSuccessActiveUpdatesLocalStorage() {
        runBlocking {
            val initialCreds = repository.getDeviceCredentials()
            assertEquals(ActivationStatus.WAITING_ACTIVATION, initialCreds.status)

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"status": "active"}""")
            )

            val response = repository.checkDeviceStatusOnline()

            assertTrue(response is WindowsLcAdminResponse.Success)
            assertEquals(ActivationStatus.ACTIVE, response.activationStatus)

            val updatedCreds = repository.getDeviceCredentials()
            assertEquals(ActivationStatus.ACTIVE, updatedCreds.status)
            assertEquals(initialCreds.deviceId, updatedCreds.deviceId)
            assertEquals(initialCreds.key, updatedCreds.key)
            assertEquals(initialCreds.createdAt, updatedCreds.createdAt)
        }
    }

    @Test
    fun testCheckDeviceStatusOnlineSuccessWaitingUpdatesLocalStorage() {
        runBlocking {
            repository.getDeviceCredentials()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"status": "pending"}""")
            )

            val response = repository.checkDeviceStatusOnline()

            assertTrue(response is WindowsLcAdminResponse.Success)
            assertEquals(ActivationStatus.WAITING_ACTIVATION, response.activationStatus)

            val updatedCreds = repository.getDeviceCredentials()
            assertEquals(ActivationStatus.WAITING_ACTIVATION, updatedCreds.status)
        }
    }

    @Test
    fun testCheckDeviceStatusOnlineSuccessBlockedUpdatesLocalStorage() {
        runBlocking {
            repository.getDeviceCredentials()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"status": "blocked"}""")
            )

            val response = repository.checkDeviceStatusOnline()

            assertTrue(response is WindowsLcAdminResponse.Success)
            assertEquals(ActivationStatus.BLOCKED, response.activationStatus)

            val updatedCreds = repository.getDeviceCredentials()
            assertEquals(ActivationStatus.BLOCKED, updatedCreds.status)
        }
    }

    @Test
    fun testCheckDeviceStatusOnlineSuccessExpiredUpdatesLocalStorage() {
        runBlocking {
            repository.getDeviceCredentials()

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"status": "expired"}""")
        )

            val response = repository.checkDeviceStatusOnline()

            assertTrue(response is WindowsLcAdminResponse.Success)
            assertEquals(ActivationStatus.EXPIRED, response.activationStatus)

            val updatedCreds = repository.getDeviceCredentials()
            assertEquals(ActivationStatus.EXPIRED, updatedCreds.status)
        }
    }

    @Test
    fun testCheckDeviceStatusOnlineNetworkErrorPreservesPreviousLocalStorage() {
        runBlocking {
            identityStorage.getOrInitializeCredentials()
            identityStorage.updateStatus(ActivationStatus.ACTIVE, System.currentTimeMillis())

            mockWebServer.shutdown()

            val response = repository.checkDeviceStatusOnline()

            assertTrue(response is WindowsLcAdminResponse.Error)
            assertTrue(response.isNetworkOrTimeout)

            val recheckedCreds = repository.getDeviceCredentials()
            assertEquals(
                ActivationStatus.ACTIVE,
                recheckedCreds.status,
                "Em falhas de rede, o status salvo anteriormente não deve ser alterado"
            )
        }
    }

    @Test
    fun testCheckDeviceStatusOnlineHttp400PreservesPreviousLocalStorage() {
        runBlocking {
            identityStorage.getOrInitializeCredentials()
            identityStorage.updateStatus(ActivationStatus.ACTIVE, System.currentTimeMillis())

            mockWebServer.enqueue(
                MockResponse()
                    .setResponseCode(400)
                    .setBody("""{"error": "bad_request"}""")
            )

            val response = repository.checkDeviceStatusOnline()

            assertTrue(response is WindowsLcAdminResponse.Error)
            assertEquals(400, response.httpCode)

            val recheckedCreds = repository.getDeviceCredentials()
            assertEquals(
                ActivationStatus.ACTIVE,
                recheckedCreds.status,
                "Em erros HTTP 400, o status salvo anteriormente não deve ser alterado"
            )
        }
    }
}
