package com.straangli.shaarli

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.data.ClientBookmarkCache
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private object AboutDiagHistory {
    private const val MAX_LINES = 250
    private val entries = ArrayDeque<String>(MAX_LINES)
    private val lock = Any()

    fun record(message: String) {
        val stamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        synchronized(lock) {
            if (entries.size >= MAX_LINES) {
                entries.removeFirst()
            }
            entries.addLast("$stamp $message")
        }
    }

    fun exportText(): String {
        val snapshot = synchronized(lock) { entries.toList() }
        return if (snapshot.isEmpty()) {
            "Aucun log diagnostique enregistré dans cette session."
        } else {
            snapshot.joinToString("\n")
        }
    }
}

@Composable
fun AppBrandLogo(
    modifier: Modifier = Modifier,
    size: Dp = 32.dp
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Image(
            painter = painterResource(id = R.drawable.shaarli_logo),
            contentDescription = stringResource(R.string.app_name),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
fun AboutDialog(
    baseUrl: String,
    apiSecret: String,
    appVersionName: String = "",
    appVersionCode: Int = 0,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val cache = remember(context) { ClientBookmarkCache(context) }
    val cachedVersion = remember { cache.loadInstanceInfo()?.version?.ifBlank { null } }

    var remoteVersion by remember { mutableStateOf(cachedVersion) }
    var isLoading by remember { mutableStateOf(cachedVersion == null) }
    var versionError by remember { mutableStateOf<String?>(null) }
    var diagCopied by remember { mutableStateOf(false) }

    val versionLabel = remember(context, appVersionName, appVersionCode) {
        val pkgInfo = runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }.getOrNull()
        val resolvedName = appVersionName.ifBlank { pkgInfo?.versionName.orEmpty() }
        val resolvedCode = if (appVersionCode != 0) {
            appVersionCode.toLong()
        } else {
            pkgInfo?.longVersionCode ?: 0L
        }
        if (resolvedCode > 0L) "$resolvedName ($resolvedCode)" else resolvedName
    }

    LaunchedEffect(baseUrl, apiSecret) {
        AboutDiagHistory.record("ABOUT_OPEN version=$versionLabel instance=${baseUrl.ifBlank { "none" }}")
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
                AboutDiagHistory.record("SHAARLI_VERSION_OK version=$fetched")
                val currentInfo = cache.loadInstanceInfo()
                cache.saveInstanceInfo(
                    ShaarliInstanceInfo(
                        title = currentInfo?.title.orEmpty(),
                        version = fetched,
                        globalCounter = currentInfo?.globalCounter,
                        privateCounter = currentInfo?.privateCounter,
                        timezone = currentInfo?.timezone,
                        settings = currentInfo?.settings ?: ShaarliInstanceSettings()
                    )
                )
            }
            .onFailure { err ->
                val errMsg = err.message ?: "Erreur réseau"
                AboutDiagHistory.record("SHAARLI_VERSION_ERR err=$errMsg")
                if (remoteVersion.isNullOrBlank()) {
                    versionError = errMsg
                }
            }
        isLoading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                AppBrandLogo(size = 44.dp)
                Text(stringResource(R.string.about_dialog_title_shaarli))
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.about_app_version_label))
                    Text(versionLabel, fontWeight = FontWeight.Medium)
                }

                HorizontalDivider()

                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.about_shaarli_version_label))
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
                                text = versionError ?: stringResource(R.string.about_version_unknown_cap),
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
                    Text(stringResource(R.string.about_developer_label))
                    Text(
                        text = stringResource(R.string.about_developer_name),
                        fontWeight = FontWeight.Medium
                    )
                }

                HorizontalDivider()

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = {
                            val dump = AboutDiagHistory.exportText()
                            clipboardManager.setText(AnnotatedString(dump))
                            diagCopied = true
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (diagCopied) "Logs copiés" else "Copier logs")
                    }

                    OutlinedButton(
                        onClick = {
                            val dump = AboutDiagHistory.exportText()
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "ShaarliAndroid - Diagnostic")
                                putExtra(Intent.EXTRA_TEXT, dump)
                            }
                            context.startActivity(
                                Intent.createChooser(sendIntent, "Partager les logs").apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Partager logs")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}