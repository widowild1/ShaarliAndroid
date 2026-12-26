package com.straangli.shaarli.data

import android.content.Context
import com.straangli.shaarli.ShaarliInstanceInfo
import com.straangli.shaarli.ShaarliInstanceSettings
import com.straangli.shaarli.ShaarliTagItem
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

class ClientBookmarkCache(context: Context) {

    companion object {
        const val MAX_CACHE_BYTES: Long = 128L * 1024L * 1024L
    }

    private val lock = Any()
    private val cacheDir = File(context.cacheDir, "shaarli_client_cache").apply { mkdirs() }
    private val linksFile = File(cacheDir, "links_cache.json")
    private val tagsFile = File(cacheDir, "tags_cache.json")
    private val infoFile = File(cacheDir, "info_cache.json")

    @Volatile
    private var memoryLinks: List<ShaarliLink>? = null

    @Volatile
    private var memoryTags: List<ShaarliTagItem>? = null

    @Volatile
    private var memoryInfo: ShaarliInstanceInfo? = null

    private fun normalizeTagName(raw: String): String =
        raw.trim().removePrefix("#").trim()

    private fun cleanDateString(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        return if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) "" else trimmed
    }

    private fun normalizeAndSortTags(items: List<ShaarliTagItem>): List<ShaarliTagItem> {
        val merged = linkedMapOf<String, ShaarliTagItem>()
        for (item in items) {
            val cleanName = normalizeTagName(item.name)
            if (cleanName.isEmpty()) continue
            val key = cleanName.lowercase()
            val existing = merged[key]
            if (existing == null) {
                merged[key] = ShaarliTagItem(
                    name = cleanName,
                    count = item.count.coerceAtLeast(0)
                )
            } else {
                merged[key] = ShaarliTagItem(
                    name = existing.name,
                    count = maxOf(existing.count, item.count.coerceAtLeast(0))
                )
            }
        }
        return merged.values.sortedWith(
            compareByDescending<ShaarliTagItem> { it.count }.thenBy { it.name.lowercase() }
        )
    }

    private fun writeAtomicallyIfWithinLimit(targetFile: File, encoded: String) {
        val bytes = encoded.toByteArray(Charsets.UTF_8)
        if (bytes.size.toLong() > MAX_CACHE_BYTES) return
        cacheDir.mkdirs()
        val tempFile = File(cacheDir, "${targetFile.name}.tmp")
        tempFile.writeText(encoded, Charsets.UTF_8)
        if (!tempFile.renameTo(targetFile)) {
            targetFile.writeText(encoded, Charsets.UTF_8)
            tempFile.delete()
        }
    }

    fun loadLinks(): List<ShaarliLink> = synchronized(lock) {
        memoryLinks?.let { return it }
        if (!linksFile.exists() || linksFile.length() > MAX_CACHE_BYTES) return emptyList()
        return runCatching {
            val array = JSONArray(linksFile.readText(Charsets.UTF_8))
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val tagsArray = obj.optJSONArray("tags") ?: JSONArray()
                    val parsedTags = buildList(tagsArray.length()) {
                        for (t in 0 until tagsArray.length()) {
                            val tag = normalizeTagName(tagsArray.optString(t))
                            if (tag.isNotEmpty()) add(tag)
                        }
                    }
                    val privateFlag = if (obj.has("isPrivate")) {
                        obj.optBoolean("isPrivate", false)
                    } else {
                        obj.optBoolean("private", false)
                    }
                    add(
                        ShaarliLink(
                            id = obj.optInt("id", i + 1),
                            url = obj.optString("url", ""),
                            title = obj.optString("title", ""),
                            description = obj.optString("description", ""),
                            tags = parsedTags,
                            isPrivate = privateFlag,
                            created = cleanDateString(obj.optString("created", "")),
                            updated = cleanDateString(obj.optString("updated", "")),
                            shorturl = obj.optString("shorturl", "").trim(),
                            localId = obj.optString("localId", "").trim()
                        )
                    )
                }
            }.also { parsed ->
                val identified = parsed.map(::migrateLocalIdentity)
                memoryLinks = identified
                if (identified != parsed) saveLinks(identified)
            }
        }.getOrDefault(emptyList())
    }

    fun saveLinks(items: List<ShaarliLink>) = synchronized(lock) {
        val existingLinks = memoryLinks ?: emptyList()
        val existingById = existingLinks.associateBy { it.id }
        val deduped = linkedMapOf<String, ShaarliLink>()
        for (link in items) {
            val previous = existingLinks.firstOrNull { linksHaveSameIdentity(it, link) }
            val identifiedLink = ensureLocalIdentity(
                if (link.localId.isBlank()) link.copy(localId = previous?.localId.orEmpty()) else link
            )
            val cleanUrl = identifiedLink.url.trim()
            val key = when {
                identifiedLink.id != 0 -> "id:${identifiedLink.id}"
                identifiedLink.localId.isNotBlank() -> "local:${identifiedLink.localId}"
                cleanUrl.isNotEmpty() -> "url:${cleanUrl.lowercase()}"
                else -> "idx:${deduped.size}"
            }
            if (key !in deduped) {
                val prev = if (identifiedLink.id != 0) {
                    existingById[identifiedLink.id] ?: previous
                } else {
                    previous
                }
                val cleanCreated = cleanDateString(identifiedLink.created)
                val finalCreated = if (cleanCreated.isBlank() && prev != null) {
                    cleanDateString(prev.created)
                } else {
                    cleanCreated
                }
                val cleanUpdated = cleanDateString(identifiedLink.updated)
                val finalUpdated = if (cleanUpdated.isBlank() && prev != null) {
                    cleanDateString(prev.updated)
                } else {
                    cleanUpdated
                }
                val cleanShorturl = identifiedLink.shorturl.trim().ifBlank { prev?.shorturl.orEmpty().trim() }
                deduped[key] = identifiedLink.copy(
                    created = finalCreated,
                    updated = finalUpdated,
                    shorturl = cleanShorturl
                )
            }
        }
        val normalizedList = deduped.values.toList()
        memoryLinks = normalizedList
        runCatching {
            val array = JSONArray()
            normalizedList.forEach { link ->
                array.put(
                    JSONObject()
                        .put("id", link.id)
                        .put("url", link.url)
                        .put("title", link.title)
                        .put("description", link.description)
                        .put("tags", JSONArray(link.tags))
                        .put("isPrivate", link.isPrivate)
                        .put("created", cleanDateString(link.created))
                        .put("updated", cleanDateString(link.updated))
                        .put("shorturl", link.shorturl.trim())
                        .put("localId", link.localId.trim())
                )
            }
            writeAtomicallyIfWithinLimit(linksFile, array.toString())
        }
    }

    fun upsertLink(link: ShaarliLink, original: ShaarliLink = link) = synchronized(lock) {
        val current = loadLinks()
        val existingMatch = current.firstOrNull { linksHaveSameIdentity(it, original) }
        val mergedLink = if (
            cleanDateString(link.created).isBlank() &&
            existingMatch != null &&
            cleanDateString(existingMatch.created).isNotBlank()
        ) {
            link.copy(
                created = cleanDateString(existingMatch.created),
                updated = cleanDateString(link.updated).ifBlank { cleanDateString(existingMatch.updated) },
                shorturl = link.shorturl.trim().ifBlank { existingMatch.shorturl.trim() }
            )
        } else {
            link.copy(
                created = cleanDateString(link.created),
                updated = cleanDateString(link.updated).ifBlank { existingMatch?.let { cleanDateString(it.updated) }.orEmpty() },
                shorturl = link.shorturl.trim().ifBlank { existingMatch?.shorturl.orEmpty().trim().orEmpty() }
            )
        }
        val identifiedMatch = if (mergedLink.localId.isBlank()) {
            mergedLink.copy(localId = original.localId.ifBlank { existingMatch?.localId.orEmpty() })
        } else {
            mergedLink
        }
        val updated = if (current.any {
                linksHaveSameIdentity(it, original) || linksHaveSameIdentity(it, identifiedMatch)
            }
        ) {
            current.map {
                if (linksHaveSameIdentity(it, original) || linksHaveSameIdentity(it, identifiedMatch)) {
                    identifiedMatch
                } else {
                    it
                }
            }
        } else {
            listOf(identifiedMatch) + current.filterNot {
                linksHaveSameIdentity(it, original) || linksHaveSameIdentity(it, identifiedMatch)
            }
        }
        saveLinks(updated)
    }

    fun removeLink(linkId: Int) = synchronized(lock) {
        if (linkId <= 0) return@synchronized
        val current = loadLinks()
        saveLinks(current.filterNot { it.id == linkId })
    }

    fun removeLink(link: ShaarliLink) = synchronized(lock) {
        val current = loadLinks()
        saveLinks(current.filterNot { linksHaveSameIdentity(it, link) })
    }

    fun loadTags(): List<ShaarliTagItem> = synchronized(lock) {
        memoryTags?.let { return it }
        if (!tagsFile.exists() || tagsFile.length() > MAX_CACHE_BYTES) return emptyList()
        return runCatching {
            val array = JSONArray(tagsFile.readText(Charsets.UTF_8))
            val parsed = buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val name = normalizeTagName(obj.optString("name", ""))
                    if (name.isNotEmpty()) {
                        add(
                            ShaarliTagItem(
                                name = name,
                                count = obj.optInt("count", 0)
                            )
                        )
                    }
                }
            }
            normalizeAndSortTags(parsed).also { memoryTags = it }
        }.getOrDefault(emptyList())
    }

    fun saveTags(items: List<ShaarliTagItem>) = synchronized(lock) {
        val sortedTags = normalizeAndSortTags(items)
        memoryTags = sortedTags
        runCatching {
            val array = JSONArray()
            sortedTags.forEach { tag ->
                array.put(
                    JSONObject()
                        .put("name", tag.name)
                        .put("count", tag.count)
                )
            }
            writeAtomicallyIfWithinLimit(tagsFile, array.toString())
        }
    }

    fun loadInstanceInfo(): ShaarliInstanceInfo? = synchronized(lock) {
        memoryInfo?.let { return it }
        if (!infoFile.exists() || infoFile.length() > MAX_CACHE_BYTES) return null
        return runCatching {
            val obj = JSONObject(infoFile.readText(Charsets.UTF_8))
            val titleVal = obj.optString("title", "")
            val timezoneVal = obj.optString("timezone", "").ifBlank { null }
            val settingsObj = obj.optJSONObject("settings")
            val plugins = buildList {
                val arr = settingsObj?.optJSONArray("enabledPlugins")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val p = arr.optString(i).trim()
                        if (p.isNotEmpty()) add(p)
                    }
                }
            }
            val parsedSettings = if (settingsObj != null) {
                ShaarliInstanceSettings(
                    title = settingsObj.optString("title", titleVal),
                    headerLink = settingsObj.optString("headerLink", ""),
                    timezone = settingsObj.optString("timezone", "").ifBlank { timezoneVal },
                    defaultPrivateLinks = settingsObj.optBoolean("defaultPrivateLinks", false),
                    enabledPlugins = plugins
                )
            } else {
                ShaarliInstanceSettings(title = titleVal, timezone = timezoneVal)
            }
            ShaarliInstanceInfo(
                title = titleVal,
                version = obj.optString("version", ""),
                globalCounter = if (obj.has("globalCounter") && !obj.isNull("globalCounter")) {
                    obj.optInt("globalCounter")
                } else {
                    null
                },
                privateCounter = if (obj.has("privateCounter") && !obj.isNull("privateCounter")) {
                    obj.optInt("privateCounter")
                } else {
                    null
                },
                timezone = timezoneVal,
                settings = parsedSettings
            ).also { memoryInfo = it }
        }.getOrNull()
    }

    fun saveInstanceInfo(info: ShaarliInstanceInfo) = synchronized(lock) {
        memoryInfo = info
        runCatching {
            val settingsJson = JSONObject()
                .put("title", info.settings.title)
                .put("headerLink", info.settings.headerLink)
                .put("timezone", info.settings.timezone ?: JSONObject.NULL)
                .put("defaultPrivateLinks", info.settings.defaultPrivateLinks)
                .put("enabledPlugins", JSONArray(info.settings.enabledPlugins))
            val obj = JSONObject()
                .put("title", info.title)
                .put("version", info.version)
                .put("globalCounter", info.globalCounter ?: JSONObject.NULL)
                .put("privateCounter", info.privateCounter ?: JSONObject.NULL)
                .put("timezone", info.timezone ?: JSONObject.NULL)
                .put("settings", settingsJson)
            writeAtomicallyIfWithinLimit(infoFile, obj.toString())
        }
    }

    fun clearAll() = synchronized(lock) {
        memoryLinks = null
        memoryTags = null
        memoryInfo = null
        runCatching { linksFile.delete() }
        runCatching { tagsFile.delete() }
        runCatching { infoFile.delete() }
    }
}