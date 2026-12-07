package com.straangli.shaarli

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.data.ClientBookmarkCache

@Composable
fun AboutDialog(
    baseUrl: String,
    apiSecret: String,
    appVersionName: String = BuildConfig.VERSION_NAME,
    appVersionCode: Int = BuildConfig.VERSION_CODE,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val cache = remember(context) { ClientBookmarkCache(context) }
    val cachedVersion = remember { cache.loadInstanceInfo()?.version?.ifBlank { null } }

    var remoteVersion by remember { mutableStateOf(cachedVersion) }
    var isLoading by remember { mutableStateOf(cachedVersion == null) }
    var versionError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(baseUrl, apiSecret) {
        if (baseUrl.isBlank() || apiSecret.isBlank()) {
            isLoading = false
            return@LaunchedEffect
        }
        if (remoteVersion == null) {
            isLoading = true
        }
        versionError = null

        val client = ShaarliInfoApiClient(baseUrl = baseUrl, apiSecret = apiSecret)
        client.fetchShaarliVersion()
            .onSuccess { fetched ->
                remoteVersion = fetched
                versionError = null
                val currentInfo = cache.loadInstanceInfo()
                cache.saveInstanceInfo(
                    ShaarliInstanceInfo(
                        title = currentInfo?.title.orEmpty(),
                        version = fetched,
                        globalCounter = currentInfo?.globalCounter,
                        privateCounter = currentInfo?.privateCounter,
                        timezone = currentInfo?.timezone
                    )
                )
            }
            .onFailure { err ->
                if (remoteVersion.isNullOrBlank()) {
                    versionError = err.message ?: "Erreur réseau"
                }
            }
        isLoading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("À propos — Shaarli") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Version de l'application")
                    Text("$appVersionName ($appVersionCode)", fontWeight = FontWeight.Medium)
                }

                HorizontalDivider()

                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Version de Shaarli")
                    when {
                        !remoteVersion.isNullOrBlank() -> {
                            Text(remoteVersion.orEmpty(), fontWeight = FontWeight.Medium)
                        }
                        isLoading -> {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        }
                        else -> {
                            Text(
                                text = versionError ?: "Inconnue",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                HorizontalDivider()

                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Développeur")
                    Text("widowild", fontWeight = FontWeight.Medium)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Fermer")
            }
        }
    )
}