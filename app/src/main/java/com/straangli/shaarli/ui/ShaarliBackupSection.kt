package com.straangli.shaarli.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.straangli.shaarli.data.ShaarliConfig
import java.nio.charset.StandardCharsets

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShaarliBackupSection(
    config: ShaarliConfig,
    modifier: Modifier = Modifier,
    viewModel: ShaarliBackupViewModel = viewModel(),
    isRefreshingRecent: Boolean = false,
    onRefreshRecentLinks: (() -> Unit)? = null,
    onRefreshAfterImport: () -> Unit = {}
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()
    var pendingExportContent by remember { mutableStateOf<String?>(null) }
    val isAnyOperationRunning = state.isBusy || isRefreshingRecent

    val createJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        val content = pendingExportContent
        pendingExportContent = null
        if (uri != null && content != null) {
            if (!writeTextToUri(context, uri, content)) {
                viewModel.setErrorMessage("Impossible d'écrire le fichier d'export JSON.")
            }
        }
    }

    val createHtmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/html")
    ) { uri: Uri? ->
        val content = pendingExportContent
        pendingExportContent = null
        if (uri != null && content != null) {
            if (!writeTextToUri(context, uri, content)) {
                viewModel.setErrorMessage("Impossible d'écrire le fichier d'export HTML.")
            }
        }
    }

    val createRssLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/rss+xml")
    ) { uri: Uri? ->
        val content = pendingExportContent
        pendingExportContent = null
        if (uri != null && content != null) {
            if (!writeTextToUri(context, uri, content)) {
                viewModel.setErrorMessage("Impossible d'écrire le fichier d'export RSS.")
            }
        }
    }

    val openJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val text = readTextFromUri(context, uri)
            if (text != null) {
                viewModel.importJson(config, text, onImported = onRefreshAfterImport)
            } else {
                viewModel.setErrorMessage("Impossible de lire le fichier JSON sélectionné.")
            }
        }
    }

    val openHtmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val text = readTextFromUri(context, uri)
            if (text != null) {
                viewModel.importHtml(config, text, onImported = onRefreshAfterImport)
            } else {
                viewModel.setErrorMessage("Impossible de lire le fichier HTML sélectionné.")
            }
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Sauvegarde et restauration",
                style = MaterialTheme.typography.titleMedium
            )

            if (onRefreshRecentLinks != null) {
                Button(
                    enabled = !isAnyOperationRunning,
                    onClick = onRefreshRecentLinks,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (isRefreshingRecent) {
                            "Rafraîchissement des dernières entrées…"
                        } else {
                            "Rafraîchir les dernières entrées"
                        }
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    enabled = !isAnyOperationRunning,
                    onClick = {
                        viewModel.exportJson(config) { json ->
                            pendingExportContent = json
                            createJsonLauncher.launch("shaarli-backup.json")
                        }
                    }
                ) {
                    Text("Export JSON")
                }

                OutlinedButton(
                    enabled = !isAnyOperationRunning,
                    onClick = {
                        viewModel.exportHtml(config) { html ->
                            pendingExportContent = html
                            createHtmlLauncher.launch("shaarli-bookmarks.html")
                        }
                    }
                ) {
                    Text("Export HTML")
                }

                OutlinedButton(
                    enabled = !isAnyOperationRunning,
                    onClick = {
                        viewModel.exportRss(config) { rss ->
                            pendingExportContent = rss
                            createRssLauncher.launch("shaarli-feed.rss")
                        }
                    }
                ) {
                    Text("Export RSS")
                }

                OutlinedButton(
                    enabled = !isAnyOperationRunning,
                    onClick = {
                        openJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    }
                ) {
                    Text("Import JSON")
                }

                OutlinedButton(
                    enabled = !isAnyOperationRunning,
                    onClick = {
                        openHtmlLauncher.launch(arrayOf("text/html", "*/*"))
                    }
                ) {
                    Text("Import HTML")
                }
            }

            if (isRefreshingRecent) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = "Récupération rapide des dernières entrées depuis l'instance…",
                    style = MaterialTheme.typography.bodySmall
                )
            } else if (state.isBusy) {
                val total = state.totalLinksCount
                if (total != null && total > 0) {
                    val progress = (state.fetchedLinksCount.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Récupération : ${state.fetchedLinksCount} / $total liens (page ${state.currentPage})",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = if (state.fetchedLinksCount > 0) {
                            "Récupération : ${state.fetchedLinksCount} lien(s) (page ${state.currentPage})"
                        } else {
                            "Opération en cours…"
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            state.statusMessage?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun writeTextToUri(context: Context, uri: Uri, content: String): Boolean {
    return runCatching {
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.bufferedWriter(StandardCharsets.UTF_8).use { writer ->
                writer.write(content)
                writer.flush()
            }
            true
        } ?: false
    }.getOrDefault(false)
}

private fun readTextFromUri(context: Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            input.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
        }
    }.getOrNull()
}