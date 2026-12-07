package com.straangli.shaarli

import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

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
    private fun requireConfig(): String {
        val cleanBase = baseUrl.trim().trimEnd('/')
        require(cleanBase.isNotEmpty()) { "URL Shaarli manquante" }
        require(apiSecret.isNotBlank()) { "Clé secrète API manquante" }
        return cleanBase
    }

    private fun encodePathSegment(value: String): String {
        return URLEncoder.encode(value.trim(), StandardCharsets.UTF_8.toString())
            .replace("+", "%20")
    }

    private fun encodeQueryValue(value: String): String {
        return URLEncoder.encode(value, StandardCharsets.UTF_8.toString())
    }

    private suspend fun <T> executeRequest(
        pathAndQuery: String,
        method: String = "GET",
        jsonBody: String? = null,
        parseBody: (String) -> T
    ): Result<T> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = requireConfig()
            val normalizedPath = if (pathAndQuery.startsWith("/")) pathAndQuery else "/$pathAndQuery"
            val endpoint = URL("$cleanBase$normalizedPath")

            ShaarliJwtGate.runWithSingle401Retry(
                apiSecret = apiSecret,
                sendOnce = { jwt ->
                    val connection = (endpoint.openConnection() as HttpURLConnection).apply {
                        requestMethod = method
                        connectTimeout = 15_000
                        readTimeout = 15_000
                        setRequestProperty("Authorization", "Bearer $jwt")
                        setRequestProperty("Accept", "application/json")
                        if (jsonBody != null) {
                            doOutput = true
                            setRequestProperty("Content-Type", "application/json; charset=utf-8")
                        }
                    }

                    try {
                        if (jsonBody != null) {
                            OutputStreamWriter(connection.outputStream, StandardCharsets.UTF_8).use { writer ->
                                writer.write(jsonBody)
                                writer.flush()
                            }
                        }

                        val code = connection.responseCode
                        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                        val body = stream?.let { input ->
                            BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { it.readText() }
                        }.orEmpty()
                        code to body
                    } finally {
                        connection.disconnect()
                    }
                },
                onSuccessBody = parseBody
            )
        }
    }

    // =========================================================================
    // LINKS (/api/v1/links)
    // =========================================================================

    suspend fun fetchLinks(
        offset: Int = 0,
        limit: Int = 20,
        searchTerm: String = "",
        searchTags: List<String> = emptyList(),
        untaggedOnly: Boolean = false,
        visibility: LinkVisibility = LinkVisibility.ALL
    ): Result<ShaarliLinksPage> {
        val params = mutableListOf<String>()
        params.add("offset=${offset.coerceAtLeast(0)}")
        params.add("limit=${limit.coerceAtLeast(1)}")

        val cleanSearch = searchTerm.trim()
        if (cleanSearch.isNotEmpty()) {
            params.add("searchterm=${encodeQueryValue(cleanSearch)}")
        }

        if (untaggedOnly) {
            params.add("searchtags=false")
        } else {
            val cleanTags = searchTags
                .map { it.trim().removePrefix("#") }
                .filter { it.isNotEmpty() }
            if (cleanTags.isNotEmpty()) {
                params.add("searchtags=${encodeQueryValue(cleanTags.joinToString(" "))}")
            }
        }

        visibility.apiValue?.let { vis ->
            params.add("visibility=${encodeQueryValue(vis)}")
        }

        val query = if (params.isEmpty()) "" else "?${params.joinToString("&")}"
        return executeRequest(
            pathAndQuery = "/api/v1/links$query",
            method = "GET"
        ) { body ->
            parseLinksPage(body)
        }
    }

    suspend fun fetchLinkById(linkId: Long): Result<EditableLink> {
        return executeRequest(
            pathAndQuery = "/api/v1/links/$linkId",
            method = "GET"
        ) { body ->
            parseSingleLink(body, fallbackId = linkId)
        }
    }

    suspend fun createLink(link: EditableLink): Result<EditableLink> {
        val payload = JSONObject()
            .put("url", link.url.trim())
            .put("title", link.title.trim())
            .put("description", link.description)
            .put("tags", JSONArray(link.tags.map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }))
            .put("private", link.isPrivate)
            .toString()

        return executeRequest(
            pathAndQuery = "/api/v1/links",
            method = "POST",
            jsonBody = payload
        ) { body ->
            if (body.isBlank()) link else parseSingleLink(body, fallback = link)
        }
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

    // =========================================================================
    // TAGS (/api/v1/tags)
    // =========================================================================

    suspend fun fetchTags(): Result<List<ShaarliTagItem>> {
        return executeRequest(
            pathAndQuery = "/api/v1/tags",
            method = "GET"
        ) { body ->
            parseTagsList(body)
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

    // =========================================================================
    // INFO & HISTORY (/api/v1/info, /api/v1/history)
    // =========================================================================

    suspend fun fetchInfo(): Result<ShaarliInstanceInfo> {
        return executeRequest(
            pathAndQuery = "/api/v1/info",
            method = "GET"
        ) { body ->
            parseInstanceInfo(body)
        }
    }

    suspend fun fetchActions(
        offset: Int = 0,
        limit: Int = 30,
        since: String? = null
    ): Result<List<ShaarliActionItem>> {
        val params = mutableListOf(
            "offset=${offset.coerceAtLeast(0)}",
            "limit=${limit.coerceAtLeast(1)}"
        )
        if (!since.isNullOrBlank()) {
            params.add("since=${encodeQueryValue(since.trim())}")
        }
        val query = "?${params.joinToString("&")}"

        return executeRequest(
            pathAndQuery = "/api/v1/history$query",
            method = "GET"
        ) { body ->
            parseActionsList(body)
        }
    }

    // =========================================================================
    // PARSERS
    // =========================================================================

    private fun parseLinksPage(rawBody: String): ShaarliLinksPage {
        if (rawBody.isBlank()) return ShaarliLinksPage(items = emptyList(), totalCount = 0)

        val root = JSONObject(rawBody)
        val total = when {
            root.has("total") && !root.isNull("total") -> root.optInt("total")
            root.has("total_count") && !root.isNull("total_count") -> root.optInt("total_count")
            else -> null
        }

        val array = when {
            root.optJSONArray("data") != null -> root.optJSONArray("data")
            root.optJSONArray("links") != null -> root.optJSONArray("links")
            else -> null
        }

        val items = mutableListOf<EditableLink>()
        if (array != null) {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                items.add(parseLinkObject(obj))
            }
        }

        return ShaarliLinksPage(items = items, totalCount = total)
    }

    private fun parseSingleLink(
        rawBody: String,
        fallbackId: Long = 0L,
        fallback: EditableLink? = null
    ): EditableLink {
        if (rawBody.isBlank()) {
            return fallback ?: EditableLink(id = fallbackId, url = "", title = "")
        }
        val root = JSONObject(rawBody)
        val obj = root.optJSONObject("data") ?: root
        return parseLinkObject(obj, fallbackId = fallbackId, fallback = fallback)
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
                if (tag.isNotEmpty()) {
                    parsedTags.add(tag)
                }
            }
        } else if (fallback != null) {
            parsedTags.addAll(fallback.tags)
        }

        val idVal = obj.optLong("id", fallback?.id ?: fallbackId)
        val urlVal = obj.optString("url", fallback?.url.orEmpty()).trim()
        val titleVal = obj.optString("title", fallback?.title.orEmpty())
        val descVal = obj.optString("description", fallback?.description.orEmpty())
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
            isPrivate = privateVal
        )
    }

    private fun parseTagsList(rawBody: String): List<ShaarliTagItem> {
        if (rawBody.isBlank()) return emptyList()

        val root = JSONObject(rawBody)
        val container = root.optJSONObject("data") ?: root
        val result = mutableListOf<ShaarliTagItem>()

        val array = container.optJSONArray("tags") ?: root.optJSONArray("data")
        if (array != null) {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i)
                if (obj != null) {
                    val name = obj.optString("name").trim().removePrefix("#")
                    if (name.isNotEmpty()) {
                        val count = obj.optInt("count", obj.optInt("nb_links", 0))
                        result.add(ShaarliTagItem(name = name, count = count))
                    }
                } else {
                    val str = array.optString(i).trim().removePrefix("#")
                    if (str.isNotEmpty()) {
                        result.add(ShaarliTagItem(name = str, count = 0))
                    }
                }
            }
            return result
        }

        val keys = container.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val cleanName = key.trim().removePrefix("#")
            if (cleanName.isNotEmpty()) {
                val count = container.optInt(key, 0)
                result.add(ShaarliTagItem(name = cleanName, count = count))
            }
        }
        return result
    }

    private fun parseSingleTag(rawBody: String, fallbackName: String): ShaarliTagItem {
        if (rawBody.isBlank()) return ShaarliTagItem(name = fallbackName)
        val root = JSONObject(rawBody)
        val obj = root.optJSONObject("data") ?: root
        val name = obj.optString("name", fallbackName).trim().removePrefix("#").ifBlank { fallbackName }
        val count = obj.optInt("count", obj.optInt("nb_links", 0))
        return ShaarliTagItem(name = name, count = count)
    }

    private fun parseInstanceInfo(rawBody: String): ShaarliInstanceInfo {
        val root = JSONObject(rawBody)
        val dataObj = root.optJSONObject("data") ?: root
        val settingsObj = dataObj.optJSONObject("settings") ?: root.optJSONObject("settings")

        val version = listOfNotNull(
            root.optString("version").takeIf { it.isNotBlank() },
            root.optString("shaarli_version").takeIf { it.isNotBlank() },
            dataObj.optString("version").takeIf { it.isNotBlank() },
            dataObj.optString("shaarli_version").takeIf { it.isNotBlank() },
            settingsObj?.optString("version")?.takeIf { it.isNotBlank() },
            settingsObj?.optString("shaarli_version")?.takeIf { it.isNotBlank() }
        ).firstOrNull()?.trim().orEmpty().ifBlank { "inconnue" }

        val title = settingsObj?.optString("title")?.takeIf { it.isNotBlank() }
            ?: dataObj.optString("title").takeIf { it.isNotBlank() }
            ?: root.optString("title").orEmpty()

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

        val timezone = settingsObj?.optString("timezone")?.takeIf { it.isNotBlank() }
            ?: dataObj.optString("timezone").takeIf { it.isNotBlank() }

        val headerLink = settingsObj?.optString("header_link").orEmpty()
        val defaultPrivate = settingsObj?.optBoolean("default_private_links", false) ?: false

        val plugins = mutableListOf<String>()
        val pluginsArray = settingsObj?.optJSONArray("enabled_plugins")
        if (pluginsArray != null) {
            for (i in 0 until pluginsArray.length()) {
                val p = pluginsArray.optString(i).trim()
                if (p.isNotEmpty()) plugins.add(p)
            }
        }

        return ShaarliInstanceInfo(
            version = version,
            title = title.trim(),
            globalCounter = globalCounter,
            privateCounter = privateCounter,
            timezone = timezone?.trim(),
            settings = ShaarliInstanceSettings(
                title = title.trim(),
                headerLink = headerLink.trim(),
                timezone = timezone?.trim(),
                defaultPrivateLinks = defaultPrivate,
                enabledPlugins = plugins
            )
        )
    }

    private fun parseActionsList(rawBody: String): List<ShaarliActionItem> {
        if (rawBody.isBlank()) return emptyList()
        val root = JSONObject(rawBody)
        val array = root.optJSONArray("data")
            ?: root.optJSONArray("history")
            ?: root.optJSONArray("actions")
            ?: return emptyList()

        val items = mutableListOf<ShaarliActionItem>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val type = obj.optString("type", obj.optString("action", "")).trim()
            val target = obj.optString("target", obj.optString("url", obj.optString("title", ""))).trim()
            val datetime = obj.optString("datetime", obj.optString("date", obj.optString("created", ""))).trim()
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
}