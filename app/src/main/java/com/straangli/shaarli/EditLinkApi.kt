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
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class EditableLink(
    val id: Long,
    val url: String,
    val title: String,
    val description: String = "",
    val tags: List<String> = emptyList(),
    val isPrivate: Boolean = false
)

fun interface LinkUpdater {
    suspend fun updateLink(link: EditableLink): Result<EditableLink>
}

object ShaarliJwtSigner {
    fun createHs512Token(apiSecret: String, nowEpochSeconds: Long = System.currentTimeMillis() / 1000L): String {
        val headerJson = JSONObject()
            .put("alg", "HS512")
            .put("typ", "JWT")

        val payloadJson = JSONObject()
            .put("iat", nowEpochSeconds)
            .put("exp", nowEpochSeconds + 300L)

        val encoder = Base64.getUrlEncoder().withoutPadding()
        val encodedHeader = encoder.encodeToString(headerJson.toString().toByteArray(StandardCharsets.UTF_8))
        val encodedPayload = encoder.encodeToString(payloadJson.toString().toByteArray(StandardCharsets.UTF_8))
        val signingInput = "$encodedHeader.$encodedPayload"

        val mac = Mac.getInstance("HmacSHA512")
        mac.init(SecretKeySpec(apiSecret.toByteArray(StandardCharsets.UTF_8), "HmacSHA512"))
        val signature = mac.doFinal(signingInput.toByteArray(StandardCharsets.UTF_8))
        val encodedSignature = encoder.encodeToString(signature)

        return "$signingInput.$encodedSignature"
    }
}

class ShaarliRestLinkUpdater(
    private val baseUrl: String,
    private val apiSecret: String
) : LinkUpdater {

    override suspend fun updateLink(link: EditableLink): Result<EditableLink> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = baseUrl.trim().trimEnd('/')
            require(cleanBase.isNotEmpty()) { "URL Shaarli manquante" }
            require(apiSecret.isNotBlank()) { "Clé secrète API manquante" }

            val jwt = ShaarliJwtSigner.createHs512Token(apiSecret)
            val endpoint = URL("$cleanBase/api/v1/links/${link.id}")
            val connection = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 15_000
                setRequestProperty("Authorization", "Bearer $jwt")
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
            }

            val payload = JSONObject()
                .put("url", link.url.trim())
                .put("title", link.title.trim())
                .put("description", link.description)
                .put("tags", JSONArray(link.tags.map { it.trim() }.filter { it.isNotEmpty() }))
                .put("private", link.isPrivate)

            try {
                OutputStreamWriter(connection.outputStream, StandardCharsets.UTF_8).use { writer ->
                    writer.write(payload.toString())
                    writer.flush()
                }

                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val responseBody = stream?.let { input ->
                    BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { it.readText() }
                }.orEmpty()

                if (code !in 200..299) {
                    error("Erreur HTTP $code lors de la mise à jour : $responseBody")
                }

                parseUpdatedLink(responseBody, fallback = link)
            } finally {
                connection.disconnect()
            }
        }
    }

    suspend fun deleteLink(linkId: Long): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = baseUrl.trim().trimEnd('/')
            require(cleanBase.isNotEmpty()) { "URL Shaarli manquante" }
            require(apiSecret.isNotBlank()) { "Clé secrète API manquante" }

            val jwt = ShaarliJwtSigner.createHs512Token(apiSecret)
            val endpoint = URL("$cleanBase/api/v1/links/$linkId")
            val connection = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
                connectTimeout = 15_000
                readTimeout = 15_000
                setRequestProperty("Authorization", "Bearer $jwt")
                setRequestProperty("Accept", "application/json")
            }

            try {
                val code = connection.responseCode
                if (code !in 200..299) {
                    val stream = connection.errorStream ?: connection.inputStream
                    val errorBody = stream?.let { input ->
                        BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { it.readText() }
                    }.orEmpty()
                    error("Erreur HTTP $code lors de la suppression : $errorBody")
                }
            } finally {
                connection.disconnect()
            }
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
            isPrivate = obj.optBoolean("private", fallback.isPrivate)
        )
    }
}

class ShaarliApiClient(
    private val baseUrl: String,
    private val apiSecret: String
) {
    suspend fun fetchShaarliVersion(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = baseUrl.trim().trimEnd('/')
            require(cleanBase.isNotEmpty()) { "URL Shaarli manquante" }
            require(apiSecret.isNotBlank()) { "Clé secrète API manquante" }

            val jwt = ShaarliJwtSigner.createHs512Token(apiSecret)
            val endpoint = URL("$cleanBase/api/v1/info")
            val connection = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 15_000
                setRequestProperty("Authorization", "Bearer $jwt")
                setRequestProperty("Accept", "application/json")
            }

            try {
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.let { input ->
                    BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { it.readText() }
                }.orEmpty()

                if (code !in 200..299) {
                    error("Erreur HTTP $code : $body")
                }

                val json = JSONObject(body)
                val infoObj = json.optJSONObject("data") ?: json
                val version = infoObj.optString("version")
                    .ifBlank { infoObj.optString("shaarli_version") }
                    .trim()

                require(version.isNotEmpty()) { "Version Shaarli absente de la réponse API" }
                version
            } finally {
                connection.disconnect()
            }
        }
    }
}