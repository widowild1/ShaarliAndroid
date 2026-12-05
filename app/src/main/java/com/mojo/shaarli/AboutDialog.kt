package com.mojo.shaarli

import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

data class AppVersionInfo(
    val versionName: String,
    val versionCode: Long
)

fun getInstalledAppVersion(context: Context): AppVersionInfo {
    return try {
        val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                android.content.pm.PackageManager.PackageInfoFlags.of(0L)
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

@Composable
fun AboutDialog(
    shaarliVersion: String?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val appVersion = getInstalledAppVersion(context)
    val appLabel = context.applicationInfo.loadLabel(context.packageManager).toString()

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
                InfoRow(
                    label = "Version de Shaarli",
                    value = shaarliVersion?.takeIf { it.isNotBlank() } ?: "Non détectée"
                )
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