package com.straangli.shaarli

import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class EditableLink(
    val id: Long,
    val url: String,
    val title: String,
    val description: String = "",
    val tags: List<String> = emptyList(),
    val isPrivate: Boolean = false,
    val instanceUrl: String = "",
    val shorturl: String = "",
    val created: String = "",
    val updated: String = ""
)

fun interface LinkUpdater {
    suspend fun updateLink(link: EditableLink): Result<EditableLink>
}

object ShaarliJwtSigner {
    fun createHs512Token(
        apiSecret: String,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L
    ): String {
        val cleanSecret = apiSecret.trim()
        require(cleanSecret.isNotEmpty()) { "Clé secrète API manquante" }

        val headerJson = JSONObject()
            .put("alg", "HS512")
            .put("typ", "JWT")

        val payloadJson = JSONObject()
            .put("iat", nowEpochSeconds)

        val encoder = Base64.getUrlEncoder().withoutPadding()
        val encodedHeader = encoder.encodeToString(headerJson.toString().toByteArray(StandardCharsets.UTF_8))
        val encodedPayload = encoder.encodeToString(payloadJson.toString().toByteArray(StandardCharsets.UTF_8))
        val signingInput = "$encodedHeader.$encodedPayload"

        val mac = Mac.getInstance("HmacSHA512")
        mac.init(SecretKeySpec(cleanSecret.toByteArray(StandardCharsets.UTF_8), "HmacSHA512"))
        val signature = mac.doFinal(signingInput.toByteArray(StandardCharsets.UTF_8))
        val encodedSignature = encoder.encodeToString(signature)

        return "$signingInput.$encodedSignature"
    }
}

internal object ShaarliJwtGate {
    private const val MAX_401_RETRIES = 3
    private const val RETRY_401_DELAY_MS = 1_500L
    private const val COOLDOWN_AFTER_401_MS = 1_500L
    private const val POST_REQUEST_SPACING_MS = 150L
    private val requestMutex = Mutex()
    private val jwtMutex = Mutex()

    @Volatile
    private var last401FailureSecretHash: Int? = null

    @Volatile
    private var last401FailureAtMs: Long = 0L

    private fun formatHttpError(code: Int, body: String): String {
        val compactBody = body.replace(Regex("""\s+"""), " ").trim().take(240)
        return when (code) {
            HttpURLConnection.HTTP_UNAUTHORIZED ->
                "Erreur HTTP 401 (Non autorisé) : vérifiez la clé secrète API ou l'en-tête Bearer. $compactBody".trim()
            503 ->
                "Erreur HTTP 503 (Service indisponible / surcharge temporaire). $compactBody".trim()
            else ->
                if (compactBody.isNotEmpty()) "Erreur HTTP $code : $compactBody" else "Erreur HTTP $code"
        }
    }

    internal suspend fun nextToken(apiSecret: String): String = jwtMutex.withLock {
        val nowEpochSeconds = System.currentTimeMillis() / 1000L
        val cleanSecret = apiSecret.trim()
        val token = ShaarliJwtSigner.createHs512Token(
            apiSecret = cleanSecret,
            nowEpochSeconds = nowEpochSeconds
        )
        ShaarliDiagLog.jwt(
            "iat=$nowEpochSeconds secretLen=${cleanSecret.length} secretPrefix=${cleanSecret.take(4)} bearer=$token"
        )
        token
    }

