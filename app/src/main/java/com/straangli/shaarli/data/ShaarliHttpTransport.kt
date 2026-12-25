package com.straangli.shaarli.data

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Limite de sécurité commune à toutes les réponses HTTP de l'application. */
internal const val DEFAULT_MAX_RESPONSE_BYTES: Int = 8 * 1024 * 1024

internal data class ShaarliHttpRequest(
    val url: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null
)

internal data class ShaarliHttpResponse(
    val statusCode: Int,
    val body: String,
    val headers: Map<String, List<String>> = emptyMap()
) {
    val location: String?
        get() = headers.entries.firstOrNull { (name, _) ->
            name.equals("Location", ignoreCase = true)
        }?.value?.firstOrNull()
}

/** Erreur HTTP conservée avec son corps pour les traitements métier (notamment 409). */
internal class ShaarliHttpException(
    val statusCode: Int,
    val responseBody: String,
    val method: String,
    val url: String,
    val headers: Map<String, List<String>> = emptyMap()
) : IOException("Erreur HTTP $statusCode : ${responseBody.take(240)}") {
    val code: Int
        get() = statusCode

    val body: String
        get() = responseBody

    val location: String?
        get() = headers.entries.firstOrNull { (name, _) ->
            name.equals("Location", ignoreCase = true)
        }?.value?.firstOrNull()
}

internal class ShaarliResponseTooLargeException(
    val maxBytes: Int
) : IOException("Réponse HTTP trop volumineuse (limite de $maxBytes octets)")

/**
 * Transporteur HTTP unique pour les trois clients Shaarli.
 *
 * Seuls les GET peuvent être rejoués : 401 avec un nouveau jeton, puis 429/503
 * avec un nombre d'essais borné. Les écritures ne sont jamais rejouées
 * automatiquement, y compris sur une réponse 401.
 */
internal class ShaarliHttpTransport(
    private val tokenProvider: suspend () -> String,
    private val maxResponseBytes: Int = DEFAULT_MAX_RESPONSE_BYTES,
    private val maxRetries: Int = 2,
    private val retryDelayMs: Long = 1_200L,
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 15_000,
    private val sleeper: suspend (Long) -> Unit = { delay(it) }
) {
    init {
        require(maxResponseBytes > 0) { "La limite de réponse doit être positive" }
        require(maxRetries >= 0) { "Le nombre de retries doit être positif ou nul" }
        require(retryDelayMs >= 0L) { "Le délai de retry doit être positif ou nul" }
    }

    suspend fun execute(request: ShaarliHttpRequest): ShaarliHttpResponse {
        val method = request.method.uppercase()
        require(method.isNotEmpty()) { "Méthode HTTP manquante" }
        val isGet = method == "GET"
        // Deux familles de retries, avec un plafond global pour éviter un cycle 401/503.
        val maxAttempts = 1L + maxRetries.toLong() * 2L
        var attempts = 0L
        var unauthorizedRetries = 0
        var temporaryRetries = 0

        while (true) {
            currentCoroutineContext().ensureActive()
            attempts++
            val token = tokenProvider()
            currentCoroutineContext().ensureActive()
            val response = sendOnce(request, method, token)
            currentCoroutineContext().ensureActive()

            if (response.statusCode in 200..299) return response

            val canRetry = isGet && when (response.statusCode) {
                HttpURLConnection.HTTP_UNAUTHORIZED -> unauthorizedRetries < maxRetries
                429, HttpURLConnection.HTTP_UNAVAILABLE -> temporaryRetries < maxRetries
                else -> false
            }
            if (!canRetry || attempts >= maxAttempts) {
                throw ShaarliHttpException(
                    statusCode = response.statusCode,
                    responseBody = response.body,
                    method = method,
                    url = request.url,
                    headers = response.headers
                )
            }

            when (response.statusCode) {
                HttpURLConnection.HTTP_UNAUTHORIZED -> unauthorizedRetries++
                429, HttpURLConnection.HTTP_UNAVAILABLE -> temporaryRetries++
            }
            currentCoroutineContext().ensureActive()
            sleeper(retryDelayMs)
            currentCoroutineContext().ensureActive()
        }
    }

    private suspend fun sendOnce(
        request: ShaarliHttpRequest,
        method: String,
        token: String
    ): ShaarliHttpResponse = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        val connection = (URL(request.url).openConnection() as HttpURLConnection).apply {
            this.requestMethod = method
            this.connectTimeout = connectTimeoutMs
            this.readTimeout = readTimeoutMs
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
            request.headers.forEach { (name, value) -> setRequestProperty(name, value) }
            if (request.body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                val bytes = request.body.toByteArray(StandardCharsets.UTF_8)
                setFixedLengthStreamingMode(bytes.size)
            }
        }

        try {
            currentCoroutineContext().ensureActive()
            request.body?.let { body ->
                connection.outputStream.use { output ->
                    output.write(body.toByteArray(StandardCharsets.UTF_8))
                    output.flush()
                }
            }
            currentCoroutineContext().ensureActive()
            val code = connection.responseCode
            currentCoroutineContext().ensureActive()
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val responseBytes = stream?.use { readBoundedBytes(it, maxResponseBytes) } ?: ByteArray(0)
            val body = String(responseBytes, StandardCharsets.UTF_8)
            val responseHeaders = connection.headerFields.orEmpty()
                .filterKeys { it != null }
                .mapKeys { (key, _) -> key!! }
            ShaarliHttpResponse(code, body, responseHeaders)
        } finally {
            connection.disconnect()
        }
    }
}

/** Lit au plus [maxBytes] octets et refuse de tronquer silencieusement une réponse. */
internal fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray {
    require(maxBytes >= 0) { "La limite en octets doit être positive ou nulle" }
    val output = ByteArrayOutputStream(minOf(maxBytes, 8_192))
    val bufferSize = if (maxBytes == Int.MAX_VALUE) 8_192 else minOf(8_192, maxBytes + 1)
    val buffer = ByteArray(bufferSize)
    var total = 0L
    while (true) {
        val remaining = maxBytes.toLong() + 1L - total
        if (remaining <= 0L) break
        val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
        if (read < 0) break
        if (read == 0) continue
        total += read
        if (total > maxBytes) throw ShaarliResponseTooLargeException(maxBytes)
        output.write(buffer, 0, read)
    }
    return output.toByteArray()
}

/** Ne jamais transformer une annulation coroutine en échec Result. */
internal fun <T> Result<T>.propagateCancellation(): Result<T> {
    val failure = exceptionOrNull()
    if (failure is CancellationException) throw failure
    return this
}
