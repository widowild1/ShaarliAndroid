package com.straangli.shaarli.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.R
import com.straangli.shaarli.data.ShaarliConfig

@Composable
fun ShaarliBackupSection(
    config: ShaarliConfig,
    viewModel: ShaarliBackupViewModel,
    onRefreshLinks: () -> Unit = {}
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()
    var pendingExportContent by remember { mutableStateOf<String?>(null) }

    val createJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        val content = pendingExportContent
        pendingExportContent = null
        if (uri != null && content != null) {
            if (!writeTextToUri(context, uri, content)) {
                viewModel.setErrorMessage("Impossible d'écrire le fichier d'export.")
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
                viewModel.setErrorMessage("Impossible d'écrire le fichier d'export.")
            }
        }
    }

    val openJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val jsonText = readTextFromUri(context, uri)
            viewModel.importJson(config, jsonText, onImported = onRefreshLinks)
        }
    }

    val openHtmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val htmlText = readTextFromUri(context, uri)
            viewModel.importHtml(config, htmlText, onImported = onRefreshLinks)
        }
    }

    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = !state.isBusy,
                onClick = {
                    viewModel.exportJson(config) { json ->
                        pendingExportContent = json
                        createJsonLauncher.launch("shaarli-export.json")
                    }
                }
            ) {
                Text(stringResource(R.string.backup_export_json))
            }

            OutlinedButton(
                enabled = !state.isBusy,
                onClick = {
                    viewModel.exportHtml(config) { html ->
                        pendingExportContent = html
                        createHtmlLauncher.launch("shaarli-bookmarks.html")
                    }
                }
            ) {
                Text(stringResource(R.string.backup_export_html))
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                enabled = !state.isBusy,
                onClick = {
                    openJsonLauncher.launch(arrayOf("application/json", "text/plain", "text/*"))
                }
            ) {
                Text(stringResource(R.string.backup_import_json))
            }

            OutlinedButton(
                enabled = !state.isBusy,
                onClick = {
                    openHtmlLauncher.launch(arrayOf("text/html", "application/xhtml+xml", "text/plain", "text/*"))
                }
            ) {
                Text(stringResource(R.string.backup_import_html))
            }
        }

        if (state.isBusy) {
            val total = state.totalLinksCount
            val progressText = when {
                state.fetchedLinksCount > 0 && total != null && total > 0 ->
                    "Récupération : ${state.fetchedLinksCount} / $total lien(s) (page ${state.currentPage})..."
                state.fetchedLinksCount > 0 ->
                    "Récupération : ${state.fetchedLinksCount} lien(s) (page ${state.currentPage})..."
                else ->
                    "Récupération des liens..."
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                CircularProgressIndicator()
                Text(
                    text = progressText,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        state.statusMessage?.let { msg ->
            Text(text = msg)
        }
    }
}

private fun writeTextToUri(context: Context, uri: Uri, content: String): Boolean {
    return runCatching {
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
            out.flush()
            true
        } ?: false
    }.getOrDefault(false)
}

private fun readTextFromUri(context: Context, uri: Uri): String {
    return context.contentResolver.openInputStream(uri)?.use { input ->
        input.bufferedReader(Charsets.UTF_8).readText()
    }.orEmpty()
}
