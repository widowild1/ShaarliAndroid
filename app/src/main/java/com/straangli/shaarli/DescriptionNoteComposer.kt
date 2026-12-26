package com.straangli.shaarli

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

object InstanceNoteBuilder {

    fun normalizeInstanceUrl(baseUrl: String): String {
        return baseUrl.trim().trimEnd('/')
    }

    fun buildNoteBlock(
        noteText: String,
        instanceBaseUrl: String,
        targetPathOrId: String? = null,
        label: String = "Instance Shaarli"
    ): String {
        val cleanBase = normalizeInstanceUrl(instanceBaseUrl)
        val cleanNote = noteText.trim()
        val targetUrl = buildTargetUrl(cleanBase, targetPathOrId)

        return buildString {
            if (cleanNote.isNotEmpty()) {
                appendLine("Note : $cleanNote")
            }
            if (targetUrl.isNotEmpty()) {
                append("$label : $targetUrl")
            }
        }.trim()
    }

    fun buildTargetUrl(cleanBaseUrl: String, targetPathOrId: String?): String {
        if (cleanBaseUrl.isEmpty()) return ""
        val effectiveBase = if (
            cleanBaseUrl.startsWith("http://", ignoreCase = true) ||
            cleanBaseUrl.startsWith("https://", ignoreCase = true)
        ) {
            cleanBaseUrl
        } else {
            "https://$cleanBaseUrl"
        }
        val rawTarget = targetPathOrId?.trim().orEmpty()
        if (rawTarget.isEmpty()) return effectiveBase

        return when {
            rawTarget.startsWith("http://") || rawTarget.startsWith("https://") -> rawTarget
            rawTarget.startsWith("?") || rawTarget.startsWith("#") -> "$effectiveBase/$rawTarget"
            rawTarget.startsWith("/") -> "$effectiveBase$rawTarget"
            rawTarget.all { it.isDigit() } -> "$effectiveBase/?$rawTarget"
            else -> "$effectiveBase/$rawTarget"
        }
    }

    fun appendNoteToDescription(
        existingDescription: String,
        noteBlock: String
    ): String {
        val cleanBlock = noteBlock.trim()
        if (cleanBlock.isEmpty()) return existingDescription

        val current = existingDescription.trimEnd()
        if (current.isEmpty()) return cleanBlock
        if (current.endsWith(cleanBlock)) return current

        return "$current\n\n$cleanBlock"
    }
}

@Composable
fun DescriptionNoteComposer(
    instanceUrl: String,
    description: String,
    onDescriptionChange: (String) -> Unit,
    currentUrl: String = "",
    onUrlChange: ((String) -> Unit)? = null,
    defaultTargetPathOrId: String? = null,
    modifier: Modifier = Modifier
) {
    var targetRef by rememberSaveable(defaultTargetPathOrId) {
        mutableStateOf(defaultTargetPathOrId.orEmpty())
    }
    var showAdvanced by rememberSaveable(defaultTargetPathOrId) {
        mutableStateOf(!defaultTargetPathOrId.isNullOrBlank())
    }

    val normalizedInstance = remember(instanceUrl) {
        InstanceNoteBuilder.normalizeInstanceUrl(instanceUrl)
    }

    val resolvedTargetUrl = remember(normalizedInstance, targetRef) {
        InstanceNoteBuilder.buildTargetUrl(
            cleanBaseUrl = normalizedInstance,
            targetPathOrId = targetRef.ifBlank { null }
        )
    }

    val instanceLabel = normalizedInstance.ifBlank {
        stringResource(R.string.composer_url_not_configured)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = description,
            onValueChange = onDescriptionChange,
            label = { Text(stringResource(R.string.field_description_label)) },
            minLines = 3,
            maxLines = 6,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showAdvanced = !showAdvanced }
                .padding(vertical = 4.dp)
        ) {
            Text(
                text = stringResource(R.string.composer_instance_note_header, instanceLabel),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = stringResource(R.string.composer_advanced_toggle_cd)
            )
        }

        if (showAdvanced) {
            OutlinedTextField(
                value = targetRef,
                onValueChange = { targetRef = it },
                label = { Text(stringResource(R.string.composer_target_ref_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(6.dp))

            if (onUrlChange != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        enabled = resolvedTargetUrl.isNotBlank() && currentUrl.isBlank(),
                        onClick = {
                            if (currentUrl.isBlank()) {
                                onUrlChange(resolvedTargetUrl)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.composer_complete_url))
                    }

                    OutlinedButton(
                        enabled = resolvedTargetUrl.isNotBlank(),
                        onClick = {
                            onUrlChange(resolvedTargetUrl)
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.composer_replace_url))
                    }
                }
            }
        }
    }
}