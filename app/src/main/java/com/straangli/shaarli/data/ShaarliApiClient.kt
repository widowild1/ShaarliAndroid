package com.straangli.shaarli.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class ShaarliLink(
    val id: Int,
    val title: String,
    val url: String,
    val description: String,
    val tags: List<String>,
    val isPrivate: Boolean,
    val created: String
)

data class NewShaarliLink(
    val url: String,
    val title: String,
    val description: String,
    val tags: List<String>,
    val isPrivate: Boolean
)

class ShaarliApiClient {

    companion object {
        private val requestMutex = Mutex()
        private val jwtMutex = Mutex()
        private var lastIssuedEpochSeconds: Long = 0L
    }

    private suspend fun nextFreshToken(apiSecret: String): String = jwtMutex.withLock {
        val now = System.currentTimeMillis() / 1000L
        val iat = if (now <= lastIssuedEpochSeconds) {
            lastIssuedEpochSeconds + 1L
        } else {
            now
        }
        lastIssuedEpochSeconds = iat
        ShaarliJwt.generateToken(apiSecret = apiSecret, epochSeconds = iat)
    }

    private suspend fun <T> executeRequestWithSingle401Retry(
        apiSecret: String,
        sendOnce: (token: String) -> Pair<Int, String>,
        onSuccessBody: (body: String) -> T
    ): T = requestMutex.withLock {
        val firstToken = nextFreshToken(apiSecret)
        val (firstCode, firstBody) = sendOnce(firstToken)
        if (firstCode in 200..299) {
            return@withLock onSuccessBody(firstBody)
        }

        if (firstCode == HttpURLConnection.HTTP_UNAUTHORIZED) {
            delay(250L)
            val retryToken = nextFreshToken(apiSecret)
            val (retryCode, retryBody) = sendOnce(retryToken)
            if (retryCode in 200..299) {
                return@withLock onSuccessBody(retryBody)
            }
            error("Erreur HTTP $retryCode : $retryBody")
        }

        error("Erreur HTTP $firstCode : $firstBody")
    }

    suspend fun fetchLinks(
        config: ShaarliConfig,
        query: String = "",
        limit: Int = 40
    ): Result<List<ShaarliLink>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = config.baseUrl.trim().trimEnd('/')
            require(cleanBase.isNotEmpty()) { "URL Shaarli manquante." }
            require(config.apiSecret.isNotEmpty()) { "Clé secrète API manquante." }

            val encodedSearch = URLEncoder.encode(query.trim(), "UTF-8")
            val endpoint = if (query.isBlank()) {
                "$cleanBase/api/v1/links?limit=$limit"
            } else {
                "$cleanBase/api/v1/links?limit=$limit&searchterm=$encodedSearch"
            }

