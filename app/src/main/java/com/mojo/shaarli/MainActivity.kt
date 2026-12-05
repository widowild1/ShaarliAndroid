package com.mojo.shaarli

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.mojo.shaarli.data.ConfigRepository
import com.mojo.shaarli.ui.ShaarliApp

data class SharedPayload(
    val url: String,
    val title: String
)

class MainActivity : ComponentActivity() {
    private var sharedState by mutableStateOf<SharedPayload?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sharedState = extractSharedPayload(intent)
        val configRepo = ConfigRepository(applicationContext)

        setContent {
            var currentShare by remember { mutableStateOf(sharedState) }
            currentShare = sharedState
            MaterialTheme {
                ShaarliMainScreen(
                    baseUrl = "https://votre-shaarli.exemple",
                    apiSecret = "votre_secret_api",
                    initialLinks = emptyList()
                )
            }
            ShaarliApp(
                configRepository = configRepo,
                incomingShare = currentShare,
                onConsumeShare = {
                    sharedState = null
                    currentShare = null
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        sharedState = extractSharedPayload(intent)
    }

    private fun extractSharedPayload(intent: Intent?): SharedPayload? {
        if (intent?.action != Intent.ACTION_SEND) return null
        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
        if (sharedText.isEmpty() && subject.isEmpty()) return null

        val urlRegex = Regex("""https?://\S+""")
        val matchedUrl = urlRegex.find(sharedText)?.value
            ?: urlRegex.find(subject)?.value
            ?: sharedText

        val cleanTitle = if (subject.isNotBlank() && subject != matchedUrl) {
            subject
        } else {
            sharedText.removePrefix(matchedUrl).trim()
        }

        return SharedPayload(url = matchedUrl, title = cleanTitle)
    }
}