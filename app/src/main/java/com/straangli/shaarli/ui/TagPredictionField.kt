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
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.ShaarliRestApiV1
import com.straangli.shaarli.ShaarliTagItem
import com.straangli.shaarli.data.ShaarliConfig

@Composable
fun rememberShaarliTags(config: ShaarliConfig): List<ShaarliTagItem> {
    val cleanBase = config.baseUrl.trim().trimEnd('/')
    val cleanSecret = config.apiSecret.trim()
    var tags by remember(cleanBase, cleanSecret) { mutableStateOf<List<ShaarliTagItem>>(emptyList()) }

    LaunchedEffect(cleanBase, cleanSecret) {
        if (cleanBase.isNotEmpty() && cleanSecret.isNotEmpty()) {
            val api = ShaarliRestApiV1(baseUrl = cleanBase, apiSecret = cleanSecret)
            api.fetchTags().onSuccess { fetched ->
                tags = fetched.sortedByDescending { it.count }
            }
        } else {
            tags = emptyList()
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
        .map { it.trim().removePrefix("#").lowercase() }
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
        val query = parsed.currentToken.trim().lowercase()
        if (query.isEmpty()) {
            emptyList()
        } else {
            availableTags
                .asSequence()
                .filter { it.name.trim().removePrefix("#").isNotEmpty() }
                .filter { it.name.trim().removePrefix("#").lowercase() !in parsed.alreadyAddedLower }
                .filter { item ->
                    val lower = item.name.trim().removePrefix("#").lowercase()
                    lower.startsWith(query) || lower.contains(query)
                }
                .sortedWith(
                    compareBy<ShaarliTagItem>(
                        { !it.name.trim().removePrefix("#").lowercase().startsWith(query) },
                        { -it.count },
                        { it.name.trim().removePrefix("#").lowercase() }
                    )
                )
                .map { it.name.trim().removePrefix("#") }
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