    internal suspend fun <T> runWithSingle401Retry(
        apiSecret: String,
        sendOnce: (token: String) -> Pair<Int, String>,
        onSuccessBody: (body: String) -> T
    ): T = requestMutex.withLock {
        val cleanSecret = apiSecret.trim()
        val secretHash = cleanSecret.hashCode()
        val nowMs = System.currentTimeMillis()
        if (last401FailureSecretHash == secretHash && (nowMs - last401FailureAtMs) < COOLDOWN_AFTER_401_MS) {
            ShaarliDiagLog.diag("JWT_401_COOLDOWN_SKIP remainingMs=${COOLDOWN_AFTER_401_MS - (nowMs - last401FailureAtMs)}")
            error(formatHttpError(HttpURLConnection.HTTP_UNAUTHORIZED, "Cooldown actif après échec 401"))
        }

        try {
            var attempt = 0
            var parsedValue: T? = null
            var hasResult = false
            while (!hasResult) {
                val token = nextToken(cleanSecret)
                val (code, body) = sendOnce(token)

                if (code in 200..299) {
                    if (last401FailureSecretHash == secretHash) {
                        last401FailureSecretHash = null
                    }
                    parsedValue = onSuccessBody(body)
                    hasResult = true
                } else if (code == HttpURLConnection.HTTP_UNAUTHORIZED && attempt < MAX_401_RETRIES) {
                    attempt++
                    ShaarliDiagLog.diag("JWT_401_RETRY attempt=$attempt/$MAX_401_RETRIES delayMs=$RETRY_401_DELAY_MS")
                    delay(RETRY_401_DELAY_MS)
                } else {
                    if (code == HttpURLConnection.HTTP_UNAUTHORIZED) {
                        last401FailureSecretHash = secretHash
                        last401FailureAtMs = System.currentTimeMillis()
                        ShaarliDiagLog.diag("JWT_401_RETRY_FAILED cooldownMs=$COOLDOWN_AFTER_401_MS")
                    }
                    error(formatHttpError(code, body))
                }
            }
            @Suppress("UNCHECKED_CAST")
            parsedValue as T
        } finally {
            delay(POST_REQUEST_SPACING_MS)
        }
    }
}

class ShaarliRestLinkUpdater(
    private val baseUrl: String,
    private val apiSecret: String
) : LinkUpdater {

    override suspend fun updateLink(link: EditableLink): Result<EditableLink> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = baseUrl.trim().trimEnd('/')
            val cleanSecret = apiSecret.trim()
            require(cleanBase.isNotEmpty()) { "URL Shaarli manquante" }
            require(cleanSecret.isNotEmpty()) { "Clé secrète API manquante" }

            val endpoint = URL("$cleanBase/api/v1/links/${link.id}")
            val payload = JSONObject()
                .put("url", link.url.trim())
                .put("title", link.title.trim())
                .put("description", link.description)
                .put("tags", JSONArray(link.tags.map { it.trim() }.filter { it.isNotEmpty() }))
                .put("private", link.isPrivate)
                .toString()

            ShaarliJwtGate.runWithSingle401Retry(
                apiSecret = cleanSecret,
                sendOnce = { jwt ->
                    val connection = (endpoint.openConnection() as HttpURLConnection).apply {
                        requestMethod = "PUT"
                        doOutput = true
                        connectTimeout = 15_000
                        readTimeout = 15_000
                        setRequestProperty("Authorization", "Bearer $jwt")
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                        setRequestProperty("Accept", "application/json")
                    }

                    try {
                        val reqProps = connection.requestProperties
                        OutputStreamWriter(connection.outputStream, StandardCharsets.UTF_8).use { writer ->
                            writer.write(payload)
                            writer.flush()
                        }

                        val code = connection.responseCode
                        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                        val responseBody = stream?.let { input ->
                            BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { it.readText() }
                        }.orEmpty()
                        ShaarliDiagLog.http(
                            "PUT ${connection.url} reqProps=$reqProps -> code=$code body=$responseBody"
                        )
                        if (code !in 200..299) {
                            error("Erreur HTTP $code : $responseBody")
                        }
                        code to responseBody
                    } finally {
                        connection.disconnect()
                    }
                },
                onSuccessBody = { responseBody ->
                    if (responseBody.isBlank()) {
                        link
                    } else {
                        parseUpdatedLink(responseBody, fallback = link)
                    }
                }
            )
        }
    }

    suspend fun deleteLink(linkId: Long): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = baseUrl.trim().trimEnd('/')
            val cleanSecret = apiSecret.trim()
            require(cleanBase.isNotEmpty()) { "URL Shaarli manquante" }
            require(cleanSecret.isNotEmpty()) { "Clé secrète API manquante" }

            val endpoint = URL("$cleanBase/api/v1/links/$linkId")

            ShaarliJwtGate.runWithSingle401Retry(
                apiSecret = cleanSecret,
                sendOnce = { jwt ->
                    val connection = (endpoint.openConnection() as HttpURLConnection).apply {
                        requestMethod = "DELETE"
                        connectTimeout = 15_000
                        readTimeout = 15_000
                        setRequestProperty("Authorization", "Bearer $jwt")
                        setRequestProperty("Accept", "application/json")
                    }

                    try {
                        val reqProps = connection.requestProperties
                        val code = connection.responseCode
                        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                        val body = stream?.let { input ->
                            BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { it.readText() }
                        }.orEmpty()
                        ShaarliDiagLog.http(
                            "DELETE ${connection.url} reqProps=$reqProps -> code=$code body=$body"
                        )
                        if (code !in 200..299) {
                            error("Erreur HTTP $code : $body")
                        }
                        code to body
                    } finally {
                        connection.disconnect()
                    }
                },
                onSuccessBody = { Unit }
            )
        }
    }

    private fun parseUpdatedLink(responseBody: String, fallback: EditableLink): EditableLink {
        if (responseBody.isBlank()) return fallback
        val root = JSONObject(responseBody)
        val obj = root.optJSONObject("data") ?: root

        val parsedTags = mutableListOf<String>()
        val tagsArray = obj.optJSONArray("tags")
        if (tagsArray != null) {
            for (i in 0 until tagsArray.length()) {
                val tag = tagsArray.optString(i).trim()
                if (tag.isNotEmpty()) {
                    parsedTags.add(tag)
                }
            }
        } else {
            parsedTags.addAll(fallback.tags)
        }

        return EditableLink(
            id = obj.optLong("id", fallback.id),
            url = obj.optString("url", fallback.url).ifBlank { fallback.url },
            title = obj.optString("title", fallback.title),
            description = obj.optString("description", fallback.description),
            tags = parsedTags,
            isPrivate = obj.optBoolean("private", fallback.isPrivate),
            instanceUrl = fallback.instanceUrl,
            shorturl = obj.optString("shorturl", fallback.shorturl).trim(),
            created = obj.optString("created", fallback.created).trim(),
            updated = obj.optString("updated", fallback.updated).trim()
        )
    }
}

