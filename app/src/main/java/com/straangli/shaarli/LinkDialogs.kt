package com.straangli.shaarli

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.io.IOException
import kotlinx.coroutines.launch

private fun isLikelyNetworkError(throwable: Throwable?): Boolean {
    var current: Throwable? = throwable
    while (current != null) {
        if (current is IOException) return true
        val name = current.javaClass.simpleName.lowercase()
        val msg = current.message.orEmpty().lowercase()
        if (
            "socket" in name ||
            "connect" in name ||
            "timeout" in name ||
            "network" in name ||
            "host" in name ||
            "unable to resolve host" in msg ||
            "network is unreachable" in msg ||
            "failed to connect" in msg ||
            "connection refused" in msg ||
            "timed out" in msg
        ) {
            return true
        }
        current = current.cause
    }
    return false
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddLinkDialog(
    instanceUrl: String,
    initialUrl: String = "",
    initialTitle: String = "",
    defaultPrivate: Boolean = false,
    availableTags: List<ShaarliTagItem> = emptyList(),
    isSubmitting: Boolean = false,
    errorMessage: String? = null,
    onDismiss: () -> Unit,
    onSubmit: (EditableLink) -> Unit
) {
    val context = LocalContext.current
    var url by remember(initialUrl) { mutableStateOf(initialUrl) }
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    var description by remember { mutableStateOf("") }
    var tagInput by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf<List<String>>(emptyList()) }
    var isPrivate by remember(defaultPrivate) { mutableStateOf(defaultPrivate) }

    fun addTagFromInput() {
        val clean = tagInput.trim().removePrefix("#")
        if (clean.isNotEmpty() && tags.none { it.equals(clean, ignoreCase = true) }) {
            tags = tags + clean
        }
        tagInput = ""
    }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(stringResource(R.string.dialog_new_link_title)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.field_url_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.field_title_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                DescriptionNoteComposer(
                    instanceUrl = instanceUrl,
                    description = description,
                    onDescriptionChange = { description = it },
                    currentUrl = url,
                    onUrlChange = { url = it }
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = tagInput,
                        onValueChange = { tagInput = it },
                        label = { Text(stringResource(R.string.field_add_tag_label)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { addTagFromInput() },
                        enabled = tagInput.trim().removePrefix("#").isNotEmpty()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.dialog_add_tag_cd)
                        )
                    }
                }

                if (tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        tags.forEach { tag ->
                            InputChip(
                                selected = true,
                                onClick = {
                                    tags = tags.filterNot { it.equals(tag, ignoreCase = true) }
                                },
                                label = { Text("#$tag") },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = context.getString(R.string.dialog_remove_tag_cd, tag)
                                    )
                                }
                            )
                        }
                    }
                }

                if (availableTags.isNotEmpty()) {
                    val suggestions = remember(availableTags, tags) {
                        availableTags
                            .filter { item -> tags.none { it.equals(item.name, ignoreCase = true) } }
                            .take(6)
                    }
                    if (suggestions.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.dialog_existing_tags_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            suggestions.forEach { item ->
                                InputChip(
                                    selected = false,
                                    onClick = { tags = tags + item.name },
                                    label = { Text("#${item.name}") }
                                )
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(
                        checked = isPrivate,
                        onCheckedChange = { isPrivate = it }
                    )
                    Text(
                        text = stringResource(R.string.field_private_link),
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }

                if (!errorMessage.isNullOrBlank()) {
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
                enabled = !isSubmitting && url.trim().isNotEmpty(),
                onClick = {
                    val pendingTag = tagInput.trim().removePrefix("#")
                    val finalTags = if (
                        pendingTag.isNotEmpty() &&
                        tags.none { it.equals(pendingTag, ignoreCase = true) }
                    ) {
                        tags + pendingTag
                    } else {
                        tags
                    }
                    onSubmit(
                        EditableLink(
                            id = 0L,
                            url = url.trim(),
                            title = title.trim(),
                            description = description,
                            tags = finalTags,
                            isPrivate = isPrivate,
                            instanceUrl = InstanceNoteBuilder.normalizeInstanceUrl(instanceUrl)
                        )
                    )
                }
            ) {
                Text(
                    if (isSubmitting) {
                        stringResource(R.string.action_saving)
                    } else {
                        stringResource(R.string.action_save)
                    }
                )
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isSubmitting,
                onClick = onDismiss
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditLinkDialog(
    link: EditableLink,
    updater: LinkUpdater,
    instanceUrl: String = link.instanceUrl,
    availableTags: List<ShaarliTagItem> = emptyList(),
    onDismiss: () -> Unit,
    onSaved: (EditableLink) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var url by remember(link.id) { mutableStateOf(link.url) }
    var title by remember(link.id) { mutableStateOf(link.title) }
    var description by remember(link.id) { mutableStateOf(link.description) }
    var tagInput by remember(link.id) { mutableStateOf("") }
    var tags by remember(link.id) { mutableStateOf(link.tags) }
    var isPrivate by remember(link.id) { mutableStateOf(link.isPrivate) }
    var isSaving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }

    val effectiveInstanceUrl = remember(instanceUrl, link.instanceUrl) {
        InstanceNoteBuilder.normalizeInstanceUrl(instanceUrl.ifBlank { link.instanceUrl })
    }

    fun addTagFromInput() {
        val clean = tagInput.trim().removePrefix("#")
        if (clean.isNotEmpty() && tags.none { it.equals(clean, ignoreCase = true) }) {
            tags = tags + clean
        }
        tagInput = ""
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text(stringResource(R.string.dialog_edit_link_title)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.field_url_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.field_title_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                DescriptionNoteComposer(
                    instanceUrl = effectiveInstanceUrl,
                    description = description,
                    onDescriptionChange = { description = it },
                    currentUrl = url,
                    onUrlChange = { url = it },
                    defaultTargetPathOrId = link.id.takeIf { it > 0L }?.toString()
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = tagInput,
                        onValueChange = { tagInput = it },
                        label = { Text(stringResource(R.string.field_add_tag_label)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { addTagFromInput() },
                        enabled = tagInput.trim().removePrefix("#").isNotEmpty()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.dialog_add_tag_cd)
                        )
                    }
                }

                if (tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        tags.forEach { tag ->
                            InputChip(
                                selected = true,
                                onClick = {
                                    tags = tags.filterNot { it.equals(tag, ignoreCase = true) }
                                },
                                label = { Text("#$tag") },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = context.getString(R.string.dialog_remove_tag_cd, tag)
                                    )
                                }
                            )
                        }
                    }
                }

                if (availableTags.isNotEmpty()) {
                    val suggestions = remember(availableTags, tags) {
                        availableTags
                            .filter { item -> tags.none { it.equals(item.name, ignoreCase = true) } }
                            .take(6)
                    }
                    if (suggestions.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.dialog_existing_tags_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            suggestions.forEach { item ->
                                InputChip(
                                    selected = false,
                                    onClick = { tags = tags + item.name },
                                    label = { Text("#${item.name}") }
                                )
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(
                        checked = isPrivate,
                        onCheckedChange = { isPrivate = it }
                    )
                    Text(
                        text = stringResource(R.string.field_private_link),
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }

                if (!saveError.isNullOrBlank()) {
                    Text(
                        text = saveError.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving && url.trim().isNotEmpty(),
                onClick = {
                    val pendingTag = tagInput.trim().removePrefix("#")
                    val finalTags = if (
                        pendingTag.isNotEmpty() &&
                        tags.none { it.equals(pendingTag, ignoreCase = true) }
                    ) {
                        tags + pendingTag
                    } else {
                        tags
                    }
                    val updated = link.copy(
                        url = url.trim(),
                        title = title.trim(),
                        description = description,
                        tags = finalTags,
                        isPrivate = isPrivate,
                        instanceUrl = effectiveInstanceUrl
                    )
                    isSaving = true
                    saveError = null
                    scope.launch {
                        updater.updateLink(updated)
                            .onSuccess { saved ->
                                onSaved(saved.copy(instanceUrl = effectiveInstanceUrl))
                            }
                            .onFailure { err ->
                                if (isLikelyNetworkError(err)) {
                                    onSaved(updated)
                                } else {
                                    saveError = err.message ?: "Échec de la mise à jour"
                                }
                            }
                        isSaving = false
                    }
                }
            ) {
                Text(
                    if (isSaving) {
                        stringResource(R.string.action_saving)
                    } else {
                        stringResource(R.string.action_save)
                    }
                )
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isSaving,
                onClick = onDismiss
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
