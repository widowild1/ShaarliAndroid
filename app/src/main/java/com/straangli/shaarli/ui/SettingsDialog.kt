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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.data.ShaarliConfig

private data class LanguageOption(
    val tag: String,
    val label: String
)

private val LANGUAGE_OPTIONS = listOf(
    LanguageOption(tag = ShaarliConfig.DEFAULT_APP_LANGUAGE, label = "Système"),
    LanguageOption(tag = "fr", label = "Français"),
    LanguageOption(tag = "en", label = "English")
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
        title = { Text("Configuration Shaarli") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("URL de l'instance") },
                    placeholder = { Text("https://shaarli.example.org") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiSecret,
                    onValueChange = { apiSecret = it },
                    label = { Text("Clé secrète API") },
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
                                contentDescription = "Afficher ou masquer la clé API"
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
                        text = "Langue de l'application",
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
                                label = { Text(option.label) }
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
                        text = "Nouveaux liens privés par défaut",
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
                Text("Enregistrer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annuler")
            }
        }
    )
}