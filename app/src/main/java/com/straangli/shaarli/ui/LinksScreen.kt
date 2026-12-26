package com.straangli.shaarli.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.straangli.shaarli.AppBrandLogo
import com.straangli.shaarli.LinkVisibility
import com.straangli.shaarli.R
import com.straangli.shaarli.ShaarliDiagLog
import com.straangli.shaarli.ShaarliOverflowMenu
import com.straangli.shaarli.ShaarliTagItem
import com.straangli.shaarli.data.ShaarliLink
import com.straangli.shaarli.data.linkFavoriteKeys
import com.straangli.shaarli.data.linkIdentityBase
import java.net.IDN
import java.net.URI
import java.text.DateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class QuickMediaFilter {
    NONE,
    YOUTUBE,
    WITH_THUMBNAIL,
    PENDING_SYNC,
    FAVORITES
}

private enum class ListingDensity {
    COMPACT,
    COMFORTABLE,
    GRID
}

private enum class LinksSortOrder {
    DEFAULT,
    TITLE_ASC,
    WITH_DESC_FIRST
}

internal fun isHiddenTagName(
    tagName: String,
    hiddenTagEnabled: Boolean,
    hiddenTagName: String
): Boolean {
    if (!hiddenTagEnabled) return false
    val hidden = hiddenTagName.trim().removePrefix("#")
    return hidden.isNotEmpty() &&
        tagName.trim().removePrefix("#").equals(hidden, ignoreCase = true)
}

internal fun filterHiddenTagLinks(
    source: List<ShaarliLink>,
    hiddenTagEnabled: Boolean,
    hiddenTagName: String
): List<ShaarliLink> {
    if (!hiddenTagEnabled) return source
    val cleanHiddenTag = hiddenTagName.trim().removePrefix("#").lowercase()
    if (cleanHiddenTag.isEmpty()) return source
    return source.filterNot { item ->
        item.tags.any { tag -> isHiddenTagName(tag, true, cleanHiddenTag) }
    }
}

internal fun parseListingDate(raw: String): LocalDate? {
    val clean = raw.trim()
    if (clean.isEmpty()) return null
    runCatching { LocalDate.parse(clean.take(10)) }.getOrNull()?.let { return it }
    val compactDate = clean.take(8)
    if (compactDate.length == 8 && compactDate.all { it.isDigit() }) {
        return runCatching {
            LocalDate.parse(compactDate, DateTimeFormatter.BASIC_ISO_DATE)
        }.getOrNull()
    }
    return null
}

internal fun parseListingFilterDate(raw: String): LocalDate? {
    val clean = raw.trim()
    return when {
        Regex("""\d{4}-\d{2}-\d{2}""").matches(clean) ->
            runCatching { LocalDate.parse(clean, DateTimeFormatter.ISO_LOCAL_DATE) }.getOrNull()
        Regex("""\d{8}""").matches(clean) ->
            runCatching { LocalDate.parse(clean, DateTimeFormatter.BASIC_ISO_DATE) }.getOrNull()
        else -> null
    }
}

internal fun isListingDateFilterValid(raw: String): Boolean =
    raw.isBlank() || parseListingFilterDate(raw) != null

internal fun listingLinkDate(link: ShaarliLink): LocalDate? =
    parseListingDate(link.updated) ?: parseListingDate(link.created)

private fun listingDomain(raw: String): String {
    val clean = raw.trim()
    if (clean.isEmpty()) return ""
    val candidate = if (clean.contains("://")) clean else "https://$clean"
    val uriHost = runCatching { URI(candidate).host.orEmpty() }.getOrDefault("")
    val authorityHost = clean.substringAfter("://", clean)
        .substringBefore('/')
        .substringAfterLast('@')
        .substringBefore(':')
    val rawHost = uriHost.ifEmpty { authorityHost }
    return runCatching {
        IDN.toASCII(rawHost)
            .lowercase()
            .removePrefix("www.")
            .trimEnd('.')
    }.getOrDefault(rawHost.lowercase().removePrefix("www.").trimEnd('.'))
}

internal fun linkMatchesAdvancedFilters(
    link: ShaarliLink,
    domain: String,
    dateFrom: LocalDate?,
    dateTo: LocalDate?
): Boolean {
    val cleanDomain = listingDomain(domain)
    val host = listingDomain(link.url)
    val matchesDomain = cleanDomain.isEmpty() ||
        host == cleanDomain ||
        host.endsWith(".$cleanDomain")
    val linkDate = listingLinkDate(link)
    val matchesFrom = dateFrom == null || (linkDate != null && !linkDate.isBefore(dateFrom))
    val matchesTo = dateTo == null || (linkDate != null && !linkDate.isAfter(dateTo))
    return matchesDomain && matchesFrom && matchesTo
}

private fun listingSelectionBase(item: ShaarliLink): String =
    if (item.localId.isNotBlank()) "local-id:${item.localId}" else linkIdentityBase(item)

internal fun listingSelectionKey(item: ShaarliLink, occurrence: Int = 0): String =
    "${listingSelectionBase(item)}:$occurrence"

internal fun listingSelectionKeys(items: List<ShaarliLink>): List<String> {
    val occurrences = mutableMapOf<String, Int>()
    return items.map { item ->
        val base = listingSelectionBase(item)
        val occurrence = occurrences[base] ?: 0
        occurrences[base] = occurrence + 1
        listingSelectionKey(item, occurrence)
    }
}

internal fun isPendingListingLink(
    item: ShaarliLink,
    pendingSyncIds: Set<Int>,
    pendingSyncUrls: Set<String>
): Boolean = item.id <= 0 ||
    item.id in pendingSyncIds ||
    (item.url.isNotBlank() && item.url.trim() in pendingSyncUrls)

private fun parseSyncRatio(progressText: String?): Float? {
    if (progressText.isNullOrBlank()) return null
    val match = Regex("""(\d+)\s*/\s*(\d+)""").find(progressText) ?: return null
    val current = match.groupValues[1].toFloatOrNull() ?: return null
    val total = match.groupValues[2].toFloatOrNull() ?: return null
    if (total <= 0f) return null
    return (current / total).coerceIn(0f, 1f)
}

@Composable
private fun CardActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    TextButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(label)
    }
}

