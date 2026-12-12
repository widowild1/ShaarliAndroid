package com.straangli.shaarli.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.AppBrandLogo
import com.straangli.shaarli.R
import com.straangli.shaarli.data.ShaarliConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun resolveConfiguredDateTag(pattern: String): String {
    val cleanPattern = pattern.trim().removePrefix("#").ifEmpty { ShaarliConfig.DEFAULT_AUTO_DATE_TAG_PATTERN }
    val formatted = runCatching {
        SimpleDateFormat(cleanPattern, Locale.US).format(Date()).trim().removePrefix("#")
    }.getOrElse {
        SimpleDateFormat(ShaarliConfig.DEFAULT_AUTO_DATE_TAG_PATTERN, Locale.US).format(Date())
    }
    return formatted.ifEmpty {
        SimpleDateFormat(ShaarliConfig.DEFAULT_AUTO_DATE_TAG_PATTERN, Locale.US).format(Date())
    }
}

@Composable
fun CreateLinkScreen(
    config: ShaarliConfig,
    viewModel: CreateLinkViewModel,
    onLinkCreated: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsState()
    val availableTags = rememberShaarliTags(config)

    LaunchedEffect(config.autoDateTagEnabled, config.autoDateTagPattern) {
        if (!config.autoDateTagEnabled) return@LaunchedEffect
        val dateTag = resolveConfiguredDateTag(config.autoDateTagPattern)
        val existingTokens = state.tagsText
            .split(',', ';', ' ')
            .map { it.trim().removePrefix("#") }
            .filter { it.isNotEmpty() }
        if (existingTokens.none { it.equals(dateTag, ignoreCase = true) }) {
            val updatedText = if (state.tagsText.isBlank()) {
                dateTag
            } else {
                "${state.tagsText.trimEnd()} $dateTag"
            }
            viewModel.onTagsChange(updatedText)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            AppBrandLogo(size = 28.dp)
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }

        OutlinedTextField(
            value = state.url,
            onValueChange = viewModel::onUrlChange,
            label = { Text(stringResource(R.string.create_link_url_optional_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = state.title,
            onValueChange = viewModel::onTitleChange,
            label = { Text(stringResource(R.string.create_link_title_optional_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = state.description,
            onValueChange = viewModel::onDescriptionChange,
            label = { Text(stringResource(R.string.create_link_description_label)) },
            minLines = 3,
            modifier = Modifier.fillMaxWidth()
        )

        TagPredictionField(
            tagsText = state.tagsText,
            onTagsTextChange = viewModel::onTagsChange,
            availableTags = availableTags,
            modifier = Modifier.fillMaxWidth()
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = state.isPrivate,
                onCheckedChange = viewModel::onPrivateChange
            )
            Text(stringResource(R.string.create_link_private_label))
        }

        state.errorMessage?.let { msg ->
            Text(
                text = msg,
                color = MaterialTheme.colorScheme.error
            )
        }

        Button(
            enabled = state.canSubmit,
            onClick = { viewModel.submitLink(config = config, onCreated = onLinkCreated) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                if (state.isSubmitting) {
                    stringResource(R.string.action_saving)
                } else {
                    stringResource(R.string.action_save)
                }
            )
        }
    }
}