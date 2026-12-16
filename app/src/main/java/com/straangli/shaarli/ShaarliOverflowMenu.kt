package com.straangli.shaarli

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.runtime.LaunchedEffect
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
    onOpenDaily: () -> Unit = {},
    onOpenTags: (() -> Unit)? = null,
    onOpenSyncDialog: (() -> Unit)? = null,
    onOpenDebug: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    var debugEnabled by remember { mutableStateOf(ShaarliDiagLog.enabled) }
    var fileLogEnabled by remember {
        ShaarliLocalLogFile.init(context)
        mutableStateOf(ShaarliLocalLogFile.isEnabled)
    }

    LaunchedEffect(context) {
        ShaarliLocalLogFile.init(context)
        fileLogEnabled = ShaarliLocalLogFile.isEnabled
    }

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
            if (onOpenSyncDialog != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_sync_options)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Sync,
                            contentDescription = null
                        )
                    },
                    onClick = {
                        expanded = false
                        onOpenSyncDialog()
                    }
                )
            }

            if (onOpenTags != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.links_manage_tags_cd)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Label,
                            contentDescription = null
                        )
                    },
                    onClick = {
                        expanded = false
                        onOpenTags()
                    }
                )
            }

            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_daily)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Article,
                        contentDescription = null
                    )
                },
                onClick = {
                    expanded = false
                    onOpenDaily()
                }
            )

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

            if (onOpenDebug != null) {
                DropdownMenuItem(
                    text = { Text("Debug") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.BugReport,
                            contentDescription = null
                        )
                    },
                    onClick = {
                        expanded = false
                        onOpenDebug()
                    }
                )
            }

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

            DropdownMenuItem(
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.menu_local_log_file))
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = fileLogEnabled,
                            onCheckedChange = null
                        )
                    }
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Description,
                        contentDescription = null
                    )
                },
                onClick = {
                    val nextValue = !fileLogEnabled
                    fileLogEnabled = nextValue
                    ShaarliLocalLogFile.setEnabled(context, nextValue)
                }
            )

            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_share_log_file)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = null
                    )
                },
                onClick = {
                    expanded = false
                    ShaarliLocalLogFile.shareLogFile(
                        context = context,
                        chooserTitle = context.getString(R.string.share_log_file_chooser)
                    )
                }
            )

            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_clear_log_file)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.DeleteSweep,
                        contentDescription = null
                    )
                },
                onClick = {
                    expanded = false
                    ShaarliLocalLogFile.clearLogFile(context)
                }
            )
        }
    }
}