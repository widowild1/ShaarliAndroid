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
import androidx.compose.material3.Checkbox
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
import java.net.URI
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
    val hiddenTagEnabled: Boolean = false,
    val hiddenTagName: String = "",
    val appLanguage: String = "system",
    /*
     * Ces indicateurs permettent de distinguer un secret absent d'un secret
     * explicitement vidé lors d'un import. Les valeurs par défaut conservent
     * le comportement des appelants qui construisent un bundle manuellement.
     */
    val shaarliTokenPresent: Boolean = true,
    val aiTokenPresent: Boolean = true
)

object AppSettingsBackupManager {
    private const val FORMAT_NAME = "shaarli_android_app_settings"
    private const val FORMAT_VERSION = 3
    private const val DEFAULT_DATE_PATTERN = "yyyyMMdd"

    private data class OptionalString(val present: Boolean, val value: String)

    private data class CurrentSections(
        val instance: JSONObject,
        val ai: JSONObject,
        val preferences: JSONObject
    )

    private fun JSONObject?.optionalString(vararg keys: String): OptionalString {
        if (this == null) return OptionalString(false, "")
        for (key in keys) {
            if (has(key)) {
                val value = get(key)
                if (value == JSONObject.NULL) return OptionalString(true, "")
                if (value !is String) {
                    throw IllegalArgumentException("Le champ '$key' doit être une chaîne")
                }
                return OptionalString(true, value.trim())
            }
        }
        return OptionalString(false, "")
    }

    private fun firstOptionalString(vararg candidates: OptionalString): OptionalString =
        candidates.firstOrNull { it.present } ?: OptionalString(false, "")

    private fun JSONObject?.optNonBlankString(key: String): String? {
        if (this == null || !has(key)) return null
        val value = get(key)
        if (value == JSONObject.NULL || value !is String) {
            throw IllegalArgumentException("Le champ '$key' doit être une chaîne")
        }
        return value.trim().takeIf { it.isNotEmpty() }
    }

    private fun firstNonBlank(vararg candidates: String?): String =
        candidates.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()

    private fun JSONObject?.optBooleanAny(vararg keys: String, default: Boolean = false): Boolean {
        if (this == null) return default
        for (key in keys) {
            if (has(key)) {
                val value = get(key)
                if (value !is Boolean) {
                    throw IllegalArgumentException("Le champ '$key' doit être un booléen")
                }
                return value
            }
        }
        return default
    }

    private fun JSONObject.objectField(key: String): JSONObject? {
        if (!has(key)) return null
        return getJSONObject(key)
    }

    private fun readVersion(root: JSONObject): Int? {
        if (!root.has("version")) return null
        val value = root.get("version")
        val version = when (value) {
            is Number -> {
                val longValue = value.toLong()
                if (
                    value.toDouble() != longValue.toDouble() ||
                    longValue !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()
                ) {
                    throw IllegalArgumentException("Version de sauvegarde invalide")
                }
                longValue.toInt()
            }
            is String -> value.trim().toIntOrNull()
                ?: throw IllegalArgumentException("Version de sauvegarde invalide")
            else -> throw IllegalArgumentException("Version de sauvegarde invalide")
        }
        if (version !in 1..FORMAT_VERSION) {
            throw IllegalArgumentException("Version de sauvegarde non prise en charge : $version")
        }
        return version
    }

    private fun validateFormat(root: JSONObject): Int? {
        val hasFormat = root.has("format")
        if (hasFormat) {
            val format = root.get("format")
            if (format !is String || format != FORMAT_NAME) {
                throw IllegalArgumentException("Format de sauvegarde non reconnu")
            }
        }
        val version = readVersion(root)
        if (hasFormat && version == null) {
            throw IllegalArgumentException("Version de sauvegarde manquante")
        }

        // Les toutes premières sauvegardes étaient des objets plats sans
        // métadonnées de format. On les reconnaît par leurs champs historiques.
        val legacyKeys = arrayOf(
            "instanceUrl", "baseUrl", "shaarliToken", "apiSecret",
            "aiEngine", "aiVersion", "aiToken", "defaultPrivateLinks",
            "cacheAllMode", "autoDateTagEnabled", "autoDateTagPattern",
            "hiddenTagEnabled", "hiddenTagName", "appLanguage"
        )
        if (!hasFormat && (root.has("version") || legacyKeys.none { root.has(it) })) {
            throw IllegalArgumentException("Format de sauvegarde non reconnu")
        }
        return version
    }

