package com.straangli.shaarli.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ImageNotSupported
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.R
import com.straangli.shaarli.ShaarliDiagLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

object EntryThumbnailResolver {
    private const val DEFAULT_SHAARLI_BASE = "https://shaarli.example.org"
    private const val MAX_HTML_READ_CHARS = 64_000
    private const val MAX_PICTURE_WALL_CHARS = 1_500_000
    private const val PICTURE_WALL_CACHE_TTL_MS = 30 * 60 * 1000L
    private const val PAGE_META_CACHE_TTL_MS = 60 * 60 * 1000L
    private const val EMPTY_META_CACHE_TTL_MS = 15 * 60 * 1000L
    private const val META_CONNECT_TIMEOUT_MS = 2_500
    private const val HTML_READ_TIMEOUT_MS = 2_800
    private const val PW_CONNECT_TIMEOUT_MS = 3_000
    private const val PW_READ_TIMEOUT_MS = 4_500
    private const val IMG_CONNECT_TIMEOUT_MS = 3_000
    private const val IMG_READ_TIMEOUT_MS = 5_000
    private const val THUMB_DIR_NAME = "shaarli_thumbs"
    private const val MAX_THUMB_CACHE_BYTES = 50L * 1024L * 1024L
    private const val MAX_THUMB_AGE_MS = 30L * 24L * 60L * 60L * 1000L
    private const val MAX_THUMB_DIMENSION_PX = 1600

    private data class PageMetaCacheEntry(
        val imageUrl: String,
        val cachedAtMs: Long
    )

    private data class HttpOrigin(
        val scheme: String,
        val host: String,
        val port: Int
    )

    private val bitmapCache = object : LruCache<String, ImageBitmap>(128) {}
    private val resolvedPageMetaCache = object : LruCache<String, PageMetaCacheEntry>(256) {}
    private val cacheLock = Any()
    private val pictureWallMutex = Mutex()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var thumbCacheDir: File? = null

    @Volatile
    private var instanceBaseUrl: String = DEFAULT_SHAARLI_BASE

    @Volatile
    private var bearerTokenProvider: (() -> String?)? = null

    @Volatile
    private var cachedPictureWallMap: Map<String, String>? = null

    @Volatile
    private var pictureWallFetchedAtMs: Long = 0L

