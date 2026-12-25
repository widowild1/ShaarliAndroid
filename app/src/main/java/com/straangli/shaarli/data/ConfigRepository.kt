package com.straangli.shaarli.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.straangli.shaarli.ui.AppSettingsBackupManager
import com.straangli.shaarli.ui.AppSettingsBundle
import com.straangli.shaarli.ui.LinkAiSummarizer

data class ShaarliConfig(
    val baseUrl: String = DEFAULT_BASE_URL,
    val apiSecret: String = "",
    val defaultPrivateLinks: Boolean = false,
    val appLanguage: String = DEFAULT_APP_LANGUAGE,
    val cacheAllMode: Boolean = false,
    val autoDateTagEnabled: Boolean = false,
    val autoDateTagPattern: String = DEFAULT_AUTO_DATE_TAG_PATTERN,
    val hiddenTagEnabled: Boolean = false,
    val hiddenTagName: String = ""
) {
    companion object {
        const val DEFAULT_BASE_URL = "https://shaarli.example.org"
        const val DEFAULT_APP_LANGUAGE = "system"
        const val DEFAULT_AUTO_DATE_TAG_PATTERN = "yyyyMMdd"
    }
}

private fun normalizeBaseUrl(rawUrl: String?): String {
    val trimmed = rawUrl?.trim()?.trimEnd('/').orEmpty()
    if (trimmed.isEmpty()) return ShaarliConfig.DEFAULT_BASE_URL
    return if (
        trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)
    ) {
        trimmed
    } else {
        "https://$trimmed"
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
        val url = normalizeBaseUrl(prefs.getString(KEY_BASE_URL, ShaarliConfig.DEFAULT_BASE_URL))
        val secret = prefs.getString(KEY_API_SECRET, "")?.trim() ?: ""
        val defaultPrivate = prefs.getBoolean(KEY_DEFAULT_PRIVATE_LINKS, false)
        val language = prefs.getString(KEY_APP_LANGUAGE, ShaarliConfig.DEFAULT_APP_LANGUAGE)
            ?.trim()
            ?.ifEmpty { ShaarliConfig.DEFAULT_APP_LANGUAGE }
            ?: ShaarliConfig.DEFAULT_APP_LANGUAGE
        val cacheAll = prefs.getBoolean(KEY_CACHE_ALL_MODE, false)
        val autoDateTag = prefs.getBoolean(KEY_AUTO_DATE_TAG_ENABLED, false)
        val autoDatePattern = prefs.getString(KEY_AUTO_DATE_TAG_PATTERN, ShaarliConfig.DEFAULT_AUTO_DATE_TAG_PATTERN)
            ?.trim()
            ?.ifEmpty { ShaarliConfig.DEFAULT_AUTO_DATE_TAG_PATTERN }
            ?: ShaarliConfig.DEFAULT_AUTO_DATE_TAG_PATTERN
        val hiddenTagEnabled = prefs.getBoolean(KEY_HIDDEN_TAG_ENABLED, false)
        val hiddenTagName = prefs.getString(KEY_HIDDEN_TAG_NAME, "")
            ?.trim()
            ?.removePrefix("#")
            .orEmpty()
        return ShaarliConfig(
            baseUrl = url,
            apiSecret = secret,
            defaultPrivateLinks = defaultPrivate,
            appLanguage = language,
            cacheAllMode = cacheAll,
            autoDateTagEnabled = autoDateTag,
            autoDateTagPattern = autoDatePattern,
            hiddenTagEnabled = hiddenTagEnabled,
            hiddenTagName = hiddenTagName
        )
    }

    fun saveConfig(config: ShaarliConfig) {
        val cleanUrl = normalizeBaseUrl(config.baseUrl)
        val cleanLanguage = config.appLanguage.trim().ifEmpty { ShaarliConfig.DEFAULT_APP_LANGUAGE }
        val cleanDatePattern = config.autoDateTagPattern.trim().ifEmpty { ShaarliConfig.DEFAULT_AUTO_DATE_TAG_PATTERN }
        val cleanHiddenTag = config.hiddenTagName.trim().removePrefix("#")
        prefs.edit()
            .putString(KEY_BASE_URL, cleanUrl)
            .putString(KEY_API_SECRET, config.apiSecret.trim())
            .putBoolean(KEY_DEFAULT_PRIVATE_LINKS, config.defaultPrivateLinks)
            .putString(KEY_APP_LANGUAGE, cleanLanguage)
            .putBoolean(KEY_CACHE_ALL_MODE, config.cacheAllMode)
            .putBoolean(KEY_AUTO_DATE_TAG_ENABLED, config.autoDateTagEnabled)
            .putString(KEY_AUTO_DATE_TAG_PATTERN, cleanDatePattern)
            .putBoolean(KEY_HIDDEN_TAG_ENABLED, config.hiddenTagEnabled)
            .putString(KEY_HIDDEN_TAG_NAME, cleanHiddenTag)
            .commit()
    }

    fun exportSettingsJson(context: Context, includeSecrets: Boolean = false): String {
        val current = loadConfig()
        val aiState = LinkAiSummarizer.loadConfig(context)
        val bundle = AppSettingsBundle(
            instanceUrl = current.baseUrl,
            shaarliToken = current.apiSecret,
            aiEngine = aiState.primary.endpoint,
            aiVersion = aiState.primary.model,
            aiToken = aiState.primary.apiKey,
            defaultPrivateLinks = current.defaultPrivateLinks,
            cacheAllMode = current.cacheAllMode,
            autoDateTagEnabled = current.autoDateTagEnabled,
            autoDateTagPattern = current.autoDateTagPattern,
            hiddenTagEnabled = current.hiddenTagEnabled,
            hiddenTagName = current.hiddenTagName,
            appLanguage = current.appLanguage
        )
        return AppSettingsBackupManager.exportJson(bundle, includeSecrets = includeSecrets)
    }

    fun importSettingsJson(context: Context, rawJson: String): Result<ShaarliConfig> {
        return AppSettingsBackupManager.importJson(rawJson).map { bundle ->
            val current = loadConfig()
            val updatedConfig = ShaarliConfig(
                baseUrl = bundle.instanceUrl.ifBlank { current.baseUrl },
                apiSecret = if (bundle.shaarliTokenPresent) {
                    bundle.shaarliToken
                } else {
                    current.apiSecret
                },
                defaultPrivateLinks = bundle.defaultPrivateLinks,
                appLanguage = bundle.appLanguage.ifBlank { current.appLanguage },
                cacheAllMode = bundle.cacheAllMode,
                autoDateTagEnabled = bundle.autoDateTagEnabled,
                autoDateTagPattern = bundle.autoDateTagPattern.ifBlank { current.autoDateTagPattern },
                hiddenTagEnabled = bundle.hiddenTagEnabled,
                hiddenTagName = bundle.hiddenTagName
            )
            saveConfig(updatedConfig)

            val aiState = LinkAiSummarizer.loadConfig(context)
            LinkAiSummarizer.saveConfig(
                context = context,
                state = aiState.copy(
                    primary = aiState.primary.copy(
                        endpoint = bundle.aiEngine.ifBlank { aiState.primary.endpoint },
                        model = bundle.aiVersion.ifBlank { aiState.primary.model },
                        apiKey = if (bundle.aiTokenPresent) {
                            bundle.aiToken
                        } else {
                            aiState.primary.apiKey
                        }
                    )
                )
            )
            updatedConfig
        }
    }

    companion object {
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_API_SECRET = "api_secret"
        private const val KEY_DEFAULT_PRIVATE_LINKS = "default_private_links"
        private const val KEY_APP_LANGUAGE = "app_language"
        private const val KEY_CACHE_ALL_MODE = "cache_all_mode"
        private const val KEY_AUTO_DATE_TAG_ENABLED = "auto_date_tag_enabled"
        private const val KEY_AUTO_DATE_TAG_PATTERN = "auto_date_tag_pattern"
        private const val KEY_HIDDEN_TAG_ENABLED = "hidden_tag_enabled"
        private const val KEY_HIDDEN_TAG_NAME = "hidden_tag_name"
    }
}