    private fun requiredString(
        section: JSONObject,
        sectionName: String,
        key: String,
        allowBlank: Boolean = true
    ): String {
        if (!section.has(key)) {
            throw IllegalArgumentException("Champ '$sectionName.$key' requis")
        }
        val value = section.get(key)
        if (value !is String) {
            throw IllegalArgumentException("Le champ '$sectionName.$key' doit être une chaîne")
        }
        val trimmed = value.trim()
        if (!allowBlank && trimmed.isEmpty()) {
            throw IllegalArgumentException("Le champ '$sectionName.$key' ne peut pas être vide")
        }
        return trimmed
    }

    private fun requiredBoolean(section: JSONObject, sectionName: String, key: String): Boolean {
        if (!section.has(key)) {
            throw IllegalArgumentException("Champ '$sectionName.$key' requis")
        }
        val value = section.get(key)
        if (value !is Boolean) {
            throw IllegalArgumentException("Le champ '$sectionName.$key' doit être un booléen")
        }
        return value
    }

    private fun validateCurrentFormat(root: JSONObject): CurrentSections {
        val instance = root.objectField("instance")
            ?: throw IllegalArgumentException("Section 'instance' requise")
        val ai = root.objectField("ai")
            ?: throw IllegalArgumentException("Section 'ai' requise")
        val preferences = root.objectField("preferences")
            ?: throw IllegalArgumentException("Section 'preferences' requise")

        requiredString(instance, "instance", "url")
        requiredString(ai, "ai", "engine")
        requiredString(ai, "ai", "version")
        requiredBoolean(preferences, "preferences", "default_private_links")
        requiredBoolean(preferences, "preferences", "cache_all_mode")
        requiredBoolean(preferences, "preferences", "auto_date_tag_enabled")
        requiredString(
            preferences,
            "preferences",
            "auto_date_tag_pattern",
            allowBlank = false
        )
        requiredBoolean(preferences, "preferences", "hidden_tag_enabled")
        requiredString(preferences, "preferences", "hidden_tag_name")
        requiredString(preferences, "preferences", "app_language", allowBlank = false)

        return CurrentSections(instance, ai, preferences)
    }

