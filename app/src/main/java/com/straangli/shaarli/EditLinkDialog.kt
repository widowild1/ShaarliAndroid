package com.straangli.shaarli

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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private val ignoredEditContextTokens = setOf(
    "http", "https", "www", "com", "org", "net", "io", "dev", "app", "fr", "en",
    "html", "htm", "php", "asp", "jsp", "index", "page", "article", "post", "blog",
    "the", "and", "for", "with", "from", "into", "that", "this", "your", "are",
    "les", "des", "une", "pour", "avec", "dans", "sur", "par", "est", "sont", "qui", "que"
)

private fun parseTagsInput(raw: String): List<String> =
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

private fun applyTagAutocomplete(raw: String, selectedTag: String): String {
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

private fun extractEditContextKeywords(url: String, title: String): List<String> {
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
                token !in ignoredEditContextTokens &&
                token.any { it.isLetter() }
        }
        .distinct()
}

private fun buildEditContextualSuggestions(
    url: String,
    title: String,
    availableTags: List<ShaarliTagItem>,
    alreadySelected: Set<String>
): List<ShaarliTagItem> {
    val keywords = extractEditContextKeywords(url, title)
    if (keywords.isEmpty()) return emptyList()

    val normalizedAvailable = availableTags
        .map { it.copy(name = it.name.trim().removePrefix("#")) }
        .filter { it.name.isNotEmpty() && it.name.lowercase() !in alreadySelected }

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
        .filter { it !in alreadySelected && it !in existingLower }
        .map { kw -> ShaarliTagItem(name = kw, count = 0) }

    return (matchedExisting + syntheticFromKeywords).take(8)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditLinkDialog(
    link: EditableLink,
    updater: ShaarliRestLinkUpdater,
    availableTags: List<ShaarliTagItem> = emptyList(),
    onDismiss: () -> Unit,
    onSaved: (EditableLink) -> Unit
) {
    val scope = rememberCoroutineScope()

    var title by remember(link.id) { mutableStateOf(link.title) }
    var url by remember(link.id) { mutableStateOf(link.url) }
    var description by remember(link.id) { mutableStateOf(link.description) }
    var tagsText by remember(link.id) { mutableStateOf(link.tags.joinToString(", ")) }
    var isPrivate by remember(link.id) { mutableStateOf(link.isPrivate) }
    var isSaving by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val tagSuggestions = remember(tagsText, availableTags, url, title) {
        val alreadySelected = parseTagsInput(tagsText)
            .map { it.lowercase() }
            .toSet()
        val activePrefix = extractActiveTagPrefix(tagsText).lowercase()

        if (activePrefix.isEmpty()) {
            buildEditContextualSuggestions(
                url = url,
                title = title,
                availableTags = availableTags,
                alreadySelected = alreadySelected
            )
        } else {
            val candidates = availableTags
                .map { it.copy(name = it.name.trim().removePrefix("#")) }
                .filter { it.name.isNotEmpty() && it.name.lowercase() !in alreadySelected }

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
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text("Éditer l'entrée") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Titre") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    minLines = 2,
                    maxLines = 4,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = tagsText,
                    onValueChange = { tagsText = it },
                    label = { Text("Tags (séparés par virgule ou espace)") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!isSaving && tagSuggestions.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        tagSuggestions.forEach { tag ->
                            SuggestionChip(
                                onClick = {
                                    tagsText = applyTagAutocomplete(tagsText, tag.name)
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
                        enabled = !isSaving
                    )
                }
                if (errorMessage != null) {
                    Text(
                        text = errorMessage.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving && url.isNotBlank(),
                onClick = {
                    val updated = link.copy(
                        url = url.trim(),
                        title = title.trim(),
                        description = description.trim(),
                        tags = parseTagsInput(tagsText),
                        isPrivate = isPrivate
                    )
                    isSaving = true
                    errorMessage = null
                    scope.launch {
                        val result = updater.updateLink(updated)
                        isSaving = false
                        result.onSuccess {
                            onSaved(updated)
                        }.onFailure { err ->
                            errorMessage = err.message ?: "Échec de la mise à jour"
                        }
                    }
                }
            ) {
                if (isSaving) {
                    CircularProgressIndicator()
                } else {
                    Text("Enregistrer")
                }
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isSaving,
                onClick = onDismiss
            ) {
                Text("Annuler")
            }
        }
    )
}
internal suspend fun nextToken(apiSecret: String): String = jwtMutex.withLock {
    val nowEpochSeconds = System.currentTimeMillis() / 1000L
    val token = ShaarliJwtSigner.createHs512Token(
        apiSecret = apiSecret,
        nowEpochSeconds = nowEpochSeconds
    )
    android.util.Log.d(
        "ShaarliJwtDiag",
        "iat=$nowEpochSeconds secretLen=${apiSecret.length} secretPrefix=${apiSecret.take(4)} bearer=$token"
    )
    token
}
