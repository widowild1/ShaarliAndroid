package com.straangli.shaarli.ui

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.text.Html
import android.view.ViewGroup
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.straangli.shaarli.ShaarliDiagLog
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

data class AiEngineConfig(
    val name: String,
    val endpoint: String,
    val model: String,
    val apiKey: String
)

data class AiSummaryConfigState(
    val primary: AiEngineConfig,
    val secondary: AiEngineConfig,
    val tertiary: AiEngineConfig
) {
    fun orderedEngines(): List<AiEngineConfig> = listOf(primary, secondary, tertiary)
        .filter { it.endpoint.isNotBlank() && it.model.isNotBlank() }
}

private object PureKotlinArticleExtractor {

    private const val MAX_HTML_BYTES = 1_500_000
    private const val DEFAULT_MAX_CHARS = 6_000
    private const val MIN_USEFUL_DIRECT_CHARS = 120

    private val NOISE_BLOCK_REGEX = Regex(
        pattern = """(?is)<(script|style|noscript|svg|nav|header|footer|aside|form|iframe)\b[^>]*>.*?</\1>""",
        options = setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val HTML_COMMENT_REGEX = Regex(
        pattern = """<!--.*?-->""",
        options = setOf(RegexOption.DOT_MATCHES_ALL)
    )
    private val ARTICLE_BLOCK_REGEX = Regex(
        pattern = """(?is)<(article|main)\b[^>]*>(.*?)</\1>""",
        options = setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val BLOCK_BREAK_REGEX = Regex(
        pattern = """(?i)</?(p|div|br|li|h[1-6]|section|blockquote|pre|tr)\b[^>]*>"""
    )
    private val BOILERPLATE_LINE_REGEX = Regex(
        pattern = """(?i)\b(cookie|cookies|rgpd|privacy policy|politique de confidentialit[ée]|mentions l[ée]gales|subscribe|newsletter|sign up|log in|se connecter|s'abonner|accepter tout|all rights reserved|tous droits r[ée]serv[ée]s)\b"""
    )

    suspend fun extractArticleText(
        context: Context,
        url: String,
        maxChars: Int = DEFAULT_MAX_CHARS
    ): String? {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
            return null
        }

        val directText = withContext(Dispatchers.IO) {
            runCatching {
                val html = downloadHtml(cleanUrl)
                extractTextFromHtml(html, maxChars = maxChars)
            }.getOrNull().orEmpty()
        }

        if (directText.length >= MIN_USEFUL_DIRECT_CHARS) {
            ShaarliDiagLog.diag("AI_EXTRACT_OK mode=direct chars=${directText.length} url=$cleanUrl")
            return directText
        }

        val renderedText = renderJsHtmlWithWebView(context = context, url = cleanUrl)
        if (!renderedText.isNullOrBlank()) {
            val cleanedRendered = extractTextFromHtml(renderedText, maxChars = maxChars)
            if (cleanedRendered.isNotBlank()) {
                ShaarliDiagLog.diag("AI_EXTRACT_OK mode=webview chars=${cleanedRendered.length} url=$cleanUrl")
                return cleanedRendered
            }
        }

        if (directText.isNotBlank()) {
            ShaarliDiagLog.diag("AI_EXTRACT_OK mode=direct_short chars=${directText.length} url=$cleanUrl")
            return directText
        }

        ShaarliDiagLog.diag("AI_EXTRACT_MISS url=$cleanUrl")
        return null
    }

    private fun downloadHtml(rawUrl: String): String {
        val connection = (URL(rawUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
            )
            setRequestProperty("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
            setRequestProperty("Accept-Language", "fr-FR,fr;q=0.9,en;q=0.8")
        }

        try {
            val code = connection.responseCode
            require(code in 200..299) { "Erreur HTTP $code" }

            val charset = parseCharset(connection.contentType)
            val buffer = ByteArray(8_192)
            val out = ByteArrayOutputStream()
            var totalRead = 0

            connection.inputStream.use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    val allowed = (MAX_HTML_BYTES - totalRead).coerceAtMost(read)
                    if (allowed > 0) {
                        out.write(buffer, 0, allowed)
                        totalRead += allowed
                    }
                    if (totalRead >= MAX_HTML_BYTES) break
                }
            }

            return out.toString(charset.name())
        } finally {
            connection.disconnect()
        }
    }

