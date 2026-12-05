package com.mojo.shaarli

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class EditableLink(
    val id: Long,
    val url: String,
    val title: String,
    val description: String = "",
    val tags: List<String> = emptyList(),
    val isPrivate: Boolean = false
)

object ShaarliJwtSigner {
    private fun base64UrlEncode(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    fun createHs512Token(apiSecret: String, ttlSeconds: Long = 300): String {
        val now = System.currentTimeMillis() / 1000L
        val headerJson = """{"alg":"HS512","typ":"JWT"}"""
        val payloadJson = JSONObject()
            .put("iat", now)
            .put("exp", now + ttlSeconds)
            .toString()

        val encodedHeader = base64UrlEncode(headerJson.toByteArray(StandardCharsets.UTF_8))
        val encodedPayload = base64UrlEncode(payloadJson.toByteArray(StandardCharsets.UTF_8))
        val signingInput = "$encodedHeader.$encodedPayload"

        val mac = Mac.getInstance("HmacSHA512")
        val keySpec = SecretKeySpec(apiSecret.toByteArray(StandardCharsets.UTF_8), "HmacSHA512")
        mac.init(keySpec)
        val signatureBytes = mac.doFinal(signingInput.toByteArray(StandardCharsets.UTF_8))
        val encodedSignature = base64UrlEncode(signatureBytes)

        return "$signingInput.$encodedSignature"
    }
}

class ShaarliRestLinkUpdater(
    private val baseUrl: String,
    private val apiSecret: String
) {
    fun parseTagsInput(rawTags: String): List<String> =
        rawTags
            .split(',', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    suspend fun updateLink(link: EditableLink): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = baseUrl.trim().trimEnd('/')
            require(cleanBase.isNotEmpty()) { "URL Shaarli manquante" }
            require(apiSecret.isNotBlank()) { "Clé secrète API manquante" }
            require(link.url.isNotBlank()) { "L'URL de l'entrée est obligatoire" }

            val jwt = ShaarliJwtSigner.createHs512Token(apiSecret)
            val endpoint = URL("$cleanBase/api/v1/links/${link.id}")
            val connection = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                connectTimeout = 15_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Authorization", "Bearer $jwt")
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
            }

            val tagsArray = JSONArray().apply {
                link.tags.forEach { put(it) }
            }
            val bodyJson = JSONObject()
                .put("url", link.url.trim())
                .put("title", link.title.trim())
                .put("description", link.description.trim())
                .put("tags", tagsArray)
                .put("private", link.isPrivate)
                .toString()

            try {
                OutputStreamWriter(connection.outputStream, StandardCharsets.UTF_8).use { writer ->
                    writer.write(bodyJson)
                    writer.flush()
                }

                val code = connection.responseCode
                if (code !in 200..299) {
                    val stream = connection.errorStream ?: connection.inputStream
                    val errorBody = stream?.let { input ->
                        BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { it.readText() }
                    }.orEmpty()
                    error("Erreur HTTP $code lors de la mise à jour : $errorBody")
                }
            } finally {
                connection.disconnect()
            }
        }
    }
}