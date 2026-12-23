package com.straangli.shaarli.data

import com.straangli.shaarli.LinkVisibility
import com.straangli.shaarli.ShaarliJwtGate
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

data class ShaarliLink(
    val id: Int,
    val title: String,
    val url: String,
    val description: String,
    val tags: List<String>,
    val isPrivate: Boolean,
    val created: String,
    val updated: String = "",
    val shorturl: String = ""
)

data class NewShaarliLink(
    val url: String,
    val title: String,
    val description: String,
    val tags: List<String>,
    val isPrivate: Boolean
)

class ShaarliApiClient {

    private fun extractIdFromLocationHeader(locationHeader: String?): Int? {
        if (locationHeader.isNullOrBlank()) return null
        val cleaned = locationHeader.trim().substringBefore('?').substringBefore('#').trimEnd('/')
        val segment = cleaned.substringAfterLast('/', "")
        return segment.toIntOrNull()?.takeIf { it > 0 }
    }

    suspend fun fetchLinks(
        config: ShaarliConfig,
        query: String = "",
        limit: Int = 40,
        offset: Int = 0,
        searchTags: List<String> = emptyList(),
        visibility: LinkVisibility = LinkVisibility.ALL,
        fetchAllLimit: Boolean = false
    ): Result<List<ShaarliLink>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = config.baseUrl.trim().trimEnd('/')
            val safeOffset = offset.coerceAtLeast(0)
            val limitParam = if (fetchAllLimit) "all" else limit.coerceAtLeast(1).toString()
            require(cleanBase.isNotEmpty()) { "URL Shaarli manquante." }
            require(config.apiSecret.isNotEmpty()) { "Clé secrète API manquante." }

            val params = mutableListOf(
                "offset=$safeOffset",
                "limit=$limitParam"
            )

            val cleanSearch = query.trim()
            if (cleanSearch.isNotEmpty()) {
                val encodedSearch = URLEncoder.encode(cleanSearch, "UTF-8")
                params.add("searchterm=$encodedSearch")
            }

            val cleanTags = searchTags
                .map { it.trim().removePrefix("#") }
                .filter { it.isNotEmpty() }
            if (cleanTags.isNotEmpty()) {
                val encodedTags = URLEncoder.encode(cleanTags.joinToString("+"), "UTF-8")
                params.add("searchtags=$encodedTags")
            }

            visibility.apiValue?.let { vis ->
                val encodedVis = URLEncoder.encode(vis, "UTF-8")
                params.add("visibility=$encodedVis")
            }

            val endpoint = "$cleanBase/api/v1/links?${params.joinToString("&")}"

            ShaarliJwtGate.runWithSingle401Retry(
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
                        if (code == HttpURLConnection.HTTP_UNAUTHORIZED) {
                            error("Erreur HTTP 401 : $body")
                        }
                        if (code !in 200..299) {
                            error("Erreur HTTP $code : $body")
                        }
                        code to body
                    } finally {
                        conn.disconnect()
                    }
                },
                onSuccessBody = { body -> parseLinks(body) }
            )
        }
    }

    suspend fun fetchAllLinks(
        config: ShaarliConfig,
        pageSize: Int = 100
    ): Result<List<ShaarliLink>> = withContext(Dispatchers.IO) {
        runCatching {
            val safePageSize = pageSize.coerceIn(1, 500)
            val all = mutableListOf<ShaarliLink>()
            val seenKeys = HashSet<String>()
            var currentOffset = 0
            var safetyPages = 0

            while (safetyPages < 200) {
                safetyPages++
                val page = fetchLinks(
                    config = config,
                    query = "",
                    limit = safePageSize,
                    offset = currentOffset
                ).getOrThrow()

                if (page.isEmpty()) break

                var newItemsInPage = 0
                for (item in page) {
                    val key = if (item.id != 0) "id:${item.id}" else "url:${item.url.trim()}|created:${item.created}"
                    if (seenKeys.add(key)) {
                        all.add(item)
                        newItemsInPage++
                    }
                }

                if (newItemsInPage == 0) break
                currentOffset += page.size
            }

            all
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
            var locationId: Int? = null

            ShaarliJwtGate.runWithSingle401Retry(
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
                        locationId = extractIdFromLocationHeader(conn.getHeaderField("Location"))
                        val stream = if (code in 200..299 || code == HttpURLConnection.HTTP_CONFLICT) {
                            conn.inputStream ?: conn.errorStream
                        } else {
                            conn.errorStream
                        }
                        val body = stream?.let {
                            BufferedReader(InputStreamReader(it)).use { reader -> reader.readText() }
                        }.orEmpty()
                        if (code == HttpURLConnection.HTTP_UNAUTHORIZED) {
                            error("Erreur HTTP 401 : $body")
                        }
                        if (code !in 200..299 && code != HttpURLConnection.HTTP_CONFLICT) {
                            error("Erreur HTTP $code : $body")
                        }
                        code to body
                    } finally {
                        conn.disconnect()
                    }
                },
                onSuccessBody = { body ->
                    val trimmed = body.trim()
                    val parsedLink = if (trimmed.isEmpty()) {
                        ShaarliLink(
                            id = 0,
                            title = resolvedTitle,
                            url = resolvedUrl,
                            description = cleanDescription,
                            tags = resolvedTags,
                            isPrivate = link.isPrivate,
                            created = ""
                        )
                    } else {
                        when (val parsed = JSONTokener(trimmed).nextValue()) {
                            is JSONObject -> {
                                val obj = parsed.optJSONObject("data") ?: parsed
                                parseSingleLink(obj)
                            }
                            is JSONArray -> {
                                val first = parsed.optJSONObject(0)
                                if (first != null) parseSingleLink(first)
                                else error("Réponse JSON inattendue lors de la création du lien")
                            }
                            else -> error("Réponse JSON inattendue lors de la création du lien")
                        }
                    }
                    if (parsedLink.id == 0 && locationId != null) {
                        parsedLink.copy(id = locationId!!)
                    } else {
                        parsedLink
                    }
                }
            )
        }
    }

    suspend fun exportLinksJson(
        config: ShaarliConfig,
        pageSize: Int = 100
    ): Result<String> {
        return fetchAllLinks(config = config, pageSize = pageSize).map { links ->
            ShaarliBackup.exportToJson(links)
        }
    }

    suspend fun exportLinksHtml(
        config: ShaarliConfig,
        pageSize: Int = 100
    ): Result<String> {
        return fetchAllLinks(config = config, pageSize = pageSize).map { links ->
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
                fetchAllLinks(config = config)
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
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty()) return emptyList()
        val array = when (val token = JSONTokener(trimmed).nextValue()) {
            is JSONArray -> token
            is JSONObject -> token.optJSONArray("data") ?: token.optJSONArray("links") ?: JSONArray()
            else -> JSONArray()
        }
        val result = mutableListOf<ShaarliLink>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            result.add(parseSingleLink(obj))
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
            created = obj.optString("created", ""),
            updated = obj.optString("updated", ""),
            shorturl = obj.optString("shorturl", "")
        )
    }
}