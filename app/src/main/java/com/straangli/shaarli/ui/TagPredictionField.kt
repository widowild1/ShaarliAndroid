package com.straangli.shaarli.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.ShaarliRestApiV1
import com.straangli.shaarli.ShaarliTagItem
import com.straangli.shaarli.data.ClientBookmarkCache
import com.straangli.shaarli.data.ShaarliConfig
import java.text.Normalizer

private fun normalizeTagToken(raw: String): String {
    val clean = raw.trim().removePrefix("#").lowercase()
    val decomposed = Normalizer.normalize(clean, Normalizer.Form.NFD)
    return decomposed.replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "").trim()
}

private fun mergeWithCachedLinkTags(
    baseTags: List<ShaarliTagItem>,
    cache: ClientBookmarkCache
): List<ShaarliTagItem> {
    val byNormalizedName = LinkedHashMap<String, ShaarliTagItem>()

    for (item in baseTags) {
        val cleanName = item.name.trim().removePrefix("#")
        val norm = normalizeTagToken(cleanName)
        if (cleanName.isNotEmpty() && norm.isNotEmpty()) {
            val existing = byNormalizedName[norm]
            byNormalizedName[norm] = if (existing == null) {
                item.copy(name = cleanName, count = item.count.coerceAtLeast(0))
            } else {
                existing.copy(count = maxOf(existing.count, item.count))
            }
        }
    }

    val linkCounts = HashMap<String, Int>()
    val linkDisplayNames = HashMap<String, String>()
    for (link in cache.loadLinks()) {
        for (rawTag in link.tags) {
            val cleanName = rawTag.trim().removePrefix("#")
            val norm = normalizeTagToken(cleanName)
            if (cleanName.isNotEmpty() && norm.isNotEmpty()) {
                linkCounts[norm] = (linkCounts[norm] ?: 0) + 1
                linkDisplayNames.putIfAbsent(norm, cleanName)
            }
        }
    }

    for ((norm, observedCount) in linkCounts) {
        val existing = byNormalizedName[norm]
        if (existing == null) {
            byNormalizedName[norm] = ShaarliTagItem(
                name = linkDisplayNames[norm] ?: norm,
                count = observedCount
            )
        } else if (existing.count <= 0) {
            byNormalizedName[norm] = existing.copy(count = observedCount)
        }
    }

    return byNormalizedName.values.sortedWith(
        compareByDescending<ShaarliTagItem> { it.count }
            .thenBy { normalizeTagToken(it.name) }
    )
}

@Composable
fun rememberShaarliTags(config: ShaarliConfig): List<ShaarliTagItem> {
    val context = LocalContext.current
    val cache = remember(context) { ClientBookmarkCache(context) }
    val cleanBase = config.baseUrl.trim().trimEnd('/')
    val cleanSecret = config.apiSecret.trim()

    var tags by remember(cleanBase, cleanSecret) {
        val cachedApiTags = cache.loadTags()
        mutableStateOf(mergeWithCachedLinkTags(cachedApiTags, cache))
    }

    LaunchedEffect(cleanBase, cleanSecret) {
        val initialMerged = mergeWithCachedLinkTags(cache.loadTags(), cache)
        if (initialMerged.isNotEmpty()) {
            tags = initialMerged
        }

        if (cleanBase.isNotEmpty() && cleanSecret.isNotEmpty()) {
            val api = ShaarliRestApiV1(baseUrl = cleanBase, apiSecret = cleanSecret)
            api.fetchTags().onSuccess { fetched ->
                cache.saveTags(fetched)
                tags = mergeWithCachedLinkTags(fetched, cache)
            }
        }
    }

    return tags
}