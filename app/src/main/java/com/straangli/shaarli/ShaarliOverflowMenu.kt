package com.straangli.shaarli

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource

@Composable
fun ShaarliOverflowMenu(
    onOpenTags: () -> Unit,
    onOpenActivity: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenAiConfig: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = stringResource(R.string.links_overflow_cd)
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.links_menu_tags)) },
                onClick = {
                    expanded = false
                    onOpenTags()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.links_menu_activity)) },
                onClick = {
                    expanded = false
                    onOpenActivity()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.links_menu_backup)) },
                onClick = {
                    expanded = false
                    onOpenBackup()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.links_menu_ai_summary)) },
                onClick = {
                    expanded = false
                    onOpenAiConfig()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.links_menu_settings)) },
                onClick = {
                    expanded = false
                    onOpenSettings()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.links_menu_about)) },
                onClick = {
                    expanded = false
                    onOpenAbout()
                }
            )
        }
    }
}