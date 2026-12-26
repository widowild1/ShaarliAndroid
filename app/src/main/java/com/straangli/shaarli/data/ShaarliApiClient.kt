package com.straangli.shaarli.data

import com.straangli.shaarli.LinkVisibility
import com.straangli.shaarli.ShaarliJwtGate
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
    val shorturl: String = "",
    val localId: String = ""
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

    private fun transport(config: ShaarliConfig): ShaarliHttpTransport = ShaarliHttpTransport(
        tokenProvider = { ShaarliJwtGate.nextToken(config.apiSecret) }
    )

    private suspend fun fetchLinksPage(
        config: ShaarliConfig,
        query: String,
        limit: Int,
        offset: Int,
        searchTags: List<String>,
        visibility: LinkVisibility
    ): Result<List<ShaarliLink>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = config.baseUrl.trim().trimEnd('/')
            val safeOffset = offset.coerceAtLeast(0)
            require(cleanBase.isNotEmpty()) { "URL Shaarli manquante." }
            require(config.apiSecret.isNotEmpty()) { "Clé secrète API manquante." }

            val params = mutableListOf(
                "offset=$safeOffset",
                "limit=${limit.coerceAtLeast(1)}"
            )
            val cleanSearch = query.trim()
            if (cleanSearch.isNotEmpty()) {
                params.add("searchterm=${URLEncoder.encode(cleanSearch, "UTF-8")}")
            }
            val cleanTags = searchTags.map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }
            if (cleanTags.isNotEmpty()) {
                params.add("searchtags=${URLEncoder.encode(cleanTags.joinToString("+"), "UTF-8")}")
            }
            visibility.apiValue?.let { vis ->
                params.add("visibility=${URLEncoder.encode(vis, "UTF-8")}")
            }

            val response = transport(config).execute(
                ShaarliHttpRequest(
                    url = "$cleanBase/api/v1/links?${params.joinToString("&")}",
                    method = "GET"
                )
            )
            parseLinks(response.body)
        }.propagateCancellation()
    }

    suspend fun fetchLinks(
        config: ShaarliConfig,
        query: String = "",
        limit: Int = 40,
        offset: Int = 0,
        searchTags: List<String> = emptyList(),
        visibility: LinkVisibility = LinkVisibility.ALL,
        fetchAllLimit: Boolean = false
    ): Result<List<ShaarliLink>> {
        if (fetchAllLimit) {
            return fetchAllLinksInternal(
                config = config,
                pageSize = limit.coerceIn(1, 500),
                initialOffset = offset.coerceAtLeast(0),
                query = query,
                searchTags = searchTags,
                visibility = visibility
            )
        }
        return fetchLinksPage(
            config = config,
            query = query,
            limit = limit,
            offset = offset,
            searchTags = searchTags,
            visibility = visibility
        )
    }

    private suspend fun fetchAllLinksInternal(
        config: ShaarliConfig,
        pageSize: Int,
        initialOffset: Int = 0,
        query: String = "",
        searchTags: List<String> = emptyList(),
        visibility: LinkVisibility = LinkVisibility.ALL
    ): Result<List<ShaarliLink>> = withContext(Dispatchers.IO) {
        runCatching {
            collectAllPages(
                pageSize = pageSize.coerceIn(1, 500),
                initialOffset = initialOffset,
                keySelector = { item ->
                    if (item.id != 0) "id:${item.id}"
                    else "url:${item.url.trim()}|created:${item.created}"
                },
                fetchPage = { pageOffset, pageLimit ->
                    val page = fetchLinksPage(
                        config = config,
                        query = query,
                        limit = pageLimit,
                        offset = pageOffset,
                        searchTags = searchTags,
                        visibility = visibility
                    ).getOrThrow()
                    ShaarliPage(items = page)
                }
            ).items
        }.propagateCancellation()
    }

    suspend fun fetchAllLinks(
        config: ShaarliConfig,
        pageSize: Int = 100
    ): Result<List<ShaarliLink>> = fetchAllLinksInternal(
        config = config,
        pageSize = pageSize
    )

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
                if (isNoteWithoutUrl && none { it.equals("note", ignoreCase = true) }) add("note")
            }
            val payload = JSONObject().apply {
                put("url", resolvedUrl)
                put("title", resolvedTitle)
                put("description", cleanDescription)
                put("tags", JSONArray(resolvedTags))
                put("private", link.isPrivate)
            }.toString()

            val response = transport(config).execute(
                ShaarliHttpRequest(
                    url = "$cleanBase/api/v1/links",
                    method = "POST",
                    body = payload
                )
            )
            val parsedLink = parseCreatedLink(
                body = response.body,
                resolvedTitle = resolvedTitle,
                resolvedUrl = resolvedUrl,
                cleanDescription = cleanDescription,
                resolvedTags = resolvedTags,
                isPrivate = link.isPrivate
            )
            val locationId = extractIdFromLocationHeader(response.location)
            if (parsedLink.id == 0 && locationId != null) parsedLink.copy(id = locationId) else parsedLink
        }.propagateCancellation()
    }

    private fun parseCreatedLink(
        body: String,
        resolvedTitle: String,
        resolvedUrl: String,
        cleanDescription: String,
        resolvedTags: List<String>,
        isPrivate: Boolean
    ): ShaarliLink {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) {
            return ShaarliLink(
                id = 0,
                title = resolvedTitle,
                url = resolvedUrl,
                description = cleanDescription,
                tags = resolvedTags,
                isPrivate = isPrivate,
                created = ""
            )
        }
        return when (val parsed = JSONTokener(trimmed).nextValue()) {
            is JSONObject -> parseSingleLink(parsed.optJSONObject("data") ?: parsed)
            is JSONArray -> {
                val first = parsed.optJSONObject(0)
                if (first != null) parseSingleLink(first)
                else error("Réponse JSON inattendue lors de la création du lien")
            }
            else -> error("Réponse JSON inattendue lors de la création du lien")
        }
    }

    suspend fun exportLinksJson(
        config: ShaarliConfig,
        pageSize: Int = 100
    ): Result<String> = fetchAllLinks(config = config, pageSize = pageSize).map { links ->
        ShaarliBackup.exportToJson(links)
    }

    suspend fun exportLinksHtml(
        config: ShaarliConfig,
        pageSize: Int = 100
    ): Result<String> = fetchAllLinks(config = config, pageSize = pageSize).map { links ->
        ShaarliBackup.exportToNetscapeHtml(links)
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
                fetchAllLinks(config = config).getOrThrow()
                    .map { "${it.url.trim()}|${it.description.trim()}" }
                    .toHashSet()
            } else {
                mutableSetOf()
            }

            var importedCount = 0
            for (item in entries) {
                val key = "${item.url.trim()}|${item.description.trim()}"
                if (skipExistingSameUrlAndDescription && key in existingKeys) continue
                val created = createLink(config = config, link = item).getOrThrow()
                existingKeys.add("${created.url.trim()}|${created.description.trim()}")
                importedCount++
            }
            importedCount
        }.propagateCancellation()
    }

    private fun buildDefaultNoteTitle(description: String, maxLength: Int = 60): String {
        val firstLine = description.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        if (firstLine.isEmpty()) return "Note"
        return if (firstLine.length <= maxLength) firstLine else firstLine.take(maxLength).trimEnd() + "…"
    }

    private fun parseLinks(jsonText: String): List<ShaarliLink> {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty()) error("Réponse vide pour la liste des liens")
        val array = when (val token = JSONTokener(trimmed).nextValue()) {
            is JSONArray -> token
            is JSONObject -> token.optJSONArray("data")
                ?: token.optJSONArray("links")
                ?: error("Liste des liens absente de la réponse JSON")
            else -> error("Format JSON inattendu pour la liste des liens")
        }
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
        return migrateLocalIdentity(
            ShaarliLink(
                id = obj.optInt("id", 0),
                title = obj.optString("title", "").ifBlank { obj.optString("url", "") },
                url = obj.optString("url", ""),
                description = obj.optString("description", ""),
                tags = tagsList,
                isPrivate = obj.optBoolean("private", false),
                created = obj.optString("created", ""),
                updated = obj.optString("updated", ""),
                shorturl = obj.optString("shorturl", ""),
                localId = obj.optString("localId", "")
            )
        )
    }
}