class ShaarliInfoApiClient(
    private val baseUrl: String,
    private val apiSecret: String
) {
    suspend fun fetchShaarliVersion(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = baseUrl.trim().trimEnd('/')
            val cleanSecret = apiSecret.trim()
            require(cleanBase.isNotEmpty()) { "URL Shaarli manquante" }
            require(cleanSecret.isNotEmpty()) { "Clé secrète API manquante" }

            val endpoint = URL("$cleanBase/api/v1/info")

            ShaarliJwtGate.runWithSingle401Retry(
                apiSecret = cleanSecret,
                sendOnce = { jwt ->
                    val connection = (endpoint.openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 15_000
                        readTimeout = 15_000
                        setRequestProperty("Authorization", "Bearer $jwt")
                        setRequestProperty("Accept", "application/json")
                    }

                    try {
                        val reqProps = connection.requestProperties
                        val code = connection.responseCode
                        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                        val body = stream?.let { input ->
                            BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { it.readText() }
                        }.orEmpty()
                        ShaarliDiagLog.http(
                            "GET ${connection.url} reqProps=$reqProps -> code=$code body=$body"
                        )
                        if (code !in 200..299) {
                            error("Erreur HTTP $code : $body")
                        }
                        code to body
                    } finally {
                        connection.disconnect()
                    }
                },
                onSuccessBody = { body ->
                    val json = JSONObject(body)
                    val infoObj = json.optJSONObject("data") ?: json
                    val version = infoObj.optString("version")
                        .ifBlank { infoObj.optString("shaarli_version") }
                        .trim()

                    require(version.isNotEmpty()) { "Version Shaarli absente de la réponse API" }
                    version
                }
            )
        }
    }
}