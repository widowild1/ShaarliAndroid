package com.straangli.shaarli

import com.straangli.shaarli.data.ShaarliHttpException
import com.straangli.shaarli.data.ShaarliHttpRequest
import com.straangli.shaarli.data.ShaarliHttpTransport
import com.straangli.shaarli.data.ShaarliPage
import com.straangli.shaarli.data.ShaarliPaginated
import com.straangli.shaarli.data.collectAllPages
import com.straangli.shaarli.data.propagateCancellation
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

enum class LinkVisibility(val apiValue: String?) {
    ALL(null),
    PUBLIC("public"),
    PRIVATE("private")
}

data class ShaarliTagItem(
    val name: String,
    val count: Int = 0
)

data class ShaarliLinksPage(
    val items: List<EditableLink>,
    val totalCount: Int? = null
)

data class ShaarliInstanceSettings(
    val title: String = "",
    val headerLink: String = "",
    val timezone: String? = null,
    val defaultPrivateLinks: Boolean = false,
    val enabledPlugins: List<String> = emptyList()
)

data class ShaarliInstanceInfo(
    val version: String,
    val title: String = "",
    val globalCounter: Int? = null,
    val privateCounter: Int? = null,
    val timezone: String? = null,
    val settings: ShaarliInstanceSettings = ShaarliInstanceSettings()
)

data class ShaarliActionItem(
    val type: String,
    val target: String = "",
    val datetime: String = ""
)

