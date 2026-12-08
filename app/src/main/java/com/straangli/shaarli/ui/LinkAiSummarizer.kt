package com.straangli.shaarli.ui

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.straangli.shaarli.ShaarliDiagLog
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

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

object LinkAiSummarizer {
    private const val PREFS_NAME = "shaarli_ai_summary_prefs"
    private const val DEFAULT_ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"
    private const val DEFAULT_MODEL = "gemini-2.5-flash"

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

            val contextText = buildString {
                if (title.isNotBlank()) append("Titre : ${title.trim()}\n")
                append("URL : ${url.trim()}\n")
                if (description.isNotBlank()) append("Description / contexte : ${description.trim()}")
            }

            val errors = mutableListOf<String>()

            for ((index, engine) in engines.withIndex()) {
                val authMode = if (engine.apiKey.isNotBlank()) "bearer_set" else "none"
                ShaarliDiagLog.diag(
                    "AI_SUMMARY_REQ slot=${index + 1} engine=${engine.name} endpoint=${engine.endpoint} model=${engine.model} auth=$authMode hasDesc=${description.isNotBlank()} ctxLen=${contextText.length} url=$url"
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
