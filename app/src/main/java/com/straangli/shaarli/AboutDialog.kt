package com.straangli.shaarli

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

@Composable
fun AboutDialog(
    baseUrl: String,
    apiSecret: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var versionText by remember(baseUrl, apiSecret) {
        mutableStateOf<String?>(null)
    }
    var isLoadingVersion by remember(baseUrl, apiSecret) {
        mutableStateOf(true)
    }

    LaunchedEffect(baseUrl, apiSecret) {
        isLoadingVersion = true
        if (baseUrl.isBlank()) {
            versionText = null
            isLoadingVersion = false
            return@LaunchedEffect
        }
        val infoClient = ShaarliInfoApiClient(baseUrl = baseUrl, apiSecret = apiSecret)
        infoClient.fetchShaarliVersion()
            .onSuccess { fetchedVersion: String ->
                versionText = fetchedVersion.takeIf { it.isNotBlank() }
            }
            .onFailure { _: Throwable ->
                versionText = null
            }
        isLoadingVersion = false
    }

    val versionLabel = when {
        isLoadingVersion -> stringResource(R.string.about_version_loading)
        !versionText.isNullOrBlank() -> context.getString(R.string.about_version_value, versionText)
        else -> stringResource(R.string.about_version_unavailable)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.about_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium
                )
                if (baseUrl.isNotBlank()) {
                    Text(
                        text = context.getString(R.string.about_instance_label, baseUrl),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Text(
                    text = versionLabel,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}