    private fun parseCharset(contentType: String?): Charset {
        if (contentType.isNullOrBlank()) return StandardCharsets.UTF_8
        val match = Regex("""charset=([^\s;]+)""", RegexOption.IGNORE_CASE).find(contentType)
        val name = match?.groupValues?.getOrNull(1)?.trim()?.trim('"', '\'')
        return if (!name.isNullOrBlank()) {
            runCatching { Charset.forName(name) }.getOrDefault(StandardCharsets.UTF_8)
        } else {
            StandardCharsets.UTF_8
        }
    }

    fun extractTextFromHtml(rawHtml: String, maxChars: Int = DEFAULT_MAX_CHARS): String {
        val withoutComments = HTML_COMMENT_REGEX.replace(rawHtml, " ")
        val withoutNoise = NOISE_BLOCK_REGEX.replace(withoutComments, " ")

        val candidateHtml = ARTICLE_BLOCK_REGEX.findAll(withoutNoise)
            .map { it.groupValues[2] }
            .filter { it.length > 300 }
            .maxByOrNull { it.length }
            ?: withoutNoise

        val withBreaks = BLOCK_BREAK_REGEX.replace(candidateHtml, "\n")
        val plainText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Html.fromHtml(withBreaks, Html.FROM_HTML_MODE_LEGACY).toString()
        } else {
            @Suppress("DEPRECATION")
            Html.fromHtml(withBreaks).toString()
        }

        val paragraphs = plainText
            .lineSequence()
            .map { line -> line.replace(Regex("""\s+"""), " ").trim() }
            .filter { line ->
                line.length >= 35 &&
                    !BOILERPLATE_LINE_REGEX.containsMatchIn(line)
            }
            .distinct()
            .toList()

        val joined = if (paragraphs.isNotEmpty()) {
            paragraphs.joinToString("\n\n")
        } else {
            plainText.replace(Regex("""[ \t]+"""), " ")
                .replace(Regex("""\n{3,}"""), "\n\n")
                .trim()
        }

        return if (joined.length <= maxChars) {
            joined
        } else {
            joined.take(maxChars).substringBeforeLast(' ').ifBlank { joined.take(maxChars) } + "…"
        }
    }

    private suspend fun renderJsHtmlWithWebView(
        context: Context,
        url: String,
        waitAfterLoadMs: Long = 1_500L,
        timeoutMs: Long = 12_000L
    ): String? = withContext(Dispatchers.Main) {
        withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val appContext = context.applicationContext
                val webView = WebView(appContext).apply {
                    layoutParams = ViewGroup.LayoutParams(1, 1)
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        loadsImagesAutomatically = false
                        blockNetworkImage = true
                        cacheMode = WebSettings.LOAD_DEFAULT
                        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    }
                }

                fun cleanup() {
                    webView.stopLoading()
                    webView.webViewClient = WebViewClient()
                    webView.destroy()
                }

                cont.invokeOnCancellation {
                    cleanup()
                }

                var finished = false

                webView.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                        if (finished || !cont.isActive) return
                        finished = true

                        view?.postDelayed({
                            if (!cont.isActive) {
                                cleanup()
                                return@postDelayed
                            }
                            view.evaluateJavascript(
                                "(function(){ return document.body ? document.body.innerText : ''; })();"
                            ) { rawResult ->
                                val decoded = rawResult
                                    ?.takeIf { it.isNotBlank() && it != "null" }
                                    ?.let { jsonString ->
                                        runCatching {
                                            JSONTokener(jsonString).nextValue()?.toString()
                                        }.getOrNull() ?: jsonString.trim('"')
                                    }
                                cleanup()
                                if (cont.isActive) {
                                    cont.resume(decoded)
                                }
                            }
                        }, waitAfterLoadMs)
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?
                    ) {
                        if (request?.isForMainFrame == true && !finished && cont.isActive) {
                            finished = true
                            cleanup()
                            cont.resume(null)
                        }
                    }

                    override fun onPageStarted(view: WebView?, startedUrl: String?, favicon: Bitmap?) {
                        // Attente de onPageFinished
                    }
                }

                webView.loadUrl(url)
            }
        }
    }
}

