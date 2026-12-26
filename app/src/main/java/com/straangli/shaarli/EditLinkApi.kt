package com.straangli.shaarli

import com.straangli.shaarli.data.ShaarliHttpRequest
import com.straangli.shaarli.data.ShaarliHttpTransport
import com.straangli.shaarli.data.propagateCancellation
import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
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
    val updated: String = "",
    val localId: String = ""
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
    private val jwtMutex = Mutex()

    internal fun compactForLog(body: String): String =
        body.replace(Regex("""\s+"""), " ").trim().take(240)

    internal fun sanitizeRequestHeadersForLog(
        headers: Map<String, List<String>>
    ): Map<String, List<String>> = headers.mapValues { (key, values) ->
        if (key.equals("Authorization", ignoreCase = true)) {
            listOf("<redacted>")
        } else {
            values
        }
    }

    internal suspend fun nextToken(apiSecret: String): String = jwtMutex.withLock {
        val rawEpochSeconds = System.currentTimeMillis() / 1000L
        val safeIatSeconds = (rawEpochSeconds - 2L).coerceAtLeast(0L)
        val cleanSecret = apiSecret.trim()
        val token = ShaarliJwtSigner.createHs512Token(
            apiSecret = cleanSecret,
            nowEpochSeconds = safeIatSeconds
        )
        ShaarliDiagLog.jwt(
            "iat=$safeIatSeconds alg=HS512 bearer=<redacted>"
        )
        token
    }
}

private suspend fun <T> executeEditRequest(
    apiSecret: String,
    endpoint: String,
    method: String,
    jsonBody: String? = null,
    parseBody: (String) -> T
): T {
    val transport = ShaarliHttpTransport(
        tokenProvider = { ShaarliJwtGate.nextToken(apiSecret) }
    )
    val response = transport.execute(
        ShaarliHttpRequest(
            url = endpoint,
            method = method,
            body = jsonBody
        )
    )
    return parseBody(response.body)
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

            val payload = JSONObject()
                .put("url", link.url.trim())
                .put("title", link.title.trim())
                .put("description", link.description)
                .put("tags", JSONArray(link.tags.map { it.trim() }.filter { it.isNotEmpty() }))
                .put("private", link.isPrivate)
                .toString()

            executeEditRequest(
                apiSecret = cleanSecret,
                endpoint = "$cleanBase/api/v1/links/${link.id}",
                method = "PUT",
                jsonBody = payload
            ) { responseBody ->
                if (responseBody.isBlank()) link else parseUpdatedLink(responseBody, fallback = link)
            }
        }.propagateCancellation()
    }

    suspend fun deleteLink(linkId: Long): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = baseUrl.trim().trimEnd('/')
            val cleanSecret = apiSecret.trim()
            require(cleanBase.isNotEmpty()) { "URL Shaarli manquante" }
            require(cleanSecret.isNotEmpty()) { "Clé secrète API manquante" }

            executeEditRequest(
                apiSecret = cleanSecret,
                endpoint = "$cleanBase/api/v1/links/$linkId",
                method = "DELETE"
            ) { Unit }
        }.propagateCancellation()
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
                if (tag.isNotEmpty()) parsedTags.add(tag)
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
            updated = obj.optString("updated", fallback.updated).trim(),
            localId = obj.optString("localId", fallback.localId).trim()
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

            executeEditRequest(
                apiSecret = cleanSecret,
                endpoint = "$cleanBase/api/v1/info",
                method = "GET"
            ) { body ->
                val json = JSONObject(body)
                val infoObj = json.optJSONObject("data") ?: json
                val version = infoObj.optString("version")
                    .ifBlank { infoObj.optString("shaarli_version") }
                    .trim()
                require(version.isNotEmpty()) { "Version Shaarli absente de la réponse API" }
                version
            }
        }.propagateCancellation()
    }
}