    private fun validateHttpUrl(
        rawUrl: String,
        fieldName: String,
        allowMissingScheme: Boolean = false
    ): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        val url = if (allowMissingScheme && !trimmed.contains("://")) {
            // Les tout anciens exports plats pouvaient contenir un hostname
            // sans schéma. On le normalise, mais pas une chaîne arbitraire.
            val hostCandidate = trimmed.substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')
            val recognizableHost = hostCandidate.contains('.') ||
                hostCandidate.startsWith("localhost", ignoreCase = true) ||
                hostCandidate.startsWith("[")
            if (!recognizableHost) {
                throw IllegalArgumentException("URL HTTP(S) invalide pour $fieldName")
            }
            "https://$trimmed"
        } else {
            trimmed
        }
        val uri = try {
            URI(url)
        } catch (error: Exception) {
            throw IllegalArgumentException("URL invalide pour $fieldName", error)
        }
        if (uri.scheme?.lowercase() !in setOf("http", "https") || uri.host.isNullOrBlank()) {
            throw IllegalArgumentException("URL HTTP(S) invalide pour $fieldName")
        }
        if (uri.userInfo != null || uri.port > 65535) {
            throw IllegalArgumentException("URL invalide pour $fieldName")
        }
        return url
    }

    private fun validateDatePattern(rawPattern: String): String {
        val pattern = rawPattern.trim().removePrefix("#").ifEmpty { DEFAULT_DATE_PATTERN }
        try {
            SimpleDateFormat(pattern, Locale.US)
        } catch (error: IllegalArgumentException) {
            throw IllegalArgumentException("Format de date invalide", error)
        }
        return pattern
    }

    private fun validateHiddenTag(rawName: String, enabled: Boolean): String {
        val name = rawName.trim().removePrefix("#")
        if (enabled && name.isBlank()) {
            throw IllegalArgumentException("Le nom du tag masqué est requis lorsqu'il est activé")
        }
        return name
    }

    fun defaultFileName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        return "shaarli-settings-$stamp.json"
    }

    /**
     * Exporte les paramètres. Les secrets sont omis par défaut ; [includeSecrets]
     * doit être explicitement activé pour les écrire en clair dans le JSON.
     */
    fun exportJson(bundle: AppSettingsBundle, includeSecrets: Boolean = false): String {
        val instanceUrl = validateHttpUrl(bundle.instanceUrl, "instanceUrl", allowMissingScheme = true)
        val aiEngine = validateHttpUrl(bundle.aiEngine, "aiEngine")
        val datePattern = validateDatePattern(bundle.autoDateTagPattern)
        val hiddenTagName = validateHiddenTag(bundle.hiddenTagName, bundle.hiddenTagEnabled)

        val root = JSONObject()
        root.put("format", FORMAT_NAME)
        root.put("version", FORMAT_VERSION)
        root.put("exported_at", System.currentTimeMillis())
        root.put("secrets_included", includeSecrets)

        val instanceObj = JSONObject()
        instanceObj.put("url", instanceUrl)
        if (includeSecrets) instanceObj.put("token", bundle.shaarliToken.trim())
        root.put("instance", instanceObj)

        val aiObj = JSONObject()
        aiObj.put("engine", aiEngine)
        aiObj.put("version", bundle.aiVersion.trim())
        if (includeSecrets) aiObj.put("token", bundle.aiToken.trim())
        root.put("ai", aiObj)

        val prefsObj = JSONObject()
        prefsObj.put("default_private_links", bundle.defaultPrivateLinks)
        prefsObj.put("cache_all_mode", bundle.cacheAllMode)
        prefsObj.put("auto_date_tag_enabled", bundle.autoDateTagEnabled)
        prefsObj.put("auto_date_tag_pattern", datePattern)
        prefsObj.put("hidden_tag_enabled", bundle.hiddenTagEnabled)
        prefsObj.put("hidden_tag_name", hiddenTagName)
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
            val formatVersion = validateFormat(root)
            val currentSections = if (formatVersion == FORMAT_VERSION) {
                validateCurrentFormat(root)
            } else {
                null
            }
            val instanceObj = currentSections?.instance ?: root.objectField("instance")
            val aiObj = currentSections?.ai ?: root.objectField("ai")
            val prefsObj = currentSections?.preferences ?: root.objectField("preferences")

            val instanceUrl = validateHttpUrl(
                currentSections?.instance?.getString("url")?.trim()
                    ?: firstNonBlank(
                        instanceObj.optNonBlankString("url"),
                        root.optNonBlankString("instanceUrl"),
                        root.optNonBlankString("baseUrl")
                    ),
                "instanceUrl",
                allowMissingScheme = true
            )

            val shaarliTokenValue = if (currentSections != null) {
                currentSections.instance.optionalString("token")
            } else {
                firstOptionalString(
                    instanceObj.optionalString("token"),
                    root.optionalString("shaarliToken"),
                    root.optionalString("apiSecret")
                )
            }

            val aiEngine = validateHttpUrl(
                currentSections?.ai?.getString("engine")?.trim()
                    ?: firstNonBlank(
                        aiObj.optNonBlankString("engine"),
                        aiObj.optNonBlankString("provider"),
                        root.optNonBlankString("aiEngine")
                    ),
                "aiEngine"
            )

            val aiVersion = currentSections?.ai?.getString("version")?.trim()
                ?: firstNonBlank(
                    aiObj.optNonBlankString("version"),
                    aiObj.optNonBlankString("model"),
                    root.optNonBlankString("aiVersion")
                )

            val aiTokenValue = if (currentSections != null) {
                currentSections.ai.optionalString("token")
            } else {
                firstOptionalString(
                    aiObj.optionalString("token"),
                    aiObj.optionalString("apiKey"),
                    root.optionalString("aiToken")
                )
            }

            val defaultPrivateLinks = if (currentSections != null) {
                currentSections.preferences.getBoolean("default_private_links")
            } else {
                prefsObj.optBooleanAny(
                    "default_private_links",
                    default = root.optBooleanAny("defaultPrivateLinks", default = false)
                )
            }
            val cacheAllMode = if (currentSections != null) {
                currentSections.preferences.getBoolean("cache_all_mode")
            } else {
                prefsObj.optBooleanAny(
                    "cache_all_mode",
                    default = root.optBooleanAny("cacheAllMode", default = false)
                )
            }
            val autoDateTagEnabled = if (currentSections != null) {
                currentSections.preferences.getBoolean("auto_date_tag_enabled")
            } else {
                prefsObj.optBooleanAny(
                    "auto_date_tag_enabled",
                    default = root.optBooleanAny("autoDateTagEnabled", default = false)
                )
            }
            val autoDateTagPattern = validateDatePattern(
                currentSections?.preferences?.getString("auto_date_tag_pattern")?.trim()
                    ?: firstNonBlank(
                        prefsObj.optNonBlankString("auto_date_tag_pattern"),
                        root.optNonBlankString("autoDateTagPattern"),
                        DEFAULT_DATE_PATTERN
                    )
            )

            val hiddenTagEnabled = if (currentSections != null) {
                currentSections.preferences.getBoolean("hidden_tag_enabled")
            } else {
                prefsObj.optBooleanAny(
                    "hidden_tag_enabled",
                    default = root.optBooleanAny("hiddenTagEnabled", default = false)
                )
            }
            val hiddenTagName = validateHiddenTag(
                currentSections?.preferences?.getString("hidden_tag_name")?.trim()
                    ?: firstNonBlank(
                        prefsObj.optNonBlankString("hidden_tag_name"),
                        root.optNonBlankString("hiddenTagName")
                    ),
                hiddenTagEnabled
            )

            val appLanguage = currentSections?.preferences?.getString("app_language")?.trim()
                ?: firstNonBlank(
                    prefsObj.optNonBlankString("app_language"),
                    root.optNonBlankString("appLanguage"),
                    "system"
                )

            AppSettingsBundle(
                instanceUrl = instanceUrl,
                shaarliToken = shaarliTokenValue.value,
                aiEngine = aiEngine,
                aiVersion = aiVersion,
                aiToken = aiTokenValue.value,
                defaultPrivateLinks = defaultPrivateLinks,
                cacheAllMode = cacheAllMode,
                autoDateTagEnabled = autoDateTagEnabled,
                autoDateTagPattern = autoDateTagPattern,
                hiddenTagEnabled = hiddenTagEnabled,
                hiddenTagName = hiddenTagName,
                appLanguage = appLanguage,
                shaarliTokenPresent = shaarliTokenValue.present,
                aiTokenPresent = aiTokenValue.present
            )
        }
    }

    fun buildPreviewSummary(bundle: AppSettingsBundle): String {
        val urlPart = bundle.instanceUrl.ifBlank { "URL non définie" }
        val tokenPart = when {
            !bundle.shaarliTokenPresent -> "token Shaarli non inclus"
            bundle.shaarliToken.isBlank() -> "token Shaarli effacé"
            else -> "token Shaarli présent"
        }
        val aiEnginePart = bundle.aiEngine.ifBlank { "moteur IA non défini" }
        val aiVersionPart = bundle.aiVersion.ifBlank { "version non définie" }
        val aiTokenPart = when {
            !bundle.aiTokenPresent -> "clé IA non incluse"
            bundle.aiToken.isBlank() -> "clé IA effacée"
            else -> "clé IA présente"
        }
        val hiddenPart = if (bundle.hiddenTagEnabled && bundle.hiddenTagName.isNotBlank()) {
            "tag masqué #${bundle.hiddenTagName}"
        } else {
            "tag masqué inactif"
        }
        return "$urlPart ($tokenPart) • IA : $aiEnginePart / $aiVersionPart ($aiTokenPart) • $hiddenPart"
    }

    suspend fun writeBundleToUri(
        context: Context,
        uri: Uri,
        bundle: AppSettingsBundle,
        includeSecrets: Boolean = false
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val json = exportJson(bundle, includeSecrets = includeSecrets)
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
    var includeSecrets by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bundle = currentBundleProvider()
            AppSettingsBackupManager.writeBundleToUri(
                context = context,
                uri = uri,
                bundle = bundle,
                includeSecrets = includeSecrets
            ).onSuccess { bytesWritten ->
                isError = false
                previewMessage = null
                statusMessage = if (includeSecrets) {
                    "Sauvegarde avec secrets exportée ($bytesWritten octets)"
                } else {
                    "Sauvegarde sans secrets exportée ($bytesWritten octets)"
                }
            }.onFailure { err ->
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
                text = "L'export exclut les tokens par défaut. Les anciens fichiers avec tokens restent importables.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Checkbox(
                    checked = includeSecrets,
                    onCheckedChange = { includeSecrets = it }
                )
                Text(
                    text = "Inclure les tokens dans l'export",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
            }
            if (includeSecrets) {
                Text(
                    text = "Attention : les tokens Shaarli et IA seront écrits en clair dans le fichier exporté.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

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
