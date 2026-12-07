package com.straangli.shaarli.ui

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.ShaarliDiagLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

object EntryThumbnailResolver {
    private val bitmapCache = object : LruCache<String, ImageBitmap>(24) {}

    private val markdownImageRegex = Regex("""!\[[^\]]*]\((https?://[^\s)]+)\)""", RegexOption.IGNORE_CASE)
    private val htmlImageRegex = Regex("""<img[^>]+src=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)
    private val directImageRegex = Regex("""^https?://[^\s?#]+\.(?:jpe?g|png|webp|gif|avif)(?:[?#].*)?$""", RegexOption.IGNORE_CASE)
    private val imageQueryParamRegex = Regex("""[?&](?:format|ext|img|type)=(?:jpe?g|png|webp|gif)(?:&|$)""", RegexOption.IGNORE_CASE)
    private val shaarliThumbRegex = Regex("""https?://[^\s"'<>)]+(?:/(?:thumbnails?|thumbs?|cache)/[^\s"'<>)]+|[?&](?:do=thumbnail|thumb=)[^\s"'<>)]*)""", RegexOption.IGNORE_CASE)
    private val imgurDirectRegex = Regex("""^https?://i\.imgur\.com/([A-Za-z0-9]{5,10})(?:\.[A-Za-z0-9]+)?(?:[?#].*)?$""", RegexOption.IGNORE_CASE)
    private val imgurPageRegex = Regex("""^https?://(?:www\.)?imgur\.com/(?:a/|gallery/)?([A-Za-z0-9]{5,10})(?:[?#].*)?$""", RegexOption.IGNORE_CASE)
    private val youtubeWatchRegex = Regex("""(?:youtube\.com/(?:watch\?v=|shorts/|embed/)|youtu\.be/)([A-Za-z0-9_-]{6,})""", RegexOption.IGNORE_CASE)
    private val vimeoRegex = Regex("""vimeo\.com/(?:video/)?(\d+)""", RegexOption.IGNORE_CASE)

    fun resolveThumbnailUrl(linkUrl: String, description: String): String? {
        markdownImageRegex.find(description)?.groupValues?.getOrNull(1)?.let { return normalizeCandidateUrl(it) }
        htmlImageRegex.find(description)?.groupValues?.getOrNull(1)?.let { return normalizeCandidateUrl(it) }
        shaarliThumbRegex.find(description)?.value?.let { return normalizeCandidateUrl(it) }

        val cleanUrl = linkUrl.trim()
        if (cleanUrl.isEmpty()) return null

        shaarliThumbRegex.find(cleanUrl)?.value?.let { return normalizeCandidateUrl(it) }

        imgurDirectRegex.find(cleanUrl)?.groupValues?.getOrNull(1)?.let { id ->
            return "https://i.imgur.com/${id}l.jpg"
        }

        imgurPageRegex.find(cleanUrl)?.groupValues?.getOrNull(1)?.let { id ->
            if (!cleanUrl.contains("/a/", ignoreCase = true) && !cleanUrl.contains("/gallery/", ignoreCase = true)) {
                return "https://i.imgur.com/${id}l.jpg"
            }
        }

        if (directImageRegex.matches(cleanUrl) || imageQueryParamRegex.containsMatchIn(cleanUrl)) {
            return cleanUrl
        }

        youtubeWatchRegex.find(cleanUrl)?.groupValues?.getOrNull(1)?.let { videoId ->
            return "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        }

        vimeoRegex.find(cleanUrl)?.groupValues?.getOrNull(1)?.let { videoId ->
            return "https://vumbnail.com/$videoId.jpg"
        }

        return null
    }

    private fun normalizeCandidateUrl(raw: String): String {
        return raw.trim().trimEnd('.', ',', ';', ':', ')', ']', '>')
    }

    fun getCached(url: String): ImageBitmap? = bitmapCache.get(url)

    suspend fun loadBitmap(imageUrl: String): ImageBitmap? {
        bitmapCache.get(imageUrl)?.let { cached ->
            ShaarliDiagLog.diag("THUMB_CACHE_HIT url=$imageUrl")
            return cached
        }

        return withContext(Dispatchers.IO) {
            val startMs = System.currentTimeMillis()
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5_000
                    readTimeout = 8_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "ShaarliAndroid/1.0")
                }
                val code = connection.responseCode
                val elapsedMs = System.currentTimeMillis() - startMs
                if (code !in 200..299) {
                    ShaarliDiagLog.diag("THUMB_ERR status=$code elapsedMs=${elapsedMs}ms url=$imageUrl")
                    return@withContext null
                }

                connection.inputStream.use { stream ->
                    val bitmap = BitmapFactory.decodeStream(stream)
                    if (bitmap == null) {
                        ShaarliDiagLog.diag("THUMB_DECODE_FAIL status=$code elapsedMs=${elapsedMs}ms url=$imageUrl")
                        return@withContext null
                    }
                    val imageBitmap = bitmap.asImageBitmap()
                    bitmapCache.put(imageUrl, imageBitmap)
                    ShaarliDiagLog.diag(
                        "THUMB_OK status=$code elapsedMs=${elapsedMs}ms size=${bitmap.width}x${bitmap.height} url=$imageUrl"
                    )
                    imageBitmap
                }
            } catch (e: Exception) {
                val elapsedMs = System.currentTimeMillis() - startMs
                val errType = e.javaClass.simpleName
                ShaarliDiagLog.diag("THUMB_EX elapsedMs=${elapsedMs}ms err=$errType url=$imageUrl")
                null
            } finally {
                connection?.disconnect()
            }
        }
    }
}

@Composable
fun EntryThumbnail(
    linkUrl: String,
    description: String,
    height: Dp = 150.dp,
    modifier: Modifier = Modifier
) {
    val thumbnailUrl = remember(linkUrl, description) {
        EntryThumbnailResolver.resolveThumbnailUrl(linkUrl, description)
    } ?: return

    var imageBitmap by remember(thumbnailUrl) {
        mutableStateOf(EntryThumbnailResolver.getCached(thumbnailUrl))
    }
    var isLoading by remember(thumbnailUrl) {
        mutableStateOf(imageBitmap == null)
    }

    LaunchedEffect(thumbnailUrl) {
        if (imageBitmap == null) {
            isLoading = true
            imageBitmap = EntryThumbnailResolver.loadBitmap(thumbnailUrl)
            isLoading = false
        }
    }

    val loaded = imageBitmap
    if (loaded != null) {
        Image(
            bitmap = loaded,
            contentDescription = "Aperçu de l'entrée",
            contentScale = ContentScale.Crop,
            modifier = modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(8.dp))
        )
    } else if (isLoading) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .fillMaxWidth()
                .height(height)
        ) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp))
        }
    }
}