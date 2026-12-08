package com.straangli.shaarli.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.R
import kotlinx.coroutines.launch

private enum class AiProviderPreset(
    val label: String,
    val endpointUrl: String,
    val modelExample: String
) {
    MISTRAL(
        label = "Mistral",
        endpointUrl = "https://api.mistral.ai/v1/chat/completions",
        modelExample = "mistral-large-latest"
    ),
    OPENAI(
        label = "OpenAI",
        endpointUrl = "https://api.openai.com/v1/chat/completions",
        modelExample = "gpt-5.4"
    ),
    GEMINI(
        label = "Gemini",
        endpointUrl = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
        modelExample = "gemini-3.8-flash"
    ),
    LOCAL_LLM(
        label = "LLM local",
        endpointUrl = "http://localhost:11434/v1/chat/completions",
        modelExample = "qwen3"
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiSummaryConfigDialog(
    onDismiss: () -> Unit,
    onSaved: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val initialConfig = remember(context) { LinkAiSummarizer.loadConfig(context) }

    var endpointUrl by remember(initialConfig) { mutableStateOf(initialConfig.endpointUrl) }
    var apiKey by remember(initialConfig) { mutableStateOf(initialConfig.apiKey) }
    var model by remember(initialConfig) { mutableStateOf(initialConfig.model) }
    var activePreset by remember(initialConfig) {
        mutableStateOf(
            AiProviderPreset.entries.firstOrNull { preset ->
                when (preset) {
                    AiProviderPreset.MISTRAL -> initialConfig.endpointUrl.contains("mistral.ai", ignoreCase = true)
                    AiProviderPreset.OPENAI -> initialConfig.endpointUrl.contains("openai.com", ignoreCase = true)
                    AiProviderPreset.GEMINI -> initialConfig.endpointUrl.contains("googleapis.com", ignoreCase = true)
                    AiProviderPreset.LOCAL_LLM -> initialConfig.endpointUrl.contains("localhost", ignoreCase = true) ||
                        initialConfig.endpointUrl.contains("127.0.0.1", ignoreCase = true) ||
                        initialConfig.endpointUrl.contains(":11434", ignoreCase = true)
                }
            }
        )
    }
    var showApiKey by remember { mutableStateOf(false) }

    var validationError by remember { mutableStateOf<String?>(null) }
    var isTesting by remember { mutableStateOf(false) }
    var testResultMessage by remember { mutableStateOf<String?>(null) }
    var testErrorMessage by remember { mutableStateOf<String?>(null) }

    val modelPlaceholder = activePreset?.let {
        context.getString(R.string.ai_config_model_placeholder_example, it.modelExample)
    } ?: stringResource(R.string.ai_config_model_placeholder_default)

    fun validateFields(): AiSummaryConfig? {
        val cleanEndpoint = endpointUrl.trim()
        val cleanModel = model.trim()
        if (cleanEndpoint.isEmpty()) {
            validationError = "L'URL de l'API IA est requise."
            return null
        }
        if (cleanModel.isEmpty()) {
            validationError = "Saisissez un nom de modèle (ex. : ${activePreset?.modelExample ?: "qwen3"})."
            return null
        }
        validationError = null
        return AiSummaryConfig(
            endpointUrl = cleanEndpoint,
            apiKey = apiKey.trim(),
            model = cleanModel
        )
    }

    AlertDialog(
        onDismissRequest = { if (!isTesting) onDismiss() },
        title = { Text(stringResource(R.string.ai_config_dialog_title)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = stringResource(R.string.ai_config_provider_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AiProviderPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = activePreset == preset,
                            onClick = {
                                activePreset = preset
                                endpointUrl = preset.endpointUrl
                                validationError = null
                                testResultMessage = null
                                testErrorMessage = null
                            },
                            label = { Text(preset.label) }
                        )
                    }
                }

                activePreset?.let { preset ->
                    Text(
                        text = context.getString(R.string.ai_config_preset_example, preset.label, preset.modelExample),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = endpointUrl,
                    onValueChange = {
                        endpointUrl = it
                        validationError = null
                        testResultMessage = null
                        testErrorMessage = null
                    },
                    label = { Text(stringResource(R.string.ai_config_endpoint_label)) },
                    placeholder = { Text(activePreset?.endpointUrl ?: "http://localhost:11434/v1/chat/completions") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = apiKey,
                    onValueChange = {
                        apiKey = it
                        testResultMessage = null
                        testErrorMessage = null
                    },
                    label = { Text(stringResource(R.string.ai_config_api_key_label)) },
                    singleLine = true,
                    visualTransformation = if (showApiKey) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { showApiKey = !showApiKey }) {
                            Icon(
                                imageVector = if (showApiKey) {
                                    Icons.Filled.VisibilityOff
                                } else {
                                    Icons.Filled.Visibility
                                },
                                contentDescription = if (showApiKey) {
                                    stringResource(R.string.ai_config_hide_key_cd)
                                } else {
                                    stringResource(R.string.ai_config_show_key_cd)
                                }
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = model,
                    onValueChange = {
                        model = it
                        validationError = null
                        testResultMessage = null
                        testErrorMessage = null
                    },
                    label = { Text(stringResource(R.string.ai_config_model_label)) },
                    placeholder = { Text(modelPlaceholder) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedButton(
                    enabled = !isTesting,
                    onClick = {
                        val draftConfig = validateFields() ?: return@OutlinedButton
                        val previousConfig = LinkAiSummarizer.loadConfig(context)
                        isTesting = true
                        testResultMessage = null
                        testErrorMessage = null

                        scope.launch {
                            LinkAiSummarizer.saveConfig(context, draftConfig)
                            val result = LinkAiSummarizer.summarizeLink(
                                context = context,
                                url = "https://shaarli.readthedocs.io/",
                                title = "Documentation Shaarli",
                                description = "Marque-page et partage de liens auto-hébergé en PHP, sans base de données."
                            )
                            LinkAiSummarizer.saveConfig(context, previousConfig)

                            result
                                .onSuccess { summary ->
                                    testResultMessage = summary
                                }
                                .onFailure { err ->
                                    testErrorMessage = err.message ?: "Échec du test de connexion IA."
                                }
                            isTesting = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.ai_config_testing))
                    } else {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.ai_config_test_button))
                    }
                }

                if (!validationError.isNullOrBlank()) {
                    Text(
                        text = validationError.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                if (!testErrorMessage.isNullOrBlank()) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = testErrorMessage.orEmpty(),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                testResultMessage?.let { responseText ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.ai_config_test_success),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = responseText,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isTesting,
                onClick = {
                    val cleanConfig = validateFields() ?: return@Button
                    LinkAiSummarizer.saveConfig(context, cleanConfig)
                    onSaved()
                    onDismiss()
                }
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isTesting,
                onClick = onDismiss
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
