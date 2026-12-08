package com.straangli.shaarli.ui

import android.content.Context
import com.straangli.shaarli.ShaarliDiagLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class AiSummaryConfig(
    val endpointUrl: String = "https://api.openai.com/v1/chat/completions",
    val apiKey: String = "",
    val model: String = "gpt-4o-mini"
)

object LinkAiSummarizer {
    private const val PREFS_NAME = "shaarli_ai_summary_prefs"
    private const val KEY_ENDPOINT = "endpoint_url"
    private const val KEY_API_KEY = "api_key"
    private const val KEY_MODEL = "model"
    private const val MAX_PAGE_TEXT_CHARS = 3_500
    private const val MIN_BODY_TEXT_CHARS = 200

    private data class PageExcerpt(
        val text: String,
        val metaDescription: String
    )

    private val scriptOrStyleRegex = Regex(
        """<(script|style|noscript|svg|head)[^>]*>.*?</\1>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val metaTagRegex = Regex(
        """<meta\b[^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val nameAttrRegex = Regex(
        """\b(?:name|property)\s*=\s*["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val contentAttrRegex = Regex(
        """\bcontent\s*=\s*["']([^"']*)["']""",
        RegexOption.IGNORE_CASE
    )
    private val htmlTagRegex = Regex("""<[^>]+>""")
    private val whitespaceRegex = Regex("""\s+""")

    fun loadConfig(context: Context): AiSummaryConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return AiSummaryConfig(
            endpointUrl = prefs.getString(KEY_ENDPOINT, "https://api.openai.com/v1/chat/completions")
                ?.trim()
                .orEmpty()
                .ifBlank { "https://api.openai.com/v1/chat/completions" },
            apiKey = prefs.getString(KEY_API_KEY, "").orEmpty().trim(),
            model = prefs.getString(KEY_MODEL, "gpt-4o-mini")
                ?.trim()
                .orEmpty()
                .ifBlank { "gpt-4o-mini" }
        )
    }

    fun saveConfig(context: Context, config: AiSummaryConfig) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_ENDPOINT, config.endpointUrl.trim())
            .putString(KEY_API_KEY, config.apiKey.trim())
            .putString(KEY_MODEL, config.model.trim())
            .apply()
        ShaarliDiagLog.diag(
            "AI_CONFIG_SAVED endpoint=${config.endpointUrl.trim()} model=${config.model.trim()} auth=${if (config.apiKey.isBlank()) "none" else "configured"}"
        )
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

    private fun decodeHtmlEntities(raw: String): String {
        return raw
            .replace("&nbsp;", " ", ignoreCase = true)
            .replace("&amp;", "&", ignoreCase = true)
            .replace("&lt;", "<", ignoreCase = true)
            .replace("&gt;", ">", ignoreCase = true)
            .replace("&quot;", "\"", ignoreCase = true)
            .replace("&#39;", "'", ignoreCase = true)
    }

    private fun extractMetaDescription(rawHtml: String): String {
        var ogDescription = ""
        var standardDescription = ""

        metaTagRegex.findAll(rawHtml).forEach { match ->
            val tag = match.value
            val key = nameAttrRegex.find(tag)?.groupValues?.getOrNull(1)?.trim()?.lowercase().orEmpty()
            val value = contentAttrRegex.find(tag)?.groupValues?.getOrNull(1)
                ?.let { whitespaceRegex.replace(decodeHtmlEntities(it), " ").trim() }
                .orEmpty()

            if (value.isNotEmpty()) {
                when (key) {
                    "og:description" -> if (ogDescription.isEmpty()) ogDescription = value
                    "description" -> if (standardDescription.isEmpty()) standardDescription = value
                }
            }
        }

        return (ogDescription.ifBlank { standardDescription }).take(1_000)
    }

    private fun extractPageContent(rawHtml: String): PageExcerpt {
        val metaDescription = extractMetaDescription(rawHtml)
        val withoutBlocks = scriptOrStyleRegex.replace(rawHtml, " ")
        val decodedEntities = decodeHtmlEntities(withoutBlocks)
        val withoutTags = htmlTagRegex.replace(decodedEntities, " ")
        val bodyText = whitespaceRegex.replace(withoutTags, " ").trim().take(MAX_PAGE_TEXT_CHARS)
        return PageExcerpt(text = bodyText, metaDescription = metaDescription)
    }

    private fun fetchPageExcerpt(rawUrl: String): PageExcerpt {
        val targetUrl = normalizeHttpUrl(rawUrl) ?: return PageExcerpt("", "")
        val startMs = System.currentTimeMillis()
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 12_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android) ShaarliAndroid/1.0")
                setRequestProperty("Accept", "text/html,application/xhtml+xml,text/plain;q=0.9,*/*;q=0.5")
            }

            val code = connection.responseCode
            val elapsedMs = System.currentTimeMillis() - startMs
            if (code !in 200..299) {
                ShaarliDiagLog.diag("AI_PAGE_FETCH_ERR status=$code elapsedMs=${elapsedMs}ms url=$targetUrl")
                return PageExcerpt("", "")
            }

            val rawBody = connection.inputStream.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
                    val sb = StringBuilder()
                    val buffer = CharArray(2048)
                    var read = reader.read(buffer)
                    while (read != -1 && sb.length < 120_000) {
                        sb.append(buffer, 0, read)
                        read = reader.read(buffer)
                    }
                    sb.toString()
                }
            }

            val extracted = extractPageContent(rawBody)
            ShaarliDiagLog.diag(
                "AI_PAGE_FETCH_OK status=$code elapsedMs=${elapsedMs}ms bodyChars=${extracted.text.length} metaChars=${extracted.metaDescription.length} url=$targetUrl"
            )
            extracted
        } catch (e: Exception) {
            val elapsedMs = System.currentTimeMillis() - startMs
            val errType = e.javaClass.simpleName
            ShaarliDiagLog.diag("AI_PAGE_FETCH_EX elapsedMs=${elapsedMs}ms err=$errType url=$targetUrl")
            PageExcerpt("", "")
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun summarizeLink(
        context: Context,
        url: String,
        title: String,
        description: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val cfg = loadConfig(context)
        if (cfg.endpointUrl.isBlank()) {
            ShaarliDiagLog.diag("AI_SUMMARY_SKIPPED reason=missing_endpoint")
            return@withContext Result.failure(IllegalArgumentException("Endpoint IA non configuré."))
        }

        val effectiveContextText = if (description.isNotBlank()) {
            "Description / Note existante : ${description.take(2_500)}"
        } else {
            ShaarliDiagLog.diag("AI_SUMMARY_EMPTY_DESC fetch_page=true url=$url")
            val page = fetchPageExcerpt(url)
            val useMetaFallback = page.text.length < MIN_BODY_TEXT_CHARS && page.metaDescription.isNotBlank()
            if (useMetaFallback) {
                ShaarliDiagLog.diag(
                    "AI_PAGE_META_FALLBACK bodyChars=${page.text.length} metaChars=${page.metaDescription.length} url=$url"
                )
            }
            buildString {
                if (useMetaFallback) {
                    appendLine("Meta description du site : ${page.metaDescription}")
                }
                if (page.text.isNotBlank()) {
                    appendLine("Contenu extrait du site : ${page.text}")
                }
            }.trim()
        }

        val startMs = System.currentTimeMillis()
        val authStatus = if (cfg.apiKey.isBlank()) "none" else "bearer_set"
        ShaarliDiagLog.diag(
            "AI_SUMMARY_REQ endpoint=${cfg.endpointUrl} model=${cfg.model} auth=$authStatus hasDesc=${description.isNotBlank()} ctxLen=${effectiveContextText.length} url=$url"
        )

        var connection: HttpURLConnection? = null
        try {
            val payload = JSONObject().apply {
                put("model", cfg.model)
                put("temperature", 0.3)
                put(
                    "messages",
                    JSONArray().apply {
                        put(
                            JSONObject().apply {
                                put("role", "system")
                                put(
                                    "content",
                                    "Tu es un assistant concis. Résume en français, de manière claire et structurée (3 à 5 puces courtes), le contenu ou l'intérêt du lien fourni."
                                )
                            }
                        )
                        put(
                            JSONObject().apply {
                                put("role", "user")
                                put(
                                    "content",
                                    buildString {
                                        appendLine("URL : $url")
                                        if (title.isNotBlank()) appendLine("Titre : $title")
                                        if (effectiveContextText.isNotBlank()) appendLine(effectiveContextText)
                                    }.trim()
                                )
                            }
                        )
                    }
                )
            }

            connection = (URL(cfg.endpointUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 30_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                if (cfg.apiKey.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer ${cfg.apiKey}")
                }
            }

            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val rawBody = stream?.let { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { it.readText() }
            }.orEmpty()
            val elapsedMs = System.currentTimeMillis() - startMs

            if (code !in 200..299) {
                val safeErr = rawBody.replace(whitespaceRegex, " ").take(180)
                ShaarliDiagLog.diag(
                    "AI_SUMMARY_ERR status=$code elapsedMs=${elapsedMs}ms model=${cfg.model} detail=$safeErr"
                )
                return@withContext Result.failure(
                    IllegalStateException("Erreur IA HTTP $code : ${rawBody.take(240)}")
                )
            }

            val root = JSONObject(rawBody)
            val choices = root.optJSONArray("choices")
            val content = choices
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.trim()
                .orEmpty()

            if (content.isEmpty()) {
                ShaarliDiagLog.diag(
                    "AI_SUMMARY_EMPTY status=$code elapsedMs=${elapsedMs}ms model=${cfg.model}"
                )
                Result.failure(IllegalStateException("Réponse IA vide."))
            } else {
                ShaarliDiagLog.diag(
                    "AI_SUMMARY_OK status=$code elapsedMs=${elapsedMs}ms model=${cfg.model} chars=${content.length}"
                )
                Result.success(content)
            }
        } catch (e: Exception) {
            val elapsedMs = System.currentTimeMillis() - startMs
            val errType = e.javaClass.simpleName
            val errMsg = e.message.orEmpty().replace(whitespaceRegex, " ").take(160)
            ShaarliDiagLog.diag(
                "AI_SUMMARY_EX elapsedMs=${elapsedMs}ms model=${cfg.model} err=$errType:$errMsg"
            )
            Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }
}
