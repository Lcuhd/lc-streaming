package com.lcplayer.windows.identity

import com.lcplayer.windows.model.ActivationStatus
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WindowsIdentityStorageTest {

    private fun createTempDir(): File {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "lcplayer_test_${System.nanoTime()}")
        tempDir.mkdirs()
        tempDir.deleteOnExit()
        return tempDir
    }

    @Test
    fun testFirstExecutionCreatesValidIdentity() {
        val tempDir = createTempDir()
        try {
            val storage = WindowsIdentityStorage(tempDir)
            val credentials = storage.getOrInitializeCredentials()

            assertNotNull(credentials)
            assertTrue(
                WindowsDeviceIdentifierGenerator.isValidDeviceId(credentials.deviceId),
                "Device ID gerado deve estar no formato AA:BB:CC:DD:EE:FF"
            )
            assertTrue(
                WindowsDeviceIdentifierGenerator.isValidKey(credentials.key),
                "KEY gerada deve ter exatamente 6 dígitos numéricos"
            )
            assertEquals(ActivationStatus.WAITING_ACTIVATION, credentials.status)

            val identityFile = File(tempDir, "identity.json")
            assertTrue(identityFile.exists(), "O arquivo identity.json deve ser criado no disco")
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun testSecondExecutionRecoversSameIdentity() {
        val tempDir = createTempDir()
        try {
            val storage = WindowsIdentityStorage(tempDir)
            val firstCredentials = storage.getOrInitializeCredentials()
            val secondCredentials = storage.getOrInitializeCredentials()

            assertEquals(firstCredentials.deviceId, secondCredentials.deviceId)
            assertEquals(firstCredentials.key, secondCredentials.key)
            assertEquals(firstCredentials.createdAt, secondCredentials.createdAt)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun testProcessRestartRecoversSameIdentity() {
        val tempDir = createTempDir()
        try {
            val storage1 = WindowsIdentityStorage(tempDir)
            val creds1 = storage1.getOrInitializeCredentials()

            val storage2 = WindowsIdentityStorage(tempDir)
            val creds2 = storage2.getOrInitializeCredentials()

            assertEquals(creds1.deviceId, creds2.deviceId)
            assertEquals(creds1.key, creds2.key)
            assertEquals(creds1.createdAt, creds2.createdAt)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun testSecondJvmProcessRecoversSameIdentity() {
        val tempDir = createTempDir()
        try {
            val storagePrimary = WindowsIdentityStorage(tempDir)
            val primaryCreds = storagePrimary.getOrInitializeCredentials()

            val javaHome = System.getProperty("java.home")
            val javaExec = File(javaHome, "bin/java").absolutePath
            val classPath = System.getProperty("java.class.path")

            val processBuilder = ProcessBuilder(
                javaExec,
                "-cp",
                classPath,
                "com.lcplayer.windows.identity.TestProcessRunner",
                tempDir.absolutePath
            )

            val process = processBuilder.start()
            val output = process.inputStream.bufferedReader().readText().trim()
            val exitCode = process.waitFor()

            assertEquals(0, exitCode, "Segundo processo JVM deve finalizar com código de saída 0")
            assertTrue(
                output.contains("SUCCESS:WAITING_ACTIVATION"),
                "Segundo processo JVM deve ter sucesso ao carregar a identidade existente"
            )

            val recheckedCreds = storagePrimary.getOrInitializeCredentials()
            assertEquals(primaryCreds.deviceId, recheckedCreds.deviceId)
            assertEquals(primaryCreds.key, recheckedCreds.key)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun testConcurrentIdentityCreationBothInstancesGetSameCredentials() {
        val tempDir = createTempDir()
        try {
            val threadCount = 10
            val executor = Executors.newFixedThreadPool(threadCount)
            val futures = mutableListOf<Future<com.lcplayer.windows.model.DeviceCredentials>>()

            for (i in 0 until threadCount) {
                futures.add(executor.submit<com.lcplayer.windows.model.DeviceCredentials> {
                    val storage = WindowsIdentityStorage(tempDir)
                    storage.getOrInitializeCredentials()
                })
            }

            val results = futures.map { it.get() }
            executor.shutdown()

            val firstDeviceId = results[0].deviceId
            val firstKey = results[0].key

            for (res in results) {
                assertEquals(firstDeviceId, res.deviceId, "Todas as instâncias concorrentes devem obter o mesmo Device ID")
                assertEquals(firstKey, res.key, "Todas as instâncias concorrentes devem obter a mesma KEY")
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun testCorruptedJsonStructureProducesControlledErrorAndDoesNotOverwrite() {
        val tempDir = createTempDir()
        try {
            val identityFile = File(tempDir, "identity.json")
            val corruptContent = "{ INVALID JSON STRUCTURE }"
            identityFile.writeText(corruptContent, Charsets.UTF_8)

            val storage = WindowsIdentityStorage(tempDir)

            assertFailsWith<IdentityCorruptedException> {
                storage.getOrInitializeCredentials()
            }

            val contentAfter = identityFile.readText(Charsets.UTF_8)
            assertEquals(corruptContent, contentAfter, "Arquivo corrompido não deve ser sobrescrito ao falhar")
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun testMissingRequiredFieldsProducesControlledErrorAndDoesNotOverwrite() {
        val tempDir = createTempDir()
        try {
            val identityFile = File(tempDir, "identity.json")
            val missingFieldJson = """
            {
              "device_id": "AA:BB:CC:DD:EE:FF",
              "status": "WAITING_ACTIVATION"
            }
            """.trimIndent()
            identityFile.writeText(missingFieldJson, Charsets.UTF_8)

            val storage = WindowsIdentityStorage(tempDir)

            assertFailsWith<IdentityCorruptedException> {
                storage.getOrInitializeCredentials()
            }

            val contentAfter = identityFile.readText(Charsets.UTF_8)
            assertEquals(missingFieldJson, contentAfter, "Arquivo sem campos obrigatórios não deve ser sobrescrito")
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun testInvalidFieldTypesStringNumberProducesControlledErrorAndDoesNotOverwrite() {
        val tempDir = createTempDir()
        try {
            val identityFile = File(tempDir, "identity.json")
            val invalidTypeJson = """
            {
              "device_id": "AA:BB:CC:DD:EE:FF",
              "activation_key": "728491",
              "status": "WAITING_ACTIVATION",
              "created_at": "1700000000000"
            }
            """.trimIndent()
            identityFile.writeText(invalidTypeJson, Charsets.UTF_8)

            val storage = WindowsIdentityStorage(tempDir)

            assertFailsWith<IdentityCorruptedException> {
                storage.getOrInitializeCredentials()
            }

            val contentAfter = identityFile.readText(Charsets.UTF_8)
            assertEquals(invalidTypeJson, contentAfter, "String numérica no lugar de Long deve ser rejeitada")
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun testInvalidFieldTypesFractionalNumberProducesControlledErrorAndDoesNotOverwrite() {
        val tempDir = createTempDir()
        try {
            val identityFile = File(tempDir, "identity.json")
            val invalidTypeJson = """
            {
              "device_id": "AA:BB:CC:DD:EE:FF",
              "activation_key": "728491",
              "status": "WAITING_ACTIVATION",
              "created_at": 1700000000000.5
            }
            """.trimIndent()
            identityFile.writeText(invalidTypeJson, Charsets.UTF_8)

            val storage = WindowsIdentityStorage(tempDir)

            assertFailsWith<IdentityCorruptedException> {
                storage.getOrInitializeCredentials()
            }

            val contentAfter = identityFile.readText(Charsets.UTF_8)
            assertEquals(invalidTypeJson, contentAfter, "Número fracionário no lugar de Long deve ser rejeitado")
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun testInvalidFieldTypesDecimalEndingInDotZeroProducesControlledErrorAndDoesNotOverwrite() {
        val tempDir = createTempDir()
        try {
            val identityFile = File(tempDir, "identity.json")
            val invalidTypeJson = """
            {
              "device_id": "AA:BB:CC:DD:EE:FF",
              "activation_key": "728491",
              "status": "WAITING_ACTIVATION",
              "created_at": 1700000000000.0
            }
            """.trimIndent()
            identityFile.writeText(invalidTypeJson, Charsets.UTF_8)

            val storage = WindowsIdentityStorage(tempDir)

            assertFailsWith<IdentityCorruptedException> {
                storage.getOrInitializeCredentials()
            }

            val contentAfter = identityFile.readText(Charsets.UTF_8)
            assertEquals(invalidTypeJson, contentAfter, "Número decimal terminado em .0 deve ser rejeitado")
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun testEmptyFileProducesControlledErrorAndDoesNotOverwrite() {
        val tempDir = createTempDir()
        try {
            val identityFile = File(tempDir, "identity.json")
            identityFile.writeText("   ", Charsets.UTF_8)

            val storage = WindowsIdentityStorage(tempDir)

            assertFailsWith<IdentityCorruptedException> {
                storage.getOrInitializeCredentials()
            }

            val contentAfter = identityFile.readText(Charsets.UTF_8)
            assertEquals("   ", contentAfter, "Arquivo em branco não deve ser sobrescrito ao falhar")
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun testUpdateStatusPersistsCorrectly() {
        val tempDir = createTempDir()
        try {
            val storage = WindowsIdentityStorage(tempDir)
            val initial = storage.getOrInitializeCredentials()
            assertEquals(ActivationStatus.WAITING_ACTIVATION, initial.status)

            val updated = storage.updateStatus(ActivationStatus.ACTIVE, 1700000000000L)
            assertEquals(ActivationStatus.ACTIVE, updated.status)
            assertEquals(1700000000000L, updated.lastCheckedAt)

            val reloadedStorage = WindowsIdentityStorage(tempDir)
            val reloaded = reloadedStorage.getOrInitializeCredentials()
            assertEquals(ActivationStatus.ACTIVE, reloaded.status)
            assertEquals(1700000000000L, reloaded.lastCheckedAt)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
