package com.lcplayer.windows.identity

import java.io.File

/**
 * Runner auxiliar para testar o acesso concorrente e recuperação de identidade
 * a partir de um segundo processo JVM isolado.
 */
object TestProcessRunner {
    @JvmStatic
    fun main(args: Array<String>) {
        if (args.isEmpty()) {
            println("ERROR:Missing directory argument")
            return
        }
        try {
            val dir = File(args[0])
            val storage = WindowsIdentityStorage(dir)
            val credentials = storage.getOrInitializeCredentials()
            println("SUCCESS:${credentials.status.name}")
        } catch (e: Exception) {
            println("ERROR:${e.javaClass.simpleName}")
        }
    }
}
