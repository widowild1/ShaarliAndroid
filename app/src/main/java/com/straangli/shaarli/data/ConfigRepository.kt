package com.straangli.shaarli.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

data class ShaarliConfig(
    val baseUrl: String = DEFAULT_BASE_URL,
    val apiSecret: String = ""
) {
    companion object {
        const val DEFAULT_BASE_URL = "https://shaarli.example.org"
    }
}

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
        val url = prefs.getString(KEY_BASE_URL, ShaarliConfig.DEFAULT_BASE_URL)
            ?.trim()
            ?.trimEnd('/')
            ?.ifEmpty { ShaarliConfig.DEFAULT_BASE_URL }
            ?: ShaarliConfig.DEFAULT_BASE_URL
        val secret = prefs.getString(KEY_API_SECRET, "")?.trim() ?: ""
        return ShaarliConfig(baseUrl = url, apiSecret = secret)
    }

    fun saveConfig(config: ShaarliConfig) {
        val cleanUrl = config.baseUrl
            .trim()
            .trimEnd('/')
            .ifEmpty { ShaarliConfig.DEFAULT_BASE_URL }
        prefs.edit()
            .putString(KEY_BASE_URL, cleanUrl)
            .putString(KEY_API_SECRET, config.apiSecret.trim())
            .commit()
    }

    companion object {
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_API_SECRET = "api_secret"
    }
}