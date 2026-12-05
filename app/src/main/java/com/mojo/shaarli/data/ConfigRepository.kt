package com.mojo.shaarli.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

data class ShaarliConfig(
    val baseUrl: String = "https://shaarli.mojo.ovh",
    val apiSecret: String = ""
)

class ConfigRepository(context: Context) {
    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs = EncryptedSharedPreferences.create(
        context,
        "shaarli_secure_prefs",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun loadConfig(): ShaarliConfig {
        val url = prefs.getString(KEY_BASE_URL, "https://shaarli.mojo.ovh")
            ?.trim()
            ?.ifEmpty { "https://shaarli.mojo.ovh" }
            ?: "https://shaarli.mojo.ovh"
        val secret = prefs.getString(KEY_API_SECRET, "")?.trim() ?: ""
        return ShaarliConfig(baseUrl = url, apiSecret = secret)
    }

    fun saveConfig(config: ShaarliConfig) {
        prefs.edit()
            .putString(KEY_BASE_URL, config.baseUrl.trim().trimEnd('/'))
            .putString(KEY_API_SECRET, config.apiSecret.trim())
            .apply()
    }

    companion object {
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_API_SECRET = "api_secret"
    }
}