@Composable
private fun RemovableFilterChip(
    label: String,
    removeDescription: String,
    onRemove: () -> Unit
) {
    InputChip(
        selected = true,
        onClick = onRemove,
        label = {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        trailingIcon = {
            Icon(
                imageVector = Icons.Default.Clear,
                contentDescription = removeDescription,
                modifier = Modifier.size(InputChipDefaults.IconSize)
            )
        }
    )
}

@Composable
private fun SyncAnimationBanner(
    progressText: String?,
    isThumbnailStage: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val infiniteTransition = rememberInfiniteTransition(label = "full_sync_transition")
    val iconRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sync_icon_rotation"
    )
    val dotAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sync_dot_alpha"
    )

    val isRetrying401 = !isThumbnailStage && progressText?.contains("401", ignoreCase = true) == true
    val targetContainerColor = when {
        isRetrying401 -> MaterialTheme.colorScheme.tertiaryContainer
        isThumbnailStage -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val targetContentColor = when {
        isRetrying401 -> MaterialTheme.colorScheme.onTertiaryContainer
        isThumbnailStage -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }

    val containerColor by animateColorAsState(
        targetValue = targetContainerColor,
        animationSpec = tween(durationMillis = 300),
        label = "sync_container_color"
    )
    val contentColor by animateColorAsState(
        targetValue = targetContentColor,
        animationSpec = tween(durationMillis = 300),
        label = "sync_content_color"
    )

    val rawRatio = remember(progressText) { parseSyncRatio(progressText) }
    val animatedRatio by animateFloatAsState(
        targetValue = rawRatio ?: 0f,
        animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing),
        label = "sync_progress_ratio"
    )

    val labelText = when {
        isThumbnailStage && progressText != null ->
            context.getString(R.string.links_full_sync_thumbnails_banner, progressText)
        progressText != null ->
            context.getString(R.string.links_full_sync_banner, progressText)
        else ->
            stringResource(R.string.links_full_sync_in_progress)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = if (isThumbnailStage) Icons.Default.Image else Icons.Default.Sync,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier
                        .size(16.dp)
                        .then(
                            if (!isThumbnailStage) Modifier.rotate(iconRotation) else Modifier
                        )
                )
                Text(
                    text = labelText,
                    style = MaterialTheme.typography.labelMedium,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .alpha(dotAlpha)
                        .background(contentColor)
                )
            }

            if (rawRatio != null && !isRetrying401) {
                LinearProgressIndicator(
                    progress = { animatedRatio },
                    color = contentColor,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                LinearProgressIndicator(
                    color = contentColor,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun SyncActionsDialog(
    visibleLinksCount: Int,
    cachedLinksCount: Int,
    isSyncingThumbnails: Boolean,
    isFullSyncing: Boolean,
    onDismiss: () -> Unit,
    onSyncThumbnails: () -> Unit,
    onSyncAllThumbnails: () -> Unit,
    onForceFullSync: () -> Unit,
    onRefreshPage: () -> Unit,
    onCancelFullSync: () -> Unit,
    onCancelThumbnails: () -> Unit = {},
    onRefreshLast20Links: (() -> Unit)? = null
) {
    val busy = isSyncingThumbnails || isFullSyncing

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.links_sync_dialog_title)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.links_sync_dialog_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    enabled = !busy,
                    onClick = {
                        onDismiss()
                        onRefreshPage()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.links_refresh_page),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = stringResource(R.string.links_refresh_page_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedButton(
                    enabled = !busy && visibleLinksCount > 0,
                    onClick = {
                        onDismiss()
                        onSyncThumbnails()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Image,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.menu_sync_thumbnails),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = stringResource(R.string.links_sync_thumbnails_desc, visibleLinksCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedButton(
                    enabled = !busy && cachedLinksCount > 0,
                    onClick = {
                        onDismiss()
                        onSyncAllThumbnails()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Image,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.links_all_thumbnails_count, cachedLinksCount),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = stringResource(R.string.links_sync_thumbnails_desc, cachedLinksCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (onRefreshLast20Links != null) {
                    OutlinedButton(
                        enabled = !busy,
                        onClick = {
                            onDismiss()
                            onRefreshLast20Links?.invoke()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.menu_refresh_last_20),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = stringResource(R.string.links_refresh_last_20_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Button(
                    enabled = !busy,
                    onClick = {
                        onDismiss()
                        onForceFullSync()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Sync,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.menu_force_full_sync),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = stringResource(R.string.links_force_full_sync_desc),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (isFullSyncing || isSyncingThumbnails) {
                TextButton(
                    onClick = {
                        onCancelFullSync()
                        onCancelThumbnails()
                        onDismiss()
                    }
                ) {
                    Text(stringResource(R.string.links_cancel_sync))
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_close))
                }
            }
        }
    )
}

@Composable
private fun viabilityStatusLabel(isViable: Boolean?, isChecking: Boolean): String = when {
    isChecking -> stringResource(R.string.viability_status_checking)
    isViable == true -> stringResource(R.string.viability_status_online)
    isViable == false -> stringResource(R.string.viability_status_offline)
    else -> stringResource(R.string.viability_status_checking)
}

@Composable
private fun viabilityCompactBadgeLabel(isViable: Boolean?, isChecking: Boolean): String = when {
    isChecking -> stringResource(R.string.viability_badge_checking)
    isViable == true -> stringResource(R.string.viability_badge_online)
    isViable == false -> stringResource(R.string.viability_badge_offline)
    else -> stringResource(R.string.viability_badge_checking)
}

@Composable
private fun InstanceViabilityBadge(
    isViable: Boolean?,
    isChecking: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 9.dp
) {
    val statusText = viabilityStatusLabel(isViable = isViable, isChecking = isChecking)
    val dotColor = when {
        isChecking -> MaterialTheme.colorScheme.outline
        isViable == true -> MaterialTheme.colorScheme.primary
        isViable == false -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.outline
    }

    Box(
        modifier = modifier
            .size(size + 8.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = statusText },
        contentAlignment = Alignment.Center
    ) {
        if (isChecking) {
            CircularProgressIndicator(
                modifier = Modifier.size(size + 3.dp),
                strokeWidth = 1.8.dp
            )
        } else {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
    }
}

private fun prependSummaryToDescription(summary: String, existingDescription: String): String {
    val cleanSummary = summary.trim()
    val cleanExisting = existingDescription.trim()
    if (cleanSummary.isEmpty()) return existingDescription
    if (cleanExisting.isEmpty()) return cleanSummary
    if (cleanExisting.startsWith(cleanSummary)) return existingDescription
    return "$cleanSummary\n\n$existingDescription"
}

private fun appendSummaryToDescription(summary: String, existingDescription: String): String {
    val cleanSummary = summary.trim()
    val cleanExisting = existingDescription.trim()
    if (cleanSummary.isEmpty()) return existingDescription
    if (cleanExisting.isEmpty()) return cleanSummary
    if (cleanExisting.endsWith(cleanSummary)) return existingDescription
    return "$existingDescription\n\n$cleanSummary"
}

private fun replaceDescriptionWithSummary(summary: String, existingDescription: String): String {
    val cleanSummary = summary.trim()
    return if (cleanSummary.isEmpty()) existingDescription else cleanSummary
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalLayoutApi::class,
    ExperimentalFoundationApi::class
)
@Composable
private fun DashboardStat(label: String, value: String) {
    Column(modifier = Modifier.padding(end = 20.dp)) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ListingDashboard(
    totalLinks: Int,
    cachedLinks: Int,
    pendingLinks: Int,
    lastSyncLabel: String,
    isOnline: Boolean?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.links_dashboard_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = stringResource(R.string.links_dashboard_hide_cd)
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                DashboardStat(
                    label = stringResource(R.string.links_dashboard_total),
                    value = totalLinks.toString()
                )
                DashboardStat(
                    label = stringResource(R.string.links_dashboard_cache),
                    value = cachedLinks.toString()
                )
                DashboardStat(
                    label = stringResource(R.string.links_dashboard_pending),
                    value = pendingLinks.toString()
                )
                DashboardStat(
                    label = stringResource(R.string.links_dashboard_status),
                    value = stringResource(
                        when (isOnline) {
                            true -> R.string.viability_badge_online
                            false -> R.string.viability_badge_offline
                            null -> R.string.viability_badge_checking
                        }
                    )
                )
            }
            Text(
                text = lastSyncLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalLayoutApi::class,
    ExperimentalFoundationApi::class
)
@Composable
fun LinksScreen(
    instanceLabel: String,
    isInstanceViable: Boolean? = null,
    isCheckingViability: Boolean = false,
    isShowingCachedFallback: Boolean = false,
    cachedLinksCount: Int = 0,
    lastSyncAtMs: Long = 0L,
    pendingSyncCount: Int = 0,
    isSyncOperationRunning: Boolean = false,
    isOnline: Boolean = true,
    isFullSyncing: Boolean = false,
    isRefreshingRecent: Boolean = false,
    isSyncingSyncThumbnails: Boolean = false,
    fullSyncProgressText: String? = null,
    externalThumbRefreshTick: Int = 0,
    links: List<ShaarliLink>,
    favoriteLinks: Set<String> = emptySet(),
    favoriteInstanceUrl: String = "",
    onToggleFavorite: (ShaarliLink) -> Unit = {},
    availableTags: List<ShaarliTagItem> = emptyList(),
    pendingSyncIds: Set<Int> = emptySet(),
    pendingSyncUrls: Set<String> = emptySet(),
    hiddenTagEnabled: Boolean = false,
    hiddenTagName: String = "",
    searchQuery: String,
    selectedVisibility: LinkVisibility = LinkVisibility.ALL,
    selectedTags: List<String> = emptyList(),
    tagFilterInput: String = "",
    offset: Int = 0,
    limit: Int = 20,
    onPageSizeChange: (Int) -> Unit = {},
    totalCount: Int? = null,
    isLoading: Boolean,
    errorMessage: String?,
    snackbarHostState: SnackbarHostState,
    bearerToken: String? = null,
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onAdvancedFiltersChange: (String, String, String) -> Unit = { _, _, _ -> },
    onLoadExportLinks: suspend () -> List<ShaarliLink> = { emptyList() },
    onVisibilityChange: (LinkVisibility) -> Unit = {},
    onTagFilterInputChange: (String) -> Unit = {},
    onAddTagFilter: (String) -> Unit = {},
    onRemoveTagFilter: (String) -> Unit = {},
    onClearAllFilters: () -> Unit = {},
    onPreviousPage: () -> Unit = {},
    onNextPage: () -> Unit = {},
    onRefresh: () -> Unit,
    onCancelFullSync: () -> Unit = {},
    onRefreshRecentLinks: (() -> Unit)? = null,
    onRefreshLast20Links: (() -> Unit)? = null,
    onForceFullSync: () -> Unit = onRefresh,
    onSyncAllThumbnails: () -> Unit = onForceFullSync,
    onCheckViability: () -> Unit = onRefresh,
    onOpenTagsScreen: () -> Unit = {},
    onOpenActivityScreen: () -> Unit = {},
    onOpenDailyScreen: () -> Unit = {},
    onOpenDebug: (() -> Unit)? = null,
    onOpenYouTube: (String, String) -> Unit = { _, _ -> },
    onOpenBackupDialog: () -> Unit = {},
    onOpenAddDialog: () -> Unit,
    onOpenSettingsDialog: () -> Unit,
    onOpenAboutDialog: () -> Unit = {},
    onOpenAiConfigDialog: () -> Unit = {},
    onEditLink: (ShaarliLink) -> Unit = {},
    onApplySummaryOfflineFirst: ((ShaarliLink) -> Unit)? = null,
    onShareLink: (ShaarliLink) -> Unit = {},
    onDeleteLink: (ShaarliLink) -> Unit = {},
    onBulkTag: (List<ShaarliLink>, String) -> Unit = { _, _ -> },
    onBulkDelete: (List<ShaarliLink>) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboardManager = LocalClipboardManager.current
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    var displayDensity by rememberSaveable { mutableStateOf(ListingDensity.COMFORTABLE.name) }
    val showScrollToTop by remember(displayDensity) {
        derivedStateOf {
            if (displayDensity == ListingDensity.GRID.name) {
                gridState.firstVisibleItemIndex > 2
            } else {
                listState.firstVisibleItemIndex > 2
            }
        }
    }

    var previewLink by remember { mutableStateOf<ShaarliLink?>(null) }
    var activeImageTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showSyncDialog by remember { mutableStateOf(false) }
    var quickMediaFilter by remember { mutableStateOf(QuickMediaFilter.NONE) }
    var sortOrder by remember { mutableStateOf(LinksSortOrder.DEFAULT) }
    var filtersExpanded by remember { mutableStateOf(false) }
    var showDashboard by rememberSaveable { mutableStateOf(true) }
    var searchDomain by rememberSaveable { mutableStateOf("") }
    var searchDateFrom by rememberSaveable { mutableStateOf("") }
    var searchDateTo by rememberSaveable { mutableStateOf("") }
    var hideThumbnails by remember(context) { mutableStateOf(ThumbnailPrefs.isHidden(context)) }
    var cardMenuLink by remember { mutableStateOf<ShaarliLink?>(null) }
    var selectionMode by rememberSaveable { mutableStateOf(false) }
    var selectedLinkKeys by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var showBulkTagDialog by remember { mutableStateOf(false) }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }
    var bulkTagInput by rememberSaveable { mutableStateOf("") }
    val exportViewModel = viewModel<ExportViewModel>()

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val export = exportViewModel.pendingExport
        if (uri != null && export != null) {
            runCatching {
                val content = if (export.format == LinkExportFormat.JSON) {
                    linksToJson(export.links)
                } else {
                    linksToCsv(export.links)
                }
                context.contentResolver.openOutputStream(uri)?.use { output ->
                    output.write(content.toByteArray(Charsets.UTF_8))
                } ?: error("Impossible d’ouvrir la destination")
                scope.launch {
                    snackbarHostState.showSnackbar(
                        context.getString(R.string.links_export_success, export.links.size)
                    )
                }
            }.onFailure { error ->
                scope.launch {
                    snackbarHostState.showSnackbar(error.message ?: context.getString(R.string.links_export_error))
                }
            }
        }
        exportViewModel.clear()
    }

    LaunchedEffect(exportViewModel.pendingExport, exportViewModel.pickerLaunchNeeded) {
        val export = exportViewModel.pendingExport
        if (export != null && exportViewModel.pickerLaunchNeeded) {
            exportViewModel.markPickerLaunched()
            exportLauncher.launch(exportFileName(export.format))
        }
    }

    LaunchedEffect(exportViewModel.error, exportViewModel.errorMessage) {
        val exportError = exportViewModel.error
        if (exportError != null) {
            val message = when (exportError) {
                ExportViewModel.ExportError.EMPTY -> context.getString(R.string.links_export_empty)
                ExportViewModel.ExportError.FAILURE -> exportViewModel.errorMessage
                    ?: context.getString(R.string.links_export_error)
            }
            exportViewModel.clearError()
            snackbarHostState.showSnackbar(message)
        }
    }

    fun requestExport(links: List<ShaarliLink>, format: LinkExportFormat) {
        if (links.isEmpty()) return
        exportViewModel.request(links, format)
    }

    fun shareLinks(linksToShare: List<ShaarliLink>) {
        if (linksToShare.isEmpty()) return
        val text = linksToShare.joinToString("\n\n") { link ->
            if (link.title.isBlank()) link.url else "${link.title}\n${link.url}"
        }
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(
            Intent.createChooser(sendIntent, context.getString(R.string.links_share_selection_title))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun toggleLinkSelection(key: String) {
        selectedLinkKeys = if (key in selectedLinkKeys) {
            selectedLinkKeys - key
        } else {
            selectedLinkKeys + key
        }
    }

    fun exitSelectionMode() {
        selectionMode = false
        selectedLinkKeys = emptyList()
    }

    var isSyncingThumbnails by remember { mutableStateOf(false) }
    var thumbnailSyncJob by remember { mutableStateOf<Job?>(null) }
    var thumbnailSyncGeneration by remember { mutableIntStateOf(0) }
    var syncProgressText by remember { mutableStateOf<String?>(null) }
    var localThumbRefreshTick by remember { mutableIntStateOf(0) }
    val effectiveThumbRefreshTick = externalThumbRefreshTick + localThumbRefreshTick

    val thumbnailsSyncedMsg = stringResource(R.string.links_thumbnails_synced)
    val emptyUrlMsg = stringResource(R.string.links_error_empty_url)
    val unsupportedSchemeMsg = stringResource(R.string.links_error_unsupported_scheme)
    val noBrowserMsg = stringResource(R.string.links_error_no_browser)

    val cleanHiddenTag = remember(hiddenTagEnabled, hiddenTagName) {
        if (hiddenTagEnabled) hiddenTagName.trim().removePrefix("#") else ""
    }

    LaunchedEffect(searchDomain, searchDateFrom, searchDateTo) {
        delay(350L)
        onAdvancedFiltersChange(searchDomain, searchDateFrom, searchDateTo)
    }

    fun isFavoriteLink(item: ShaarliLink): Boolean =
        linkFavoriteKeys(item, favoriteInstanceUrl).any { it in favoriteLinks }

    val triggerVisibleThumbnailsSync: () -> Unit = {
        val visibleForSync = filterHiddenTagLinks(links, hiddenTagEnabled, hiddenTagName)
        if (!isSyncingThumbnails && visibleForSync.isNotEmpty()) {
            val generation = thumbnailSyncGeneration + 1
            thumbnailSyncGeneration = generation
            isSyncingThumbnails = true
            syncProgressText = "0/${visibleForSync.size}"
            thumbnailSyncJob = scope.launch {
                try {
                    EntryThumbnailResolver.syncThumbnailsForLinks(
                        items = visibleForSync.map { it.url to it.description },
                        concurrency = 3,
                        forceReload = false
                    ) { done, total ->
                        syncProgressText = "$done/$total"
                    }
                    localThumbRefreshTick += 1
                    snackbarHostState.showSnackbar(thumbnailsSyncedMsg)
                } finally {
                    if (thumbnailSyncGeneration == generation) {
                        isSyncingThumbnails = false
                        syncProgressText = null
                        thumbnailSyncJob = null
                    }
                }
            }
        }
    }

    fun cancelThumbnailSync() {
        thumbnailSyncGeneration += 1
        thumbnailSyncJob?.cancel()
        thumbnailSyncJob = null
        isSyncingThumbnails = false
        syncProgressText = null
    }

    val urlCopiedMsg = stringResource(R.string.links_url_copied)
    val statusMsg = viabilityStatusLabel(
        isViable = isInstanceViable,
        isChecking = isCheckingViability
    )
    val compactBadgeText = viabilityCompactBadgeLabel(
        isViable = isInstanceViable,
        isChecking = isCheckingViability
    )

    val handleViabilityClick: () -> Unit = {
        ShaarliDiagLog.diag("VIABILITY_CHECK_CLICK viable=$isInstanceViable url=$instanceLabel")
        onCheckViability()
        scope.launch {
            snackbarHostState.showSnackbar("$statusMsg — $instanceLabel")
        }
    }

    val handleLongPressRecentRefresh: () -> Unit = {
        ShaarliDiagLog.diag("RECENT_REFRESH_LONG_PRESS url=$instanceLabel")
        (onRefreshRecentLinks ?: onRefresh).invoke()
    }

    LaunchedEffect(bearerToken) {
        EntryThumbnailResolver.configureBearerTokenProvider { bearerToken }
    }

    LaunchedEffect(
        offset,
        selectedVisibility,
        selectedTags,
        searchQuery,
        quickMediaFilter,
        sortOrder,
        hiddenTagEnabled,
        hiddenTagName,
        displayDensity
    ) {
        if (displayDensity == ListingDensity.GRID.name) {
            if (gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0) {
                gridState.scrollToItem(0)
            }
        } else if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
            listState.scrollToItem(0)
        }
    }

    fun filterLinksForDisplay(source: List<ShaarliLink>, applyBaseFilters: Boolean): List<ShaarliLink> {
        if (!isListingDateFilterValid(searchDateFrom) || !isListingDateFilterValid(searchDateTo)) {
            return emptyList()
        }
        val baseFiltered = if (applyBaseFilters) {
            filterLinksForListing(
                source = source,
                query = searchQuery,
                visibility = selectedVisibility,
                tags = selectedTags,
                hiddenTagEnabled = hiddenTagEnabled,
                hiddenTag = hiddenTagName,
                advancedDomain = searchDomain,
                advancedDateFrom = searchDateFrom,
                advancedDateTo = searchDateTo
            )
        } else {
            filterHiddenTagLinks(source, hiddenTagEnabled, hiddenTagName).filter { item ->
                linkMatchesAdvancedFilters(
                    link = item,
                    domain = searchDomain,
                    dateFrom = parseListingFilterDate(searchDateFrom),
                    dateTo = parseListingFilterDate(searchDateTo)
                )
            }
        }
        val filtered = when (quickMediaFilter) {
            QuickMediaFilter.NONE -> baseFiltered
            QuickMediaFilter.YOUTUBE -> baseFiltered.filter { extractYouTubeVideoId(it.url) != null }
            QuickMediaFilter.WITH_THUMBNAIL -> baseFiltered.filter {
                !EntryThumbnailResolver.resolveThumbnailUrl(it.url, it.description).isNullOrBlank()
            }
            QuickMediaFilter.PENDING_SYNC -> baseFiltered.filter { item ->
                isPendingListingLink(item, pendingSyncIds, pendingSyncUrls)
            }
            QuickMediaFilter.FAVORITES -> baseFiltered.filter { item ->
                isFavoriteLink(item)
            }
        }
        val sorted = when (sortOrder) {
            LinksSortOrder.DEFAULT -> filtered
            LinksSortOrder.TITLE_ASC -> filtered.sortedBy {
                it.title.ifBlank { it.url }.lowercase()
            }
            LinksSortOrder.WITH_DESC_FIRST -> filtered.sortedByDescending {
                it.description.isNotBlank()
            }
        }
        return sorted.sortedBy { if (isFavoriteLink(it)) 0 else 1 }
    }

    val displayedLinks = remember(
        links,
        searchQuery,
        selectedVisibility,
        selectedTags,
        quickMediaFilter,
        sortOrder,
        pendingSyncIds,
        pendingSyncUrls,
        favoriteLinks,
        favoriteInstanceUrl,
        searchDomain,
        searchDateFrom,
        searchDateTo,
        effectiveThumbRefreshTick,
        hiddenTagEnabled,
        hiddenTagName
    ) {
        filterLinksForDisplay(links, applyBaseFilters = false)
    }

    fun requestExportFromLoader(format: LinkExportFormat) {
        exportViewModel.loadAndRequest(
            loader = {
                val allLinks = onLoadExportLinks()
                filterLinksForDisplay(allLinks, applyBaseFilters = true)
            },
            format = format
        )
    }

    val displayedSelectionKeys = remember(displayedLinks) {
        listingSelectionKeys(displayedLinks)
    }

    fun selectionKeyFor(item: ShaarliLink): String {
        val identityIndex = displayedLinks.indexOfFirst { it === item }
        val index = if (identityIndex >= 0) {
            identityIndex
        } else {
            displayedLinks.indexOfFirst { it == item }
        }
        return if (index >= 0) displayedSelectionKeys[index] else listingSelectionKey(item)
    }

    val selectedLinks = displayedLinks.filterIndexed { index, _ ->
        displayedSelectionKeys[index] in selectedLinkKeys
    }

    LaunchedEffect(
        offset,
        searchQuery,
        selectedVisibility,
        selectedTags,
        quickMediaFilter,
        searchDomain,
        searchDateFrom,
        searchDateTo,
        sortOrder,
        hiddenTagEnabled,
        hiddenTagName,
        favoriteLinks
    ) {
        if (selectedLinkKeys.isNotEmpty()) {
            selectedLinkKeys = emptyList()
            selectionMode = false
        }
    }

    val topPopularTags = remember(availableTags, selectedTags, hiddenTagEnabled, hiddenTagName) {
        val selectedSet = selectedTags.map { it.trim().removePrefix("#").lowercase() }.toSet()
        availableTags
            .map { it.copy(name = it.name.trim().removePrefix("#")) }
            .filter {
                it.name.isNotEmpty() &&
                    !isHiddenTagName(it.name, hiddenTagEnabled, hiddenTagName) &&
                    it.name.lowercase() !in selectedSet
            }
            .sortedWith(compareByDescending<ShaarliTagItem> { it.count }.thenBy { it.name.lowercase() })
            .take(6)
    }

    val tagSuggestions = remember(
        tagFilterInput,
        availableTags,
        selectedTags,
        topPopularTags,
        hiddenTagEnabled,
        hiddenTagName
    ) {
        val query = tagFilterInput.trim().removePrefix("#").lowercase()
        if (query.isEmpty()) {
            topPopularTags
        } else {
            val selectedSet = selectedTags.map { it.trim().removePrefix("#").lowercase() }.toSet()
            val candidates = availableTags
                .map { it.copy(name = it.name.trim().removePrefix("#")) }
                .filter {
                    it.name.isNotEmpty() &&
                        !isHiddenTagName(it.name, hiddenTagEnabled, hiddenTagName) &&
                        it.name.lowercase() !in selectedSet
                }

            val startsWith = candidates
                .filter { it.name.lowercase().startsWith(query) }
                .sortedWith(compareByDescending<ShaarliTagItem> { it.count }.thenBy { it.name.lowercase() })

            val contains = candidates
                .filter { !it.name.lowercase().startsWith(query) && it.name.lowercase().contains(query) }
                .sortedWith(compareByDescending<ShaarliTagItem> { it.count }.thenBy { it.name.lowercase() })

            (startsWith + contains).take(8)
        }
    }

    val hasPrevious = offset > 0
    val hasNext = if (totalCount != null) {
        offset + links.size < totalCount
    } else {
        links.size >= limit
    }
    val currentPage = (offset / limit.coerceAtLeast(1)) + 1
    val totalPages = totalCount?.let { ((it - 1) / limit.coerceAtLeast(1)) + 1 }
    val pageText = if (totalPages != null) {
        context.getString(R.string.links_page_of, currentPage, totalPages, totalCount ?: 0)
    } else {
        context.getString(R.string.links_page_number, currentPage)
    }
    val hasActiveFilter = selectedTags.isNotEmpty() ||
        selectedVisibility != LinkVisibility.ALL ||
        searchQuery.isNotBlank() ||
        searchDomain.isNotBlank() ||
        searchDateFrom.isNotBlank() ||
        searchDateTo.isNotBlank() ||
        quickMediaFilter != QuickMediaFilter.NONE ||
        sortOrder != LinksSortOrder.DEFAULT
    val activeFilterCount = selectedTags.size +
        (if (selectedVisibility != LinkVisibility.ALL) 1 else 0) +
        (if (searchQuery.isNotBlank()) 1 else 0) +
        (if (searchDomain.isNotBlank()) 1 else 0) +
        (if (searchDateFrom.isNotBlank() || searchDateTo.isNotBlank()) 1 else 0) +
        (if (quickMediaFilter != QuickMediaFilter.NONE) 1 else 0) +
        (if (sortOrder != LinksSortOrder.DEFAULT) 1 else 0)
    val clearAllFilters: () -> Unit = {
        quickMediaFilter = QuickMediaFilter.NONE
        sortOrder = LinksSortOrder.DEFAULT
        searchDomain = ""
        searchDateFrom = ""
        searchDateTo = ""
        onClearAllFilters()
    }
    val lastSyncDateLabel = remember(lastSyncAtMs) {
        if (lastSyncAtMs <= 0L) {
            ""
        } else {
            DateFormat.getDateTimeInstance(
                DateFormat.SHORT,
                DateFormat.SHORT
            ).format(Date(lastSyncAtMs))
        }
    }
    val lastSyncLabel = if (lastSyncAtMs <= 0L) {
        stringResource(R.string.links_never_synced)
    } else {
        stringResource(R.string.links_last_sync_at, lastSyncDateLabel)
    }
    val syncStatusText = when {
        isSyncOperationRunning || isLoading || isRefreshingRecent || isFullSyncing ->
            stringResource(R.string.links_sync_in_progress_notice)
        pendingSyncCount > 0 -> stringResource(R.string.links_pending_sync_count, pendingSyncCount)
        isShowingCachedFallback -> stringResource(R.string.links_local_data_notice)
        lastSyncAtMs > 0L -> lastSyncLabel
        else -> stringResource(R.string.links_never_synced)
    }
    val showSeparateLastSync = lastSyncAtMs > 0L && syncStatusText != lastSyncLabel

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AppBrandLogo(size = 30.dp)
                        Column {
                            Text(stringResource(R.string.links_app_title), fontWeight = FontWeight.SemiBold)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.combinedClickable(
                                    onClick = handleViabilityClick,
                                    onLongClick = handleLongPressRecentRefresh
                                )
                            ) {
                                InstanceViabilityBadge(
                                    isViable = isInstanceViable,
                                    isChecking = isCheckingViability,
                                    onClick = handleViabilityClick
                                )
                                Text(
                                    text = compactBadgeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = when {
                                        isCheckingViability -> MaterialTheme.colorScheme.onSurfaceVariant
                                        isInstanceViable == true -> MaterialTheme.colorScheme.primary
                                        isInstanceViable == false -> MaterialTheme.colorScheme.error
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Text(
                                    text = if (isSyncingThumbnails && syncProgressText != null) {
                                        context.getString(
                                            R.string.links_syncing_thumbnails_subtitle,
                                            instanceLabel,
                                            syncProgressText.orEmpty()
                                        )
                                    } else {
                                        instanceLabel
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (selectionMode) {
                                exitSelectionMode()
                            } else {
                                selectionMode = true
                            }
                        }
                    ) {
                        Icon(
                            imageVector = if (selectionMode) Icons.Default.Clear else Icons.Default.CheckBox,
                            contentDescription = stringResource(
                                if (selectionMode) R.string.links_selection_cancel_cd else R.string.links_selection_mode_cd
                            )
                        )
                    }
                    ShaarliOverflowMenu(
                        onOpenSettings = onOpenSettingsDialog,
                        onOpenTags = onOpenTagsScreen,
                        onOpenActivity = onOpenActivityScreen,
                        onOpenAbout = onOpenAboutDialog,
                        onOpenImportExport = onOpenBackupDialog,
                        onOpenAiConfig = onOpenAiConfigDialog,
                        onOpenDaily = onOpenDailyScreen,
                        onOpenSyncDialog = { showSyncDialog = true },
                        onOpenDebug = onOpenDebug
                    )
                }
            )
        },
        floatingActionButton = {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (showScrollToTop) {
                    SmallFloatingActionButton(
                        onClick = {
                            scope.launch {
                                if (displayDensity == ListingDensity.GRID.name) {
                                    gridState.animateScrollToItem(0)
                                } else {
                                    listState.animateScrollToItem(0)
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = stringResource(R.string.links_scroll_to_top_cd)
                        )
                    }
                }
                FloatingActionButton(onClick = onOpenAddDialog) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.links_add_cd)
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 12.dp)
                .then(
                    if (filtersExpanded) {
                        Modifier.verticalScroll(rememberScrollState())
                    } else {
                        Modifier
                    }
                )
        ) {
            if (showDashboard) {
                ListingDashboard(
                    totalLinks = totalCount ?: cachedLinksCount.coerceAtLeast(displayedLinks.size),
                    cachedLinks = cachedLinksCount,
                    pendingLinks = pendingSyncCount,
                    lastSyncLabel = lastSyncLabel,
                    isOnline = isInstanceViable,
                    onDismiss = { showDashboard = false },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                )
            } else {
                TextButton(
                    onClick = { showDashboard = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    Text(stringResource(R.string.links_dashboard_show))
                }
            }
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text(stringResource(R.string.links_search_placeholder_short)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() }),
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = {
                            onSearchQueryChange("")
                            onSearchSubmit()
                        }) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = stringResource(R.string.links_clear_cd)
                            )
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            )

            if (searchQuery.isNotBlank()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.links_search_local_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = onSearchSubmit,
                        enabled = !isLoading,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 6.dp)
                        )
                        Text(stringResource(R.string.links_search_instance))
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            ) {
                TextButton(
                    onClick = { filtersExpanded = !filtersExpanded },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FilterList,
                        contentDescription = null,
                        modifier = Modifier
                            .size(20.dp)
                            .padding(end = 4.dp)
                    )
                    Text(
                        text = if (activeFilterCount > 0) {
                            stringResource(R.string.links_filters_active, activeFilterCount)
                        } else {
                            stringResource(R.string.links_filters_toggle)
                        }
                    )
                    Icon(
                        imageVector = if (filtersExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = stringResource(R.string.links_filters_cd),
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }
                if (hasActiveFilter) {
                    TextButton(
                        onClick = clearAllFilters,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.links_reset_filters))
                    }
                }
            }

            if (filtersExpanded) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 6.dp)
            ) {
                FilterChip(
                    selected = selectedVisibility == LinkVisibility.ALL,
                    onClick = { onVisibilityChange(LinkVisibility.ALL) },
                    label = { Text(stringResource(R.string.links_filter_all)) }
                )
                FilterChip(
                    selected = selectedVisibility == LinkVisibility.PUBLIC,
                    onClick = { onVisibilityChange(LinkVisibility.PUBLIC) },
                    label = { Text(stringResource(R.string.links_filter_public)) }
                )
                FilterChip(
                    selected = selectedVisibility == LinkVisibility.PRIVATE,
                    onClick = { onVisibilityChange(LinkVisibility.PRIVATE) },
                    label = { Text(stringResource(R.string.links_filter_private)) }
                )
                FilterChip(
                    selected = quickMediaFilter == QuickMediaFilter.YOUTUBE,
                    onClick = {
                        quickMediaFilter = if (quickMediaFilter == QuickMediaFilter.YOUTUBE) {
                            QuickMediaFilter.NONE
                        } else {
                            QuickMediaFilter.YOUTUBE
                        }
                    },
                    label = { Text(stringResource(R.string.links_filter_youtube)) }
                )
                FilterChip(
                    selected = quickMediaFilter == QuickMediaFilter.WITH_THUMBNAIL,
                    onClick = {
                        quickMediaFilter = if (quickMediaFilter == QuickMediaFilter.WITH_THUMBNAIL) {
                            QuickMediaFilter.NONE
                        } else {
                            QuickMediaFilter.WITH_THUMBNAIL
                        }
                    },
                    label = { Text(stringResource(R.string.links_filter_thumbnail)) }
                )
                FilterChip(
                    selected = quickMediaFilter == QuickMediaFilter.PENDING_SYNC,
                    onClick = {
                        quickMediaFilter = if (quickMediaFilter == QuickMediaFilter.PENDING_SYNC) {
                            QuickMediaFilter.NONE
                        } else {
                            QuickMediaFilter.PENDING_SYNC
                        }
                    },
                    label = { Text(stringResource(R.string.links_badge_pending_sync)) }
                )
                FilterChip(
                    selected = quickMediaFilter == QuickMediaFilter.FAVORITES,
                    onClick = {
                        quickMediaFilter = if (quickMediaFilter == QuickMediaFilter.FAVORITES) {
                            QuickMediaFilter.NONE
                        } else {
                            QuickMediaFilter.FAVORITES
                        }
                    },
                    label = { Text(stringResource(R.string.links_filter_favorites)) }
                )
                FilterChip(
                    selected = sortOrder != LinksSortOrder.DEFAULT,
                    onClick = {
                        sortOrder = when (sortOrder) {
                            LinksSortOrder.DEFAULT -> LinksSortOrder.TITLE_ASC
                            LinksSortOrder.TITLE_ASC -> LinksSortOrder.WITH_DESC_FIRST
                            LinksSortOrder.WITH_DESC_FIRST -> LinksSortOrder.DEFAULT
                        }
                    },
                    label = {
                        Text(
                            when (sortOrder) {
                                LinksSortOrder.DEFAULT -> stringResource(R.string.links_filter_sort_default)
                                LinksSortOrder.TITLE_ASC -> stringResource(R.string.links_filter_sort_title)
                                LinksSortOrder.WITH_DESC_FIRST -> stringResource(R.string.links_filter_sort_description)
                            }
                        )
                    }
                )
            }
            Text(
                text = stringResource(R.string.links_page_size),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(top = 8.dp)
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 4.dp)
            ) {
                listOf(20, 50, 100).forEach { pageSize ->
                    FilterChip(
                        selected = limit == pageSize,
                        onClick = { onPageSizeChange(pageSize) },
                        label = { Text(stringResource(R.string.links_page_size_option, pageSize)) }
                    )
                }
            }
            Text(
                text = stringResource(R.string.links_display_density),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(top = 8.dp)
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 4.dp)
            ) {
                ListingDensity.values().forEach { density ->
                    FilterChip(
                        selected = displayDensity == density.name,
                        onClick = { displayDensity = density.name },
                        label = {
                            Text(
                                stringResource(
                                    when (density) {
                                        ListingDensity.COMPACT -> R.string.links_density_compact
                                        ListingDensity.COMFORTABLE -> R.string.links_density_comfortable
                                        ListingDensity.GRID -> R.string.links_density_grid
                                    }
                                )
                            )
                        }
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val nextValue = !hideThumbnails
                        hideThumbnails = nextValue
                        ThumbnailPrefs.setHidden(context, nextValue)
                    }
                    .padding(vertical = 4.dp)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_hide_thumbnails),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = stringResource(R.string.settings_hide_thumbnails_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = hideThumbnails,
                    onCheckedChange = { nextValue ->
                        hideThumbnails = nextValue
                        ThumbnailPrefs.setHidden(context, nextValue)
                    }
                )
            }
            }

            if (isFullSyncing) {
                SyncAnimationBanner(
                    progressText = fullSyncProgressText,
                    isThumbnailStage = isSyncingSyncThumbnails
                )
            }

            if (
                isShowingCachedFallback || cachedLinksCount > 0 || totalCount != null ||
                cleanHiddenTag.isNotEmpty() || lastSyncAtMs > 0L || pendingSyncCount > 0 ||
                displayedLinks.isNotEmpty()
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) {
                    Icon(
                        imageVector = if (!isOnline || isShowingCachedFallback) {
                            Icons.Default.CloudOff
                        } else {
                            Icons.Default.CloudDone
                        },
                        contentDescription = null,
                        tint = if (!isOnline || isShowingCachedFallback) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = syncStatusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    if (showSeparateLastSync) {
                        Text(
                            text = lastSyncLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (cachedLinksCount > 0) {
                        Text(
                            text = if (isShowingCachedFallback) {
                                "• ${context.getString(R.string.links_cache_count_badge, cachedLinksCount)}"
                            } else {
                                context.getString(R.string.links_cache_count_badge, cachedLinksCount)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    Text(
                        text = stringResource(R.string.links_visible_result_count, displayedLinks.size),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (totalCount != null && totalCount != displayedLinks.size) {
                        Text(
                            text = stringResource(R.string.links_result_count, totalCount),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (filtersExpanded) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            ) {
                OutlinedTextField(
                    value = tagFilterInput,
                    onValueChange = onTagFilterInputChange,
                    placeholder = { Text(stringResource(R.string.links_filter_tag_placeholder)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            val cleanTag = tagFilterInput.trim().removePrefix("#")
                            if (cleanTag.isNotEmpty()) {
                                ShaarliDiagLog.diag("TAG_FILTER_ADD source=keyboard tag=$cleanTag")
                                onAddTagFilter(tagFilterInput)
                            }
                        }
                    ),
                    trailingIcon = {
                        if (tagFilterInput.isNotBlank()) {
                            IconButton(onClick = { onTagFilterInputChange("") }) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = stringResource(R.string.links_clear_tag_cd)
                                )
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    enabled = tagFilterInput.isNotBlank(),
                    onClick = {
                        val cleanTag = tagFilterInput.trim().removePrefix("#")
                        if (cleanTag.isNotEmpty()) {
                            ShaarliDiagLog.diag("TAG_FILTER_ADD source=input tag=$cleanTag")
                            onAddTagFilter(tagFilterInput)
                        }
                    }
                ) {
                    Text(stringResource(R.string.action_add))
                }
            }

            if (tagSuggestions.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) {
                    tagSuggestions.forEach { tag ->
                        SuggestionChip(
                            onClick = {
                                ShaarliDiagLog.diag("TAG_FILTER_SELECT source=suggestion tag=${tag.name}")
                                onAddTagFilter(tag.name)
                                onTagFilterInputChange("")
                            },
                            label = {
                                Text(
                                    if (tag.count > 0) "#${tag.name} (${tag.count})"
                                    else "#${tag.name}"
                                )
                            }
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.links_advanced_search_title),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 10.dp)
            )
            OutlinedTextField(
                value = searchDomain,
                onValueChange = { searchDomain = it },
                label = { Text(stringResource(R.string.links_filter_domain_label)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            )
            OutlinedTextField(
                value = searchDateFrom,
                onValueChange = { searchDateFrom = it },
                label = { Text(stringResource(R.string.links_filter_date_from)) },
                placeholder = { Text("AAAA-MM-JJ") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            )
            OutlinedTextField(
                value = searchDateTo,
                onValueChange = { searchDateTo = it },
                label = { Text(stringResource(R.string.links_filter_date_to)) },
                placeholder = { Text("AAAA-MM-JJ") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            )
            if (!isListingDateFilterValid(searchDateFrom) || !isListingDateFilterValid(searchDateTo)) {
                Text(
                    text = stringResource(R.string.links_filter_date_invalid),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            Text(
                text = stringResource(R.string.links_advanced_search_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )

            val visibilityFilterLabel = stringResource(
                R.string.links_filter_visibility,
                stringResource(
                    if (selectedVisibility == LinkVisibility.PRIVATE) {
                        R.string.links_visibility_private
                    } else {
                        R.string.links_visibility_public
                    }
                )
            )
            val mediaFilterLabel = when (quickMediaFilter) {
                QuickMediaFilter.YOUTUBE -> stringResource(R.string.links_filter_youtube)
                QuickMediaFilter.WITH_THUMBNAIL -> stringResource(R.string.links_filter_thumbnail)
                QuickMediaFilter.PENDING_SYNC -> stringResource(R.string.links_badge_pending_sync)
                QuickMediaFilter.FAVORITES -> stringResource(R.string.links_filter_favorites)
                QuickMediaFilter.NONE -> ""
            }
            val sortFilterLabel = when (sortOrder) {
                LinksSortOrder.DEFAULT -> ""
                LinksSortOrder.TITLE_ASC -> stringResource(R.string.links_filter_sort_title)
                LinksSortOrder.WITH_DESC_FIRST -> stringResource(R.string.links_filter_sort_description)
            }
            if (hasActiveFilter) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) {
                    if (selectedVisibility != LinkVisibility.ALL) {
                        RemovableFilterChip(
                            label = visibilityFilterLabel,
                            removeDescription = stringResource(R.string.links_remove_filter_cd, visibilityFilterLabel),
                            onRemove = { onVisibilityChange(LinkVisibility.ALL) }
                        )
                    }
                    if (quickMediaFilter != QuickMediaFilter.NONE) {
                        RemovableFilterChip(
                            label = mediaFilterLabel,
                            removeDescription = stringResource(R.string.links_remove_filter_cd, mediaFilterLabel),
                            onRemove = { quickMediaFilter = QuickMediaFilter.NONE }
                        )
                    }
                    if (sortOrder != LinksSortOrder.DEFAULT) {
                        RemovableFilterChip(
                            label = sortFilterLabel,
                            removeDescription = stringResource(R.string.links_remove_filter_cd, sortFilterLabel),
                            onRemove = { sortOrder = LinksSortOrder.DEFAULT }
                        )
                    }
                    if (searchQuery.isNotBlank()) {
                        val searchFilterLabel = stringResource(R.string.links_filter_search, searchQuery)
                        RemovableFilterChip(
                            label = searchFilterLabel,
                            removeDescription = stringResource(R.string.links_remove_filter_cd, searchFilterLabel),
                            onRemove = {
                                onSearchQueryChange("")
                                onSearchSubmit()
                            }
                        )
                    }
                    if (searchDomain.isNotBlank()) {
                        val domainLabel = stringResource(R.string.links_filter_domain, searchDomain)
                        RemovableFilterChip(
                            label = domainLabel,
                            removeDescription = stringResource(R.string.links_remove_filter_cd, domainLabel),
                            onRemove = { searchDomain = "" }
                        )
                    }
                    if (searchDateFrom.isNotBlank() || searchDateTo.isNotBlank()) {
                        val dateLabel = stringResource(
                            R.string.links_filter_date_range,
                            searchDateFrom.ifBlank { "…" },
                            searchDateTo.ifBlank { "…" }
                        )
                        RemovableFilterChip(
                            label = dateLabel,
                            removeDescription = stringResource(R.string.links_remove_filter_cd, dateLabel),
                            onRemove = {
                                searchDateFrom = ""
                                searchDateTo = ""
                            }
                        )
                    }
                    selectedTags.filterNot {
                        isHiddenTagName(it, hiddenTagEnabled, hiddenTagName)
                    }.forEach { tag ->
                        InputChip(
                            selected = true,
                            onClick = {
                                ShaarliDiagLog.diag("TAG_FILTER_REMOVE tag=$tag")
                                onRemoveTagFilter(tag)
                            },
                            label = { Text("#$tag") },
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = context.getString(R.string.links_remove_tag_cd, tag),
                                    modifier = Modifier.size(InputChipDefaults.IconSize)
                                )
                            }
                        )
                    }
                    AssistChip(
                        onClick = {
                            ShaarliDiagLog.diag("FILTERS_CLEAR")
                            clearAllFilters()
                        },
                        label = { Text(stringResource(R.string.links_reset_filters)) }
                    )
                    TextButton(
                        enabled = !isLoading && !exportViewModel.isLoading,
                        onClick = { requestExportFromLoader(LinkExportFormat.JSON) }
                    ) {
                        Text(stringResource(R.string.links_export_search_json))
                    }
                    TextButton(
                        enabled = !isLoading && !exportViewModel.isLoading,
                        onClick = { requestExportFromLoader(LinkExportFormat.CSV) }
                    ) {
                        Text(stringResource(R.string.links_export_search_csv))
                    }
                }
            }

            }

            if ((!errorMessage.isNullOrBlank() && !isLoading) || !isOnline) {
                val cleanError = errorMessage?.replace(Regex("""\s+"""), " ")?.take(200).orEmpty()
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        if (cleanError.isNotBlank()) {
                            Text(
                                text = cleanError,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!isOnline) {
                            Text(
                                text = stringResource(R.string.links_offline_error_hint),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        TextButton(
                            onClick = onRefresh,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                            Text(
                                text = if (isOnline) {
                                    stringResource(R.string.links_retry)
                                } else {
                                    stringResource(R.string.links_retry_connection)
                                }
                            )
                        }
                    }
                }
            }

            if (selectionMode) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.links_selection_count, selectedLinks.size),
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    selectedLinkKeys = displayedSelectionKeys.distinct()
                                }
                            ) {
                                Text(stringResource(R.string.links_select_all))
                            }
                            TextButton(onClick = ::exitSelectionMode) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            TextButton(
                                enabled = selectedLinks.isNotEmpty(),
                                onClick = { showBulkTagDialog = true }
                            ) {
                                Text(stringResource(R.string.links_bulk_tag))
                            }
                            TextButton(
                                enabled = selectedLinks.isNotEmpty(),
                                onClick = { shareLinks(selectedLinks) }
                            ) {
                                Text(stringResource(R.string.links_action_share))
                            }
                            TextButton(
                                enabled = selectedLinks.isNotEmpty(),
                                onClick = { showBulkDeleteConfirm = true }
                            ) {
                                Text(stringResource(R.string.links_action_delete))
                            }
                            TextButton(
                                enabled = selectedLinks.isNotEmpty() && !exportViewModel.isLoading,
                                onClick = { requestExport(selectedLinks, LinkExportFormat.JSON) }
                            ) {
                                Text(stringResource(R.string.links_export_json))
                            }
                            TextButton(
                                enabled = selectedLinks.isNotEmpty() && !exportViewModel.isLoading,
                                onClick = { requestExport(selectedLinks, LinkExportFormat.CSV) }
                            ) {
                                Text(stringResource(R.string.links_export_csv))
                            }
                        }
                    }
                }
            }

            PullToRefreshBox(
                isRefreshing = isLoading || isRefreshingRecent,
                onRefresh = onRefresh,
                modifier = if (filtersExpanded) {
                    Modifier
                        .fillMaxWidth()
                        .height(400.dp)
                } else {
                    Modifier.fillMaxSize()
                }
            ) {
                if (isLoading && displayedLinks.isEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        CircularProgressIndicator()
                    }
                } else if (displayedLinks.isEmpty()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Text(
                            text = if (hasActiveFilter) {
                                stringResource(R.string.links_empty_filtered)
                            } else {
                                stringResource(R.string.links_empty_found)
                            }
                        )
                        if (hasActiveFilter) {
                            TextButton(
                                onClick = clearAllFilters,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(stringResource(R.string.links_reset_filters))
                            }
                        }
                        if (hasPrevious || hasNext) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = 16.dp)
                            ) {
                                OutlinedButton(
                                    enabled = hasPrevious && !isLoading,
                                    onClick = onPreviousPage
                                ) {
                                    Text(stringResource(R.string.links_page_previous))
                                }
                                OutlinedButton(
                                    enabled = hasNext && !isLoading,
                                    onClick = onNextPage
                                ) {
                                    Text(stringResource(R.string.links_page_next))
                                }
                            }
                        }
                        Text(
                            text = pageText,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                } else {
                    val privateLabel = stringResource(R.string.links_visibility_private)
                    val publicLabel = stringResource(R.string.links_visibility_public)
                    val pendingSyncLabel = stringResource(R.string.links_badge_pending_sync)
                    val isCompactDensity = displayDensity == ListingDensity.COMPACT.name
                    val collapsedTagLimit = if (isCompactDensity) 1 else 2

                    if (displayDensity != ListingDensity.GRID.name) {
                        LazyColumn(
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 84.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(
                            displayedLinks,
                            key = { index, _ -> displayedSelectionKeys[index] }
                        ) { _, item ->
                            val isPendingSync = isPendingListingLink(
                                item = item,
                                pendingSyncIds = pendingSyncIds,
                                pendingSyncUrls = pendingSyncUrls
                            )
                            val isFavorite = isFavoriteLink(item)
                            val ytVideoId = remember(item.url) { extractYouTubeVideoId(item.url) }
                            val resolvedThumbUrl = remember(item.url, item.description, effectiveThumbRefreshTick) {
                                EntryThumbnailResolver.resolveThumbnailUrl(item.url, item.description)
                            }
                            var cardExpanded by remember(item.id, item.url) {
                                mutableStateOf(false)
                            }

                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(
                                        onClick = {
                                            if (selectionMode) {
                                                toggleLinkSelection(selectionKeyFor(item))
                                            } else {
                                                ShaarliDiagLog.diag("OPEN_LINK id=${item.id} url=${item.url}")
                                                openLinkInBrowser(
                                                    context = context,
                                                    rawUrl = item.url,
                                                    scope = scope,
                                                    snackbarHostState = snackbarHostState,
                                                    emptyUrlMessage = emptyUrlMsg,
                                                    unsupportedSchemeMessage = unsupportedSchemeMsg,
                                                    noBrowserMessage = noBrowserMsg
                                                )
                                            }
                                        },
                                        onLongClick = {
                                            ShaarliDiagLog.diag("PREVIEW_OPEN id=${item.id} tags=${item.tags.size} url=${item.url}")
                                            previewLink = item
                                        }
                                    )
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            if (selectionMode) {
                                                Checkbox(
                                                    checked = selectionKeyFor(item) in selectedLinkKeys,
                                                    onCheckedChange = { toggleLinkSelection(selectionKeyFor(item)) }
                                                )
                                            }
                                            Text(
                                                text = item.title.ifBlank { item.url },
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = if (isCompactDensity) 1 else 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = { onEditLink(item) },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Edit,
                                                    contentDescription = stringResource(R.string.links_action_edit),
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = { cardMenuLink = item },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.MoreVert,
                                                    contentDescription = stringResource(R.string.links_more_actions_cd)
                                                )
                                            }
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 2.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isPendingSync) {
                                                    Icons.Default.Sync
                                                } else {
                                                    Icons.Default.CloudDone
                                                },
                                                contentDescription = if (isPendingSync) {
                                                    pendingSyncLabel
                                                } else {
                                                    stringResource(R.string.links_synced_data_notice)
                                                },
                                                tint = if (isPendingSync) {
                                                    MaterialTheme.colorScheme.tertiary
                                                } else {
                                                    MaterialTheme.colorScheme.primary
                                                },
                                                modifier = Modifier.size(18.dp)
                                            )
                                            if (ytVideoId != null) {
                                                Icon(
                                                    imageVector = Icons.Default.PlayArrow,
                                                    contentDescription = stringResource(R.string.links_youtube_player_cd),
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            if (!hideThumbnails && !resolvedThumbUrl.isNullOrBlank()) {
                                                Icon(
                                                    imageVector = Icons.Default.Image,
                                                    contentDescription = stringResource(R.string.links_image_viewer_cd),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            if (isFavorite) {
                                                Icon(
                                                    imageVector = Icons.Default.Star,
                                                    contentDescription = stringResource(R.string.links_favorite_cd),
                                                    tint = MaterialTheme.colorScheme.tertiary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            Icon(
                                                imageVector = if (item.isPrivate) {
                                                    Icons.Default.Lock
                                                } else {
                                                    Icons.Default.Public
                                                },
                                                contentDescription = if (item.isPrivate) privateLabel else publicLabel,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = if (isPendingSync) {
                                                    pendingSyncLabel
                                                } else if (item.isPrivate) {
                                                    privateLabel
                                                } else {
                                                    publicLabel
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isPendingSync) {
                                                    MaterialTheme.colorScheme.tertiary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = item.url,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.clickable {
                                            openLinkInBrowser(
                                                context = context,
                                                rawUrl = item.url,
                                                scope = scope,
                                                snackbarHostState = snackbarHostState,
                                                emptyUrlMessage = emptyUrlMsg,
                                                unsupportedSchemeMessage = unsupportedSchemeMsg,
                                                noBrowserMessage = noBrowserMsg
                                            )
                                        }
                                    )
                                    EntryThumbnail(
                                        linkUrl = item.url,
                                        description = item.description,
                                        height = if (cardExpanded) {
                                            160.dp
                                        } else if (isCompactDensity) {
                                            64.dp
                                        } else {
                                            96.dp
                                        },
                                        refreshKey = effectiveThumbRefreshTick,
                                        showThumbnails = !hideThumbnails,
                                        contentDescription = stringResource(
                                            R.string.thumbnail_preview_for_cd,
                                            item.title.ifBlank { item.url }
                                        ),
                                        showUnavailable = cardExpanded,
                                        modifier = Modifier.padding(top = 6.dp)
                                    )
                                    if (item.description.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        MarkdownDescriptionText(
                                            markdown = item.description,
                                            maxLines = if (cardExpanded) {
                                                Int.MAX_VALUE
                                            } else if (isCompactDensity) {
                                                1
                                            } else {
                                                2
                                            },
                                            compact = !cardExpanded,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (item.description.isNotBlank() || item.tags.size > collapsedTagLimit) {
                                        TextButton(
                                            onClick = { cardExpanded = !cardExpanded },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text(
                                                text = when {
                                                    cardExpanded -> stringResource(R.string.links_show_less)
                                                    item.description.isBlank() && item.tags.size > collapsedTagLimit ->
                                                        stringResource(R.string.links_more_tags, item.tags.size - collapsedTagLimit)
                                                    else -> stringResource(R.string.links_show_more)
                                                }
                                            )
                                        }
                                    }
                                    if (item.tags.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            item.tags.take(if (cardExpanded) Int.MAX_VALUE else collapsedTagLimit).forEach { tag ->
                                                AssistChip(
                                                    onClick = {
                                                        ShaarliDiagLog.diag("TAG_FILTER_SELECT source=card id=${item.id} tag=$tag")
                                                        onAddTagFilter(tag)
                                                    },
                                                    label = { Text("#$tag") }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "pagination-controls") {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp)
                            ) {
                                OutlinedButton(
                                    enabled = hasPrevious && !isLoading,
                                    onClick = onPreviousPage
                                ) {
                                    Text(stringResource(R.string.links_page_previous))
                                }
                                Text(
                                    text = pageText,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Button(
                                    enabled = hasNext && !isLoading,
                                    onClick = onNextPage
                                ) {
                                    Text(stringResource(R.string.links_page_next))
                                }
                            }
                        }
                    }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            state = gridState,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(top = 8.dp, bottom = 84.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            gridItemsIndexed(
                                displayedLinks,
                                key = { index, _ -> displayedSelectionKeys[index] }
                            ) { _, item ->
                                val isPendingSync = isPendingListingLink(
                                    item = item,
                                    pendingSyncIds = pendingSyncIds,
                                    pendingSyncUrls = pendingSyncUrls
                                )
                                GridLinkCard(
                                    item = item,
                                    isFavorite = isFavoriteLink(item),
                                    isPendingSync = isPendingSync,
                                    selectionMode = selectionMode,
                                    selected = selectionKeyFor(item) in selectedLinkKeys,
                                    hideThumbnails = hideThumbnails,
                                    externalThumbRefreshTick = effectiveThumbRefreshTick,
                                    onClick = {
                                        if (selectionMode) {
                                            toggleLinkSelection(selectionKeyFor(item))
                                        } else {
                                            openLinkInBrowser(
                                                context = context,
                                                rawUrl = item.url,
                                                scope = scope,
                                                snackbarHostState = snackbarHostState,
                                                emptyUrlMessage = emptyUrlMsg,
                                                unsupportedSchemeMessage = unsupportedSchemeMsg,
                                                noBrowserMessage = noBrowserMsg
                                            )
                                        }
                                    },
                                    onLongClick = { previewLink = item },
                                    onToggleSelection = { toggleLinkSelection(selectionKeyFor(item)) },
                                    onEdit = { onEditLink(item) },
                                    onMore = { cardMenuLink = item },
                                    onAddTagFilter = onAddTagFilter
                                )
                            }
                            item(
                                key = "pagination-controls",
                                span = { GridItemSpan(maxLineSpan) }
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp)
                                ) {
                                    OutlinedButton(
                                        enabled = hasPrevious && !isLoading,
                                        onClick = onPreviousPage
                                    ) {
                                        Text(stringResource(R.string.links_page_previous))
                                    }
                                    Text(
                                        text = pageText,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Button(
                                        enabled = hasNext && !isLoading,
                                        onClick = onNextPage
                                    ) {
                                        Text(stringResource(R.string.links_page_next))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBulkTagDialog) {
        AlertDialog(
            onDismissRequest = { showBulkTagDialog = false },
            title = { Text(stringResource(R.string.links_bulk_tag_title)) },
            text = {
                OutlinedTextField(
                    value = bulkTagInput,
                    onValueChange = { bulkTagInput = it.removePrefix("#") },
                    label = { Text(stringResource(R.string.links_bulk_tag_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = bulkTagInput.trim().removePrefix("#").isNotEmpty() && selectedLinks.isNotEmpty(),
                    onClick = {
                        onBulkTag(selectedLinks, bulkTagInput.trim().removePrefix("#"))
                        bulkTagInput = ""
                        showBulkTagDialog = false
                        exitSelectionMode()
                    }
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkTagDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showBulkDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBulkDeleteConfirm = false },
            title = { Text(stringResource(R.string.links_bulk_delete_title)) },
            text = {
                Text(stringResource(R.string.links_bulk_delete_message, selectedLinks.size))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onBulkDelete(selectedLinks)
                        showBulkDeleteConfirm = false
                        exitSelectionMode()
                    }
                ) {
                    Text(stringResource(R.string.links_action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    cardMenuLink?.let { link ->
        val linkYoutubeId = extractYouTubeVideoId(link.url)
        val linkThumbnailUrl = EntryThumbnailResolver.resolveThumbnailUrl(link.url, link.description)
        val linkIsFavorite = isFavoriteLink(link)
        ModalBottomSheet(
            onDismissRequest = { cardMenuLink = null },
            modifier = Modifier.navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = stringResource(
                        R.string.links_card_actions_title,
                        link.title.ifBlank { link.url }
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                CardActionRow(
                    icon = Icons.Default.Visibility,
                    label = stringResource(R.string.links_preview_title),
                    onClick = {
                        cardMenuLink = null
                        previewLink = link
                    }
                )
                CardActionRow(
                    icon = Icons.Default.Edit,
                    label = stringResource(R.string.links_action_edit),
                    onClick = {
                        cardMenuLink = null
                        onEditLink(link)
                    }
                )
                CardActionRow(
                    icon = if (linkIsFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                    label = stringResource(
                        if (linkIsFavorite) R.string.links_unfavorite_action else R.string.links_favorite_action
                    ),
                    onClick = {
                        cardMenuLink = null
                        onToggleFavorite(link)
                    }
                )
                CardActionRow(
                    icon = Icons.Default.CheckBox,
                    label = stringResource(R.string.links_select_action),
                    onClick = {
                        cardMenuLink = null
                        selectionMode = true
                        val selectionKey = selectionKeyFor(link)
                        if (selectionKey !in selectedLinkKeys) {
                            selectedLinkKeys = selectedLinkKeys + selectionKey
                        }
                    }
                )
                if (linkYoutubeId != null) {
                    CardActionRow(
                        icon = Icons.Default.PlayArrow,
                        label = stringResource(R.string.links_open_youtube_action),
                        onClick = {
                            cardMenuLink = null
                            onOpenYouTube(link.title.ifBlank { link.url }, linkYoutubeId)
                        }
                    )
                }
                if (!hideThumbnails && !linkThumbnailUrl.isNullOrBlank()) {
                    CardActionRow(
                        icon = Icons.Default.Image,
                        label = stringResource(R.string.links_open_image_action),
                        onClick = {
                            cardMenuLink = null
                            activeImageTarget = link.title.ifBlank { link.url } to linkThumbnailUrl
                        }
                    )
                }
                CardActionRow(
                    icon = Icons.Default.ContentCopy,
                    label = stringResource(R.string.links_copy_url),
                    onClick = {
                        cardMenuLink = null
                        clipboardManager.setText(AnnotatedString(link.url))
                        scope.launch {
                            snackbarHostState.showSnackbar(urlCopiedMsg)
                        }
                    }
                )
                CardActionRow(
                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                    label = stringResource(R.string.links_open_browser_cd),
                    onClick = {
                        cardMenuLink = null
                        openLinkInBrowser(
                            context = context,
                            rawUrl = link.url,
                            scope = scope,
                            snackbarHostState = snackbarHostState,
                            emptyUrlMessage = emptyUrlMsg,
                            unsupportedSchemeMessage = unsupportedSchemeMsg,
                            noBrowserMessage = noBrowserMsg
                        )
                    }
                )
                CardActionRow(
                    icon = Icons.Default.Share,
                    label = stringResource(R.string.links_action_share),
                    onClick = {
                        cardMenuLink = null
                        onShareLink(link)
                    }
                )
                CardActionRow(
                    icon = Icons.Default.Delete,
                    label = stringResource(R.string.links_action_delete),
                    onClick = {
                        cardMenuLink = null
                        onDeleteLink(link)
                    }
                )
            }
        }
    }

    activeImageTarget?.let { (imgTitle, imgUrl) ->
        ImageViewerDialog(
            title = imgTitle,
            imageUrl = imgUrl,
            onDismiss = { activeImageTarget = null },
            onOpenExternal = {
                activeImageTarget = null
                openLinkInBrowser(
                    context = context,
                    rawUrl = imgUrl,
                    scope = scope,
                    snackbarHostState = snackbarHostState,
                    emptyUrlMessage = emptyUrlMsg,
                    unsupportedSchemeMessage = unsupportedSchemeMsg,
                    noBrowserMessage = noBrowserMsg
                )
            }
        )
    }

    if (showSyncDialog) {
        SyncActionsDialog(
            visibleLinksCount = displayedLinks.size,
            cachedLinksCount = cachedLinksCount.coerceAtLeast(displayedLinks.size),
            isSyncingThumbnails = isSyncingThumbnails,
            isFullSyncing = isFullSyncing,
            onDismiss = { showSyncDialog = false },
            onSyncThumbnails = triggerVisibleThumbnailsSync,
            onSyncAllThumbnails = onSyncAllThumbnails,
            onForceFullSync = onForceFullSync,
            onRefreshPage = onRefresh,
            onCancelFullSync = onCancelFullSync,
            onCancelThumbnails = ::cancelThumbnailSync,
            onRefreshLast20Links = onRefreshLast20Links
        )
    }

    previewLink?.let { target ->
        val applySummaryMode: (String, String) -> Unit = { summary, mode ->
            val nextDescription = when (mode) {
                "append" -> appendSummaryToDescription(summary, target.description)
                "replace" -> replaceDescriptionWithSummary(summary, target.description)
                else -> prependSummaryToDescription(summary, target.description)
            }
            val updatedLink = target.copy(description = nextDescription)
            ShaarliDiagLog.diag(
                "AI_SUMMARY_APPLY mode=$mode id=${target.id} hadDescription=${target.description.isNotBlank()} chars=${summary.length}"
            )
            previewLink = null
            if (onApplySummaryOfflineFirst != null) {
                onApplySummaryOfflineFirst(updatedLink)
            } else {
                onEditLink(updatedLink)
            }
        }

        LinkPreviewDialog(
            link = target,
            globalRefreshTick = effectiveThumbRefreshTick,
            onDismiss = { previewLink = null },
            onOpenYouTube = { ytTitle, ytId ->
                previewLink = null
                onOpenYouTube(ytTitle, ytId)
            },
            onOpenImageViewer = { imgTitle, imgUrl ->
                previewLink = null
                activeImageTarget = imgTitle to imgUrl
            },
            onSelectTag = { tag ->
                ShaarliDiagLog.diag("TAG_FILTER_SELECT source=preview id=${target.id} tag=$tag")
                previewLink = null
                onAddTagFilter(tag)
                onTagFilterInputChange("")
            },
            onCopyText = { textToCopy, message ->
                clipboardManager.setText(AnnotatedString(textToCopy))
                scope.launch {
                    snackbarHostState.showSnackbar(message)
                }
            },
            onPrependSummaryToDescription = { summary ->
                applySummaryMode(summary, "prepend")
            },
            onAppendSummaryToDescription = { summary ->
                applySummaryMode(summary, "append")
            },
            onReplaceDescriptionWithSummary = { summary ->
                applySummaryMode(summary, "replace")
            },
            onOpenBrowser = {
                previewLink = null
                openLinkInBrowser(
                    context = context,
                    rawUrl = target.url,
                    scope = scope,
                    snackbarHostState = snackbarHostState,
                    emptyUrlMessage = emptyUrlMsg,
                    unsupportedSchemeMessage = unsupportedSchemeMsg,
                    noBrowserMessage = noBrowserMsg
                )
            },
            onEdit = {
                previewLink = null
                onEditLink(target)
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun GridLinkCard(
    item: ShaarliLink,
    isFavorite: Boolean,
    isPendingSync: Boolean,
    selectionMode: Boolean,
    selected: Boolean,
    hideThumbnails: Boolean,
    externalThumbRefreshTick: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleSelection: () -> Unit,
    onEdit: () -> Unit,
    onMore: () -> Unit,
    onAddTagFilter: (String) -> Unit
) {
    var expanded by remember(item.id, item.url) { mutableStateOf(false) }
    val privateLabel = stringResource(R.string.links_visibility_private)
    val publicLabel = stringResource(R.string.links_visibility_public)
    val pendingSyncLabel = stringResource(R.string.links_badge_pending_sync)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selectionMode) {
                    Checkbox(
                        checked = selected,
                        onCheckedChange = { onToggleSelection() }
                    )
                }
                Text(
                    text = item.title.ifBlank { item.url },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = stringResource(R.string.links_action_edit),
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onMore,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.links_more_actions_cd)
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(top = 2.dp)
            ) {
                Icon(
                    imageVector = if (isPendingSync) Icons.Default.Sync else Icons.Default.CloudDone,
                    contentDescription = if (isPendingSync) {
                        pendingSyncLabel
                    } else {
                        stringResource(R.string.links_synced_data_notice)
                    },
                    tint = if (isPendingSync) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(16.dp)
                )
                if (isFavorite) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = stringResource(R.string.links_favorite_cd),
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Icon(
                    imageVector = if (item.isPrivate) Icons.Default.Lock else Icons.Default.Public,
                    contentDescription = if (item.isPrivate) privateLabel else publicLabel,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = item.url,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp)
            )
            EntryThumbnail(
                linkUrl = item.url,
                description = item.description,
                height = if (expanded) 180.dp else 120.dp,
                refreshKey = externalThumbRefreshTick,
                showThumbnails = !hideThumbnails,
                contentDescription = stringResource(
                    R.string.thumbnail_preview_for_cd,
                    item.title.ifBlank { item.url }
                ),
                showUnavailable = expanded,
                modifier = Modifier.padding(top = 6.dp)
            )
            if (item.description.isNotBlank()) {
                MarkdownDescriptionText(
                    markdown = item.description,
                    maxLines = if (expanded) Int.MAX_VALUE else 2,
                    compact = !expanded,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (item.description.isNotBlank() || item.tags.size > 2) {
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = if (expanded) {
                            stringResource(R.string.links_show_less)
                        } else {
                            stringResource(R.string.links_show_more)
                        }
                    )
                }
            }
            if (item.tags.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    item.tags.take(if (expanded) Int.MAX_VALUE else 2).forEach { tag ->
                        AssistChip(
                            onClick = { onAddTagFilter(tag) },
                            label = { Text("#$tag") }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinkPreviewDialog(
    link: ShaarliLink,
    globalRefreshTick: Int = 0,
    onDismiss: () -> Unit,
    onOpenYouTube: (String, String) -> Unit = { _, _ -> },
    onOpenImageViewer: (String, String) -> Unit = { _, _ -> },
    onSelectTag: (String) -> Unit,
    onCopyText: (String, String) -> Unit,
    onPrependSummaryToDescription: (String) -> Unit,
    onAppendSummaryToDescription: (String) -> Unit = onPrependSummaryToDescription,
    onReplaceDescriptionWithSummary: (String) -> Unit = onPrependSummaryToDescription,
    onOpenBrowser: () -> Unit,
    onEdit: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var localThumbRefreshTick by remember(link.id, link.url) { mutableIntStateOf(0) }
    var isRefreshingThumb by remember(link.id, link.url) { mutableStateOf(false) }

    var summaryText by remember(link.id, link.url) { mutableStateOf<String?>(null) }
    var summaryError by remember(link.id, link.url) { mutableStateOf<String?>(null) }
    var isSummarizing by remember(link.id, link.url) { mutableStateOf(false) }

    val ytVideoId = remember(link.url) { extractYouTubeVideoId(link.url) }
    val resolvedThumbUrl = remember(link.url, link.description, globalRefreshTick, localThumbRefreshTick) {
        EntryThumbnailResolver.resolveThumbnailUrl(link.url, link.description)
    }

    val summaryCopiedMsg = stringResource(R.string.links_ai_summary_copied)
    val urlCopiedMsg = stringResource(R.string.links_url_copied)
    val aiSummaryFailedMsg = stringResource(R.string.links_ai_summary_failed)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = link.title.ifBlank { link.url },
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = link.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )

                if (ytVideoId != null) {
                    OutlinedButton(
                        onClick = { onOpenYouTube(link.title.ifBlank { link.url }, ytVideoId) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier
                                .size(18.dp)
                                .padding(end = 6.dp)
                        )
                        Text(stringResource(R.string.links_open_youtube_action))
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (!resolvedThumbUrl.isNullOrBlank()) {
                                Modifier.clickable {
                                    onOpenImageViewer(link.title.ifBlank { link.url }, resolvedThumbUrl)
                                }
                            } else {
                                Modifier
                            }
                        )
                ) {
                    EntryThumbnail(
                        linkUrl = link.url,
                        description = link.description,
                        height = 200.dp,
                        refreshKey = globalRefreshTick + localThumbRefreshTick
                    )
                }

                if (!resolvedThumbUrl.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = { onOpenImageViewer(link.title.ifBlank { link.url }, resolvedThumbUrl) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Image,
                            contentDescription = null,
                            modifier = Modifier
                                .size(18.dp)
                                .padding(end = 6.dp)
                        )
                        Text(stringResource(R.string.links_open_image_action))
                    }
                }

                OutlinedButton(
                    enabled = !isRefreshingThumb && link.url.isNotBlank(),
                    onClick = {
                        ShaarliDiagLog.diag("THUMB_REFRESH_SINGLE id=${link.id} url=${link.url}")
                        isRefreshingThumb = true
                        scope.launch {
                            try {
                                EntryThumbnailResolver.refreshThumbnailForLink(
                                    linkUrl = link.url,
                                    description = link.description,
                                    forceReload = true
                                )
                                localThumbRefreshTick += 1
                            } finally {
                                isRefreshingThumb = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isRefreshingThumb) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .size(18.dp)
                                .padding(end = 6.dp),
                            strokeWidth = 2.dp
                        )
                        Text(stringResource(R.string.links_refreshing_thumbnail))
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier
                                .size(18.dp)
                                .padding(end = 6.dp)
                        )
                        Text(stringResource(R.string.links_refresh_thumbnail))
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (link.isPrivate) Icons.Default.Lock else Icons.Default.Public,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (link.isPrivate) {
                            stringResource(R.string.links_visibility_private)
                        } else {
                            stringResource(R.string.links_visibility_public)
                        },
                        style = MaterialTheme.typography.labelMedium
                    )
                    if (link.created.isNotBlank()) {
                        Text(
                            text = context.getString(R.string.links_created_prefix, link.created),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (link.description.isNotBlank()) {
                    MarkdownDescriptionText(markdown = link.description)
                } else {
                    Text(
                        text = stringResource(R.string.links_no_description),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedButton(
                    enabled = !isSummarizing,
                    onClick = {
                        ShaarliDiagLog.diag("AI_SUMMARY_TRIGGER id=${link.id} url=${link.url}")
                        isSummarizing = true
                        summaryError = null
                        scope.launch {
                            LinkAiSummarizer.summarizeLink(
                                context = context,
                                url = link.url,
                                title = link.title,
                                description = link.description
                            ).onSuccess { generated ->
                                summaryText = generated
                            }.onFailure { err ->
                                summaryError = err.message ?: aiSummaryFailedMsg
                            }
                            isSummarizing = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isSummarizing) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .size(18.dp)
                                .padding(end = 6.dp),
                            strokeWidth = 2.dp
                        )
                        Text(stringResource(R.string.links_summarizing_ai))
                    } else {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier
                                .size(18.dp)
                                .padding(end = 6.dp)
                        )
                        Text(stringResource(R.string.links_ai_summary_title))
                    }
                }

                if (!summaryError.isNullOrBlank()) {
                    Text(
                        text = summaryError.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                summaryText?.let { summary ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = stringResource(R.string.links_ai_summary_title),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                TextButton(
                                    onClick = {
                                        onCopyText(summary, summaryCopiedMsg)
                                    }
                                ) {
                                    Text(stringResource(R.string.links_copy))
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                TextButton(
                                    onClick = { onPrependSummaryToDescription(summary) }
                                ) {
                                    Text(stringResource(R.string.links_prepend_summary))
                                }
                                TextButton(
                                    onClick = { onAppendSummaryToDescription(summary) }
                                ) {
                                    Text(stringResource(R.string.links_append_summary))
                                }
                                TextButton(
                                    onClick = { onReplaceDescriptionWithSummary(summary) }
                                ) {
                                    Text(stringResource(R.string.links_replace_summary))
                                }
                            }
                            MarkdownDescriptionText(markdown = summary)
                        }
                    }
                }

                if (link.tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        link.tags.forEach { tag ->
                            AssistChip(
                                onClick = { onSelectTag(tag) },
                                label = { Text("#$tag") }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    onClick = {
                        onCopyText(link.url, urlCopiedMsg)
                        onDismiss()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier
                            .size(18.dp)
                            .padding(end = 4.dp)
                    )
                    Text(stringResource(R.string.links_copy_url))
                }
                TextButton(onClick = onEdit) {
                    Text(stringResource(R.string.links_action_edit))
                }
                TextButton(onClick = onOpenBrowser) {
                    Text(stringResource(R.string.links_action_open_browser))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.links_close))
            }
        }
    )
}

private sealed interface MarkdownBlock {
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
    data object HorizontalRule : MarkdownBlock
    data class TableBlock(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock
    data class LineBlock(val text: String, val style: TextStyle, val isQuote: Boolean) : MarkdownBlock
}

private fun splitTableRow(line: String): List<String> {
    val trimmed = line.trim().removePrefix("|").removeSuffix("|")
    return trimmed.split("|").map { it.trim() }
}

private fun isTableSeparatorLine(line: String): Boolean {
    val cells = splitTableRow(line)
    if (cells.isEmpty()) return false
    return cells.all { cell -> Regex("""^:?-+:?$""").matches(cell.trim()) }
}

private fun parseMarkdownBlocks(
    markdown: String,
    heading1Style: TextStyle,
    heading2Style: TextStyle,
    heading3Style: TextStyle,
    bodyStyle: TextStyle
): List<MarkdownBlock> {
    val lines = markdown.replace("\r\n", "\n").split("\n")
    val blocks = mutableListOf<MarkdownBlock>()
    var i = 0

    while (i < lines.size) {
        val rawLine = lines[i]
        val trimmed = rawLine.trim()

        if (trimmed.startsWith("```")) {
            val lang = trimmed.removePrefix("```").trim()
            val codeLines = mutableListOf<String>()
            i += 1
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                codeLines.add(lines[i])
                i += 1
            }
            if (i < lines.size && lines[i].trim().startsWith("```")) {
                i += 1
            }
            blocks.add(MarkdownBlock.CodeBlock(language = lang, code = codeLines.joinToString("\n")))
            continue
        }

        if (trimmed.contains("|") && i + 1 < lines.size && isTableSeparatorLine(lines[i + 1])) {
            val headers = splitTableRow(lines[i])
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].trim().contains("|") && lines[i].trim().isNotEmpty()) {
                rows.add(splitTableRow(lines[i]))
                i += 1
            }
            blocks.add(MarkdownBlock.TableBlock(headers = headers, rows = rows))
            continue
        }

        if (Regex("""^(\*{3,}|-{3,}|_{3,})$""").matches(trimmed)) {
            blocks.add(MarkdownBlock.HorizontalRule)
            i += 1
            continue
        }

        if (trimmed.isEmpty()) {
            blocks.add(MarkdownBlock.LineBlock(text = "", style = bodyStyle, isQuote = false))
            i += 1
            continue
        }

        val headingMatch = Regex("""^(#{1,6})\s+(.*)$""").find(trimmed)
        val quoteMatch = Regex("""^>\s?(.*)$""").find(trimmed)
        val nestedBulletMatch = Regex("""^(\s*)([-*+])\s+(.*)$""").find(rawLine)
        val nestedOrderedMatch = Regex("""^(\s*)(\d+)\.\s+(.*)$""").find(rawLine)

        when {
            headingMatch != null -> {
                val level = headingMatch.groupValues[1].length
                val style = when (level) {
                    1 -> heading1Style
                    2 -> heading2Style
                    else -> heading3Style
                }
                blocks.add(
                    MarkdownBlock.LineBlock(
                        text = headingMatch.groupValues[2],
                        style = style,
                        isQuote = false
                    )
                )
            }
            quoteMatch != null -> {
                blocks.add(
                    MarkdownBlock.LineBlock(
                        text = "« ${quoteMatch.groupValues[1]} »",
                        style = bodyStyle.copy(fontStyle = FontStyle.Italic),
                        isQuote = true
                    )
                )
            }
            nestedBulletMatch != null -> {
                val indentLevel = (nestedBulletMatch.groupValues[1].length / 2).coerceAtLeast(0)
                val prefix = "  ".repeat(indentLevel) + "• "
                blocks.add(
                    MarkdownBlock.LineBlock(
                        text = prefix + nestedBulletMatch.groupValues[3],
                        style = bodyStyle,
                        isQuote = false
                    )
                )
            }
            nestedOrderedMatch != null -> {
                val indentLevel = (nestedOrderedMatch.groupValues[1].length / 2).coerceAtLeast(0)
                val prefix = "  ".repeat(indentLevel) + "${nestedOrderedMatch.groupValues[2]}. "
                blocks.add(
                    MarkdownBlock.LineBlock(
                        text = prefix + nestedOrderedMatch.groupValues[3],
                        style = bodyStyle,
                        isQuote = false
                    )
                )
            }
            else -> {
                blocks.add(
                    MarkdownBlock.LineBlock(
                        text = rawLine.trimEnd(),
                        style = bodyStyle,
                        isQuote = false
                    )
                )
            }
        }
        i += 1
    }

    return blocks
}

@Composable
private fun MarkdownDescriptionText(
    markdown: String,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    compact: Boolean = false,
    overflow: TextOverflow = TextOverflow.Clip
) {
    val heading1Style = MaterialTheme.typography.titleMedium
    val heading2Style = MaterialTheme.typography.titleSmall
    val heading3Style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
    val bodyStyle = MaterialTheme.typography.bodyMedium

    val blocks = remember(markdown) {
        parseMarkdownBlocks(
            markdown = markdown,
            heading1Style = heading1Style,
            heading2Style = heading2Style,
            heading3Style = heading3Style,
            bodyStyle = bodyStyle
        )
    }

    val visibleBlocks = remember(blocks, maxLines, compact) {
        when {
            compact -> blocks.filterIsInstance<MarkdownBlock.LineBlock>()
                .firstOrNull { it.text.isNotBlank() }
                ?.let(::listOf)
                .orEmpty()
            maxLines == Int.MAX_VALUE -> blocks
            else -> blocks.take(maxLines * 2)
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
    ) {
        visibleBlocks.forEach { block ->
            when (block) {
                is MarkdownBlock.HorizontalRule -> {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                }
                is MarkdownBlock.CodeBlock -> {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(8.dp)
                        ) {
                            if (block.language.isNotBlank()) {
                                Text(
                                    text = block.language,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = block.code,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace
                                ),
                                maxLines = if (maxLines == Int.MAX_VALUE) Int.MAX_VALUE else 6,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            )
                        }
                    }
                }
                is MarkdownBlock.TableBlock -> {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(8.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                block.headers.forEach { header ->
                                    Text(
                                        text = parseInlineMarkdown(header),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            HorizontalDivider()
                            block.rows.take(if (maxLines == Int.MAX_VALUE) block.rows.size else 4).forEach { rowCells ->
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    rowCells.forEach { cell ->
                                        Text(
                                            text = parseInlineMarkdown(cell),
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                is MarkdownBlock.LineBlock -> {
                    if (block.text.isBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                    } else {
                        val annotated = remember(block.text) {
                            parseInlineMarkdown(block.text)
                        }
                        Text(
                            text = annotated,
                            style = block.style,
                            color = if (block.isQuote) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = when {
                                compact -> 2
                                maxLines == Int.MAX_VALUE -> Int.MAX_VALUE
                                else -> 3
                            },
                            overflow = overflow
                        )
                    }
                }
            }
        }
    }
}

private fun parseInlineMarkdown(text: String): AnnotatedString {
    val builder = AnnotatedString.Builder()
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("***", i) -> {
                val end = text.indexOf("***", i + 3)
                if (end > i + 3) {
                    val inner = text.substring(i + 3, end)
                    val startIdx = builder.length
                    builder.append(inner)
                    builder.addStyle(
                        SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic),
                        startIdx,
                        builder.length
                    )
                    i = end + 3
                    continue
                }
            }
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    val inner = text.substring(i + 2, end)
                    val startIdx = builder.length
                    builder.append(inner)
                    builder.addStyle(
                        SpanStyle(fontWeight = FontWeight.Bold),
                        startIdx,
                        builder.length
                    )
                    i = end + 2
                    continue
                }
            }
            text.startsWith("~~", i) -> {
                val end = text.indexOf("~~", i + 2)
                if (end > i + 2) {
                    val inner = text.substring(i + 2, end)
                    val startIdx = builder.length
                    builder.append(inner)
                    builder.addStyle(
                        SpanStyle(textDecoration = TextDecoration.LineThrough),
                        startIdx,
                        builder.length
                    )
                    i = end + 2
                    continue
                }
            }
            text[i] == '*' || text[i] == '_' -> {
                val delim = text[i]
                val end = text.indexOf(delim, i + 1)
                if (end > i + 1) {
                    val inner = text.substring(i + 1, end)
                    val startIdx = builder.length
                    builder.append(inner)
                    builder.addStyle(
                        SpanStyle(fontStyle = FontStyle.Italic),
                        startIdx,
                        builder.length
                    )
                    i = end + 1
                    continue
                }
            }
            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    val inner = text.substring(i + 1, end)
                    val startIdx = builder.length
                    builder.append(inner)
                    builder.addStyle(
                        SpanStyle(fontFamily = FontFamily.Monospace),
                        startIdx,
                        builder.length
                    )
                    i = end + 1
                    continue
                }
            }
            text[i] == '[' -> {
                val closeBracket = text.indexOf(']', i + 1)
                if (closeBracket > i + 1 && closeBracket + 1 < text.length && text[closeBracket + 1] == '(') {
                    val closeParen = text.indexOf(')', closeBracket + 2)
                    if (closeParen > closeBracket + 2) {
                        val label = text.substring(i + 1, closeBracket)
                        val linkUrl = text.substring(closeBracket + 2, closeParen)
                        val startIdx = builder.length
                        builder.append("$label ($linkUrl)")
                        builder.addStyle(
                            SpanStyle(textDecoration = TextDecoration.Underline),
                            startIdx,
                            builder.length
                        )
                        i = closeParen + 1
                        continue
                    }
                }
            }
        }
        builder.append(text[i])
        i += 1
    }
    return builder.toAnnotatedString()
}

private fun openLinkInBrowser(
    context: Context,
    rawUrl: String,
    scope: CoroutineScope,
    snackbarHostState: SnackbarHostState,
    emptyUrlMessage: String,
    unsupportedSchemeMessage: String,
    noBrowserMessage: String
) {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) {
        scope.launch { snackbarHostState.showSnackbar(emptyUrlMessage) }
        return
    }

    val normalizedUrl = if (
        trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)
    ) {
        trimmed
    } else {
        "https://$trimmed"
    }

    val uri = Uri.parse(normalizedUrl)
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") {
        scope.launch { snackbarHostState.showSnackbar(unsupportedSchemeMessage) }
        return
    }

    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        scope.launch {
            snackbarHostState.showSnackbar(noBrowserMessage)
        }
    }
}