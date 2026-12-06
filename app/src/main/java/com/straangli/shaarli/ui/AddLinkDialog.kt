package com.straangli.shaarli.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.EditableLink
import com.straangli.shaarli.ShaarliTagItem

private val ignoredContextTokens = setOf(
    "http", "https", "www", "com", "org", "net", "io", "dev", "app", "fr", "en",
    "html", "htm", "php", "asp", "jsp", "index", "page", "article", "post", "blog",
    "the", "and", "for", "with", "from", "into", "that", "this", "your", "are",
    "les", "des", "une", "pour", "avec", "dans", "sur", "par", "est", "sont", "qui", "que"
)

private fun parseNewLinkTags(raw: String): List<String> =
    raw.split(",", " ")
        .map { it.trim().removePrefix("#") }
        .filter { it.isNotEmpty() }
        .distinct()

private fun extractActiveTagPrefix(raw: String): String {
    val lastSpace = raw.lastIndexOf(' ')
    val lastComma = raw.lastIndexOf(',')
    val splitIndex = maxOf(lastSpace, lastComma)
    val token = if (splitIndex >= 0) raw.substring(splitIndex + 1) else raw
    return token.trim().removePrefix("#")
}

private fun applyTagSuggestion(raw: String, selectedTag: String): String {
    val cleanTag = selectedTag.trim().removePrefix("#")
    if (cleanTag.isEmpty()) return raw

    val lastSpace = raw.lastIndexOf(' ')
    val lastComma = raw.lastIndexOf(',')
    val splitIndex = maxOf(lastSpace, lastComma)

    return if (splitIndex >= 0) {
        val prefixPart = raw.substring(0, splitIndex + 1).trimEnd()
        if (prefixPart.isEmpty()) "$cleanTag, " else "$prefixPart $cleanTag, "
    } else {
        "$cleanTag, "
    }
}

private fun extractContextKeywords(url: String, title: String): List<String> {
    val rawSource = buildString {
        if (url.isNotBlank()) {
            append(
                url.lowercase()
                    .substringAfter("://", url.lowercase())
                    .substringBefore("?")
                    .substringBefore("#")
            )
            append(" ")
        }
        if (title.isNotBlank()) {
            append(title.lowercase())
        }
    }

    if (rawSource.isBlank()) return emptyList()

    return rawSource
        .split(Regex("""[^a-z0-9àâäéèêëîïôöùûüç_-]+"""))
        .map { it.trim('-', '_') }
        .filter { token ->
            token.length >= 3 &&
                token !in ignoredContextTokens &&
                token.any { it.isLetter() }
        }
        .distinct()
}

private fun buildContextualTagSuggestions(
    url: String,
    title: String,
    availableTags: List<ShaarliTagItem>,
    selectedSet: Set<String>
): List<ShaarliTagItem> {
    val keywords = extractContextKeywords(url, title)
    if (keywords.isEmpty()) return emptyList()

    val normalizedAvailable = availableTags
        .map { it.copy(name = it.name.trim().removePrefix("#")) }
        .filter { it.name.isNotEmpty() && it.name.lowercase() !in selectedSet }

    val matchedExisting = normalizedAvailable
        .filter { tag ->
            val lower = tag.name.lowercase()
            keywords.any { kw ->
                lower == kw || lower.contains(kw) || kw.contains(lower)
            }
        }
        .sortedWith(
            compareByDescending<ShaarliTagItem> { tag ->
                val lower = tag.name.lowercase()
                keywords.count { kw -> lower == kw || lower.contains(kw) || kw.contains(kw) }
            }
                .thenByDescending { it.count }
                .thenBy { it.name.lowercase() }
        )

    val existingLower = matchedExisting.map { it.name.lowercase() }.toSet()
    val syntheticFromKeywords = keywords
        .filter { it !in selectedSet && it !in existingLower }
        .map { kw -> ShaarliTagItem(name = kw, count = 0) }

    return (matchedExisting + syntheticFromKeywords).take(8)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddLinkDialog(
    initialUrl: String = "",
    initialTitle: String = "",
    availableTags: List<ShaarliTagItem> = emptyList(),
    isSubmitting: Boolean = false,
    errorMessage: String? = null,
    onDismiss: () -> Unit,
    onSubmit: (EditableLink) -> Unit
) {
    var url by remember(initialUrl) { mutableStateOf(initialUrl) }
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    var description by remember { mutableStateOf("") }
    var tagsText by remember { mutableStateOf("") }
    var isPrivate by remember { mutableStateOf(false) }

    val tagSuggestions = remember(tagsText, availableTags, url, title) {
        val selectedSet = parseNewLinkTags(tagsText).map { it.lowercase() }.toSet()
        val activePrefix = extractActiveTagPrefix(tagsText).lowercase()

        if (activePrefix.isEmpty()) {
            buildContextualTagSuggestions(
                url = url,
                title = title,
                availableTags = availableTags,
                selectedSet = selectedSet
            )
        } else {
            val candidates = availableTags
                .map { it.copy(name = it.name.trim().removePrefix("#")) }
                .filter { it.name.isNotEmpty() && it.name.lowercase() !in selectedSet }

            val startsWith = candidates
                .filter { it.name.lowercase().startsWith(activePrefix) }
                .sortedWith(
                    compareByDescending<ShaarliTagItem> { it.count }
                        .thenBy { it.name.lowercase() }
                )

            val contains = candidates
                .filter {
                    val lower = it.name.lowercase()
                    !lower.startsWith(activePrefix) && lower.contains(activePrefix)
                }
                .sortedWith(
                    compareByDescending<ShaarliTagItem> { it.count }
                        .thenBy { it.name.lowercase() }
                )

            (startsWith + contains).take(8)
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text("Ajouter un lien") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL") },
                    singleLine = true,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Titre") },
                    singleLine = true,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    minLines = 2,
                    maxLines = 4,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = tagsText,
                    onValueChange = { tagsText = it },
                    label = { Text("Tags (séparés par virgule ou espace)") },
                    singleLine = true,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!isSubmitting && tagSuggestions.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        tagSuggestions.forEach { tag ->
                            SuggestionChip(
                                onClick = {
                                    tagsText = applyTagSuggestion(tagsText, tag.name)
                                },
                                label = {
                                    Text(
                                        if (tag.count > 0) "#${tag.name} (${tag.count})"
                                        else "#${tag.name}"
                                    )
                                }
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Entrée privée")
                    Switch(
                        checked = isPrivate,
                        onCheckedChange = { isPrivate = it },
                        enabled = !isSubmitting
                    )
                }
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting && url.isNotBlank(),
                onClick = {
                    onSubmit(
                        EditableLink(
                            id = 0L,
                            url = url.trim(),
                            title = title.trim(),
                            description = description.trim(),
                            tags = parseNewLinkTags(tagsText),
                            isPrivate = isPrivate
                        )
                    )
                }
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator()
                } else {
                    Text("Ajouter")
                }
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isSubmitting,
                onClick = onDismiss
            ) {
                Text("Annuler")
            }
        }
    )
}