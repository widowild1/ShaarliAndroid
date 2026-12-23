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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
        mutableStateOf<List<ShaarliTagItem>>(emptyList())
    }

    LaunchedEffect(cleanBase, cleanSecret) {
        val cachedMerged = withContext(Dispatchers.IO) {
            mergeWithCachedLinkTags(cache.loadTags(), cache)
        }
        if (cachedMerged.isNotEmpty()) {
            tags = cachedMerged
        }

        if (cleanBase.isNotEmpty() && cleanSecret.isNotEmpty()) {
            val api = ShaarliRestApiV1(baseUrl = cleanBase, apiSecret = cleanSecret)
            api.fetchTags().onSuccess { fetched ->
                val merged = withContext(Dispatchers.IO) {
                    cache.saveTags(fetched)
                    mergeWithCachedLinkTags(fetched, cache)
                }
                tags = merged
            }
        }
    }

    return tags
}

private data class TagInputSegment(
    val prefixBeforeToken: String,
    val currentToken: String,
    val alreadyAddedLower: Set<String>
)

private fun parseTagInput(tagsText: String): TagInputSegment {
    val lastSeparatorIndex = tagsText.indexOfLast { it == ' ' || it == ',' }
    val rawCurrent = if (lastSeparatorIndex >= 0) {
        tagsText.substring(lastSeparatorIndex + 1)
    } else {
        tagsText
    }
    val prefixBefore = if (lastSeparatorIndex >= 0) {
        tagsText.substring(0, lastSeparatorIndex + 1)
    } else {
        ""
    }
    val alreadyAdded = tagsText
        .split(',', ' ')
        .map { normalizeTagToken(it) }
        .filter { it.isNotEmpty() }
        .toSet()

    return TagInputSegment(
        prefixBeforeToken = prefixBefore,
        currentToken = rawCurrent.trimStart('#'),
        alreadyAddedLower = alreadyAdded
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagPredictionField(
    tagsText: String,
    onTagsTextChange: (String) -> Unit,
    availableTags: List<ShaarliTagItem>,
    modifier: Modifier = Modifier,
    maxSuggestions: Int = 8
) {
    val parsed = remember(tagsText) { parseTagInput(tagsText) }

    val suggestions = remember(parsed.currentToken, parsed.alreadyAddedLower, availableTags, maxSuggestions) {
        val query = normalizeTagToken(parsed.currentToken)
        if (query.isEmpty()) {
            availableTags
                .asSequence()
                .map { it.copy(name = it.name.trim().removePrefix("#")) }
                .filter { it.name.isNotEmpty() && normalizeTagToken(it.name) !in parsed.alreadyAddedLower }
                .sortedWith(
                    compareByDescending<ShaarliTagItem> { it.count }
                        .thenBy { normalizeTagToken(it.name) }
                )
                .map { it.name }
                .take(maxSuggestions)
                .toList()
        } else {
            availableTags
                .asSequence()
                .map { it.copy(name = it.name.trim().removePrefix("#")) }
                .filter { it.name.isNotEmpty() && normalizeTagToken(it.name) !in parsed.alreadyAddedLower }
                .filter { item ->
                    val norm = normalizeTagToken(item.name)
                    norm.startsWith(query) || norm.contains(query)
                }
                .sortedWith(
                    compareBy<ShaarliTagItem>(
                        { normalizeTagToken(it.name) != query },
                        { !normalizeTagToken(it.name).startsWith(query) },
                        { -it.count },
                        { normalizeTagToken(it.name) }
                    )
                )
                .map { it.name }
                .take(maxSuggestions)
                .toList()
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        OutlinedTextField(
            value = tagsText,
            onValueChange = onTagsTextChange,
            label = { Text("Tags (séparés par espace ou virgule)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        if (suggestions.isNotEmpty()) {
            Text(
                text = "Suggestions Shaarli",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (tag in suggestions) {
                    FilterChip(
                        selected = false,
                        onClick = {
                            val updated = "${parsed.prefixBeforeToken}$tag "
                            onTagsTextChange(updated)
                        },
                        label = { Text(tag) }
                    )
                }
            }
        }
    }
}