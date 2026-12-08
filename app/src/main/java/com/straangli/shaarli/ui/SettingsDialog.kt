package com.straangli.shaarli.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.R
import com.straangli.shaarli.data.ShaarliConfig

private data class LanguageOption(
    val tag: String,
    val labelResId: Int
)

private val LANGUAGE_OPTIONS = listOf(
    LanguageOption(tag = ShaarliConfig.DEFAULT_APP_LANGUAGE, labelResId = R.string.language_system),
    LanguageOption(tag = "fr", labelResId = R.string.language_fr),
    LanguageOption(tag = "en", labelResId = R.string.language_en)
)

@Composable
fun SettingsDialog(
    currentConfig: ShaarliConfig,
    onDismiss: () -> Unit,
    onSave: (ShaarliConfig) -> Unit
) {
    var baseUrl by remember(currentConfig) { mutableStateOf(currentConfig.baseUrl) }
    var apiSecret by remember(currentConfig) { mutableStateOf(currentConfig.apiSecret) }
    var defaultPrivateLinks by remember(currentConfig) {
        mutableStateOf<Boolean>(currentConfig.defaultPrivateLinks)
    }
    var appLanguage by remember(currentConfig) {
        mutableStateOf(currentConfig.appLanguage.ifBlank { ShaarliConfig.DEFAULT_APP_LANGUAGE })
    }
    var showSecret by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_dialog_title)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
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
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.settings_language_label),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        LANGUAGE_OPTIONS.forEach { option ->
                            FilterChip(
                                selected = appLanguage.equals(option.tag, ignoreCase = true),
                                onClick = { appLanguage = option.tag },
                                label = { Text(stringResource(option.labelResId)) }
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { defaultPrivateLinks = !defaultPrivateLinks }
                        .padding(vertical = 4.dp)
                ) {
                    Checkbox(
                        checked = defaultPrivateLinks,
                        onCheckedChange = { defaultPrivateLinks = it }
                    )
                    Text(
                        text = stringResource(R.string.settings_default_private_links),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        currentConfig.copy(
                            baseUrl = baseUrl.trim(),
                            apiSecret = apiSecret.trim(),
                            defaultPrivateLinks = defaultPrivateLinks,
                            appLanguage = appLanguage.trim().ifEmpty { ShaarliConfig.DEFAULT_APP_LANGUAGE }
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