class ShaarliRestApiV1(
    private val baseUrl: String,
    private val apiSecret: String
) {
    private val cleanBase: String
        get() = baseUrl.trim().trimEnd('/')

    private val cleanSecret: String
        get() = apiSecret.trim()

    private fun isNoteTitle(title: String): Boolean {
        val t = title.trim()
        return t.startsWith("Note:", ignoreCase = true) ||
            t.startsWith("Note :", ignoreCase = true)
    }

    private fun isNoteDraft(link: EditableLink): Boolean {
        val trimmedUrl = link.url.trim()
        return trimmedUrl.isEmpty() && (isNoteTitle(link.title) || link.description.isNotBlank())
    }

    private fun isShaarliNoteUrl(url: String): Boolean {
        val clean = url.trim().lowercase()
        return clean.contains("/shaare/") || (cleanBase.isNotEmpty() && clean == cleanBase.lowercase())
    }

    private fun resolveLinkUrl(rawUrl: String, shorturl: String, fallbackUrl: String): String {
        val clean = rawUrl.trim()
        if (clean.isNotEmpty() && !clean.equals("null", ignoreCase = true)) {
            return clean
        }
        val cleanShort = shorturl.trim().trim('/')
        if (cleanShort.isNotEmpty() && cleanBase.isNotEmpty()) {
            return if (cleanShort.startsWith("shaare/")) {
                "$cleanBase/$cleanShort"
            } else {
                "$cleanBase/shaare/$cleanShort"
            }
        }
        return fallbackUrl.trim()
    }

    private fun JSONObject.optCleanString(key: String, fallback: String = ""): String {
        val cleanFallback = fallback.trim().takeUnless { it.equals("null", ignoreCase = true) }.orEmpty()
        if (!has(key) || isNull(key)) return cleanFallback
        val raw = opt(key) ?: return cleanFallback
        val str = when (raw) {
            is Number -> raw.toString()
            else -> raw.toString().trim()
        }
        return if (str.isEmpty() || str.equals("null", ignoreCase = true)) {
            cleanFallback
        } else {
            str
        }
    }

    private fun parseJsonTokenOrNull(trimmed: String): Any? {
        if (trimmed.isEmpty()) return null
        val firstChar = trimmed.first()
        if (firstChar != '{' && firstChar != '[') return null
        return runCatching { JSONTokener(trimmed).nextValue() }.getOrNull()
    }

    private fun requireConfig(): String {
        require(cleanBase.isNotEmpty()) { "URL Shaarli manquante" }
        require(cleanSecret.isNotEmpty()) { "Clé secrète API manquante" }
        return cleanBase
    }

    private fun encodePathSegment(value: String): String {
        return URLEncoder.encode(value.trim(), StandardCharsets.UTF_8.toString())
            .replace("+", "%20")
    }

    private fun encodeQueryValue(value: String): String {
        return URLEncoder.encode(value, StandardCharsets.UTF_8.toString())
    }

    private fun extractIdFromLocationHeader(locationHeader: String?): Long? {
        if (locationHeader.isNullOrBlank()) return null
        val cleaned = locationHeader.trim().substringBefore('?').substringBefore('#').trimEnd('/')
        val segment = cleaned.substringAfterLast('/', "")
        return segment.toLongOrNull()?.takeIf { it > 0L }
    }

    private fun enrichBodyWithLocation(
        body: String,
        locationHeader: String?,
        includeBlank: Boolean = false
    ): String {
        val locationId = extractIdFromLocationHeader(locationHeader) ?: return body
        if (body.isBlank()) {
            if (!includeBlank) return body
            return JSONObject().put("id", locationId).toString()
        }
        if (!body.trim().startsWith("{")) return body
        return runCatching {
            val root = JSONObject(body.trim())
            val target = root.optJSONObject("data") ?: root
            if (!target.has("id") || target.isNull("id") || target.optLong("id", 0L) <= 0L) {
                target.put("id", locationId)
            }
            root.toString()
        }.getOrDefault(body)
    }

    private suspend fun <T> executeRequest(
        pathAndQuery: String,
        method: String = "GET",
        jsonBody: String? = null,
        parseBody: (String) -> T
    ): Result<T> = withContext(Dispatchers.IO) {
        runCatching {
            val resolvedBase = requireConfig()
            val normalizedPath = if (pathAndQuery.startsWith("/")) pathAndQuery else "/$pathAndQuery"
            val transport = ShaarliHttpTransport(
                tokenProvider = { ShaarliJwtGate.nextToken(cleanSecret) }
            )
            val response = transport.execute(
                ShaarliHttpRequest(
                    url = "$resolvedBase$normalizedPath",
                    method = method,
                    body = jsonBody
                )
            )
            parseBody(
                enrichBodyWithLocation(
                    body = response.body,
                    locationHeader = response.location,
                    includeBlank = method.equals("POST", ignoreCase = true)
                )
            )
        }.propagateCancellation()
    }

    private suspend fun fetchLinksPage(
        offset: Int,
        limit: Int,
        searchTerm: String,
        searchTags: List<String>,
        untaggedOnly: Boolean,
        visibility: LinkVisibility
    ): Result<ShaarliLinksPage> {
        val params = mutableListOf(
            "offset=${offset.coerceAtLeast(0)}",
            "limit=${limit.coerceAtLeast(1)}"
        )
        val cleanSearch = searchTerm.trim()
        if (cleanSearch.isNotEmpty()) {
            params.add("searchterm=${encodeQueryValue(cleanSearch)}")
        }
        if (untaggedOnly) {
            params.add("searchtags=false")
        } else {
            val cleanTags = searchTags.map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }
            if (cleanTags.isNotEmpty()) {
                params.add("searchtags=${encodeQueryValue(cleanTags.joinToString("+"))}")
            }
        }
        visibility.apiValue?.let { vis -> params.add("visibility=${encodeQueryValue(vis)}") }

        return executeRequest(
            pathAndQuery = "/api/v1/links?${params.joinToString("&")}",
            method = "GET"
        ) { body -> parseLinksPage(body) }
    }

    suspend fun fetchLinks(
        offset: Int = 0,
        limit: Int = 20,
        searchTerm: String = "",
        searchTags: List<String> = emptyList(),
        untaggedOnly: Boolean = false,
        visibility: LinkVisibility = LinkVisibility.ALL,
        fetchAllLimit: Boolean = false
    ): Result<ShaarliLinksPage> {
        if (fetchAllLimit) {
            return fetchAllLinksInternal(
                pageSize = limit.coerceIn(1, 500),
                initialOffset = offset.coerceAtLeast(0),
                searchTerm = searchTerm,
                searchTags = searchTags,
                untaggedOnly = untaggedOnly,
                visibility = visibility,
                pageSpacingMs = 0L
            ).map { paginated ->
                ShaarliLinksPage(
                    items = paginated.items,
                    totalCount = paginated.totalCount ?: paginated.items.size
                )
            }
        }
        return fetchLinksPage(
            offset = offset,
            limit = limit,
            searchTerm = searchTerm,
            searchTags = searchTags,
            untaggedOnly = untaggedOnly,
            visibility = visibility
        )
    }

    private suspend fun fetchAllLinksInternal(
        pageSize: Int,
        initialOffset: Int = 0,
        searchTerm: String = "",
        searchTags: List<String> = emptyList(),
        untaggedOnly: Boolean = false,
        visibility: LinkVisibility = LinkVisibility.ALL,
        pageSpacingMs: Long = 0L,
        onPageLoaded: (fetchedCount: Int, pageNumber: Int, totalCount: Int?) -> Unit = { _, _, _ -> }
    ): Result<ShaarliPaginated<EditableLink>> = withContext(Dispatchers.IO) {
        runCatching {
            collectAllPages(
                pageSize = pageSize.coerceIn(1, 500),
                initialOffset = initialOffset,
                pageSpacingMs = pageSpacingMs.coerceAtLeast(0L),
                keySelector = { item ->
                    if (item.id > 0L) "id:${item.id}" else "url:${item.url}|title:${item.title}"
                },
                fetchPage = { pageOffset, pageLimit ->
                    val page = fetchLinksPage(
                        offset = pageOffset,
                        limit = pageLimit,
                        searchTerm = searchTerm,
                        searchTags = searchTags,
                        untaggedOnly = untaggedOnly,
                        visibility = visibility
                    ).getOrThrow()
                    ShaarliPage(items = page.items, totalCount = page.totalCount)
                },
                onPageLoaded = onPageLoaded
            )
        }.propagateCancellation()
    }

    suspend fun fetchAllLinks(
        pageSize: Int = 25,
        visibility: LinkVisibility = LinkVisibility.ALL,
        pageSpacingMs: Long = 800L,
        useFetchAllLimit: Boolean = false,
        onPageLoaded: (fetchedCount: Int, pageNumber: Int, totalCount: Int?) -> Unit = { _, _, _ -> }
    ): Result<List<EditableLink>> = fetchAllLinksInternal(
        pageSize = pageSize,
        visibility = visibility,
        pageSpacingMs = pageSpacingMs,
        onPageLoaded = onPageLoaded
    ).map { it.items }

    suspend fun fetchLinkById(linkId: Long): Result<EditableLink> {
        return executeRequest(
            pathAndQuery = "/api/v1/links/$linkId",
            method = "GET"
        ) { body ->
            parseSingleLink(body, fallbackId = linkId)
        }
    }

    suspend fun createLink(link: EditableLink): Result<EditableLink> {
        val cleanTags = link.tags
            .map { it.trim().removePrefix("#") }
            .filter { it.isNotEmpty() }
            .distinct()
        val isNote = isNoteDraft(link)
        val outgoingUrl = if (isNote || isShaarliNoteUrl(link.url)) "" else link.url.trim()

        val payload = JSONObject()
            .put("url", outgoingUrl)
            .put("title", link.title.trim())
            .put("description", link.description)
            .put("tags", JSONArray(cleanTags))
            .put("private", link.isPrivate)
            .toString()

        val postResult = executeRequest(
            pathAndQuery = "/api/v1/links",
            method = "POST",
            jsonBody = payload
        ) { body ->
            if (body.isBlank()) link.copy(url = outgoingUrl, tags = cleanTags)
            else parseSingleLink(body, fallback = link.copy(url = outgoingUrl, tags = cleanTags))
        }

        if (postResult.isSuccess) {
            return postResult
        }

        val err = postResult.exceptionOrNull() ?: return postResult
        val httpError = err as? ShaarliHttpException
        val statusCode = httpError?.statusCode
        val errorBody = httpError?.let {
            enrichBodyWithLocation(it.responseBody, it.location)
        }.orEmpty()
        if (statusCode == 409) {
            if (isNote) {
                ShaarliDiagLog.diag("CREATE_409_NOTE_SKIP_MERGE body=${ShaarliJwtGate.compactForLog(errorBody)}")
                return postResult
            }
            val existing = runCatching {
                parseSingleLink(errorBody, fallback = link.copy(tags = cleanTags))
            }.getOrNull()
            if (existing != null && existing.id > 0L && !isShaarliNoteUrl(existing.url)) {
                val mergedTags = (existing.tags + cleanTags).distinct()
                val mergedLink = link.copy(
                    id = existing.id,
                    title = link.title.trim().ifBlank { existing.title },
                    description = link.description.ifBlank { existing.description },
                    tags = mergedTags,
                    isPrivate = existing.isPrivate
                )
                ShaarliDiagLog.diag("CREATE_409_UPDATE existingId=${existing.id} tags=$mergedTags")
                return updateLink(mergedLink)
            }
            if (existing != null && existing.url.isNotBlank() && !isShaarliNoteUrl(existing.url)) {
                ShaarliDiagLog.diag("CREATE_409_RETURN_EXISTING url=${existing.url}")
                return Result.success(existing)
            }
            ShaarliDiagLog.diag("CREATE_409_NON_JSON body=${ShaarliJwtGate.compactForLog(errorBody)}")
        }

        return postResult
    }

    suspend fun updateLink(link: EditableLink): Result<EditableLink> {
        val payload = JSONObject()
            .put("url", link.url.trim())
            .put("title", link.title.trim())
            .put("description", link.description)
            .put("tags", JSONArray(link.tags.map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }))
            .put("private", link.isPrivate)
            .toString()

        return executeRequest(
            pathAndQuery = "/api/v1/links/${link.id}",
            method = "PUT",
            jsonBody = payload
        ) { body ->
            if (body.isBlank()) link else parseSingleLink(body, fallback = link)
        }
    }

    suspend fun deleteLink(linkId: Long): Result<Unit> {
        return executeRequest(
            pathAndQuery = "/api/v1/links/$linkId",
            method = "DELETE"
        ) { Unit }
    }

    private suspend fun fetchTagsPage(
        offset: Int?,
        limit: Int?,
        visibility: LinkVisibility
    ): Result<List<ShaarliTagItem>> {
        val params = mutableListOf<String>()
        offset?.let { params.add("offset=${it.coerceAtLeast(0)}") }
        limit?.let { params.add("limit=${it.coerceAtLeast(1)}") }
        visibility.apiValue?.let { vis -> params.add("visibility=${encodeQueryValue(vis)}") }
        val query = if (params.isEmpty()) "" else "?${params.joinToString("&")}"
        return executeRequest(
            pathAndQuery = "/api/v1/tags$query",
            method = "GET"
        ) { body -> parseTagsList(body) }
    }

    suspend fun fetchTags(
        offset: Int? = null,
        limit: Int? = null,
        visibility: LinkVisibility = LinkVisibility.ALL,
        fetchAllLimit: Boolean = false
    ): Result<List<ShaarliTagItem>> {
        if (!fetchAllLimit) return fetchTagsPage(offset, limit, visibility)
        return withContext(Dispatchers.IO) {
            runCatching {
                collectAllPages(
                    pageSize = (limit ?: 100).coerceIn(1, 500),
                    initialOffset = offset?.coerceAtLeast(0) ?: 0,
                    keySelector = { it.name },
                    fetchPage = { pageOffset, pageLimit ->
                        val page = fetchTagsPage(pageOffset, pageLimit, visibility).getOrThrow()
                        ShaarliPage(items = page)
                    }
                ).items
            }.propagateCancellation()
        }
    }

    suspend fun fetchTag(tagName: String): Result<ShaarliTagItem> {
        val cleanName = tagName.trim().removePrefix("#")
        require(cleanName.isNotEmpty()) { "Nom du tag manquant" }
        val encoded = encodePathSegment(cleanName)
        return executeRequest(
            pathAndQuery = "/api/v1/tags/$encoded",
            method = "GET"
        ) { body ->
            parseSingleTag(body, fallbackName = cleanName)
        }
    }

    suspend fun renameTag(oldTagName: String, newTagName: String): Result<ShaarliTagItem> {
        val cleanOld = oldTagName.trim().removePrefix("#")
        val cleanNew = newTagName.trim().removePrefix("#")
        require(cleanOld.isNotEmpty()) { "Nom du tag actuel manquant" }
        require(cleanNew.isNotEmpty()) { "Nouveau nom de tag manquant" }

        val encoded = encodePathSegment(cleanOld)
        val payload = JSONObject()
            .put("name", cleanNew)
            .toString()

        return executeRequest(
            pathAndQuery = "/api/v1/tags/$encoded",
            method = "PUT",
            jsonBody = payload
        ) { body ->
            if (body.isBlank()) ShaarliTagItem(name = cleanNew)
            else parseSingleTag(body, fallbackName = cleanNew)
        }
    }

    suspend fun deleteTag(tagName: String): Result<Unit> {
        val cleanName = tagName.trim().removePrefix("#")
        require(cleanName.isNotEmpty()) { "Nom du tag manquant" }
        val encoded = encodePathSegment(cleanName)

        return executeRequest(
            pathAndQuery = "/api/v1/tags/$encoded",
            method = "DELETE"
        ) { Unit }
    }

    suspend fun fetchInfo(): Result<ShaarliInstanceInfo> {
        return executeRequest(
            pathAndQuery = "/api/v1/info",
            method = "GET"
        ) { body ->
            parseInstanceInfo(body)
        }
    }

    private suspend fun fetchActionsPage(
        offset: Int,
        limit: Int,
        since: String?
    ): Result<List<ShaarliActionItem>> {
        val params = mutableListOf(
            "offset=${offset.coerceAtLeast(0)}",
            "limit=${limit.coerceAtLeast(1)}"
        )
        if (!since.isNullOrBlank()) params.add("since=${encodeQueryValue(since.trim())}")
        return executeRequest(
            pathAndQuery = "/api/v1/history?${params.joinToString("&")}",
            method = "GET"
        ) { body -> parseActionsList(body) }
    }

    suspend fun fetchActions(
        offset: Int = 0,
        limit: Int = 30,
        since: String? = null,
        fetchAllLimit: Boolean = false
    ): Result<List<ShaarliActionItem>> {
        if (!fetchAllLimit) return fetchActionsPage(offset, limit, since)
        return withContext(Dispatchers.IO) {
            runCatching {
                collectAllPages(
                    pageSize = limit.coerceIn(1, 500),
                    initialOffset = offset.coerceAtLeast(0),
                    keySelector = { "${it.type}|${it.target}|${it.datetime}" },
                    deduplicate = false,
                    fetchPage = { pageOffset, pageLimit ->
                        val page = fetchActionsPage(pageOffset, pageLimit, since).getOrThrow()
                        ShaarliPage(items = page)
                    }
                ).items
            }.propagateCancellation()
        }
    }

    private fun parseLinksArray(array: JSONArray): List<EditableLink> {
        val items = mutableListOf<EditableLink>()
        for (i in 0 until array.length()) {
            // Une entrée invalide ne doit pas devenir silencieusement une page vide.
            items.add(parseLinkObject(array.getJSONObject(i)))
        }
        return items
    }

    private fun parseLinksPage(rawBody: String): ShaarliLinksPage {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) error("Réponse vide pour la liste des liens")

        return when (val token = parseJsonTokenOrNull(trimmed)) {
            is JSONArray -> {
                val items = parseLinksArray(token)
                ShaarliLinksPage(items = items, totalCount = null)
            }
            is JSONObject -> {
                val total = when {
                    token.has("total") && !token.isNull("total") -> token.optInt("total")
                    token.has("total_count") && !token.isNull("total_count") -> token.optInt("total_count")
                    else -> null
                }
                val array = token.optJSONArray("data")
                    ?: token.optJSONArray("links")
                    ?: error("Liste des liens absente de la réponse JSON")
                ShaarliLinksPage(items = parseLinksArray(array), totalCount = total)
            }
            else -> error("Format JSON inattendu pour la liste des liens")
        }
    }

    private fun parseSingleLink(
        rawBody: String,
        fallbackId: Long = 0L,
        fallback: EditableLink? = null
    ): EditableLink {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) {
            return fallback ?: EditableLink(id = fallbackId, url = "", title = "")
        }
        return when (val token = parseJsonTokenOrNull(trimmed)) {
            is JSONObject -> {
                val obj = token.optJSONObject("data") ?: token
                parseLinkObject(obj, fallbackId = fallbackId, fallback = fallback)
            }
            is JSONArray -> {
                val firstObj = token.optJSONObject(0)
                if (firstObj != null) {
                    parseLinkObject(firstObj, fallbackId = fallbackId, fallback = fallback)
                } else {
                    fallback ?: EditableLink(id = fallbackId, url = "", title = "")
                }
            }
            else -> fallback ?: EditableLink(id = fallbackId, url = "", title = "")
        }
    }

    private fun parseLinkObject(
        obj: JSONObject,
        fallbackId: Long = 0L,
        fallback: EditableLink? = null
    ): EditableLink {
        val parsedTags = mutableListOf<String>()
        val tagsArray = obj.optJSONArray("tags")
        if (tagsArray != null) {
            for (i in 0 until tagsArray.length()) {
                val tag = tagsArray.optString(i).trim().removePrefix("#")
                if (tag.isNotEmpty() && !tag.equals("null", ignoreCase = true)) {
                    parsedTags.add(tag)
                }
            }
        } else if (fallback != null) {
            parsedTags.addAll(fallback.tags)
        }

        val idVal = obj.optLong("id", fallback?.id ?: fallbackId)
        val shorturlVal = obj.optCleanString("shorturl", fallback?.shorturl.orEmpty())
        val rawUrlVal = obj.optCleanString("url", "")
        val urlVal = resolveLinkUrl(rawUrlVal, shorturlVal, fallback?.url.orEmpty())
        val titleVal = obj.optCleanString("title", fallback?.title.orEmpty())
        val descVal = obj.optCleanString("description", fallback?.description.orEmpty())
        val createdVal = obj.optCleanString("created", fallback?.created.orEmpty())
        val updatedVal = obj.optCleanString("updated", fallback?.updated.orEmpty())
        val privateVal = if (obj.has("private")) {
            obj.optBoolean("private", fallback?.isPrivate ?: false)
        } else {
            fallback?.isPrivate ?: false
        }

        return EditableLink(
            id = idVal,
            url = urlVal,
            title = titleVal,
            description = descVal,
            tags = parsedTags,
            isPrivate = privateVal,
            instanceUrl = fallback?.instanceUrl.orEmpty(),
            shorturl = shorturlVal,
            created = createdVal,
            updated = updatedVal,
            localId = obj.optString("localId", fallback?.localId.orEmpty()).trim()
        )
    }

    private fun parseTagsFromArray(array: JSONArray): List<ShaarliTagItem> {
        val result = mutableListOf<ShaarliTagItem>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i)
            if (obj != null) {
                val name = obj.optCleanString("name").removePrefix("#")
                if (name.isNotEmpty()) {
                    val count = obj.optInt("count", obj.optInt("nb_links", 0))
                    result.add(ShaarliTagItem(name = name, count = count))
                }
            } else {
                val str = array.optString(i).trim().removePrefix("#")
                if (str.isNotEmpty() && !str.equals("null", ignoreCase = true)) {
                    result.add(ShaarliTagItem(name = str, count = 0))
                }
            }
        }
        return result
    }

    private fun parseTagsList(rawBody: String): List<ShaarliTagItem> {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return emptyList()

        return when (val token = parseJsonTokenOrNull(trimmed)) {
            is JSONArray -> parseTagsFromArray(token)
            is JSONObject -> {
                val container = token.optJSONObject("data") ?: token
                val array = container.optJSONArray("tags") ?: token.optJSONArray("data")
                if (array != null) {
                    return parseTagsFromArray(array)
                }

                val result = mutableListOf<ShaarliTagItem>()
                val keys = container.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val cleanName = key.trim().removePrefix("#")
                    if (cleanName.isNotEmpty()) {
                        val count = container.optInt(key, 0)
                        result.add(ShaarliTagItem(name = cleanName, count = count))
                    }
                }
                result
            }
            else -> emptyList()
        }
    }

    private fun parseSingleTag(rawBody: String, fallbackName: String): ShaarliTagItem {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return ShaarliTagItem(name = fallbackName)
        return when (val token = parseJsonTokenOrNull(trimmed)) {
            is JSONObject -> {
                val obj = token.optJSONObject("data") ?: token
                val name = obj.optCleanString("name", fallbackName).removePrefix("#").ifBlank { fallbackName }
                val count = obj.optInt("count", obj.optInt("nb_links", 0))
                ShaarliTagItem(name = name, count = count)
            }
            else -> ShaarliTagItem(name = fallbackName)
        }
    }

    private fun parseInstanceInfo(rawBody: String): ShaarliInstanceInfo {
        val root = parseJsonTokenOrNull(rawBody.trim()) as? JSONObject
            ?: error("Format JSON inattendu pour les informations d'instance")
        val dataObj = root.optJSONObject("data") ?: root
        val settingsObj = dataObj.optJSONObject("settings") ?: root.optJSONObject("settings")

        val version = listOfNotNull(
            root.optCleanString("version").takeIf { it.isNotBlank() },
            root.optCleanString("shaarli_version").takeIf { it.isNotBlank() },
            dataObj.optCleanString("version").takeIf { it.isNotBlank() },
            dataObj.optCleanString("shaarli_version").takeIf { it.isNotBlank() },
            settingsObj?.optCleanString("version")?.takeIf { it.isNotBlank() },
            settingsObj?.optCleanString("shaarli_version")?.takeIf { it.isNotBlank() }
        ).firstOrNull()?.ifBlank { "inconnue" } ?: "inconnue"

        val title = settingsObj?.optCleanString("title")?.takeIf { it.isNotBlank() }
            ?: dataObj.optCleanString("title").takeIf { it.isNotBlank() }
            ?: root.optCleanString("title")

        val globalCounter = when {
            dataObj.has("global_counter") && !dataObj.isNull("global_counter") -> dataObj.optInt("global_counter")
            dataObj.has("public_links") && !dataObj.isNull("public_links") -> dataObj.optInt("public_links")
            else -> null
        }

        val privateCounter = when {
            dataObj.has("private_counter") && !dataObj.isNull("private_counter") -> dataObj.optInt("private_counter")
            dataObj.has("private_links") && !dataObj.isNull("private_links") -> dataObj.optInt("private_links")
            else -> null
        }

        val timezone = settingsObj?.optCleanString("timezone")?.takeIf { it.isNotBlank() }
            ?: dataObj.optCleanString("timezone").takeIf { it.isNotBlank() }

        val headerLink = settingsObj?.optCleanString("header_link").orEmpty()
        val defaultPrivate = settingsObj?.optBoolean("default_private_links", false) ?: false

        val plugins = mutableListOf<String>()
        val pluginsArray = settingsObj?.optJSONArray("enabled_plugins")
            ?: settingsObj?.optJSONArray("enabledPlugins")
        if (pluginsArray != null) {
            for (i in 0 until pluginsArray.length()) {
                val p = pluginsArray.optString(i).trim()
                if (p.isNotEmpty() && !p.equals("null", ignoreCase = true)) plugins.add(p)
            }
        }

        return ShaarliInstanceInfo(
            version = version,
            title = title,
            globalCounter = globalCounter,
            privateCounter = privateCounter,
            timezone = timezone,
            settings = ShaarliInstanceSettings(
                title = title,
                headerLink = headerLink,
                timezone = timezone,
                defaultPrivateLinks = defaultPrivate,
                enabledPlugins = plugins
            )
        )
    }

    private fun parseActionsFromArray(array: JSONArray): List<ShaarliActionItem> {
        val items = mutableListOf<ShaarliActionItem>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val type = obj.optCleanString("type").ifBlank { obj.optCleanString("action") }
            val target = obj.optCleanString("target")
                .ifBlank { obj.optCleanString("url") }
                .ifBlank { obj.optCleanString("title") }
            val datetime = obj.optCleanString("datetime")
                .ifBlank { obj.optCleanString("date") }
                .ifBlank { obj.optCleanString("created") }
            items.add(
                ShaarliActionItem(
                    type = type,
                    target = target,
                    datetime = datetime
                )
            )
        }
        return items
    }

    private fun parseActionsList(rawBody: String): List<ShaarliActionItem> {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return emptyList()

        return when (val token = parseJsonTokenOrNull(trimmed)) {
            is JSONArray -> parseActionsFromArray(token)
            is JSONObject -> {
                val array = token.optJSONArray("data")
                    ?: token.optJSONArray("history")
                    ?: token.optJSONArray("actions")
                    ?: return emptyList()
                parseActionsFromArray(array)
            }
            else -> emptyList()
        }
    }
}