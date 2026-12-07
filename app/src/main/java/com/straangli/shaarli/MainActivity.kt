package com.straangli.shaarli

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.straangli.shaarli.data.ConfigRepository
import com.straangli.shaarli.ui.ShaarliApp

data class SharedPayload(
    val url: String,
    val title: String
)

class MainActivity : ComponentActivity() {
    private var sharedState by mutableStateOf<SharedPayload?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ShaarliDiagLog.init(this)
        sharedState = extractSharedPayload(intent)
        val configRepo = ConfigRepository(applicationContext)

        setContent {
            MaterialTheme {
                ShaarliApp(
                    configRepository = configRepo,
                    incomingShare = sharedState,
                    onConsumeShare = { sharedState = null }
                )
            }
        }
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
        val matchedUrl = rawUrl.trimEnd('.', ',', ';', ':', ')', ']', '>')

        val cleanTitle = when {
            subject.isNotBlank() && subject != rawUrl && subject != matchedUrl -> subject
            sharedText != rawUrl -> sharedText.replace(rawUrl, "").trim(' ', '-', '|', '–', '—')
            else -> ""
        }

        return SharedPayload(url = matchedUrl, title = cleanTitle)
    }
}