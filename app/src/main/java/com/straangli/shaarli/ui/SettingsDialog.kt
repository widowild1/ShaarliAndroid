package com.straangli.shaarli.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.R
import com.straangli.shaarli.data.ShaarliConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ThumbnailPrefs {
    private const val PREFS_NAME = "shaarli_thumbnail_prefs"
    private const val KEY_WIFI_ONLY = "wifi_only_thumbnails"
    private const val KEY_HIDE_THUMBNAILS = "hide_thumbnails"

    fun isHidden(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_HIDE_THUMBNAILS, false)

    fun setHidden(context: Context, hidden: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_HIDE_THUMBNAILS, hidden)
            .apply()
    }

    fun isWifiOnly(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_WIFI_ONLY, false)

    fun setWifiOnly(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_WIFI_ONLY, enabled)
            .apply()
    }
}

private fun previewDateTag(pattern: String): String {
    val cleanPattern = pattern.trim().removePrefix("#").ifEmpty { ShaarliConfig.DEFAULT_AUTO_DATE_TAG_PATTERN }
    return runCatching {
        SimpleDateFormat(cleanPattern, Locale.US).format(Date())
    }.getOrDefault("Format invalide")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsDialog(
    currentConfig: ShaarliConfig,
    onDismiss: () -> Unit,
    onSave: (ShaarliConfig) -> Unit
) {
    val context = LocalContext.current
    val initialAiConfig = remember(context) { LinkAiSummarizer.loadConfig(context) }

    var baseUrl by remember(currentConfig) { mutableStateOf(currentConfig.baseUrl) }
    var apiSecret by remember(currentConfig) { mutableStateOf(currentConfig.apiSecret) }
    var defaultPrivateLinks by remember(currentConfig) { mutableStateOf(currentConfig.defaultPrivateLinks) }
    var cacheAllMode by remember(currentConfig) { mutableStateOf(currentConfig.cacheAllMode) }
    var wifiOnlyThumbnails by remember(context) { mutableStateOf(ThumbnailPrefs.isWifiOnly(context)) }
    var autoDateTagEnabled by remember(currentConfig) { mutableStateOf(currentConfig.autoDateTagEnabled) }
    var autoDateTagPattern by remember(currentConfig) { mutableStateOf(currentConfig.autoDateTagPattern) }
    var hiddenTagEnabled by remember(currentConfig) { mutableStateOf(currentConfig.hiddenTagEnabled) }
    var hiddenTagName by remember(currentConfig) { mutableStateOf(currentConfig.hiddenTagName) }
    var appLanguage by remember(currentConfig) { mutableStateOf(currentConfig.appLanguage) }
    var aiEngine by remember(initialAiConfig) { mutableStateOf(initialAiConfig.primary.endpoint) }
    var aiVersion by remember(initialAiConfig) { mutableStateOf(initialAiConfig.primary.model) }
    var aiToken by remember(initialAiConfig) { mutableStateOf(initialAiConfig.primary.apiKey) }
    var showSecret by remember { mutableStateOf(false) }

    val languageOptions = listOf(
        "system" to stringResource(R.string.language_system),
        "fr" to stringResource(R.string.language_fr),
        "en" to stringResource(R.string.language_en)
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_dialog_title)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text(stringResource(R.string.settings_instance_url_label)) },
                    placeholder = { Text(stringResource(R.string.settings_instance_url_placeholder)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiSecret,
                    onValueChange = { apiSecret = it },
                    label = { Text(stringResource(R.string.settings_api_secret_label)) },
                    singleLine = true,
                    visualTransformation = if (showSecret) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { showSecret = !showSecret }) {
                            Icon(
                                imageVector = if (showSecret) {
                                    Icons.Default.VisibilityOff
                                } else {
                                    Icons.Default.Visibility
                                },
                                contentDescription = stringResource(R.string.settings_toggle_secret_cd)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { defaultPrivateLinks = !defaultPrivateLinks }
                ) {
                    Checkbox(
                        checked = defaultPrivateLinks,
                        onCheckedChange = { defaultPrivateLinks = it }
                    )
                    Text(
                        text = stringResource(R.string.settings_default_private_links),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { autoDateTagEnabled = !autoDateTagEnabled }
                    ) {
                        Checkbox(
                            checked = autoDateTagEnabled,
                            onCheckedChange = { autoDateTagEnabled = it }
                        )
                        Text(
                            text = stringResource(R.string.settings_auto_date_tag),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    if (autoDateTagEnabled) {
                        OutlinedTextField(
                            value = autoDateTagPattern,
                            onValueChange = { autoDateTagPattern = it },
                            label = { Text(stringResource(R.string.settings_auto_date_tag_pattern_label)) },
                            placeholder = { Text(ShaarliConfig.DEFAULT_AUTO_DATE_TAG_PATTERN) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp)
                        )
                        Text(
                            text = stringResource(
                                R.string.settings_auto_date_tag_preview,
                                previewDateTag(autoDateTagPattern)
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { hiddenTagEnabled = !hiddenTagEnabled }
                    ) {
                        Checkbox(
                            checked = hiddenTagEnabled,
                            onCheckedChange = { hiddenTagEnabled = it }
                        )
                        Text(
                            text = "Masquer les liens avec un tag spécifique",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    if (hiddenTagEnabled) {
                        OutlinedTextField(
                            value = hiddenTagName,
                            onValueChange = { hiddenTagName = it.removePrefix("#") },
                            label = { Text("Tag à masquer") },
                            placeholder = { Text("ex. archive, brouillon") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { cacheAllMode = !cacheAllMode }
                        .padding(vertical = 4.dp)
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_cache_all_mode),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = stringResource(R.string.settings_cache_all_mode_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = cacheAllMode,
                        onCheckedChange = { cacheAllMode = it }
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { wifiOnlyThumbnails = !wifiOnlyThumbnails }
                        .padding(vertical = 4.dp)
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    ) {
                        Text(
                            text = "Vignettes sur Wi-Fi uniquement",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "Évite le téléchargement réseau des vignettes en données mobiles.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = wifiOnlyThumbnails,
                        onCheckedChange = { wifiOnlyThumbnails = it }
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.settings_language_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        languageOptions.forEach { (tag, label) ->
                            FilterChip(
                                selected = appLanguage.equals(tag, ignoreCase = true),
                                onClick = { appLanguage = tag },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                AppSettingsBackupCard(
                    currentBundleProvider = {
                        val latestAi = LinkAiSummarizer.loadConfig(context)
                        AppSettingsBundle(
                            instanceUrl = baseUrl.trim(),
                            shaarliToken = apiSecret.trim(),
                            aiEngine = aiEngine.trim().ifEmpty { latestAi.primary.endpoint },
                            aiVersion = aiVersion.trim().ifEmpty { latestAi.primary.model },
                            aiToken = aiToken.trim().ifEmpty { latestAi.primary.apiKey },
                            defaultPrivateLinks = defaultPrivateLinks,
                            cacheAllMode = cacheAllMode,
                            autoDateTagEnabled = autoDateTagEnabled,
                            autoDateTagPattern = autoDateTagPattern.trim()
                                .removePrefix("#")
                                .ifEmpty { ShaarliConfig.DEFAULT_AUTO_DATE_TAG_PATTERN },
                            hiddenTagEnabled = hiddenTagEnabled,
                            hiddenTagName = hiddenTagName.trim().removePrefix("#"),
                            appLanguage = appLanguage.trim().ifEmpty { ShaarliConfig.DEFAULT_APP_LANGUAGE }
                        )
                    },
                    onApplyImportedBundle = { imported ->
                        if (imported.instanceUrl.isNotBlank()) baseUrl = imported.instanceUrl
                        if (imported.shaarliTokenPresent) apiSecret = imported.shaarliToken
                        defaultPrivateLinks = imported.defaultPrivateLinks
                        cacheAllMode = imported.cacheAllMode
                        autoDateTagEnabled = imported.autoDateTagEnabled
                        autoDateTagPattern = imported.autoDateTagPattern.trim()
                            .removePrefix("#")
                            .ifEmpty { ShaarliConfig.DEFAULT_AUTO_DATE_TAG_PATTERN }
                        hiddenTagEnabled = imported.hiddenTagEnabled
                        hiddenTagName = imported.hiddenTagName.trim().removePrefix("#")
                        appLanguage = imported.appLanguage.trim().ifEmpty { ShaarliConfig.DEFAULT_APP_LANGUAGE }

                        val currentAi = LinkAiSummarizer.loadConfig(context)
                        aiEngine = imported.aiEngine.ifBlank { currentAi.primary.endpoint }
                        aiVersion = imported.aiVersion.ifBlank { currentAi.primary.model }
                        if (imported.aiTokenPresent) aiToken = imported.aiToken
                    }
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    ThumbnailPrefs.setWifiOnly(context, wifiOnlyThumbnails)
                    val currentAi = LinkAiSummarizer.loadConfig(context)
                    if (aiEngine.isNotBlank() || aiVersion.isNotBlank() || aiToken.isNotBlank()) {
                        LinkAiSummarizer.saveConfig(
                            context = context,
                            state = currentAi.copy(
                                primary = currentAi.primary.copy(
                                    endpoint = aiEngine.trim().ifEmpty { currentAi.primary.endpoint },
                                    model = aiVersion.trim().ifEmpty { currentAi.primary.model },
                                    apiKey = aiToken.trim()
                                )
                            )
                        )
                    }
                    onSave(
                        ShaarliConfig(
                            baseUrl = baseUrl.trim(),
                            apiSecret = apiSecret.trim(),
                            defaultPrivateLinks = defaultPrivateLinks,
                            appLanguage = appLanguage.trim().ifEmpty { ShaarliConfig.DEFAULT_APP_LANGUAGE },
                            cacheAllMode = cacheAllMode,
                            autoDateTagEnabled = autoDateTagEnabled,
                            autoDateTagPattern = autoDateTagPattern.trim()
                                .removePrefix("#")
                                .ifEmpty { ShaarliConfig.DEFAULT_AUTO_DATE_TAG_PATTERN },
                            hiddenTagEnabled = hiddenTagEnabled,
                            hiddenTagName = hiddenTagName.trim().removePrefix("#")
                        )
                    )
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