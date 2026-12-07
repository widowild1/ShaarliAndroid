package com.straangli.shaarli.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.ShaarliTagItem
import com.straangli.shaarli.data.ShaarliConfig
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private fun appendTagIfMissing(currentTagsText: String, tagToAdd: String): String {
    val cleanToAdd = tagToAdd.trim().removePrefix("#")
    if (cleanToAdd.isEmpty()) return currentTagsText

    val existingTokens = currentTagsText
        .split(',', ' ')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    val alreadyPresent = existingTokens.any {
        it.removePrefix("#").equals(cleanToAdd, ignoreCase = true)
    }
    if (alreadyPresent) return currentTagsText

    return if (currentTagsText.isBlank()) {
        cleanToAdd
    } else {
        "${currentTagsText.trimEnd()} $cleanToAdd"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateLinkScreen(
    config: ShaarliConfig,
    viewModel: CreateLinkViewModel,
    availableTags: List<ShaarliTagItem> = emptyList(),
    onLinkCreated: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsState()
    val todayTag = remember {
        LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) // AAAAMMJJ
    }

    val existingTagSet = remember(state.tagsText) {
        state.tagsText
            .split(',', ' ')
            .map { it.trim().removePrefix("#").lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    val hasTodayTag = todayTag.lowercase() in existingTagSet

    // Filtre dynamique si l'utilisateur tape un préfixe après le dernier séparateur, sinon top tags fréquents
    val activePrefix = remember(state.tagsText) {
        val endsWithSeparator = state.tagsText.endsWith(" ") || state.tagsText.endsWith(",")
        if (endsWithSeparator) {
            ""
        } else {
            state.tagsText
                .split(',', ' ')
                .lastOrNull()
                ?.trim()
                ?.removePrefix("#")
                ?.lowercase()
                .orEmpty()
        }
    }

    val suggestedTags = remember(availableTags, existingTagSet, activePrefix, todayTag) {
        val candidates = availableTags
            .map { it.copy(name = it.name.trim().removePrefix("#")) }
            .filter { item ->
                item.name.isNotEmpty() &&
                    item.name.lowercase() !in existingTagSet &&
                    !item.name.equals(todayTag, ignoreCase = true)
            }

        val filtered = if (activePrefix.isNotEmpty()) {
            candidates.filter { it.name.lowercase().contains(activePrefix) }
        } else {
            candidates
        }

        filtered
            .sortedWith(
                compareByDescending<ShaarliTagItem> { it.count }
                    .thenBy { it.name.lowercase() }
            )
            .take(10)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedTextField(
            value = state.url,
            onValueChange = viewModel::onUrlChange,
            label = { Text("URL (optionnelle si description saisie)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = state.title,
            onValueChange = viewModel::onTitleChange,
            label = { Text("Titre (optionnel)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = state.description,
            onValueChange = viewModel::onDescriptionChange,
            label = { Text("Description / Note") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth()
        )

        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = state.tagsText,
                onValueChange = viewModel::onTagsChange,
                label = { Text("Tags (séparés par virgule ou espace)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                AssistChip(
                    enabled = !hasTodayTag,
                    onClick = {
                        viewModel.onTagsChange(appendTagIfMissing(state.tagsText, todayTag))
                    },
                    label = {
                        Text(if (hasTodayTag) "#$todayTag ajouté" else "Ajouter #$todayTag")
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
                Text(
                    text = "Ajouté auto à l'envoi",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (suggestedTags.isNotEmpty()) {
                Text(
                    text = if (activePrefix.isNotEmpty()) {
                        "Tags correspondants"
                    } else {
                        "Tags fréquents"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    suggestedTags.forEach { tag ->
                        SuggestionChip(
                            onClick = {
                                viewModel.onTagsChange(appendTagIfMissing(state.tagsText, tag.name))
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
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = state.isPrivate,
                onCheckedChange = viewModel::onPrivateChange
            )
            Text("Privé")
        }

        state.errorMessage?.let { msg ->
            Text(
                text = msg,
                color = MaterialTheme.colorScheme.error
            )
        }

        Button(
            enabled = state.canSubmit,
            onClick = { viewModel.submitLink(config = config, onCreated = onLinkCreated) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (state.isSubmitting) "Enregistrement..." else "Enregistrer")
        }
    }
}