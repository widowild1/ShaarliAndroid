package com.straangli.shaarli

import android.Manifest
import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.straangli.shaarli.data.ConfigRepository
import com.straangli.shaarli.ui.ShaarliApp
import java.util.Locale

data class SharedPayload(
    val url: String,
    val title: String
)

fun applyAppLanguage(context: Context, languageTag: String) {
    val cleanTag = languageTag.trim()
    val localeList = if (cleanTag.isEmpty() || cleanTag.equals("system", ignoreCase = true)) {
        LocaleList.getEmptyLocaleList()
    } else {
        LocaleList(Locale.forLanguageTag(cleanTag))
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.getSystemService(LocaleManager::class.java)?.applicationLocales = localeList
    } else {
        val targetLocale = if (localeList.isEmpty) {
            Locale.getDefault()
        } else {
            localeList[0]
        }
        Locale.setDefault(targetLocale)
        val config = context.resources.configuration
        config.setLocale(targetLocale)
        @Suppress("DEPRECATION")
        context.resources.updateConfiguration(config, context.resources.displayMetrics)
    }
}

class MainActivity : ComponentActivity() {
    private var sharedState by mutableStateOf<SharedPayload?>(null)
    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ShaarliDiagLog.init(this)
        sharedState = extractSharedPayload(intent)
        val configRepo = ConfigRepository(applicationContext)
        applyAppLanguage(this, configRepo.loadConfig().appLanguage)

        setContent {
            MaterialTheme {
                ShaarliApp(
                    configRepository = configRepo,
                    incomingShare = sharedState,
                    onConsumeShare = { sharedState = null }
                )
            }
        }

        requestNotificationPermissionIfNeeded()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        ) return

        requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        sharedState = extractSharedPayload(intent)
    }

    private fun extractSharedPayload(intent: Intent?): SharedPayload? {
        if (intent == null) return null

        if (intent.action == Intent.ACTION_VIEW) {
            val rawUri = intent.dataString?.trim().orEmpty()
            if (rawUri.isEmpty()) return null
            val cleanUrl = rawUri.trimEnd('.', ',', ';', ':', ')', ']', '>')
            return SharedPayload(url = cleanUrl, title = "")
        }

        if (intent.action != Intent.ACTION_SEND) return null
        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
        if (sharedText.isEmpty() && subject.isEmpty()) return null

        val urlRegex = Regex("""https?://\S+""")
        val rawUrl = urlRegex.find(sharedText)?.value
            ?: urlRegex.find(subject)?.value
            ?: sharedText
        val trimmedUrl = rawUrl.trimEnd('.', ',', ';', ':', ')', ']', '>')
        val matchedUrl = if (
            trimmedUrl.isNotEmpty() &&
            !trimmedUrl.startsWith("http://", ignoreCase = true) &&
            !trimmedUrl.startsWith("https://", ignoreCase = true) &&
            !trimmedUrl.contains(' ') &&
            (trimmedUrl.contains('.') || trimmedUrl.contains('/'))
        ) {
            "https://$trimmedUrl"
        } else {
            trimmedUrl
        }

        val cleanTitle = when {
            subject.isNotBlank() && subject != rawUrl && subject != trimmedUrl && subject != matchedUrl -> subject
            sharedText != rawUrl -> sharedText.replace(rawUrl, "").trim(' ', '-', '|', '–', '—')
            else -> ""
        }

        return SharedPayload(url = matchedUrl, title = cleanTitle)
    }
}