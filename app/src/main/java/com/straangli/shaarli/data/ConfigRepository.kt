package com.straangli.shaarli.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

data class ShaarliConfig(
    val baseUrl: String = DEFAULT_BASE_URL,
    val apiSecret: String = "",
    val defaultPrivateLinks: Boolean = false,
    val appLanguage: String = DEFAULT_APP_LANGUAGE,
    val cacheAllMode: Boolean = false
) {
    companion object {
        const val DEFAULT_BASE_URL = "https://shaarli.example.org"
        const val DEFAULT_APP_LANGUAGE = "system"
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
        val defaultPrivate = prefs.getBoolean(KEY_DEFAULT_PRIVATE_LINKS, false)
        val language = prefs.getString(KEY_APP_LANGUAGE, ShaarliConfig.DEFAULT_APP_LANGUAGE)
            ?.trim()
            ?.ifEmpty { ShaarliConfig.DEFAULT_APP_LANGUAGE }
            ?: ShaarliConfig.DEFAULT_APP_LANGUAGE
        val cacheAll = prefs.getBoolean(KEY_CACHE_ALL_MODE, false)
        return ShaarliConfig(
            baseUrl = url,
            apiSecret = secret,
            defaultPrivateLinks = defaultPrivate,
            appLanguage = language,
            cacheAllMode = cacheAll
        )
    }

    fun saveConfig(config: ShaarliConfig) {
        val cleanUrl = config.baseUrl
            .trim()
            .trimEnd('/')
            .ifEmpty { ShaarliConfig.DEFAULT_BASE_URL }
        val cleanLanguage = config.appLanguage.trim().ifEmpty { ShaarliConfig.DEFAULT_APP_LANGUAGE }
        prefs.edit()
            .putString(KEY_BASE_URL, cleanUrl)
            .putString(KEY_API_SECRET, config.apiSecret.trim())
            .putBoolean(KEY_DEFAULT_PRIVATE_LINKS, config.defaultPrivateLinks)
            .putString(KEY_APP_LANGUAGE, cleanLanguage)
            .putBoolean(KEY_CACHE_ALL_MODE, config.cacheAllMode)
            .commit()
    }

    companion object {
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_API_SECRET = "api_secret"
        private const val KEY_DEFAULT_PRIVATE_LINKS = "default_private_links"
        private const val KEY_APP_LANGUAGE = "app_language"
        private const val KEY_CACHE_ALL_MODE = "cache_all_mode"
    }
}