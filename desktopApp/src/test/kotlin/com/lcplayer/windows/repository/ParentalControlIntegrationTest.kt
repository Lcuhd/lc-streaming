package com.lcplayer.windows.repository

import com.lcplayer.windows.identity.WindowsIdentityStorage
import com.lcplayer.windows.security.ParentalVerificationResult
import com.lcplayer.windows.ui.ActivationViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.*

class ParentalControlIntegrationTest {

    private lateinit var tempDir: File
    private lateinit var identityStorage: WindowsIdentityStorage
    private lateinit var repository: WindowsDeviceRepository

    @BeforeTest
    fun setUp() {
        tempDir = File(System.getProperty("java.io.tmpdir"), "lcplayer_parental_integration_${System.nanoTime()}")
        tempDir.mkdirs()
        tempDir.deleteOnExit()
        identityStorage = WindowsIdentityStorage(tempDir)
        repository = WindowsDeviceRepository(identityStorage = identityStorage)
    }

    @AfterTest
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun testParentalControlEnableAndPersistence() {
        runBlocking {
            assertFalse(identityStorage.getOrInitializeCredentials().parentalControlEnabled)
            repository.saveParentalControlEnabled(true)
            assertTrue(identityStorage.getOrInitializeCredentials().parentalControlEnabled)

            val reloadedStorage = WindowsIdentityStorage(tempDir)
            assertTrue(reloadedStorage.getOrInitializeCredentials().parentalControlEnabled)
        }
    }

    @Test
    fun testListAndIdentifierIsolationWithIdenticalIds() {
        runBlocking {
            repository.saveParentalControlEnabled(true)
            val protectedKey = "list101:vod:category:cat_1"
            repository.saveProtectedContentKeys(listOf(protectedKey))

            assertTrue(repository.isContentProtected("list101", "vod", "cat_1", "movie_99"))
            assertFalse(repository.isContentProtected("list102", "vod", "cat_1", "movie_99"))
            assertFalse(repository.isContentProtected("list101", "live", "cat_1", "stream_99"))
        }
    }

    @Test
    fun testPinVerificationAndSessionLocking() {
        runBlocking {
            identityStorage.setParentalPin("1234")
            repository.saveParentalControlEnabled(true)
            repository.saveProtectedContentKeys(listOf("list101:vod:category:cat_adult"))

            assertTrue(repository.isContentProtected("list101", "vod", "cat_adult", "ch_1"))

            val verifyRes = identityStorage.verifyParentalPin("1234")
            assertTrue(verifyRes is ParentalVerificationResult.Success)

            val incorrectRes = identityStorage.verifyParentalPin("0000")
            assertTrue(incorrectRes is ParentalVerificationResult.Incorrect)
        }
    }

    @Test
    fun testSettingsUnlockVsContentUnlockSeparationAndUnauthorizedRejection() {
        runBlocking {
            identityStorage.setParentalPin("1234")
            repository.saveParentalControlEnabled(true)
            repository.saveProtectedContentKeys(listOf("list101:vod:category:cat_hidden"))

            val viewModel = ActivationViewModel(repository, scope = CoroutineScope(Dispatchers.Unconfined), ioDispatcher = Dispatchers.Unconfined)
            viewModel.loadCredentialsSync()

            // Initially both locked
            assertFalse(viewModel.uiState.value.isSettingsUnlocked)
            assertFalse(viewModel.uiState.value.isContentUnlocked)

            // Attempting to modify settings when settings are locked -> rejected / ignored
            viewModel.setParentalControlEnabled(false)
            assertTrue(identityStorage.getOrInitializeCredentials().parentalControlEnabled)

            // Unlock settings session
            val settingsUnlock = viewModel.unlockSettingsSession("1234")
            assertTrue(settingsUnlock is ParentalVerificationResult.Success)
            assertTrue(viewModel.uiState.value.isSettingsUnlocked)
            // Settings unlock does NOT unlock content viewing
            assertFalse(viewModel.uiState.value.isContentUnlocked)
            assertTrue(repository.isContentProtected("list101", "vod", "cat_hidden", null))
        }
    }

    @Test
    fun testHistoryAndProgressIntegrityWithParentalControl() {
        runBlocking {
            repository.saveParentalControlEnabled(true)
            val protectedKey = "list101:vod:item:movie_1"
            repository.saveProtectedContentKeys(listOf(protectedKey))

            assertTrue(repository.isContentProtected("list101", "vod", "cat_normal", "movie_1"))
            assertFalse(repository.isContentProtected("list101", "vod", "cat_normal", "movie_2"))
        }
    }
}