            executeRequestWithSingle401Retry(
                apiSecret = config.apiSecret,
                sendOnce = { token ->
                    val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        setRequestProperty("Authorization", "Bearer $token")
                        setRequestProperty("Accept", "application/json")
                        connectTimeout = 12_000
                        readTimeout = 15_000
                    }
                    try {
                        val code = conn.responseCode
                        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                        val body = stream?.let {
                            BufferedReader(InputStreamReader(it)).use { reader -> reader.readText() }
                        }.orEmpty()
                        code to body
                    } finally {
                        conn.disconnect()
                    }
                },
                onSuccessBody = { body -> parseLinks(body) }
            )
        }
    }

    suspend fun createLink(
        config: ShaarliConfig,
        link: NewShaarliLink
    ): Result<ShaarliLink> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = config.baseUrl.trim().trimEnd('/')
            val cleanUrl = link.url.trim()
            val cleanDescription = link.description.trim()

            require(cleanBase.isNotEmpty()) { "URL Shaarli manquante." }
            require(config.apiSecret.isNotEmpty()) { "Clé secrète API manquante." }
            require(cleanUrl.isNotEmpty() || cleanDescription.isNotEmpty()) {
                "Renseignez au moins une URL ou une description."
            }

            val isNoteWithoutUrl = cleanUrl.isEmpty() && cleanDescription.isNotEmpty()
            val resolvedUrl = if (cleanUrl.isNotEmpty()) cleanUrl else cleanBase
            val resolvedTitle = when {
                link.title.trim().isNotEmpty() -> link.title.trim()
                isNoteWithoutUrl -> buildDefaultNoteTitle(cleanDescription)
                else -> resolvedUrl
            }
            val resolvedTags = buildList {
                link.tags
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinctBy { it.lowercase() }
                    .let(::addAll)
                if (isNoteWithoutUrl && none { it.equals("note", ignoreCase = true) }) {
                    add("note")
                }
            }

            val payload = JSONObject().apply {
                put("url", resolvedUrl)
                put("title", resolvedTitle)
                put("description", cleanDescription)
                put("tags", JSONArray(resolvedTags))
                put("private", link.isPrivate)
            }.toString()

            val endpoint = "$cleanBase/api/v1/links"

            executeRequestWithSingle401Retry(
                apiSecret = config.apiSecret,
                sendOnce = { token ->
                    val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        doOutput = true
                        setRequestProperty("Authorization", "Bearer $token")
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                        setRequestProperty("Accept", "application/json")
                        connectTimeout = 12_000
                        readTimeout = 15_000
                    }
                    try {
                        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                            writer.write(payload)
                            writer.flush()
                        }
                        val code = conn.responseCode
                        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                        val body = stream?.let {
                            BufferedReader(InputStreamReader(it)).use { reader -> reader.readText() }
                        }.orEmpty()
                        code to body
                    } finally {
                        conn.disconnect()
                    }
                },
                onSuccessBody = { body -> parseSingleLink(JSONObject(body)) }
            )
        }
    }

    suspend fun exportLinksJson(
        config: ShaarliConfig,
        limit: Int = 500
    ): Result<String> {
        return fetchLinks(config = config, query = "", limit = limit).map { links ->
            ShaarliBackup.exportToJson(links)
        }
    }

    suspend fun exportLinksHtml(
        config: ShaarliConfig,
        limit: Int = 500
    ): Result<String> {
        return fetchLinks(config = config, query = "", limit = limit).map { links ->
            ShaarliBackup.exportToNetscapeHtml(links)
        }
    }

    suspend fun importLinksJson(
        config: ShaarliConfig,
        jsonText: String,
        skipExistingSameUrlAndDescription: Boolean = true
    ): Result<Int> = importEntries(
        config = config,
        entries = ShaarliBackup.parseImportJson(jsonText),
        skipExistingSameUrlAndDescription = skipExistingSameUrlAndDescription
    )

    suspend fun importLinksHtml(
        config: ShaarliConfig,
        htmlText: String,
        skipExistingSameUrlAndDescription: Boolean = true
    ): Result<Int> = importEntries(
        config = config,
        entries = ShaarliBackup.parseImportHtml(htmlText),
        skipExistingSameUrlAndDescription = skipExistingSameUrlAndDescription
    )

    private suspend fun importEntries(
        config: ShaarliConfig,
        entries: List<NewShaarliLink>,
        skipExistingSameUrlAndDescription: Boolean
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val existingKeys: MutableSet<String> = if (skipExistingSameUrlAndDescription) {
                fetchLinks(config = config, query = "", limit = 500)
                    .getOrDefault(emptyList())
                    .map { "${it.url.trim()}|${it.description.trim()}" }
                    .toHashSet()
            } else {
                mutableSetOf()
            }

            var importedCount = 0
            for (item in entries) {
                val key = "${item.url.trim()}|${item.description.trim()}"
                if (skipExistingSameUrlAndDescription && key in existingKeys) {
                    continue
                }
                val created = createLink(config = config, link = item).getOrThrow()
                existingKeys.add("${created.url.trim()}|${created.description.trim()}")
                importedCount++
            }
            importedCount
        }
    }

    private fun buildDefaultNoteTitle(description: String, maxLength: Int = 60): String {
        val firstLine = description.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        if (firstLine.isEmpty()) return "Note"
        return if (firstLine.length <= maxLength) {
            firstLine
        } else {
            firstLine.take(maxLength).trimEnd() + "…"
        }
    }

    private fun parseLinks(jsonText: String): List<ShaarliLink> {
        val array = JSONArray(jsonText)
        val result = mutableListOf<ShaarliLink>()
        for (i in 0 until array.length()) {
            result.add(parseSingleLink(array.getJSONObject(i)))
        }
        return result
    }

    private fun parseSingleLink(obj: JSONObject): ShaarliLink {
        val tagsArray = obj.optJSONArray("tags") ?: JSONArray()
        val tagsList = mutableListOf<String>()
        for (i in 0 until tagsArray.length()) {
            val tag = tagsArray.optString(i, "").trim()
            if (tag.isNotEmpty()) tagsList.add(tag)
        }
        return ShaarliLink(
            id = obj.optInt("id", 0),
            title = obj.optString("title", "").ifBlank { obj.optString("url", "") },
            url = obj.optString("url", ""),
            description = obj.optString("description", ""),
            tags = tagsList,
            isPrivate = obj.optBoolean("private", false),
            created = obj.optString("created", "")
        )
    }
}