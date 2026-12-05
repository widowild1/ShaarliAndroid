package com.mojo.shaarli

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
import android.net.Uri
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

enum class LinkVisibility(val apiValue: String?) {
    ALL(null),
    PUBLIC("public"),
    PRIVATE("private")
}

data class ShaarliTagItem(
    val name: String,
    val count: Int
)

data class ShaarliActionItem(
    val type: String,
    val target: String,
    val datetime: String
)

data class ShaarliInstanceInfo(
    val version: String,
    val globalCounter: Int?,
    val privateCounter: Int?,
    val timezone: String?,
    val title: String?
)

data class LinksPageResult(
    val items: List<EditableLink>,
    val totalCount: Int?
)

class ShaarliRestApiV1(
    private val baseUrl: String,
    private val apiSecret: String
) {

    // -------------------------------------------------------------------------
    // LINKS (/api/v1/links)
    // -------------------------------------------------------------------------

    suspend fun fetchLinks(
        offset: Int = 0,
        limit: Int = 20,
        searchTerm: String? = null,
        searchTags: List<String> = emptyList(),
        visibility: LinkVisibility = LinkVisibility.ALL
    ): Result<LinksPageResult> = withContext(Dispatchers.IO) {
        runCatching {
            val queryParams = buildList {
                add("offset" to offset.coerceAtLeast(0).toString())
                add("limit" to limit.coerceAtLeast(1).toString())
                searchTerm?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    add("searchterm" to it)
                }
                val cleanTags = searchTags
                    .map { it.trim().removePrefix("#") }
                    .filter { it.isNotEmpty() }
                if (cleanTags.isNotEmpty()) {
                    add("searchtags" to cleanTags.joinToString(" "))
                }
                visibility.apiValue?.let {
                    add("visibility" to it)
                }
            }

            val body = requestJson(
                method = "GET",
                pathWithQuery = "/api/v1/links" + encodeQuery(queryParams)
            )

            val root = JSONObject(body)
            val array = when {
                root.has("items") && root.optJSONArray("items") != null -> root.getJSONArray("items")
                root.has("data") && root.optJSONArray("data") != null -> root.getJSONArray("data")
                root.optJSONObject("data")?.optJSONArray("items") != null ->
                    root.getJSONObject("data").getJSONArray("items")
                else -> JSONArray()
            }

            val parsed = mutableListOf<EditableLink>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                parsed.add(parseLinkObject(obj))
            }

            val total = when {
                root.has("total_count") -> root.optInt("total_count", -1).takeIf { it >= 0 }
                root.optJSONObject("data")?.has("total_count") == true ->
                    root.getJSONObject("data").optInt("total_count", -1).takeIf { it >= 0 }
                else -> null
            }

            LinksPageResult(items = parsed, totalCount = total)
        }
    }

    suspend fun getLink(linkId: Long): Result<EditableLink> = withContext(Dispatchers.IO) {
        runCatching {
            val body = requestJson(
                method = "GET",
                pathWithQuery = "/api/v1/links/$linkId"
            )
            val root = JSONObject(body)
            val obj = root.optJSONObject("data") ?: root
            parseLinkObject(obj, fallbackId = linkId)
        }
    }

    suspend fun createLink(link: EditableLink): Result<EditableLink> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildLinkPayload(link)
            val body = requestJson(
                method = "POST",
                pathWithQuery = "/api/v1/links",
                jsonPayload = payload.toString()
            )
            val root = JSONObject(body)
            val obj = root.optJSONObject("data") ?: root
            parseLinkObject(obj, fallback = link)
        }
    }

    suspend fun updateLink(link: EditableLink): Result<EditableLink> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildLinkPayload(link)
            val body = requestJson(
                method = "PUT",
                pathWithQuery = "/api/v1/links/${link.id}",
                jsonPayload = payload.toString()
            )
            val root = JSONObject(body)
            val obj = root.optJSONObject("data") ?: root
            parseLinkObject(obj, fallback = link)
        }
    }

    suspend fun deleteLink(linkId: Long): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            requestJson(
                method = "DELETE",
                pathWithQuery = "/api/v1/links/$linkId"
            )
            Unit
        }
    }

    // -------------------------------------------------------------------------
    // TAGS (/api/v1/tags)
    // -------------------------------------------------------------------------

    suspend fun fetchTags(): Result<List<ShaarliTagItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val body = requestJson(
                method = "GET",
                pathWithQuery = "/api/v1/tags"
            )
            parseTagsResponse(body)
        }
    }

    suspend fun getTag(tagName: String): Result<ShaarliTagItem> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = encodePathSegment(tagName.trim().removePrefix("#"))
            val body = requestJson(
                method = "GET",
                pathWithQuery = "/api/v1/tags/$encoded"
            )
            val root = JSONObject(body)
            val obj = root.optJSONObject("data") ?: root
            val name = obj.optString("name", tagName).ifBlank { tagName }
            val count = obj.optInt("count", 0)
            ShaarliTagItem(name = name, count = count)
        }
    }

    suspend fun renameTag(oldTagName: String, newTagName: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanOld = oldTagName.trim().removePrefix("#")
            val cleanNew = newTagName.trim().removePrefix("#")
            require(cleanOld.isNotEmpty()) { "Nom du tag source manquant" }
            require(cleanNew.isNotEmpty()) { "Nouveau nom de tag manquant" }

            val encoded = encodePathSegment(cleanOld)
            val payload = JSONObject().put("name", cleanNew)
            requestJson(
                method = "PUT",
                pathWithQuery = "/api/v1/tags/$encoded",
                jsonPayload = payload.toString()
            )
            Unit
        }
    }

    suspend fun deleteTag(tagName: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanTag = tagName.trim().removePrefix("#")
            require(cleanTag.isNotEmpty()) { "Nom de tag manquant" }
            val encoded = encodePathSegment(cleanTag)
            requestJson(
                method = "DELETE",
                pathWithQuery = "/api/v1/tags/$encoded"
            )
            Unit
        }
    }

    // -------------------------------------------------------------------------
    // ACTIONS (/api/v1/actions)
    // -------------------------------------------------------------------------

    suspend fun fetchActions(
        offset: Int = 0,
        limit: Int = 30
    ): Result<List<ShaarliActionItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val query = encodeQuery(
                listOf(
                    "offset" to offset.coerceAtLeast(0).toString(),
                    "limit" to limit.coerceAtLeast(1).toString()
                )
            )
            val body = requestJson(
                method = "GET",
                pathWithQuery = "/api/v1/actions$query"
            )

            val root = JSONObject(body)
            val array = when {
                root.has("items") && root.optJSONArray("items") != null -> root.getJSONArray("items")
                root.has("data") && root.optJSONArray("data") != null -> root.getJSONArray("data")
                root.optJSONObject("data")?.optJSONArray("items") != null ->
                    root.getJSONObject("data").getJSONArray("items")
                else -> JSONArray()
            }

            val result = mutableListOf<ShaarliActionItem>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                result.add(
                    ShaarliActionItem(
                        type = obj.optString("type", obj.optString("action", "ACTION")).trim(),
                        target = obj.optString("target", obj.optString("link", obj.optString("tag", ""))).trim(),
                        datetime = obj.optString("datetime", obj.optString("date", obj.optString("time", ""))).trim()
                    )
                )
            }
            result
        }
    }

    // -------------------------------------------------------------------------
    // INFO (/api/v1/info)
    // -------------------------------------------------------------------------

    suspend fun fetchInfo(): Result<ShaarliInstanceInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val body = requestJson(
                method = "GET",
                pathWithQuery = "/api/v1/info"
            )
            val root = JSONObject(body)
            val infoObj = root.optJSONObject("data") ?: root
            val settingsObj = infoObj.optJSONObject("settings")

            val version = infoObj.optString("version")
                .ifBlank { infoObj.optString("shaarli_version") }
                .trim()
            require(version.isNotEmpty()) { "Version Shaarli absente de la réponse API" }

            ShaarliInstanceInfo(
                version = version,
                globalCounter = if (infoObj.has("global_counter")) infoObj.optInt("global_counter") else null,
                privateCounter = if (infoObj.has("private_counter")) infoObj.optInt("private_counter") else null,
                timezone = settingsObj?.optString("timezone")?.takeIf { it.isNotBlank() },
                title = settingsObj?.optString("title")?.takeIf { it.isNotBlank() }
            )
        }
    }

    // -------------------------------------------------------------------------
    // TRANSPORT & PARSING HELPERS
    // -------------------------------------------------------------------------

    private fun buildLinkPayload(link: EditableLink): JSONObject {
        val cleanTags = link.tags
            .map { it.trim().removePrefix("#") }
            .filter { it.isNotEmpty() }
            .distinct()

        return JSONObject()
            .put("url", link.url.trim())
            .put("title", link.title.trim())
            .put("description", link.description)
            .put("tags", JSONArray(cleanTags))
            .put("private", link.isPrivate)
    }

    private fun parseLinkObject(
        obj: JSONObject,
        fallback: EditableLink? = null,
        fallbackId: Long = 0L
    ): EditableLink {
        val defaultId = fallback?.id ?: fallbackId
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

        return EditableLink(
            id = obj.optLong("id", defaultId),
            url = obj.optString("url", fallback?.url.orEmpty()).ifBlank { fallback?.url.orEmpty() },
            title = obj.optString("title", fallback?.title.orEmpty()),
            description = obj.optString("description", fallback?.description.orEmpty()),
            tags = parsedTags,
            isPrivate = obj.optBoolean("private", fallback?.isPrivate ?: false)
        )
    }

    private fun parseTagsResponse(body: String): List<ShaarliTagItem> {
        val root = JSONObject(body)
        val dataArray = root.optJSONArray("data")
        val rootArray = root.optJSONArray("items")
        val dataObj = root.optJSONObject("data")

        val list = mutableListOf<ShaarliTagItem>()

        val array = dataArray ?: rootArray
        if (array != null) {
            for (i in 0 until array.length()) {
                val item = array.opt(i)
                when (item) {
                    is JSONObject -> {
                        val name = item.optString("name", item.optString("tag", "")).trim()
                        if (name.isNotEmpty()) {
                            list.add(ShaarliTagItem(name = name, count = item.optInt("count", 0)))
                        }
                    }
                    is String -> {
                        val clean = item.trim()
                        if (clean.isNotEmpty()) {
                            list.add(ShaarliTagItem(name = clean, count = 0))
                        }
                    }
                }
            }
            return list
        }

        val mapSource = dataObj ?: if (dataArray == null && rootArray == null) root else null
        if (mapSource != null) {
            val keys = mapSource.keys()
            while (keys.hasNext()) {
                val key = keys.next().trim()
                if (key.isEmpty()) continue
                val value = mapSource.opt(key)
                val count = when (value) {
                    is Number -> value.toInt()
                    is JSONObject -> value.optInt("count", 0)
                    else -> 0
                }
                list.add(ShaarliTagItem(name = key, count = count))
            }
        }

        return list
    }

    private fun requestJson(
        method: String,
        pathWithQuery: String,
        jsonPayload: String? = null
    ): String {
        val cleanBase = baseUrl.trim().trimEnd('/')
        require(cleanBase.isNotEmpty()) { "URL Shaarli manquante" }
        require(apiSecret.isNotBlank()) { "Clé secrète API manquante" }

        val jwt = ShaarliJwtSigner.createHs512Token(apiSecret)
        val endpoint = URL("$cleanBase$pathWithQuery")
        val connection = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Authorization", "Bearer $jwt")
            setRequestProperty("Accept", "application/json")
            if (jsonPayload != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }

        try {
            if (jsonPayload != null) {
                OutputStreamWriter(connection.outputStream, StandardCharsets.UTF_8).use { writer ->
                    writer.write(jsonPayload)
                    writer.flush()
                }
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.let { input ->
                BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { it.readText() }
            }.orEmpty()

            if (code !in 200..299) {
                error("Erreur HTTP $code ($method $pathWithQuery) : $body")
            }

            return body
        } finally {
            connection.disconnect()
        }
    }

    private fun encodeQuery(params: List<Pair<String, String>>): String {
        if (params.isEmpty()) return ""
        return "?" + params.joinToString("&") { (key, value) ->
            val encKey = URLEncoder.encode(key, StandardCharsets.UTF_8.name())
            val encVal = URLEncoder.encode(value, StandardCharsets.UTF_8.name())
                .replace("+", "%20")
            "$encKey=$encVal"
        }
    }

    private fun encodePathSegment(segment: String): String =
        URLEncoder.encode(segment, StandardCharsets.UTF_8.name())
            .replace("+", "%20")
}
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

