package com.straangli.shaarli.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.R

@Composable
fun AiSummaryConfigDialog(
    onDismiss: () -> Unit,
    onSaved: () -> Unit = {}
) {
    val context = LocalContext.current
    val initial = remember(context) { LinkAiSummarizer.loadConfig(context) }

    var e1Endpoint by remember(initial) { mutableStateOf(initial.primary.endpoint) }
    var e1Model by remember(initial) { mutableStateOf(initial.primary.model) }
    var e1Key by remember(initial) { mutableStateOf(initial.primary.apiKey) }

    var e2Endpoint by remember(initial) { mutableStateOf(initial.secondary.endpoint) }
    var e2Model by remember(initial) { mutableStateOf(initial.secondary.model) }
    var e2Key by remember(initial) { mutableStateOf(initial.secondary.apiKey) }

    var e3Endpoint by remember(initial) { mutableStateOf(initial.tertiary.endpoint) }
    var e3Model by remember(initial) { mutableStateOf(initial.tertiary.model) }
    var e3Key by remember(initial) { mutableStateOf(initial.tertiary.apiKey) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ai_config_title)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Ordre de bascule automatique : si le stock de tokens ou le quota d'un moteur est épuisé ou indisponible, l'application passe au moteur suivant.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                EngineEditorCard(
                    title = "Moteur IA 1 (Principal)",
                    endpoint = e1Endpoint,
                    onEndpointChange = { e1Endpoint = it },
                    model = e1Model,
                    onModelChange = { e1Model = it },
                    apiKey = e1Key,
                    onApiKeyChange = { e1Key = it }
                )

                EngineEditorCard(
                    title = "Moteur IA 2 (Secours 1)",
                    endpoint = e2Endpoint,
                    onEndpointChange = { e2Endpoint = it },
                    model = e2Model,
                    onModelChange = { e2Model = it },
                    apiKey = e2Key,
                    onApiKeyChange = { e2Key = it }
                )

                EngineEditorCard(
                    title = "Moteur IA 3 (Secours 2)",
                    endpoint = e3Endpoint,
                    onEndpointChange = { e3Endpoint = it },
                    model = e3Model,
                    onModelChange = { e3Model = it },
                    apiKey = e3Key,
                    onApiKeyChange = { e3Key = it }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    LinkAiSummarizer.saveConfig(
                        context = context,
                        state = AiSummaryConfigState(
                            primary = AiEngineConfig("Moteur 1", e1Endpoint, e1Model, e1Key),
                            secondary = AiEngineConfig("Moteur 2", e2Endpoint, e2Model, e2Key),
                            tertiary = AiEngineConfig("Moteur 3", e3Endpoint, e3Model, e3Key)
                        )
                    )
                    onSaved()
                    onDismiss()
                }
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun EngineEditorCard(
    title: String,
    endpoint: String,
    onEndpointChange: (String) -> Unit,
    model: String,
    onModelChange: (String) -> Unit,
    apiKey: String,
    onApiKeyChange: (String) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            OutlinedTextField(
                value = endpoint,
                onValueChange = onEndpointChange,
                label = { Text(stringResource(R.string.ai_endpoint_label)) },
                placeholder = { Text(stringResource(R.string.ai_endpoint_placeholder)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = model,
                onValueChange = onModelChange,
                label = { Text(stringResource(R.string.ai_model_label)) },
                placeholder = { Text(stringResource(R.string.ai_model_placeholder)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = apiKey,
                onValueChange = onApiKeyChange,
                label = { Text(stringResource(R.string.ai_api_key_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
