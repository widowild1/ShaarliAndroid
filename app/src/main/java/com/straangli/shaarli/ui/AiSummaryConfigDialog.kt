package com.straangli.shaarli.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.R
import com.straangli.shaarli.data.ConfigRepository
import kotlinx.coroutines.launch

@Composable
fun AiSummaryConfigDialog(
    onDismiss: () -> Unit,
    onSaved: () -> Unit = {},
    onImported: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val configRepository = remember(context) { ConfigRepository(context) }
    val initial = remember(context) { LinkAiSummarizer.loadConfig(context) }

    var e1Endpoint by remember(initial) { mutableStateOf(initial.primary.endpoint) }
    var e1Model by remember(initial) { mutableStateOf(initial.primary.model) }
    var e1Key by remember(initial) { mutableStateOf(initial.primary.apiKey) }
    var e1Testing by remember { mutableStateOf(false) }
    var e1TestResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    var e2Endpoint by remember(initial) { mutableStateOf(initial.secondary.endpoint) }
    var e2Model by remember(initial) { mutableStateOf(initial.secondary.model) }
    var e2Key by remember(initial) { mutableStateOf(initial.secondary.apiKey) }
    var e2Testing by remember { mutableStateOf(false) }
    var e2TestResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    var e3Endpoint by remember(initial) { mutableStateOf(initial.tertiary.endpoint) }
    var e3Model by remember(initial) { mutableStateOf(initial.tertiary.model) }
    var e3Key by remember(initial) { mutableStateOf(initial.tertiary.apiKey) }
    var e3Testing by remember { mutableStateOf(false) }
    var e3TestResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    fun launchEngineTest(
        slotName: String,
        endpoint: String,
        model: String,
        apiKey: String,
        setTesting: (Boolean) -> Unit,
        setResult: (Pair<Boolean, String>?) -> Unit
    ) {
        scope.launch {
            setTesting(true)
            setResult(null)
            val candidate = AiEngineConfig(
                name = slotName,
                endpoint = endpoint.trim(),
                model = model.trim(),
                apiKey = apiKey.trim()
            )
            val outcome = LinkAiSummarizer.testEngine(candidate)
            outcome.fold(
                onSuccess = { info -> setResult(true to info) },
                onFailure = { err -> setResult(false to (err.message ?: "Échec du test")) }
            )
            setTesting(false)
        }
    }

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
                    onEndpointChange = {
                        e1Endpoint = it
                        e1TestResult = null
                    },
                    model = e1Model,
                    onModelChange = {
                        e1Model = it
                        e1TestResult = null
                    },
                    apiKey = e1Key,
                    onApiKeyChange = {
                        e1Key = it
                        e1TestResult = null
                    },
                    isTesting = e1Testing,
                    testResult = e1TestResult,
                    onTestClick = {
                        launchEngineTest(
                            slotName = "Moteur 1",
                            endpoint = e1Endpoint,
                            model = e1Model,
                            apiKey = e1Key,
                            setTesting = { e1Testing = it },
                            setResult = { e1TestResult = it }
                        )
                    }
                )

                EngineEditorCard(
                    title = "Moteur IA 2 (Secours 1)",
                    endpoint = e2Endpoint,
                    onEndpointChange = {
                        e2Endpoint = it
                        e2TestResult = null
                    },
                    model = e2Model,
                    onModelChange = {
                        e2Model = it
                        e2TestResult = null
                    },
                    apiKey = e2Key,
                    onApiKeyChange = {
                        e2Key = it
                        e2TestResult = null
                    },
                    isTesting = e2Testing,
                    testResult = e2TestResult,
                    onTestClick = {
                        launchEngineTest(
                            slotName = "Moteur 2",
                            endpoint = e2Endpoint,
                            model = e2Model,
                            apiKey = e2Key,
                            setTesting = { e2Testing = it },
                            setResult = { e2TestResult = it }
                        )
                    }
                )

                EngineEditorCard(
                    title = "Moteur IA 3 (Secours 2)",
                    endpoint = e3Endpoint,
                    onEndpointChange = {
                        e3Endpoint = it
                        e3TestResult = null
                    },
                    model = e3Model,
                    onModelChange = {
                        e3Model = it
                        e3TestResult = null
                    },
                    apiKey = e3Key,
                    onApiKeyChange = {
                        e3Key = it
                        e3TestResult = null
                    },
                    isTesting = e3Testing,
                    testResult = e3TestResult,
                    onTestClick = {
                        launchEngineTest(
                            slotName = "Moteur 3",
                            endpoint = e3Endpoint,
                            model = e3Model,
                            apiKey = e3Key,
                            setTesting = { e3Testing = it },
                            setResult = { e3TestResult = it }
                        )
                    }
                )

                AppSettingsBackupCard(
                    currentBundleProvider = {
                        val currentCfg = configRepository.loadConfig()
                        AppSettingsBundle(
                            instanceUrl = currentCfg.baseUrl,
                            shaarliToken = currentCfg.apiSecret,
                            aiEngine = e1Endpoint.trim(),
                            aiVersion = e1Model.trim(),
                            aiToken = e1Key.trim(),
                            defaultPrivateLinks = currentCfg.defaultPrivateLinks,
                            cacheAllMode = currentCfg.cacheAllMode,
                            autoDateTagEnabled = currentCfg.autoDateTagEnabled,
                            autoDateTagPattern = currentCfg.autoDateTagPattern,
                            appLanguage = currentCfg.appLanguage
                        )
                    },
                    onApplyImportedBundle = { imported ->
                        val currentCfg = configRepository.loadConfig()
                        configRepository.saveConfig(
                            currentCfg.copy(
                                baseUrl = imported.instanceUrl.ifBlank { currentCfg.baseUrl },
                                apiSecret = imported.shaarliToken.ifBlank { currentCfg.apiSecret },
                                defaultPrivateLinks = imported.defaultPrivateLinks,
                                cacheAllMode = imported.cacheAllMode,
                                autoDateTagEnabled = imported.autoDateTagEnabled,
                                autoDateTagPattern = imported.autoDateTagPattern.ifBlank { currentCfg.autoDateTagPattern },
                                appLanguage = imported.appLanguage.ifBlank { currentCfg.appLanguage }
                            )
                        )
                        if (imported.aiEngine.isNotBlank()) {
                            e1Endpoint = imported.aiEngine
                            e1TestResult = null
                        }
                        if (imported.aiVersion.isNotBlank()) {
                            e1Model = imported.aiVersion
                            e1TestResult = null
                        }
                        if (imported.aiToken.isNotBlank()) {
                            e1Key = imported.aiToken
                            e1TestResult = null
                        }
                        LinkAiSummarizer.saveConfig(
                            context = context,
                            state = AiSummaryConfigState(
                                primary = AiEngineConfig("Moteur 1", e1Endpoint, e1Model, e1Key),
                                secondary = AiEngineConfig("Moteur 2", e2Endpoint, e2Model, e2Key),
                                tertiary = AiEngineConfig("Moteur 3", e3Endpoint, e3Model, e3Key)
                            )
                        )
                        onImported()
                    }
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
    onApiKeyChange: (String) -> Unit,
    isTesting: Boolean,
    testResult: Pair<Boolean, String>?,
    onTestClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(10.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedButton(
                    onClick = onTestClick,
                    enabled = !isTesting && endpoint.isNotBlank() && model.isNotBlank()
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Text("Tester")
                    }
                }
            }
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
            testResult?.let { (ok, message) ->
                Text(
                    text = if (ok) "OK : $message" else "Erreur : $message",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
            }
        }
    }
}