    private val markdownImageRegex = Regex("""!\[[^\]]*]\((https?://[^\s)]+)\)""", RegexOption.IGNORE_CASE)
    private val htmlImageRegex = Regex("""<img[^>]+src=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)
    private val directImageRegex = Regex("""^https?://[^\s?#]+\.(?:jpe?g|png|webp|gif|avif)(?:[?#].*)?$""", RegexOption.IGNORE_CASE)
    private val imageQueryParamRegex = Regex("""[?&](?:format|ext|img|type)=(?:jpe?g|png|webp|gif)(?:&|$)""", RegexOption.IGNORE_CASE)
    private val shaarliThumbRegex = Regex("""https?://[^\s"'<>)]+(?:/(?:thumbnails?|thumbs?|cache)/[^\s"'<>)]+|[?&](?:do=thumbnail|thumb=)[^\s"'<>)]*)""", RegexOption.IGNORE_CASE)
    private val imgurDirectRegex = Regex("""^https?://i\.imgur\.com/([A-Za-z0-9]{5,10})(?:\.[A-Za-z0-9]+)?(?:[?#].*)?$""", RegexOption.IGNORE_CASE)
    private val imgurPageRegex = Regex("""^https?://(?:www\.)?imgur\.com/(?:a/|gallery/)?([A-Za-z0-9]{5,10})(?:[?#].*)?$""", RegexOption.IGNORE_CASE)
    private val youtubeWatchRegex = Regex("""(?:youtube\.com/(?:watch\?v=|shorts/|embed/)|youtu\.be/)([A-Za-z0-9_-]{6,})""", RegexOption.IGNORE_CASE)
    private val vimeoRegex = Regex("""vimeo\.com/(?:video/)?(\d+)""", RegexOption.IGNORE_CASE)

    private val metaTagRegex = Regex("""<meta\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val propertyOrNameRegex = Regex("""\b(?:property|name)\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val contentAttrRegex = Regex("""\bcontent\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    private val pictureFrameRegex = Regex(
        """<div\b[^>]*class=["'][^"']*picwall-pictureframe[^"']*["'][^>]*>(.*?)(?=<div\b[^>]*class=["'][^"']*picwall-pictureframe[^"']*["']|</main>|</body>|$)""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val dataSrcThumbRegex = Regex(
        """data-src=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val frameHrefRegex = Regex(
        """<a\b[^>]*href=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val thumbSrcRegex = Regex(
        """(?:/cache/thumb/[A-Za-z0-9]+/[A-Za-z0-9._-]+|https?://[^\s"'<>)]+/cache/thumb/[^\s"'<>)]+)""",
        RegexOption.IGNORE_CASE
    )

    private fun parseHttpOrigin(rawUrl: String): HttpOrigin? {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        if (scheme !in setOf("http", "https") || host.isEmpty()) return null
        val effectivePort = if (uri.port > 0) uri.port else if (scheme == "https") 443 else 80
        return HttpOrigin(scheme = scheme, host = host, port = effectivePort)
    }

    private fun calculateSampleSize(width: Int, height: Int, maxDim: Int = MAX_THUMB_DIMENSION_PX): Int {
        if (width <= 0 || height <= 0) return 1
        var sampleSize = 1
        while ((width / sampleSize) > maxDim || (height / sampleSize) > maxDim) {
            sampleSize *= 2
        }
        return sampleSize.coerceAtLeast(1)
    }

    private fun decodeFileSampled(path: String): android.graphics.Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = calculateSampleSize(bounds.outWidth, bounds.outHeight)
        }
        return BitmapFactory.decodeFile(path, opts)
    }

    private fun decodeBytesSampled(bytes: ByteArray): android.graphics.Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = calculateSampleSize(bounds.outWidth, bounds.outHeight)
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun isConnectedToWifi(): Boolean {
        val ctx = appContext ?: return true
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val activeNetwork = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun canUseNetworkForThumbnails(): Boolean {
        val ctx = appContext ?: return true
        if (!ThumbnailPrefs.isWifiOnly(ctx)) return true
        return isConnectedToWifi()
    }

    private fun activeBaseUrl(): String =
        instanceBaseUrl.trim().trimEnd('/').ifEmpty { DEFAULT_SHAARLI_BASE }

    private fun activePictureWallUrl(): String = "${activeBaseUrl()}/picture-wall"

    private fun isSvgImageUrl(url: String): Boolean {
        val clean = url.trim().substringBefore('#').substringBefore('?')
        return clean.endsWith(".svg", ignoreCase = true)
    }

    private fun putPageMetaCache(pageUrl: String, imageUrl: String) {
        synchronized(cacheLock) {
            resolvedPageMetaCache.put(
                pageUrl,
                PageMetaCacheEntry(
                    imageUrl = imageUrl,
                    cachedAtMs = System.currentTimeMillis()
                )
            )
        }
    }

    private fun getValidPageMetaEntry(pageUrl: String): PageMetaCacheEntry? {
        synchronized(cacheLock) {
            val entry = resolvedPageMetaCache.get(pageUrl) ?: return null
            val ttl = if (entry.imageUrl.isBlank()) EMPTY_META_CACHE_TTL_MS else PAGE_META_CACHE_TTL_MS
            if ((System.currentTimeMillis() - entry.cachedAtMs) > ttl) {
                resolvedPageMetaCache.remove(pageUrl)
                return null
            }
            return entry
        }
    }

    private fun removePageMetaEntry(pageUrl: String) {
        synchronized(cacheLock) {
            resolvedPageMetaCache.remove(pageUrl)
        }
    }

    private fun putBitmapCache(imageUrl: String, bitmap: ImageBitmap) {
        synchronized(cacheLock) {
            bitmapCache.put(imageUrl, bitmap)
        }
    }

    private fun getBitmapFromMemory(imageUrl: String): ImageBitmap? {
        synchronized(cacheLock) {
            return bitmapCache.get(imageUrl)
        }
    }

    private fun removeBitmapFromMemory(imageUrl: String) {
        synchronized(cacheLock) {
            bitmapCache.remove(imageUrl)
        }
    }

    fun configureInstanceBaseUrl(baseUrl: String?) {
        val cleaned = baseUrl?.trim()?.trimEnd('/').orEmpty()
        val nextBase = cleaned.ifEmpty { DEFAULT_SHAARLI_BASE }
        if (!nextBase.equals(instanceBaseUrl, ignoreCase = true)) {
            instanceBaseUrl = nextBase
            cachedPictureWallMap = null
            pictureWallFetchedAtMs = 0L
        }
    }

    fun configureDiskCache(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val dir = File(ctx.cacheDir, THUMB_DIR_NAME).apply { mkdirs() }
        thumbCacheDir = dir
        pruneDiskCacheIfNeeded(dir)
    }

    fun configureBearerTokenProvider(provider: (() -> String?)?) {
        bearerTokenProvider = provider
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun diskFileForUrl(imageUrl: String): File? {
        val dir = thumbCacheDir ?: appContext?.let {
            File(it.cacheDir, THUMB_DIR_NAME).apply { mkdirs() }.also { created -> thumbCacheDir = created }
        } ?: return null
        return File(dir, "${sha256Hex(imageUrl)}.img")
    }

    private fun pruneDiskCacheIfNeeded(dir: File) {
        if (!dir.exists() || !dir.isDirectory) return
        val files = dir.listFiles { f -> f.isFile }?.toMutableList() ?: return
        val now = System.currentTimeMillis()
        var removedCount = 0

        val iterator = files.iterator()
        while (iterator.hasNext()) {
            val file = iterator.next()
            if ((now - file.lastModified()) > MAX_THUMB_AGE_MS) {
                if (runCatching { file.delete() }.getOrDefault(false)) {
                    removedCount += 1
                    iterator.remove()
                }
            }
        }

        var totalBytes = files.sumOf { it.length() }
        if (totalBytes > MAX_THUMB_CACHE_BYTES) {
            files.sortBy { it.lastModified() }
            for (file in files) {
                if (totalBytes <= MAX_THUMB_CACHE_BYTES) break
                val size = file.length()
                if (runCatching { file.delete() }.getOrDefault(false)) {
                    totalBytes -= size
                    removedCount += 1
                }
            }
        }

        if (removedCount > 0) {
            ShaarliDiagLog.diag("THUMB_CACHE_PRUNED removed=$removedCount remainingBytes=$totalBytes")
        }
    }

    private fun readDiskBitmap(imageUrl: String): ImageBitmap? {
        val file = diskFileForUrl(imageUrl) ?: return null
        if (!file.exists() || !file.isFile || file.length() == 0L) return null
        return try {
            runCatching { file.setLastModified(System.currentTimeMillis()) }
            val bitmap = decodeFileSampled(file.absolutePath) ?: return null
            bitmap.asImageBitmap().also {
                putBitmapCache(imageUrl, it)
                ShaarliDiagLog.diag("THUMB_DISK_HIT url=$imageUrl")
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun writeDiskBytes(imageUrl: String, bytes: ByteArray) {
        if (bytes.isEmpty()) return
        val file = diskFileForUrl(imageUrl) ?: return
        try {
            FileOutputStream(file).use { out ->
                out.write(bytes)
                out.flush()
            }
            file.parentFile?.let { pruneDiskCacheIfNeeded(it) }
        } catch (_: Exception) {
            // Ignore disk write failure
        }
    }

    private fun removeDiskFile(imageUrl: String) {
        diskFileForUrl(imageUrl)?.let { file ->
            if (file.exists()) {
                runCatching { file.delete() }
            }
        }
    }

    private fun applyShaarliAuthIfNeeded(connection: HttpURLConnection, targetUrl: String): String {
        val token = bearerTokenProvider?.invoke()?.trim().orEmpty()
        val targetOrigin = parseHttpOrigin(targetUrl) ?: return "none"
        val currentOrigin = parseHttpOrigin(activeBaseUrl())
        val isExactConfiguredShaarliOrigin = currentOrigin != null && targetOrigin == currentOrigin
        return if (isExactConfiguredShaarliOrigin && token.isNotEmpty()) {
            connection.setRequestProperty("Authorization", "Bearer $token")
            "bearer"
        } else {
            "none"
        }
    }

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

    fun getCached(url: String): ImageBitmap? {
        getBitmapFromMemory(url)?.let { return it }
        return readDiskBitmap(url)
    }

    fun getCachedMetaThumbnail(linkUrl: String): String? {
        val normalizedPage = normalizeHttpUrl(linkUrl) ?: return null
        val cached = getValidPageMetaEntry(normalizedPage) ?: return null
        return cached.imageUrl.ifBlank { null }
    }

    fun isKnownWithoutThumbnail(linkUrl: String): Boolean {
        val normalizedPage = normalizeHttpUrl(linkUrl) ?: return false
        val entry = getValidPageMetaEntry(normalizedPage) ?: return false
        return entry.imageUrl.isBlank()
    }

    private fun canonicalLookupKeys(rawUrl: String): List<String> {
        val normalized = normalizeHttpUrl(rawUrl) ?: return emptyList()
        val keys = linkedSetOf<String>()
        keys += normalized
        keys += normalized.trimEnd('/')
        try {
            val uri = URI(normalized)
            val host = uri.host?.lowercase().orEmpty()
            val path = uri.path.orEmpty().trimEnd('/')
            if (host.isNotEmpty()) {
                val baseNoQuery = buildString {
                    append(uri.scheme?.lowercase() ?: "https")
                    append("://")
                    append(host)
                    if (uri.port > 0) append(":${uri.port}")
                    append(path)
                }
                keys += baseNoQuery
            }
        } catch (_: Exception) {
            // Ignore malformed URI
        }
        return keys.toList()
    }

    private fun parsePictureWallThumbnails(rawHtml: String): Map<String, String> {
        val map = linkedMapOf<String, String>()
        val base = activeBaseUrl()

        pictureFrameRegex.findAll(rawHtml).forEach { match ->
            val blockHtml = match.groupValues.getOrNull(1).orEmpty()
            val thumbPath = dataSrcThumbRegex.find(blockHtml)?.groupValues?.getOrNull(1)?.trim()
                ?: thumbSrcRegex.find(blockHtml)?.value
                ?: return@forEach
            val hrefRaw = frameHrefRegex.find(blockHtml)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            if (hrefRaw.isEmpty()) return@forEach

            val fullThumbUrl = resolveAgainstBase(base, decodeEntities(thumbPath)) ?: return@forEach
            if (isSvgImageUrl(fullThumbUrl)) return@forEach

            val href = decodeEntities(hrefRaw)
            val resolvedHref = resolveAgainstBase(base, href) ?: href

            canonicalLookupKeys(resolvedHref).forEach { key ->
                if (key !in map) {
                    map[key] = fullThumbUrl
                }
            }
        }

        return map
    }

    private suspend fun getPictureWallThumbnails(forceRefresh: Boolean = false): Map<String, String> {
        val now = System.currentTimeMillis()
        val existing = cachedPictureWallMap
        if (!forceRefresh && existing != null && (now - pictureWallFetchedAtMs) < PICTURE_WALL_CACHE_TTL_MS) {
            return existing
        }
        if (!canUseNetworkForThumbnails()) {
            ShaarliDiagLog.diag("THUMB_PW_SKIP_WIFI_ONLY")
            return existing ?: emptyMap()
        }

        return withContext(Dispatchers.IO) {
            pictureWallMutex.withLock {
                val currentTime = System.currentTimeMillis()
                val currentMap = cachedPictureWallMap
                if (!forceRefresh && currentMap != null && (currentTime - pictureWallFetchedAtMs) < PICTURE_WALL_CACHE_TTL_MS) {
                    return@withLock currentMap
                }

                val targetUrl = activePictureWallUrl()
                val startMs = System.currentTimeMillis()
                var connection: HttpURLConnection? = null
                var authMode = "none"
                try {
                    connection = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = PW_CONNECT_TIMEOUT_MS
                        readTimeout = PW_READ_TIMEOUT_MS
                        instanceFollowRedirects = true
                        setRequestProperty("User-Agent", "Mozilla/5.0 (Android) ShaarliAndroid/1.0")
                        setRequestProperty("Accept", "text/html,application/xhtml+xml,*/*;q=0.5")
                    }
                    authMode = applyShaarliAuthIfNeeded(connection, targetUrl)

                    val code = connection.responseCode
                    val elapsedMs = System.currentTimeMillis() - startMs
                    if (code !in 200..299) {
                        ShaarliDiagLog.diag("THUMB_PW_ERR status=$code auth=$authMode elapsedMs=${elapsedMs}ms url=$targetUrl")
                        val fallback = currentMap ?: emptyMap()
                        cachedPictureWallMap = fallback
                        pictureWallFetchedAtMs = System.currentTimeMillis()
                        return@withLock fallback
                    }

                    val html = connection.inputStream.use { input ->
                        BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
                            val sb = StringBuilder()
                            val buffer = CharArray(4096)
                            var read = reader.read(buffer)
                            while (read != -1 && sb.length < MAX_PICTURE_WALL_CHARS) {
                                sb.append(buffer, 0, read)
                                read = reader.read(buffer)
                            }
                            sb.toString()
                        }
                    }

                    val parsed = parsePictureWallThumbnails(html)
                    cachedPictureWallMap = parsed
                    pictureWallFetchedAtMs = System.currentTimeMillis()
                    ShaarliDiagLog.diag(
                        "THUMB_PW_OK status=$code auth=$authMode elapsedMs=${elapsedMs}ms entries=${parsed.size}"
                    )
                    parsed
                } catch (e: Exception) {
                    val elapsedMs = System.currentTimeMillis() - startMs
                    val errType = e.javaClass.simpleName
                    ShaarliDiagLog.diag("THUMB_PW_EX auth=$authMode elapsedMs=${elapsedMs}ms err=$errType")
                    val fallback = currentMap ?: emptyMap()
                    cachedPictureWallMap = fallback
                    pictureWallFetchedAtMs = System.currentTimeMillis()
                    fallback
                } finally {
                    connection?.disconnect()
                }
            }
        }
    }

    private suspend fun findPictureWallThumbnail(linkUrl: String, forceRefresh: Boolean = false): String? {
        val keys = canonicalLookupKeys(linkUrl)
        if (keys.isEmpty()) return null
        val wallMap = getPictureWallThumbnails(forceRefresh = forceRefresh)
        if (wallMap.isEmpty()) return null
        val matched = keys.firstNotNullOfOrNull { key -> wallMap[key] }
        if (matched != null) {
            ShaarliDiagLog.diag("THUMB_PW_MATCH url=$linkUrl thumb=$matched")
        }
        return matched
    }

    suspend fun resolveOrFetchThumbnailUrl(
        linkUrl: String,
        description: String,
        forceRefreshPictureWall: Boolean = false
    ): String? {
        resolveThumbnailUrl(linkUrl, description)?.let { return it }

        val normalizedPage = normalizeHttpUrl(linkUrl) ?: return null
        if (!forceRefreshPictureWall) {
            getValidPageMetaEntry(normalizedPage)?.let { cached ->
                ShaarliDiagLog.diag("THUMB_META_CACHE_HIT hasImg=${cached.imageUrl.isNotBlank()} url=$normalizedPage")
                return cached.imageUrl.ifBlank { null }
            }
        }

        findPictureWallThumbnail(normalizedPage, forceRefresh = forceRefreshPictureWall)?.let { pwThumb ->
            putPageMetaCache(normalizedPage, pwThumb)
            return pwThumb
        }

        if (!canUseNetworkForThumbnails()) {
            ShaarliDiagLog.diag("THUMB_META_SKIP_WIFI_ONLY url=$normalizedPage")
            return null
        }

        return withContext(Dispatchers.IO) {
            val startMs = System.currentTimeMillis()
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(normalizedPage).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = META_CONNECT_TIMEOUT_MS
                    readTimeout = HTML_READ_TIMEOUT_MS
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android) ShaarliAndroid/1.0")
                    setRequestProperty("Accept", "text/html,application/xhtml+xml,*/*;q=0.5")
                }

                val code = connection.responseCode
                val elapsedMs = System.currentTimeMillis() - startMs
                if (code !in 200..299) {
                    putPageMetaCache(normalizedPage, "")
                    ShaarliDiagLog.diag("THUMB_META_ERR status=$code elapsedMs=${elapsedMs}ms url=$normalizedPage")
                    return@withContext null
                }

                val html = connection.inputStream.use { input ->
                    BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
                        val sb = StringBuilder()
                        val buffer = CharArray(2048)
                        var read = reader.read(buffer)
                        while (read != -1 && sb.length < MAX_HTML_READ_CHARS) {
                            sb.append(buffer, 0, read)
                            read = reader.read(buffer)
                        }
                        sb.toString()
                    }
                }

                val extracted = extractSocialImageUrl(basePageUrl = normalizedPage, rawHtml = html).orEmpty()
                putPageMetaCache(normalizedPage, extracted)
                ShaarliDiagLog.diag(
                    "THUMB_META_OK status=$code elapsedMs=${elapsedMs}ms found=${extracted.isNotBlank()} url=$normalizedPage"
                )
                extracted.ifBlank { null }
            } catch (e: Exception) {
                val elapsedMs = System.currentTimeMillis() - startMs
                val errType = e.javaClass.simpleName
                putPageMetaCache(normalizedPage, "")
                ShaarliDiagLog.diag("THUMB_META_EX elapsedMs=${elapsedMs}ms err=$errType url=$normalizedPage")
                null
            } finally {
                connection?.disconnect()
            }
        }
    }

    suspend fun refreshThumbnailForLink(
        linkUrl: String,
        description: String,
        forceReload: Boolean = true
    ): String? {
        val directUrl = resolveThumbnailUrl(linkUrl, description)
        val normalizedPage = normalizeHttpUrl(linkUrl)
        if (forceReload && normalizedPage != null) {
            removePageMetaEntry(normalizedPage)
            canonicalLookupKeys(linkUrl).forEach { key ->
                removePageMetaEntry(key)
            }
        }

        val candidateUrl = directUrl ?: resolveOrFetchThumbnailUrl(
            linkUrl = linkUrl,
            description = description,
            forceRefreshPictureWall = false
        ) ?: return null

        if (isSvgImageUrl(candidateUrl)) {
            if (normalizedPage != null) {
                putPageMetaCache(normalizedPage, "")
            }
            ShaarliDiagLog.diag("THUMB_SKIP_SVG url=$candidateUrl")
            return null
        }

        if (!forceReload) {
            getCached(candidateUrl)?.let { return candidateUrl }
        } else {
            val existingCached = getCached(candidateUrl)
            if (existingCached != null) {
                return candidateUrl
            }
            removeBitmapFromMemory(candidateUrl)
            removeDiskFile(candidateUrl)
        }
        val loaded = loadBitmap(candidateUrl)
        if (loaded == null && normalizedPage != null) {
            putPageMetaCache(normalizedPage, "")
        }
        return if (loaded != null) candidateUrl else null
    }

    suspend fun syncThumbnailsForLinks(
        items: List<Pair<String, String>>,
        concurrency: Int = 3,
        forceReload: Boolean = false,
        onProgress: ((done: Int, total: Int) -> Unit)? = null
    ) {
        val total = items.size
        if (total == 0) {
            onProgress?.invoke(0, 0)
            return
        }

        val semaphore = Semaphore(permits = concurrency.coerceAtLeast(1))
        val completed = AtomicInteger(0)
        val startMs = System.currentTimeMillis()
        ShaarliDiagLog.diag("THUMB_SYNC_START total=$total concurrency=$concurrency")

        withContext(Dispatchers.IO) {
            getPictureWallThumbnails(forceRefresh = false)
        }

        coroutineScope {
            items.map { (url, desc) ->
                async(Dispatchers.IO) {
                    semaphore.acquire()
                    try {
                        refreshThumbnailForLink(linkUrl = url, description = desc, forceReload = forceReload)
                    } finally {
                        semaphore.release()
                        val nowDone = completed.incrementAndGet()
                        onProgress?.invoke(nowDone, total)
                    }
                }
            }.awaitAll()
        }

        thumbCacheDir?.let { pruneDiskCacheIfNeeded(it) }
        val elapsedMs = System.currentTimeMillis() - startMs
        ShaarliDiagLog.diag("THUMB_SYNC_DONE total=$total elapsedMs=${elapsedMs}ms")
    }

    private fun extractSocialImageUrl(basePageUrl: String, rawHtml: String): String? {
        var ogImage: String? = null
        var twitterImage: String? = null

        metaTagRegex.findAll(rawHtml).forEach { match ->
            val tag = match.value
            val key = propertyOrNameRegex.find(tag)?.groupValues?.getOrNull(1)?.trim()?.lowercase().orEmpty()
            val rawContent = contentAttrRegex.find(tag)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            if (rawContent.isNotEmpty()) {
                val resolved = resolveAgainstBase(basePageUrl = basePageUrl, candidate = decodeEntities(rawContent))
                if (resolved != null && !isSvgImageUrl(resolved)) {
                    when (key) {
                        "og:image", "og:image:url", "og:image:secure_url" -> {
                            if (ogImage == null) ogImage = resolved
                        }
                        "twitter:image", "twitter:image:src" -> {
                            if (twitterImage == null) twitterImage = resolved
                        }
                    }
                }
            }
        }

        return ogImage ?: twitterImage
    }

    private fun resolveAgainstBase(basePageUrl: String, candidate: String): String? {
        val cleaned = normalizeCandidateUrl(candidate)
        if (cleaned.isEmpty()) return null
        val withProtocol = if (cleaned.startsWith("//")) "https:$cleaned" else cleaned
        return try {
            val baseUri = URI(basePageUrl)
            val resolvedUri = baseUri.resolve(withProtocol)
            val scheme = resolvedUri.scheme?.lowercase()
            if (scheme == "http" || scheme == "https") resolvedUri.toString() else null
        } catch (_: Exception) {
            null
        }
    }

    private fun normalizeHttpUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        val normalized = if (
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
        return if (
            normalized.startsWith("http://", ignoreCase = true) ||
            normalized.startsWith("https://", ignoreCase = true)
        ) {
            normalized
        } else {
            null
        }
    }

    private fun decodeEntities(raw: String): String {
        return raw
            .replace("&amp;", "&", ignoreCase = true)
            .replace("&#38;", "&", ignoreCase = true)
            .replace("&quot;", "\"", ignoreCase = true)
            .replace("&#39;", "'", ignoreCase = true)
            .replace("&lt;", "<", ignoreCase = true)
            .replace("&gt;", ">", ignoreCase = true)
    }

    private fun normalizeCandidateUrl(raw: String): String {
        return raw.trim().trimEnd('.', ',', ';', ':', ')', ']', '>')
    }

    suspend fun loadBitmap(imageUrl: String): ImageBitmap? {
        if (isSvgImageUrl(imageUrl)) {
            ShaarliDiagLog.diag("THUMB_SKIP_SVG url=$imageUrl")
            return null
        }

        getBitmapFromMemory(imageUrl)?.let { cached ->
            ShaarliDiagLog.diag("THUMB_CACHE_HIT url=$imageUrl")
            return cached
        }

        return withContext(Dispatchers.IO) {
            readDiskBitmap(imageUrl)?.let { diskBitmap ->
                return@withContext diskBitmap
            }

            if (!canUseNetworkForThumbnails()) {
                ShaarliDiagLog.diag("THUMB_SKIP_WIFI_ONLY url=$imageUrl")
                return@withContext null
            }

            val startMs = System.currentTimeMillis()
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = IMG_CONNECT_TIMEOUT_MS
                    readTimeout = IMG_READ_TIMEOUT_MS
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android) ShaarliAndroid/1.0")
                    setRequestProperty("Accept", "image/*,*/*;q=0.8")
                }
                applyShaarliAuthIfNeeded(connection, imageUrl)

                val code = connection.responseCode
                val elapsedMs = System.currentTimeMillis() - startMs
                if (code !in 200..299) {
                    ShaarliDiagLog.diag("THUMB_ERR status=$code elapsedMs=${elapsedMs}ms url=$imageUrl")
                    return@withContext null
                }

                val bytes = connection.inputStream.use { stream -> stream.readBytes() }
                val bitmap = decodeBytesSampled(bytes)
                if (bitmap == null) {
                    ShaarliDiagLog.diag("THUMB_DECODE_FAIL status=$code elapsedMs=${elapsedMs}ms url=$imageUrl")
                    return@withContext null
                }
                writeDiskBytes(imageUrl, bytes)
                val imageBitmap = bitmap.asImageBitmap()
                putBitmapCache(imageUrl, imageBitmap)
                ShaarliDiagLog.diag(
                    "THUMB_OK status=$code elapsedMs=${elapsedMs}ms size=${bitmap.width}x${bitmap.height} url=$imageUrl"
                )
                imageBitmap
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
    refreshKey: Int = 0,
    showThumbnails: Boolean? = null,
    contentDescription: String? = null,
    showUnavailable: Boolean = true,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val thumbnailsVisible = showThumbnails ?: !ThumbnailPrefs.isHidden(context)
    if (!thumbnailsVisible) return

    val directOrKnownUrl = remember(linkUrl, description, refreshKey) {
        EntryThumbnailResolver.resolveThumbnailUrl(linkUrl, description)
    }

    var resolvedUrl by remember(linkUrl, description, refreshKey) {
        mutableStateOf(
            if (refreshKey == 0) {
                directOrKnownUrl ?: EntryThumbnailResolver.getCachedMetaThumbnail(linkUrl)
            } else {
                directOrKnownUrl
            }
        )
    }
    var imageBitmap by remember(resolvedUrl, refreshKey) {
        mutableStateOf(
            if (refreshKey == 0) resolvedUrl?.let { EntryThumbnailResolver.getCached(it) } else null
        )
    }
    var isLoading by remember(linkUrl, description, refreshKey) {
        mutableStateOf(
            refreshKey > 0 ||
                (directOrKnownUrl == null && resolvedUrl == null && !EntryThumbnailResolver.isKnownWithoutThumbnail(linkUrl))
        )
    }

    LaunchedEffect(linkUrl, description, refreshKey) {
        if (refreshKey > 0) {
            isLoading = true
            val refreshedUrl = EntryThumbnailResolver.refreshThumbnailForLink(
                linkUrl = linkUrl,
                description = description,
                forceReload = true
            )
            resolvedUrl = refreshedUrl
            imageBitmap = refreshedUrl?.let { EntryThumbnailResolver.getCached(it) }
            isLoading = false
            return@LaunchedEffect
        }

        val candidateUrl = resolvedUrl ?: run {
            if (EntryThumbnailResolver.isKnownWithoutThumbnail(linkUrl)) {
                isLoading = false
                return@LaunchedEffect
            }
            isLoading = true
            EntryThumbnailResolver.resolveOrFetchThumbnailUrl(linkUrl, description)
        }

        if (candidateUrl == null) {
            isLoading = false
            return@LaunchedEffect
        }

        resolvedUrl = candidateUrl
        val cachedBitmap = EntryThumbnailResolver.getCached(candidateUrl)
        if (cachedBitmap != null) {
            imageBitmap = cachedBitmap
            isLoading = false
            return@LaunchedEffect
        }

        isLoading = true
        imageBitmap = EntryThumbnailResolver.loadBitmap(candidateUrl)
        isLoading = false
    }

    val loaded = imageBitmap
    if (loaded != null) {
        Image(
            bitmap = loaded,
            contentDescription = contentDescription ?: stringResource(R.string.thumbnail_preview_cd),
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
    } else if (showUnavailable) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            shape = RoundedCornerShape(8.dp),
            modifier = modifier
                .fillMaxWidth()
                .height(64.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 12.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ImageNotSupported,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.thumbnail_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}