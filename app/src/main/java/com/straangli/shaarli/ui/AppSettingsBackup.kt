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
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AppSettingsBundle(
    val instanceUrl: String = "",
    val shaarliToken: String = "",
    val aiEngine: String = "",
    val aiVersion: String = "",
    val aiToken: String = "",
    val defaultPrivateLinks: Boolean = false,
    val cacheAllMode: Boolean = false,
    val autoDateTagEnabled: Boolean = false,
    val autoDateTagPattern: String = "yyyyMMdd",
    val appLanguage: String = "system"
)

object AppSettingsBackupManager {
    private const val FORMAT_NAME = "shaarli_android_app_settings"
    private const val FORMAT_VERSION = 1

    fun defaultFileName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        return "shaarli-settings-$stamp.json"
    }

    fun exportJson(bundle: AppSettingsBundle): String {
        val root = JSONObject()
        root.put("format", FORMAT_NAME)
        root.put("version", FORMAT_VERSION)
        root.put("exported_at", System.currentTimeMillis())

        val instanceObj = JSONObject()
        instanceObj.put("url", bundle.instanceUrl.trim())
        instanceObj.put("token", bundle.shaarliToken.trim())
        root.put("instance", instanceObj)

        val aiObj = JSONObject()
        aiObj.put("engine", bundle.aiEngine.trim())
        aiObj.put("version", bundle.aiVersion.trim())
        aiObj.put("token", bundle.aiToken.trim())
        root.put("ai", aiObj)

        val prefsObj = JSONObject()
        prefsObj.put("default_private_links", bundle.defaultPrivateLinks)
        prefsObj.put("cache_all_mode", bundle.cacheAllMode)
        prefsObj.put("auto_date_tag_enabled", bundle.autoDateTagEnabled)
        prefsObj.put("auto_date_tag_pattern", bundle.autoDateTagPattern.trim().ifEmpty { "yyyyMMdd" })
        prefsObj.put("app_language", bundle.appLanguage.trim().ifEmpty { "system" })
        root.put("preferences", prefsObj)

        return root.toString(2)
    }

    fun importJson(rawText: String): Result<AppSettingsBundle> {
        val clean = rawText.trim()
        if (clean.isEmpty()) {
            return Result.failure(IllegalArgumentException("Fichier de sauvegarde vide"))
        }

        return runCatching {
            val root = JSONObject(clean)
            val instanceObj = root.optJSONObject("instance")
            val aiObj = root.optJSONObject("ai")
            val prefsObj = root.optJSONObject("preferences")

            val instanceUrl = (
                instanceObj?.optString("url")
                    ?: root.optString("instanceUrl")
                    ?: root.optString("baseUrl")
                ).orEmpty().trim()

            val shaarliToken = (
                instanceObj?.optString("token")
                    ?: root.optString("shaarliToken")
                    ?: root.optString("apiSecret")
                ).orEmpty().trim()

            val aiEngine = (
                aiObj?.optString("engine")
                    ?: aiObj?.optString("provider")
                    ?: root.optString("aiEngine")
                ).orEmpty().trim()

            val aiVersion = (
                aiObj?.optString("version")
                    ?: aiObj?.optString("model")
                    ?: root.optString("aiVersion")
                ).orEmpty().trim()

            val aiToken = (
                aiObj?.optString("token")
                    ?: aiObj?.optString("apiKey")
                    ?: root.optString("aiToken")
                ).orEmpty().trim()

            val defaultPrivateLinks = prefsObj?.optBoolean("default_private_links", false)
                ?: root.optBoolean("defaultPrivateLinks", false)
            val cacheAllMode = prefsObj?.optBoolean("cache_all_mode", false)
                ?: root.optBoolean("cacheAllMode", false)
            val autoDateTagEnabled = prefsObj?.optBoolean("auto_date_tag_enabled", false)
                ?: root.optBoolean("autoDateTagEnabled", false)
            val autoDateTagPattern = (
                prefsObj?.optString("auto_date_tag_pattern")
                    ?: root.optString("autoDateTagPattern")
                    ?: "yyyyMMdd"
                ).trim().ifEmpty { "yyyyMMdd" }
            val appLanguage = (
                prefsObj?.optString("app_language")
                    ?: root.optString("appLanguage")
                    ?: "system"
                ).trim().ifEmpty { "system" }

            AppSettingsBundle(
                instanceUrl = instanceUrl,
                shaarliToken = shaarliToken,
                aiEngine = aiEngine,
                aiVersion = aiVersion,
                aiToken = aiToken,
                defaultPrivateLinks = defaultPrivateLinks,
                cacheAllMode = cacheAllMode,
                autoDateTagEnabled = autoDateTagEnabled,
                autoDateTagPattern = autoDateTagPattern,
                appLanguage = appLanguage
            )
        }
    }

    fun buildPreviewSummary(bundle: AppSettingsBundle): String {
        val urlPart = bundle.instanceUrl.ifBlank { "URL non définie" }
        val tokenPart = if (bundle.shaarliToken.isNotBlank()) "token Shaarli présent" else "sans token Shaarli"
        val aiEnginePart = bundle.aiEngine.ifBlank { "moteur IA non défini" }
        val aiVersionPart = bundle.aiVersion.ifBlank { "version non définie" }
        val aiTokenPart = if (bundle.aiToken.isNotBlank()) "clé IA présente" else "sans clé IA"
        return "$urlPart ($tokenPart) • IA : $aiEnginePart / $aiVersionPart ($aiTokenPart)"
    }

    suspend fun writeBundleToUri(
        context: Context,
        uri: Uri,
        bundle: AppSettingsBundle
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val json = exportJson(bundle)
            val bytes = json.toByteArray(Charsets.UTF_8)
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: throw IllegalStateException("Impossible d'ouvrir le fichier de destination")
            bytes.size
        }
    }

    suspend fun readBundleFromUri(
        context: Context,
        uri: Uri
    ): Result<AppSettingsBundle> = withContext(Dispatchers.IO) {
        runCatching {
            val text = context.contentResolver.openInputStream(uri)?.use { input ->
                input.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } ?: throw IllegalStateException("Impossible de lire le fichier sélectionné")
            importJson(text).getOrThrow()
        }
    }
}

