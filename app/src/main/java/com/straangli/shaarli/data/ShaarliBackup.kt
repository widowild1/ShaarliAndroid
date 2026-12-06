package com.straangli.shaarli.data

import org.json.JSONArray
import org.json.JSONObject

object ShaarliBackup {

    fun exportToJson(links: List<ShaarliLink>): String {
        val root = JSONObject().apply {
            put("version", 1)
            put("exportedAtEpochMs", System.currentTimeMillis())
            put("count", links.size)
            val itemsArray = JSONArray()
            for (link in links) {
                itemsArray.put(
                    JSONObject().apply {
                        put("id", link.id)
                        put("url", link.url)
                        put("title", link.title)
                        put("description", link.description)
                        put("tags", JSONArray(link.tags))
                        put("private", link.isPrivate)
                        put("created", link.created)
                    }
                )
            }
            put("links", itemsArray)
        }
        return root.toString(2)
    }

    fun parseImportJson(jsonText: String): List<NewShaarliLink> {
        val trimmed = jsonText.trim()
        val array = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            JSONObject(trimmed).optJSONArray("links") ?: JSONArray()
        }

        val imported = mutableListOf<NewShaarliLink>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val url = obj.optString("url", "").trim()
            val title = obj.optString("title", "").trim()
            val description = obj.optString("description", "").trim()
            val isPrivate = obj.optBoolean("private", false)

            val tagsArray = obj.optJSONArray("tags") ?: JSONArray()
            val tags = buildList {
                for (t in 0 until tagsArray.length()) {
                    val tag = tagsArray.optString(t, "").trim()
                    if (tag.isNotEmpty() && none { it.equals(tag, ignoreCase = true) }) {
                        add(tag)
                    }
                }
            }

            if (url.isNotEmpty() || description.isNotEmpty()) {
                imported.add(
                    NewShaarliLink(
                        url = url,
                        title = title,
                        description = description,
                        tags = tags,
                        isPrivate = isPrivate
                    )
                )
            }
        }
        return imported
    }
}