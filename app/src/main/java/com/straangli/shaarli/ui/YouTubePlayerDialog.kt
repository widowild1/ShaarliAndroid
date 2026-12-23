package com.straangli.shaarli.ui

import android.annotation.SuppressLint
import android.graphics.Color
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

private fun destroyWebViewSafely(webView: WebView?) {
    val view = webView ?: return
    runCatching {
        view.stopLoading()
        view.webChromeClient = null
        view.loadUrl("about:blank")
        view.onPause()
        view.pauseTimers()
        (view.parent as? ViewGroup)?.removeView(view)
        view.removeAllViews()
        view.destroy()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubePlayerScreen(
    title: String,
    videoId: String,
    onBack: () -> Unit,
    onOpenExternal: () -> Unit
) {
    val embedUrl = remember(videoId) { buildYouTubeEmbedUrl(videoId) }
    val playerHtml = remember(embedUrl) { buildYouTubePlayerHtml(embedUrl) }
    var reloadNonce by remember(videoId) { mutableIntStateOf(0) }
    var webViewRef by remember(videoId) { mutableIntStateOf(0) }
    var activeWebView by remember(videoId) { mutableIntStateOf(0) }
    val currentWebView = remember(videoId) { arrayOfNulls<WebView>(1) }

    val handleBack: () -> Unit = {
        destroyWebViewSafely(currentWebView[0])
        currentWebView[0] = null
        onBack()
    }

    BackHandler(onBack = handleBack)

    DisposableEffect(videoId) {
        onDispose {
            destroyWebViewSafely(currentWebView[0])
            currentWebView[0] = null
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = title.ifBlank { "YouTube ($videoId)" },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = handleBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Retour"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { reloadNonce += 1 }) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Recharger"
                        )
                    }
                    IconButton(
                        onClick = {
                            destroyWebViewSafely(currentWebView[0])
                            currentWebView[0] = null
                            onOpenExternal()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Ouvrir"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                AndroidView(
                    factory = { ctx ->
                        val baseUrl = "https://${ctx.packageName}/"
                        WebView(ctx).apply {
                            currentWebView[0] = this
                            tag = "$embedUrl#$reloadNonce"
                            setBackgroundColor(Color.BLACK)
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
                        currentWebView[0] = webView
                        val baseUrl = "https://${webView.context.packageName}/"
                        val loadKey = "$embedUrl#$reloadNonce"
                        if (webView.tag != loadKey) {
                            webView.tag = loadKey
                            webView.loadDataWithBaseURL(baseUrl, playerHtml, "text/html", "utf-8", null)
                        }
                    },
                    onRelease = { webView ->
                        if (currentWebView[0] === webView) {
                            currentWebView[0] = null
                        }
                        destroyWebViewSafely(webView)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
            Text(
                text = "Si la lecture intégrée est bloquée par la vidéo, utilisez l'icône d'ouverture externe.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }
}