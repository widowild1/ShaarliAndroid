package com.straangli.shaarli

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

@Composable
fun ShaarliOverflowMenu(
    onOpenSettings: () -> Unit,
    onOpenActivity: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenImportExport: () -> Unit,
    onOpenAiConfig: () -> Unit = {},
    onSyncThumbnails: (() -> Unit)? = null,
    onForceFullSync: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    var debugEnabled by remember { mutableStateOf(ShaarliDiagLog.enabled) }

    Box(modifier = modifier) {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.links_overflow_cd)
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            if (onSyncThumbnails != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_sync_thumbnails)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Image,
                            contentDescription = null
                        )
                    },
                    onClick = {
                        expanded = false
                        onSyncThumbnails()
                    }
                )
            }

            if (onForceFullSync != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_force_full_sync)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Sync,
                            contentDescription = null
                        )
                    },
                    onClick = {
                        expanded = false
                        onForceFullSync()
                    }
                )
            }

            DropdownMenuItem(
                text = { Text(stringResource(R.string.links_menu_settings)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = null
                    )
                },
                onClick = {
                    expanded = false
                    onOpenSettings()
                }
            )

            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_activity_instance)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = null
                    )
                },
                onClick = {
                    expanded = false
                    onOpenActivity()
                }
            )

            DropdownMenuItem(
                text = { Text(stringResource(R.string.links_menu_backup)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.SwapVert,
                        contentDescription = null
                    )
                },
                onClick = {
                    expanded = false
                    onOpenImportExport()
                }
            )

            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_ai_summary_api)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null
                    )
                },
                onClick = {
                    expanded = false
                    onOpenAiConfig()
                }
            )

            DropdownMenuItem(
                text = { Text(stringResource(R.string.links_menu_about)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null
                    )
                },
                onClick = {
                    expanded = false
                    onOpenAbout()
                }
            )

            HorizontalDivider()

            DropdownMenuItem(
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.menu_debug_logs))
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = debugEnabled,
                            onCheckedChange = null
                        )
                    }
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.BugReport,
                        contentDescription = null
                    )
                },
                onClick = {
                    val nextValue = !debugEnabled
                    debugEnabled = nextValue
                    ShaarliDiagLog.setEnabled(context, nextValue)
                }
            )
        }
    }
}