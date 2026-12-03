package com.lcplayer.windows.ui

import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.lcplayer.windows.identity.WindowsIdentityStorage
import com.lcplayer.windows.network.PairingTokenResponse
import com.lcplayer.windows.network.WindowsLcAdminApiClient
import com.lcplayer.windows.repository.WindowsDeviceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.io.File
import kotlin.test.*

class ActivationPairingTest {

    private lateinit var tempDir: File
    private lateinit var identityStorage: WindowsIdentityStorage
    private lateinit var repository: WindowsDeviceRepository
    private lateinit var viewModel: ActivationViewModel
    private lateinit var mockWebServer: MockWebServer

    @BeforeTest
    fun setUp() {
        tempDir = File(System.getProperty("java.io.tmpdir"), "lcplayer_pairing_test_${System.nanoTime()}")
        tempDir.mkdirs()
        tempDir.deleteOnExit()
        identityStorage = WindowsIdentityStorage(tempDir)
        repository = WindowsDeviceRepository(identityStorage = identityStorage)
        viewModel = ActivationViewModel(repository, scope = CoroutineScope(Dispatchers.Unconfined), ioDispatcher = Dispatchers.Unconfined)
        viewModel.loadCredentialsSync()

        mockWebServer = MockWebServer()
        mockWebServer.start()
    }

    @AfterTest
    fun tearDown() {
        mockWebServer.shutdown()
        tempDir.deleteRecursively()
    }

    @Test
    fun testPairingStateInitializesCorrectly() {
        assertNull(viewModel.uiState.value.pairingUrl)
        assertNull(viewModel.uiState.value.pairingCode)
        assertFalse(viewModel.uiState.value.isLoadingPairing)
    }

    @Test
    fun testQrCodeGenerationAndDecodingRoundtripWithSharedGenerator() {
        val testUrl = "https://painel.lcstreaming.com.br/parear#t=testSecret987654"
        val size = 200
        val imageBitmap = generateQrCodeBitmap(testUrl, size)
        assertNotNull(imageBitmap)

        val bufferedImage = generateQrCodeBufferedImage(testUrl, size)
        val width = bufferedImage.width
        val height = bufferedImage.height
        val pixels = IntArray(width * height)
        bufferedImage.getRGB(0, 0, width, height, pixels, 0, width)

        val source = RGBLuminanceSource(width, height, pixels)
        val bitmap = com.google.zxing.BinaryBitmap(HybridBinarizer(source))
        val result = MultiFormatReader().decode(bitmap)

        assertNotNull(result)
        assertEquals(testUrl, result.text)
    }

    @Test
    fun testPairingTokenApiMissingKeyReturnsError() {
        System.clearProperty("supabase.publishable.key")
        val apiClient = WindowsLcAdminApiClient(baseUrl = mockWebServer.url("/").toString())
        val result = apiClient.requestPairingToken("AA:BB:CC:DD:EE:FF", "123456", "install-123")
        assertTrue(result is PairingTokenResponse.Error)
        assertTrue(result.displayMessage.contains("não configurada"))
    }

    @Test
    fun testPairingTokenApiExpiredTokenReturnsError() {
        System.setProperty("supabase.publishable.key", "test_key")
        val pastTime = java.time.Instant.now().minusSeconds(600).toString()
        val mockBody = """
            {
                "status": "ok",
                "pairing_url": "https://painel.lcstreaming.com.br/parear#t=expired",
                "code": "A3K9M2",
                "expires_at": "$pastTime"
            }
        """.trimIndent()

        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(mockBody))

        val apiClient = WindowsLcAdminApiClient(baseUrl = mockWebServer.url("/").toString())
        val result = apiClient.requestPairingToken("AA:BB:CC:DD:EE:FF", "123456", "install-123")

        assertTrue(result is PairingTokenResponse.Error)
        assertEquals("Token de pareamento expirado ou data inválida", result.displayMessage)
        System.clearProperty("supabase.publishable.key")
    }

    @Test
    fun testPairingTokenApiWithMockWebServerSuccess() {
        runBlocking {
            System.setProperty("supabase.publishable.key", "test_supabase_key")

            val futureTime = java.time.Instant.now().plusSeconds(600).toString()
            val mockBody = """
                {
                    "status": "ok",
                    "pairing_url": "https://painel.lcstreaming.com.br/parear#t=token123",
                    "code": "A3K9M2",
                    "expires_at": "$futureTime"
                }
            """.trimIndent()

            mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(mockBody))

            val apiClient = WindowsLcAdminApiClient(baseUrl = mockWebServer.url("/").toString())
            val result = apiClient.requestPairingToken("AA:BB:CC:DD:EE:FF", "123456", "install-123")

            assertTrue(result is PairingTokenResponse.Success)
            val success = result.result
            assertEquals("https://painel.lcstreaming.com.br/parear#t=token123", success.pairingUrl)
            assertEquals("A3K9M2", success.code)
            assertTrue(success.expiresAtMillis > System.currentTimeMillis())

            System.clearProperty("supabase.publishable.key")
        }
    }

    @Test
    fun testInstallIdPersistenceAcrossRestarts() {
        val storage1 = WindowsIdentityStorage(tempDir)
        val id1 = storage1.getOrGenerateInstallId()
        assertNotNull(id1)
        assertTrue(id1.isNotBlank())

        val storage2 = WindowsIdentityStorage(tempDir)
        val id2 = storage2.getOrGenerateInstallId()
        assertEquals(id1, id2)
    }
}
