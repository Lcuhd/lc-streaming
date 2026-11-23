package com.lcplayer.windows.security

import com.lcplayer.windows.identity.WindowsIdentityStorage
import java.io.File
import kotlin.test.*

class ParentalPinSecurityTest {

    private lateinit var tempDir: File
    private lateinit var identityStorage: WindowsIdentityStorage

    @BeforeTest
    fun setUp() {
        tempDir = File(System.getProperty("java.io.tmpdir"), "lcplayer_parental_${System.nanoTime()}")
        tempDir.mkdirs()
        tempDir.deleteOnExit()
        identityStorage = WindowsIdentityStorage(tempDir)
    }

    @AfterTest
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun testFirstRegistrationAllowed() {
        val result = identityStorage.setParentalPin("1234")
        assertTrue(result is ParentalVerificationResult.Success)
        assertNotNull(result.updatedCredentials.parentalPinHash)
        assertNotNull(result.updatedCredentials.parentalPinSalt)
    }

    @Test
    fun testSecondDirectRegistrationRejected() {
        val res1 = identityStorage.setParentalPin("1234")
        assertTrue(res1 is ParentalVerificationResult.Success)

        val res2 = identityStorage.setParentalPin("5678")
        assertTrue(res2 is ParentalVerificationResult.InvalidFormat)

        val verifyRes = identityStorage.verifyParentalPin("1234")
        assertTrue(verifyRes is ParentalVerificationResult.Success)
    }

    @Test
    fun testChangeWithIncorrectPinRejected() {
        identityStorage.setParentalPin("1234")
        val changeRes = identityStorage.changeParentalPin("9999", "5678")
        assertTrue(changeRes is ParentalVerificationResult.Incorrect)

        val verifyRes = identityStorage.verifyParentalPin("1234")
        assertTrue(verifyRes is ParentalVerificationResult.Success)
    }

    @Test
    fun testChangeWithCorrectPinAcceptedAndOldPinFails() {
        identityStorage.setParentalPin("1234")
        val changeRes = identityStorage.changeParentalPin("1234", "5678")
        assertTrue(changeRes is ParentalVerificationResult.Success)

        val oldVerify = identityStorage.verifyParentalPin("1234")
        assertTrue(oldVerify is ParentalVerificationResult.Incorrect)

        val newVerify = identityStorage.verifyParentalPin("5678")
        assertTrue(newVerify is ParentalVerificationResult.Success)
    }

    @Test
    fun testPersistenceAfterRestart() {
        identityStorage.setParentalPin("4321")

        val restartedStorage = WindowsIdentityStorage(tempDir)
        val verifyRes = restartedStorage.verifyParentalPin("4321")
        assertTrue(verifyRes is ParentalVerificationResult.Success)
    }

    @Test
    fun testLockoutAfterIncorrectAttempts() {
        identityStorage.setParentalPin("1234")

        repeat(5) {
            identityStorage.verifyParentalPin("0000")
        }

        val res = identityStorage.verifyParentalPin("1234")
        assertTrue(res is ParentalVerificationResult.LockedOut)
    }

    @Test
    fun testCorruptedParentalDataBlocksAccess() {
        identityStorage.setParentalPin("1234")

        val identityFile = File(tempDir, "identity.json")
        val json = identityFile.readText()
        val corruptedJson = json.replace("parental_pin_salt", "corrupted_salt")
        identityFile.writeText(corruptedJson)

        val restartedStorage = WindowsIdentityStorage(tempDir)
        val res = restartedStorage.verifyParentalPin("1234")
        assertTrue(res is ParentalVerificationResult.InvalidFormat)
    }
}