object LinkAiSummarizer {
    private const val PREFS_NAME = "shaarli_ai_summary_prefs"
    private const val DEFAULT_ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"
    private const val DEFAULT_MODEL = "gemini-3.5-flash-lite"

    private fun openPrefs(context: Context) = try {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (_: Exception) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun loadConfig(context: Context): AiSummaryConfigState {
        val prefs = openPrefs(context)
        val legacyEndpoint = prefs.getString("endpoint", DEFAULT_ENDPOINT)?.trim().orEmpty()
            .ifEmpty { DEFAULT_ENDPOINT }
        val legacyModel = prefs.getString("model", DEFAULT_MODEL)?.trim().orEmpty()
            .ifEmpty { DEFAULT_MODEL }
        val legacyKey = prefs.getString("api_key", "")?.trim().orEmpty()

        val e1Endpoint = prefs.getString("e1_endpoint", legacyEndpoint)?.trim().orEmpty()
            .ifEmpty { DEFAULT_ENDPOINT }
        val e1Model = prefs.getString("e1_model", legacyModel)?.trim().orEmpty()
            .ifEmpty { DEFAULT_MODEL }
        val e1Key = prefs.getString("e1_key", legacyKey)?.trim().orEmpty()

        val e2Endpoint = prefs.getString("e2_endpoint", DEFAULT_ENDPOINT)?.trim().orEmpty()
            .ifEmpty { DEFAULT_ENDPOINT }
        val e2Model = prefs.getString("e2_model", "gemini-2.5-flash-lite")?.trim().orEmpty()
            .ifEmpty { "gemini-2.5-flash-lite" }
        val e2Key = prefs.getString("e2_key", "")?.trim().orEmpty()

        val e3Endpoint = prefs.getString("e3_endpoint", DEFAULT_ENDPOINT)?.trim().orEmpty()
            .ifEmpty { DEFAULT_ENDPOINT }
        val e3Model = prefs.getString("e3_model", "gemini-3.5-flash-lite")?.trim().orEmpty()
            .ifEmpty { "gemini-3.5-flash-lite" }
        val e3Key = prefs.getString("e3_key", "")?.trim().orEmpty()

        return AiSummaryConfigState(
            primary = AiEngineConfig(name = "Moteur 1", endpoint = e1Endpoint, model = e1Model, apiKey = e1Key),
            secondary = AiEngineConfig(name = "Moteur 2", endpoint = e2Endpoint, model = e2Model, apiKey = e2Key),
            tertiary = AiEngineConfig(name = "Moteur 3", endpoint = e3Endpoint, model = e3Model, apiKey = e3Key)
        )
    }

    fun saveConfig(context: Context, state: AiSummaryConfigState) {
        val prefs = openPrefs(context)
        val e1 = state.primary
        val e2 = state.secondary
        val e3 = state.tertiary

        prefs.edit()
            .putString("endpoint", e1.endpoint.trim())
            .putString("model", e1.model.trim())
            .putString("api_key", e1.apiKey.trim())
            .putString("e1_endpoint", e1.endpoint.trim())
            .putString("e1_model", e1.model.trim())
            .putString("e1_key", e1.apiKey.trim())
            .putString("e2_endpoint", e2.endpoint.trim())
            .putString("e2_model", e2.model.trim())
            .putString("e2_key", e2.apiKey.trim())
            .putString("e3_endpoint", e3.endpoint.trim())
            .putString("e3_model", e3.model.trim())
            .putString("e3_key", e3.apiKey.trim())
            .commit()

        state.orderedEngines().forEachIndexed { idx, eng ->
            ShaarliDiagLog.diag(
                "AI_CONFIG_SAVED slot=${idx + 1} name=${eng.name} endpoint=${eng.endpoint} model=${eng.model} auth=${if (eng.apiKey.isNotBlank()) "configured" else "none"}"
            )
        }
    }

    suspend fun testEngine(engine: AiEngineConfig): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val startMs = System.currentTimeMillis()
            runSingleEngine(
                engine = engine,
                promptInput = "Réponds simplement 'OK' pour vérifier la connexion."
            ).getOrThrow()
            val elapsed = System.currentTimeMillis() - startMs
            "Connexion valide (${elapsed} ms)"
        }
    }

    suspend fun summarizeLink(
        context: Context,
        url: String,
        title: String,
        description: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val config = loadConfig(context)
            val engines = config.orderedEngines()
            require(engines.isNotEmpty()) { "Aucun moteur IA configuré" }

            val extractedArticle = PureKotlinArticleExtractor.extractArticleText(
                context = context,
                url = url
            )

            val contextText = buildString {
                if (title.isNotBlank()) append("Titre : ${title.trim()}\n")
                append("URL : ${url.trim()}\n")
                if (description.isNotBlank()) append("Description / contexte : ${description.trim()}\n")
                if (!extractedArticle.isNullOrBlank()) {
                    append("Contenu extrait de l'article :\n$extractedArticle")
                }
            }.trim()

            val errors = mutableListOf<String>()

            for ((index, engine) in engines.withIndex()) {
                val authMode = if (engine.apiKey.isNotBlank()) "bearer_set" else "none"
                ShaarliDiagLog.diag(
                    "AI_SUMMARY_REQ slot=${index + 1} engine=${engine.name} endpoint=${engine.endpoint} model=${engine.model} auth=$authMode hasDesc=${description.isNotBlank()} hasArticle=${!extractedArticle.isNullOrBlank()} ctxLen=${contextText.length} url=$url"
                )

                val attempt = runSingleEngine(engine = engine, promptInput = contextText)
                attempt.onSuccess { summary ->
                    ShaarliDiagLog.diag(
                        "AI_SUMMARY_OK slot=${index + 1} engine=${engine.name} model=${engine.model} chars=${summary.length}"
                    )
                    return@runCatching summary
                }.onFailure { err ->
                    val errMsg = err.message ?: "Erreur inconnue"
                    ShaarliDiagLog.diag(
                        "AI_SUMMARY_FALLBACK slot=${index + 1} engine=${engine.name} model=${engine.model} reason=$errMsg"
                    )
                    errors.add("${engine.name} (${engine.model}) : $errMsg")
                }
            }

            error("Échec sur tous les moteurs IA :\n${errors.joinToString("\n")}")
        }
    }

    private fun runSingleEngine(engine: AiEngineConfig, promptInput: String): Result<String> = runCatching {
        val cleanEndpoint = engine.endpoint.trim()
        val cleanModel = engine.model.trim()
        val cleanKey = engine.apiKey.trim()
        require(cleanEndpoint.isNotEmpty()) { "Endpoint IA manquant" }
        require(cleanModel.isNotEmpty()) { "Modèle IA manquant" }

        val startMs = System.currentTimeMillis()
        val messages = JSONArray().apply {
            put(
                JSONObject()
                    .put("role", "system")
                    .put(
                        "content",
                        "Tu es un assistant concis. Résume le lien fourni en français clair et structuré (Markdown léger autorisé : puces, gras). Va droit au but."
                    )
            )
            put(
                JSONObject()
                    .put("role", "user")
                    .put("content", promptInput)
            )
        }

        val bodyJson = JSONObject()
            .put("model", cleanModel)
            .put("messages", messages)
            .put("temperature", 0.3)

        val connection = (URL(cleanEndpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 20_000
            readTimeout = 30_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            if (cleanKey.isNotEmpty()) {
                setRequestProperty("Authorization", "Bearer $cleanKey")
            }
        }

        try {
            OutputStreamWriter(connection.outputStream, StandardCharsets.UTF_8).use { writer ->
                writer.write(bodyJson.toString())
                writer.flush()
            }

            val code = connection.responseCode
            val elapsed = System.currentTimeMillis() - startMs
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val rawResponse = stream?.let { input ->
                BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { it.readText() }
            }.orEmpty()

            if (code !in 200..299) {
                val compactDetail = rawResponse.replace(Regex("""\s+"""), " ").take(240)
                ShaarliDiagLog.diag(
                    "AI_SUMMARY_ERR status=$code elapsedMs=${elapsed}ms engine=${engine.name} model=$cleanModel detail=$compactDetail"
                )
                error("HTTP $code ${compactDetail.ifBlank { "(stock/quota épuisé ou indisponible)" }}")
            }

            val root = JSONObject(rawResponse)
            val choices = root.optJSONArray("choices")
            val content = choices
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.trim()
                .orEmpty()

            require(content.isNotEmpty()) { "Réponse IA vide" }
            content
        } finally {
            connection.disconnect()
        }
    }
}