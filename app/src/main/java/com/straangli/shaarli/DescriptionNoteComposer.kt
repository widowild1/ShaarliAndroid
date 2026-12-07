package com.straangli.shaarli

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
        val rawTarget = targetPathOrId?.trim().orEmpty()
        if (rawTarget.isEmpty()) return cleanBaseUrl

        return when {
            rawTarget.startsWith("http://") || rawTarget.startsWith("https://") -> rawTarget
            rawTarget.startsWith("?") || rawTarget.startsWith("#") -> "$cleanBaseUrl/$rawTarget"
            rawTarget.startsWith("/") -> "$cleanBaseUrl$rawTarget"
            rawTarget.all { it.isDigit() } -> "$cleanBaseUrl/?$rawTarget"
            else -> "$cleanBaseUrl/$rawTarget"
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
    defaultTargetPathOrId: String? = null,
    modifier: Modifier = Modifier
) {
    var noteDraft by remember { mutableStateOf("") }
    var targetRef by remember(defaultTargetPathOrId) {
        mutableStateOf(defaultTargetPathOrId.orEmpty())
    }

    val normalizedInstance = remember(instanceUrl) {
        InstanceNoteBuilder.normalizeInstanceUrl(instanceUrl)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = description,
            onValueChange = onDescriptionChange,
            label = { Text("Description") },
            minLines = 3,
            maxLines = 6,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Ajouter une note liée à l'instance (${normalizedInstance.ifBlank { "URL non configurée" }})",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(4.dp))

        OutlinedTextField(
            value = noteDraft,
            onValueChange = { noteDraft = it },
            label = { Text("Texte de la note") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(6.dp))

        OutlinedTextField(
            value = targetRef,
            onValueChange = { targetRef = it },
            label = { Text("ID lien ou chemin optionnel (ex: 4049 ou ?do=tags)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(
                enabled = normalizedInstance.isNotBlank() && (noteDraft.isNotBlank() || targetRef.isNotBlank()),
                onClick = {
                    val block = InstanceNoteBuilder.buildNoteBlock(
                        noteText = noteDraft,
                        instanceBaseUrl = normalizedInstance,
                        targetPathOrId = targetRef.ifBlank { null }
                    )
                    onDescriptionChange(
                        InstanceNoteBuilder.appendNoteToDescription(description, block)
                    )
                    noteDraft = ""
                }
            ) {
                Text("Insérer la note + lien")
            }

            OutlinedButton(
                enabled = normalizedInstance.isNotBlank(),
                onClick = {
                    val target = InstanceNoteBuilder.buildTargetUrl(
                        cleanBaseUrl = normalizedInstance,
                        targetPathOrId = targetRef.ifBlank { null }
                    )
                    onDescriptionChange(
                        InstanceNoteBuilder.appendNoteToDescription(description, target)
                    )
                }
            ) {
                Text("Lien instance")
            }
        }
    }
}