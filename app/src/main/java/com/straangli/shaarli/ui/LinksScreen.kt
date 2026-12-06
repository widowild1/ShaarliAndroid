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

private fun parseNewLinkTags(raw: String): List<String> =
    raw.split(",", " ")
        .map { it.trim().removePrefix("#") }
        .filter { it.isNotEmpty() }
        .distinct()

private fun extractNewLinkActiveTagPrefix(raw: String): String {
    val lastSpace = raw.lastIndexOf(' ')
    val lastComma = raw.lastIndexOf(',')
    val splitIndex = maxOf(lastSpace, lastComma)
    val token = if (splitIndex >= 0) raw.substring(splitIndex + 1) else raw
    return token.trim().removePrefix("#")
}

private fun applyNewLinkTagAutocomplete(raw: String, selectedTag: String): String {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddLinkDialog(
    api: ShaarliRestApiV1,
    availableTags: List<ShaarliTagItem> = emptyList(),
    initialUrl: String = "",
    initialTitle: String = "",
    onDismiss: () -> Unit,
    onCreated: (EditableLink) -> Unit
) {
    val scope = rememberCoroutineScope()

    var title by remember { mutableStateOf(initialTitle) }
    var url by remember { mutableStateOf(initialUrl) }
    var description by remember { mutableStateOf("") }
    var tagsText by remember { mutableStateOf("") }
    var isPrivate by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val tagSuggestions = remember(tagsText, availableTags) {
        val activePrefix = extractNewLinkActiveTagPrefix(tagsText).lowercase()
        if (activePrefix.isEmpty()) {
            emptyList()
        } else {
            val alreadySelected = parseNewLinkTags(tagsText)
                .map { it.lowercase() }
                .toSet()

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
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Titre") },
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
                                    tagsText = applyNewLinkTagAutocomplete(tagsText, tag.name)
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
                    val draft = EditableLink(
                        id = 0L,
                        url = url.trim(),
                        title = title.trim(),
                        description = description.trim(),
                        tags = parseNewLinkTags(tagsText),
                        isPrivate = isPrivate
                    )
                    isSaving = true
                    errorMessage = null
                    scope.launch {
                        val result = api.createLink(draft)
                        isSaving = false
                        result.onSuccess { created ->
                            onCreated(created)
                        }.onFailure { err ->
                            errorMessage = err.message ?: "Échec de la création du lien"
                        }
                    }
                }
            ) {
                if (isSaving) {
                    CircularProgressIndicator()
                } else {
                    Text("Ajouter")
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