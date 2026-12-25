package com.straangli.shaarli.data

import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.text.RegexOption
import org.json.JSONArray
import org.json.JSONObject

object ShaarliBackup {

    fun deduplicateLinks(links: List<ShaarliLink>): List<ShaarliLink> {
        val seenKeys = HashSet<String>(links.size)
        return links.filter { link ->
            val key = when {
                link.id != 0 -> "id:${link.id}"
                link.shorturl.isNotBlank() -> "shorturl:${link.shorturl.trim()}"
                link.url.isNotBlank() -> "url:${link.url.trim().lowercase()}"
                else -> "title:${link.title.trim().lowercase()}|desc:${link.description.trim().lowercase()}"
            }
            seenKeys.add(key)
        }
    }

    fun exportToNetscapeHtml(links: List<ShaarliLink>): String {
        val uniqueLinks = deduplicateLinks(links)
        return buildString {
            appendLine("<!DOCTYPE NETSCAPE-Bookmark-file-1>")
            appendLine("<!-- This is an automatically generated file.")
            appendLine("     It will be read and overwritten.")
            appendLine("     DO NOT EDIT! -->")
            appendLine("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">")
            appendLine("<TITLE>Bookmarks</TITLE>")
            appendLine("<H1>Bookmarks</H1>")
            appendLine("<DL><p>")

            for (link in uniqueLinks) {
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
    }

    fun parseImportHtml(htmlText: String): List<NewShaarliLink> {
        val anchorRegex = Regex(
            pattern = """<A\b([^>]*)>(.*?)</A>""",
            options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val hrefRegex = Regex("""\bHREF\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)
        val tagsRegex = Regex("""\bTAGS\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)
        val privateRegex = Regex("""\bPRIVATE\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""", RegexOption.IGNORE_CASE)
        val ddRegex = Regex("""^\s*<DD\b[^>]*>(.*)""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

        val imported = mutableListOf<NewShaarliLink>()
        val matches = anchorRegex.findAll(htmlText).toList()

        for (i in matches.indices) {
            val current = matches[i]
            val attrs = current.groupValues[1]
            val rawTitle = current.groupValues[2]

            val href = extractAttr(hrefRegex, attrs)
                ?.let { decodeHtmlEntities(it) }
                ?.trim()
                .orEmpty()
            val title = decodeHtmlEntities(stripInnerTags(rawTitle)).trim()

            val tagsRaw = extractAttr(tagsRegex, attrs).orEmpty()
            val tags = mutableListOf<String>()
            for (rawTag in tagsRaw.split(',')) {
                val cleanTag = decodeHtmlEntities(rawTag).trim().removePrefix("#").trim()
                if (cleanTag.isNotEmpty() && tags.none { it.equals(cleanTag, ignoreCase = true) }) {
                    tags.add(cleanTag)
                }
            }

            val privateVal = extractAttr(privateRegex, attrs)?.trim().orEmpty()
            val isPrivate = privateVal == "1" || privateVal.equals("true", ignoreCase = true)

            val afterEnd = current.range.last + 1
            val nextStart = if (i + 1 < matches.size) matches[i + 1].range.first else htmlText.length
            val trailingSegment = if (afterEnd < nextStart) {
                htmlText.substring(afterEnd, nextStart)
            } else {
                ""
            }

            val description = ddRegex.find(trailingSegment)?.groupValues?.get(1)?.let { ddBody ->
                val beforeNextDt = ddBody.substringBefore("<DT", ddBody).substringBefore("</DL", ddBody)
                decodeHtmlEntities(stripInnerTags(beforeNextDt)).trim()
            }.orEmpty()

            if (href.isNotEmpty() || description.isNotEmpty()) {
                imported.add(
                    NewShaarliLink(
                        url = href,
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

    fun exportToJson(links: List<ShaarliLink>): String {
        val uniqueLinks = deduplicateLinks(links)
        val root = JSONObject().apply {
            put("version", 1)
            put("exportedAtEpochMs", System.currentTimeMillis())
            put("count", uniqueLinks.size)
            val itemsArray = JSONArray()
            for (link in uniqueLinks) {
                itemsArray.put(
                    JSONObject().apply {
                        put("id", link.id)
                        put("url", link.url)
                        if (link.shorturl.isNotBlank()) {
                            put("shorturl", link.shorturl)
                        }
                        put("title", link.title)
                        put("description", link.description)
                        put("tags", JSONArray(link.tags))
                        put("private", link.isPrivate)
                        put("created", link.created)
                        if (link.updated.isNotBlank()) {
                            put("updated", link.updated)
                        }
                    }
                )
            }
            put("links", itemsArray)
        }
        return root.toString(2)
    }

    fun exportToRss(
        links: List<ShaarliLink>,
        channelTitle: String = "Shaarli Bookmarks",
        channelLink: String = "",
        channelDescription: String = "Export RSS sans doublon"
    ): String {
        val uniqueLinks = deduplicateLinks(links)
        return buildString {
            appendLine("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
            appendLine("<rss version=\"2.0\">")
            appendLine("  <channel>")
            appendLine("    <title>${escapeHtmlText(channelTitle.ifBlank { "Shaarli Bookmarks" })}</title>")
            if (channelLink.isNotBlank()) {
                appendLine("    <link>${escapeHtmlAttr(channelLink.trim())}</link>")
            }
            appendLine("    <description>${escapeHtmlText(channelDescription.ifBlank { "Export RSS" })}</description>")
            appendLine("    <lastBuildDate>${DateTimeFormatter.RFC_1123_DATE_TIME.format(OffsetDateTime.now(ZoneOffset.UTC))}</lastBuildDate>")

            for (link in uniqueLinks) {
                val itemTitle = escapeHtmlText(link.title.trim().ifEmpty { link.url.trim() })
                val itemLink = escapeHtmlAttr(link.url.trim())
                val itemDesc = escapeHtmlText(link.description.trim())
                val guidValue = when {
                    link.id != 0 -> "shaarli:id:${link.id}"
                    link.shorturl.isNotBlank() -> "shaarli:short:${link.shorturl.trim()}"
                    else -> link.url.trim()
                }
                val pubDate = parseDateToRfc1123(link.created.ifBlank { link.updated })

                appendLine("    <item>")
                appendLine("      <title>$itemTitle</title>")
                if (itemLink.isNotEmpty()) {
                    appendLine("      <link>$itemLink</link>")
                }
                appendLine("      <description>$itemDesc</description>")
                for (tag in link.tags) {
                    val cleanTag = tag.trim()
                    if (cleanTag.isNotEmpty()) {
                        appendLine("      <category>${escapeHtmlText(cleanTag)}</category>")
                    }
                }
                if (pubDate != null) {
                    appendLine("      <pubDate>$pubDate</pubDate>")
                }
                if (guidValue.isNotEmpty()) {
                    appendLine("      <guid isPermaLink=\"false\">${escapeHtmlText(guidValue)}</guid>")
                }
                appendLine("    </item>")
            }

            appendLine("  </channel>")
            appendLine("</rss>")
        }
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
            val isPrivate = if (obj.has("private")) {
                obj.optBoolean("private", false)
            } else {
                obj.optBoolean("isPrivate", false)
            }

            val tagsArray = obj.optJSONArray("tags") ?: JSONArray()
            val tags = mutableListOf<String>()
            for (t in 0 until tagsArray.length()) {
                val tag = tagsArray.optString(t, "").trim().removePrefix("#").trim()
                if (tag.isNotEmpty() && tags.none { it.equals(tag, ignoreCase = true) }) {
                    tags.add(tag)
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

    private fun extractAttr(regex: Regex, attrs: String): String? {
        val match = regex.find(attrs) ?: return null
        return match.groupValues.drop(1).firstOrNull { it.isNotEmpty() }
    }

    private fun stripInnerTags(value: String): String =
        value.replace(Regex("""<[^>]+>"""), " ")

    private fun decodeHtmlEntities(value: String): String = value
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")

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

    private fun parseDateToRfc1123(rawDate: String): String? {
        val epochSec = parseCreatedToUnixSeconds(rawDate) ?: return null
        return DateTimeFormatter.RFC_1123_DATE_TIME.format(
            Instant.ofEpochSecond(epochSec).atOffset(ZoneOffset.UTC)
        )
    }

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
}