/**
 * Renomme un tag existant via PUT /api/v1/tags/{name}.
 * Dans Shaarli REST API v1, le corps JSON attend {"name": "nouveau_nom"}.
 */
suspend fun renameTag(oldName: String, newName: String): Result<String> =
    withContext(Dispatchers.IO) {
        runCatching {
            val cleanOld = oldName.trim().removePrefix("#")
            val cleanNew = newName.trim().removePrefix("#")
            require(cleanOld.isNotEmpty()) { "Nom de tag initial vide" }
            require(cleanNew.isNotEmpty()) { "Nouveau nom de tag vide" }

            val encodedTag = Uri.encode(cleanOld)
            val endpoint = "${baseUrl.trimEnd('/')}/api/v1/tags/$encodedTag"
            val payload = JSONObject().put("name", cleanNew).toString()

            val request = buildAuthenticatedRequestBuilder(endpoint)
                .put(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("HTTP ${response.code} lors du renommage du tag : $body")
                }
                cleanNew
            }
        }
    }

/**
 * Supprime un tag via DELETE /api/v1/tags/{name}.
 */
suspend fun deleteTag(tagName: String): Result<Unit> =
    withContext(Dispatchers.IO) {
        runCatching {
            val cleanName = tagName.trim().removePrefix("#")
            require(cleanName.isNotEmpty()) { "Nom de tag vide" }

            val encodedTag = Uri.encode(cleanName)
            val endpoint = "${baseUrl.trimEnd('/')}/api/v1/tags/$encodedTag"

            val request = buildAuthenticatedRequestBuilder(endpoint)
                .delete()
                .build()

            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("HTTP ${response.code} lors de la suppression du tag : $body")
                }
            }
        }
    }