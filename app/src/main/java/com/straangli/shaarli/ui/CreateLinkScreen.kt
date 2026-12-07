package com.straangli.shaarli.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.data.ShaarliConfig
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun CreateLinkScreen(
    config: ShaarliConfig,
    viewModel: CreateLinkViewModel,
    onLinkCreated: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsState()
    val todayTag = remember {
        LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) // AAAAMMJJ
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
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = state.tagsText,
                onValueChange = viewModel::onTagsChange,
                label = { Text("Tags (séparés par virgule ou espace)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "Tag date ajouté automatiquement : #$todayTag",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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