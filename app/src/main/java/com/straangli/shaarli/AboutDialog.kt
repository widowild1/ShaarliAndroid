package com.straangli.shaarli

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

data class AppVersionInfo(
    val versionName: String,
    val versionCode: Long
)

fun getInstalledAppVersion(context: Context): AppVersionInfo {
    return try {
        val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0L)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }

        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode.toLong()
        }

        AppVersionInfo(
            versionName = packageInfo.versionName ?: "inconnue",
            versionCode = versionCode
        )
    } catch (_: Exception) {
        AppVersionInfo(versionName = "inconnue", versionCode = 0L)
    }
}

private fun extractShaarliVersionFromJson(rawBody: String): String {
    val json = JSONObject(rawBody)
    val dataObj = json.optJSONObject("data")
    val settingsObj = dataObj?.optJSONObject("settings") ?: json.optJSONObject("settings")

    val candidates = listOfNotNull(
        json.optString("version").takeIf { it.isNotBlank() },
        json.optString("shaarli_version").takeIf { it.isNotBlank() },
        dataObj?.optString("version")?.takeIf { it.isNotBlank() },
        dataObj?.optString("shaarli_version")?.takeIf { it.isNotBlank() },
        settingsObj?.optString("version")?.takeIf { it.isNotBlank() },
        settingsObj?.optString("shaarli_version")?.takeIf { it.isNotBlank() }
    )

    val detected = candidates.firstOrNull()?.trim().orEmpty()
    if (detected.isNotEmpty()) {
        return detected
    }

    val instanceTitle = settingsObj?.optString("title")?.takeIf { it.isNotBlank() }
        ?: dataObj?.optString("title")?.takeIf { it.isNotBlank() }
        ?: json.optString("title")?.takeIf { it.isNotBlank() }

    return instanceTitle?.trim()?.let { "Instance ($it)" }
        ?: error("Champ version absent de la réponse API")
}

suspend fun fetchShaarliVersion(
    baseUrl: String,
    apiSecret: String
): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
        val cleanBase = baseUrl.trim().trimEnd('/')
        require(cleanBase.isNotEmpty()) { "URL Shaarli manquante" }
        require(apiSecret.isNotBlank()) { "Clé secrète API manquante" }

        val endpoint = URL("$cleanBase/api/v1/info")

        ShaarliJwtGate.runWithSingle401Retry(
            apiSecret = apiSecret,
            sendOnce = { jwt ->
                val connection = (endpoint.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    setRequestProperty("Authorization", "Bearer $jwt")
                    setRequestProperty("Accept", "application/json")
                }

                try {
                    val code = connection.responseCode
                    val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                    val body = stream?.let { input ->
                        BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { it.readText() }
                    }.orEmpty()
                    code to body
                } finally {
                    connection.disconnect()
                }
            },
            onSuccessBody = { body ->
                extractShaarliVersionFromJson(body)
            }
        )
    }
}

@Composable
fun AboutDialog(
    baseUrl: String = "",
    apiSecret: String = "",
    initialShaarliVersion: String? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val appVersion = remember(context) { getInstalledAppVersion(context) }
    val appLabel = remember(context) {
        context.applicationInfo.loadLabel(context.packageManager).toString()
    }

    var shaarliVersion by remember(initialShaarliVersion) {
        mutableStateOf(initialShaarliVersion?.takeIf { it.isNotBlank() })
    }
    var isLoadingVersion by remember { mutableStateOf(false) }
    var versionError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(baseUrl, apiSecret) {
        if (baseUrl.isNotBlank() && apiSecret.isNotBlank()) {
            isLoadingVersion = true
            versionError = null
            fetchShaarliVersion(baseUrl, apiSecret)
                .onSuccess { detectedVersion ->
                    shaarliVersion = detectedVersion
                    versionError = null
                }
                .onFailure { err ->
                    versionError = err.message ?: "Indisponible"
                }
            isLoadingVersion = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("À propos — $appLabel") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                InfoRow(
                    label = "Version de l'application",
                    value = "${appVersion.versionName} (${appVersion.versionCode})"
                )
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Version de Shaarli",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    when {
                        isLoadingVersion -> CircularProgressIndicator(modifier = Modifier.size(18.dp))
                        shaarliVersion != null -> Text(
                            text = shaarliVersion.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        else -> Text(
                            text = versionError ?: "Non détectée",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (versionError != null) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
                HorizontalDivider()
                InfoRow(
                    label = "Développeur",
                    value = "widowild"
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Fermer")
            }
        }
    )
}

@Composable
private fun InfoRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}