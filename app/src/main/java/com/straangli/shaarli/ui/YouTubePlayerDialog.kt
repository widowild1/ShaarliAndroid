package com.straangli.shaarli.ui

import android.annotation.SuppressLint
import android.graphics.Color
import android.net.Uri
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

fun extractYouTubeVideoId(rawUrl: String): String? {
    val clean = rawUrl.trim()
    if (clean.isEmpty()) return null
    val uri = runCatching { Uri.parse(clean) }.getOrNull() ?: return null
    val host = uri.host?.lowercase()?.removePrefix("www.") ?: return null

    if (host == "youtu.be") {
        val id = uri.pathSegments.firstOrNull()?.trim().orEmpty()
        return id.takeIf { it.isNotEmpty() }
    }

    if (host == "youtube.com" || host == "m.youtube.com" || host == "music.youtube.com") {
        uri.getQueryParameter("v")?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }

        val segments = uri.pathSegments
        if (segments.size >= 2 && (segments[0] == "embed" || segments[0] == "shorts" || segments[0] == "live" || segments[0] == "v")) {
            return segments[1].trim().takeIf { it.isNotEmpty() }
        }
    }
    return null
}

fun buildYouTubeEmbedUrl(videoId: String): String =
    "https://www.youtube.com/embed/$videoId?autoplay=1&playsinline=1&rel=0"

private fun buildYouTubePlayerHtml(embedUrl: String): String = """
    <!DOCTYPE html>
    <html>
    <head>
      <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
      <style>
        html, body {
          margin: 0;
          padding: 0;
          width: 100%;
          height: 100%;
          background-color: #000000;
          overflow: hidden;
        }
        iframe {
          width: 100%;
          height: 100%;
          border: 0;
        }
      </style>
    </head>
    <body>
      <iframe
        src="$embedUrl"
        allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share"
        referrerpolicy="strict-origin-when-cross-origin"
        allowfullscreen>
      </iframe>
    </body>
    </html>
""".trimIndent()

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubePlayerDialog(
    title: String,
    videoId: String,
    onDismiss: () -> Unit,
    onOpenExternal: () -> Unit
) {
    val embedUrl = remember(videoId) { buildYouTubeEmbedUrl(videoId) }
    val playerHtml = remember(embedUrl) { buildYouTubePlayerHtml(embedUrl) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title.ifBlank { "YouTube ($videoId)" },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                AndroidView(
                    factory = { ctx ->
                        val baseUrl = "https://${ctx.packageName}/"
                        WebView(ctx).apply {
                            setBackgroundColor(Color.BLACK)
                            setLayerType(View.LAYER_TYPE_HARDWARE, null)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.mediaPlaybackRequiresUserGesture = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            webChromeClient = WebChromeClient()
                            webViewClient = WebViewClient()
                            loadDataWithBaseURL(baseUrl, playerHtml, "text/html", "utf-8", null)
                        }
                    },
                    update = { webView ->
                        val baseUrl = "https://${webView.context.packageName}/"
                        if (webView.tag != embedUrl) {
                            webView.tag = embedUrl
                            webView.loadDataWithBaseURL(baseUrl, playerHtml, "text/html", "utf-8", null)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(230.dp)
                )
                Text(
                    text = "Si la lecture intégrée est bloquée par la vidéo, utilisez « Ouvrir ».",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onOpenExternal) {
                    Text("Ouvrir")
                }
                TextButton(onClick = onDismiss) {
                    Text("Fermer")
                }
            }
        }
    )
}