package com.example.data.local

import android.content.Context
import java.util.UUID

/**
 * Identificador persistente da instalação para pareamento QR Code.
 * Independente do Device ID e da KEY.
 */
class InstallIdStorage(context: Context) {

    private val preferences = context.applicationContext
        .getSharedPreferences(
            DeviceIdentityStorage.PREFS_FILE,
            Context.MODE_PRIVATE
        )

    @Synchronized
    fun getOrCreateInstallId(): String {
        val existingId = preferences.getString(KEY_INSTALL_ID, null)

        if (!existingId.isNullOrBlank()) {
            return existingId
        }

        val newId = UUID.randomUUID().toString()

        check(
            preferences.edit()
                .putString(KEY_INSTALL_ID, newId)
                .commit()
        ) {
            "Não foi possível persistir o install_id"
        }

        return newId
    }

    companion object {
        private const val KEY_INSTALL_ID = "install_id"
    }
}