@Composable
fun AppSettingsBackupCard(
    currentBundleProvider: () -> AppSettingsBundle,
    onApplyImportedBundle: (AppSettingsBundle) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var previewMessage by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bundle = currentBundleProvider()
            AppSettingsBackupManager.writeBundleToUri(context, uri, bundle)
                .onSuccess { bytesWritten ->
                    isError = false
                    previewMessage = null
                    statusMessage = "Sauvegarde exportée ($bytesWritten octets)"
                }
                .onFailure { err ->
                    isError = true
                    statusMessage = err.message ?: "Échec de l'exportation"
                }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            AppSettingsBackupManager.readBundleFromUri(context, uri)
                .onSuccess { imported ->
                    onApplyImportedBundle(imported)
                    isError = false
                    previewMessage = "Aperçu : ${AppSettingsBackupManager.buildPreviewSummary(imported)}"
                    statusMessage = "Paramètres appliqués depuis le fichier"
                }
                .onFailure { err ->
                    isError = true
                    previewMessage = null
                    statusMessage = err.message ?: "Échec de l'importation"
                }
        }
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Text(
                text = "Sauvegarde et restauration des paramètres",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Exporte ou importe l'URL de l'instance, le token Shaarli et la configuration IA (moteur, version, token).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = { exportLauncher.launch(AppSettingsBackupManager.defaultFileName()) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        modifier = Modifier
                            .size(18.dp)
                            .padding(end = 4.dp)
                    )
                    Text(
                        text = "Exporter",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("application/json", "text/*", "*/*")) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.UploadFile,
                        contentDescription = null,
                        modifier = Modifier
                            .size(18.dp)
                            .padding(end = 4.dp)
                    )
                    Text(
                        text = "Importer",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            previewMessage?.let { preview ->
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            statusMessage?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}