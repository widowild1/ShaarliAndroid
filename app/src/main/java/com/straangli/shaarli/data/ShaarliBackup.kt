package com.straangli.shaarli.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset

object ShaarliBackup {

    fun exportToNetscapeHtml(links: List<ShaarliLink>): String = buildString {
        appendLine("<!DOCTYPE NETSCAPE-Bookmark-file-1>")
        appendLine("<!-- This is an automatically generated file.")
        appendLine("     It will be read and overwritten.")
        appendLine("     DO NOT EDIT! -->")
        appendLine("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">")
        appendLine("<TITLE>Bookmarks</TITLE>")
        appendLine("<H1>Bookmarks</H1>")
        appendLine("<DL><p>")

        for (link in links) {
            val href = escapeHtmlAttr(link.url.trim())
            val title = escapeHtmlText(link.title.trim().ifEmpty { link.url.trim() })
            val tagsAttr = escapeHtmlAttr(link.tags.joinToString(","))
            val privateAttr = if (link.isPrivate) "1" else "0"
            val addDate = parseCreatedToUnixSeconds(link.created)

            append("    <DT><A HREF=\"$href\"")
            if (addDate != null) {
                append(" ADD_DATE=\"$addDate\"")
            }
            append(" PRIVATE=\"$privateAttr\"")
            if (tagsAttr.isNotEmpty()) {
                append(" TAGS=\"$tagsAttr\"")
            }
            appendLine(">$title</A>")

            val cleanDesc = link.description.trim()
            if (cleanDesc.isNotEmpty()) {
                appendLine("    <DD>${escapeHtmlText(cleanDesc)}")
            }
        }

        appendLine("</DL><p>")
    }

    private fun escapeHtmlAttr(value: String): String = value
        .replace("&", "&amp;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    private fun escapeHtmlText(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    private fun parseCreatedToUnixSeconds(created: String): Long? {
        val trimmed = created.trim()
        if (trimmed.isEmpty()) return null
        trimmed.toLongOrNull()?.let { return it }
        return try {
            OffsetDateTime.parse(trimmed).toEpochSecond()
        } catch (_: Exception) {
            try {
                Instant.parse(trimmed).epochSecond
            } catch (_: Exception) {
                try {
                    LocalDateTime.parse(trimmed).toEpochSecond(ZoneOffset.UTC)
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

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