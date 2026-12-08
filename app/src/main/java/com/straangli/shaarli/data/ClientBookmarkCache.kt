package com.straangli.shaarli.data

import android.content.Context
import com.straangli.shaarli.ShaarliInstanceInfo
import com.straangli.shaarli.ShaarliTagItem
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

class ClientBookmarkCache(context: Context) {

    companion object {
        const val MAX_CACHE_BYTES: Long = 16L * 1024L * 1024L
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
                            val tag = tagsArray.optString(t).trim()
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
                            created = obj.optString("created", "")
                        )
                    )
                }
            }.also { memoryLinks = it }
        }.getOrDefault(emptyList())
    }

    fun saveLinks(items: List<ShaarliLink>) = synchronized(lock) {
        memoryLinks = items
        runCatching {
            val array = JSONArray()
            items.forEach { link ->
                array.put(
                    JSONObject()
                        .put("id", link.id)
                        .put("url", link.url)
                        .put("title", link.title)
                        .put("description", link.description)
                        .put("tags", JSONArray(link.tags))
                        .put("isPrivate", link.isPrivate)
                        .put("created", link.created)
                )
            }
            writeAtomicallyIfWithinLimit(linksFile, array.toString())
        }
    }

    fun upsertLink(link: ShaarliLink) = synchronized(lock) {
        val current = loadLinks()
        val updated = if (current.any { it.id == link.id && link.id != 0 }) {
            current.map { if (it.id == link.id) link else it }
        } else {
            listOf(link) + current.filterNot { it.url == link.url && it.url.isNotBlank() }
        }
        saveLinks(updated)
    }

    fun removeLink(linkId: Int) = synchronized(lock) {
        val current = loadLinks()
        saveLinks(current.filterNot { it.id == linkId })
    }

    fun loadTags(): List<ShaarliTagItem> = synchronized(lock) {
        memoryTags?.let { return it }
        if (!tagsFile.exists() || tagsFile.length() > MAX_CACHE_BYTES) return emptyList()
        return runCatching {
            val array = JSONArray(tagsFile.readText(Charsets.UTF_8))
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val name = obj.optString("name", "").trim()
                    if (name.isNotEmpty()) {
                        add(
                            ShaarliTagItem(
                                name = name,
                                count = obj.optInt("count", 0)
                            )
                        )
                    }
                }
            }.also { memoryTags = it }
        }.getOrDefault(emptyList())
    }

    fun saveTags(items: List<ShaarliTagItem>) = synchronized(lock) {
        memoryTags = items
        runCatching {
            val array = JSONArray()
            items.forEach { tag ->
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
            ShaarliInstanceInfo(
                title = obj.optString("title", ""),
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
                timezone = obj.optString("timezone", "").ifBlank { null }
            ).also { memoryInfo = it }
        }.getOrNull()
    }

    fun saveInstanceInfo(info: ShaarliInstanceInfo) = synchronized(lock) {
        memoryInfo = info
        runCatching {
            val obj = JSONObject()
                .put("title", info.title)
                .put("version", info.version)
                .put("globalCounter", info.globalCounter ?: JSONObject.NULL)
                .put("privateCounter", info.privateCounter ?: JSONObject.NULL)
                .put("timezone", info.timezone ?: JSONObject.NULL)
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
