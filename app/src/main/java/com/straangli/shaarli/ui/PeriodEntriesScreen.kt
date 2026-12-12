package com.straangli.shaarli.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.R
import com.straangli.shaarli.data.ShaarliConfig
import com.straangli.shaarli.data.ShaarliLink
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

enum class EntryPeriod {
    DAILY,
    WEEKLY,
    MONTHLY
}

private fun cleanNonNullText(raw: String?): String {
    val trimmed = raw?.trim().orEmpty()
    return if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) "" else trimmed
}

private fun parseCompactYmd(raw: String): LocalDate? {
    val cleaned = cleanNonNullText(raw).removePrefix("#").removePrefix("[").removeSuffix("]")
    val digits = cleaned.takeWhile { it.isDigit() }
    if (digits.length < 8) return null
    val ymd = digits.take(8)
    return runCatching {
        val year = ymd.substring(0, 4).toInt()
        val month = ymd.substring(4, 6).toInt()
        val day = ymd.substring(6, 8).toInt()
        if (year in 1970..2100 && month in 1..12 && day in 1..31) {
            LocalDate.of(year, month, day)
        } else {
            null
        }
    }.getOrNull()
}

private fun parseEntryLocalDate(
    link: ShaarliLink,
    zoneId: ZoneId,
    autoDateTagPattern: String,
    locale: Locale = Locale.getDefault()
): LocalDate? {
    val candidates = buildList {
        val cleanCreated = cleanNonNullText(link.created)
        val cleanUpdated = cleanNonNullText(link.updated)
        if (cleanCreated.isNotBlank()) add(cleanCreated)
        if (cleanUpdated.isNotBlank()) add(cleanUpdated)
    }

    for (raw in candidates) {
        runCatching {
            return OffsetDateTime.parse(raw).atZoneSameInstant(zoneId).toLocalDate()
        }
        runCatching {
            return Instant.parse(raw).atZone(zoneId).toLocalDate()
        }
        runCatching {
            return LocalDateTime.parse(raw.replace(' ', 'T')).toLocalDate()
        }
        runCatching {
            return LocalDate.parse(raw.take(10), DateTimeFormatter.ISO_LOCAL_DATE)
        }
        parseCompactYmd(raw)?.let { return it }
        if (raw.all { it.isDigit() } && raw.length >= 10) {
            runCatching {
                val value = raw.toLong()
                val instant = if (raw.length >= 13) Instant.ofEpochMilli(value) else Instant.ofEpochSecond(value)
                return instant.atZone(zoneId).toLocalDate()
            }
        }
    }

    for (tag in link.tags) {
        parseCompactYmd(tag)?.let { return it }
    }

    val todayInZone = LocalDate.now(zoneId)
    val configuredDate = runCatching {
        val cleanPattern = autoDateTagPattern.trim().removePrefix("#")
            .ifEmpty { ShaarliConfig.DEFAULT_AUTO_DATE_TAG_PATTERN }
        val formatter = DateTimeFormatter.ofPattern(cleanPattern, locale)
        todayInZone.atStartOfDay(zoneId).format(formatter).trim().removePrefix("#")
    }.getOrNull()

    val todayCompact = todayInZone.format(DateTimeFormatter.BASIC_ISO_DATE)
    val hasTodayTag = link.tags.any { tag ->
        val clean = cleanNonNullText(tag).removePrefix("#")
        clean == todayCompact || (!configuredDate.isNullOrEmpty() && clean.equals(configuredDate, ignoreCase = true))
    }
    if (hasTodayTag) {
        return todayInZone
    }

    return null
}

fun filterLinksByPeriod(
    links: List<ShaarliLink>,
    period: EntryPeriod,
    zoneId: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
    autoDateTagPattern: String = ShaarliConfig.DEFAULT_AUTO_DATE_TAG_PATTERN
): List<ShaarliLink> {
    val today = LocalDate.now(zoneId)
    val weekFields = WeekFields.of(locale)
    val currentWeek = today.get(weekFields.weekOfWeekBasedYear())
    val currentWeekYear = today.get(weekFields.weekBasedYear())

    val deduped = links.distinctBy {
        val cleanCreated = cleanNonNullText(it.created)
        if (it.id != 0) "id:${it.id}" else "url:${it.url.trim()}|created:$cleanCreated"
    }
    var unparsedCount = 0

    val result = deduped.filter { item ->
        val date = parseEntryLocalDate(
            link = item,
            zoneId = zoneId,
            autoDateTagPattern = autoDateTagPattern,
            locale = locale
        )
        if (date == null) {
            unparsedCount += 1
            return@filter false
        }

        when (period) {
            EntryPeriod.DAILY -> date == today
            EntryPeriod.WEEKLY -> {
                date.get(weekFields.weekOfWeekBasedYear()) == currentWeek &&
                    date.get(weekFields.weekBasedYear()) == currentWeekYear
            }
            EntryPeriod.MONTHLY -> {
                date.year == today.year && date.month == today.month
            }
        }
    }

    Log.d(
        "ShaarliPeriodDiag",
        "filter period=$period today=$today week=$currentWeek/$currentWeekYear month=${today.year}-${today.monthValue} input=${deduped.size} matched=${result.size} unparsed=$unparsedCount"
    )

    return result
}

private fun openExternalUrl(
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
    val normalized = if (
        trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)
    ) {
        trimmed
    } else {
        "https://$trimmed"
    }
    val uri = Uri.parse(normalized)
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PeriodEntriesScreen(
    links: List<ShaarliLink>,
    initialPeriod: EntryPeriod = EntryPeriod.DAILY,
    autoDateTagPattern: String = ShaarliConfig.DEFAULT_AUTO_DATE_TAG_PATTERN,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    onBack: () -> Unit,
    onShareLink: (ShaarliLink) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboardManager = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedPeriod by remember(initialPeriod) { mutableStateOf(initialPeriod) }

    BackHandler(onBack = onBack)

    val dailyLinks = remember(links, autoDateTagPattern) {
        filterLinksByPeriod(
            links = links,
            period = EntryPeriod.DAILY,
            autoDateTagPattern = autoDateTagPattern
        )
    }
    val weeklyLinks = remember(links, autoDateTagPattern) {
        filterLinksByPeriod(
            links = links,
            period = EntryPeriod.WEEKLY,
            autoDateTagPattern = autoDateTagPattern
        )
    }
    val monthlyLinks = remember(links, autoDateTagPattern) {
        filterLinksByPeriod(
            links = links,
            period = EntryPeriod.MONTHLY,
            autoDateTagPattern = autoDateTagPattern
        )
    }

    val filteredLinks = when (selectedPeriod) {
        EntryPeriod.DAILY -> dailyLinks
        EntryPeriod.WEEKLY -> weeklyLinks
        EntryPeriod.MONTHLY -> monthlyLinks
    }

    val urlCopiedMsg = stringResource(R.string.links_url_copied)
    val privateLabel = stringResource(R.string.links_visibility_private)
    val publicLabel = stringResource(R.string.links_visibility_public)
    val emptyUrlMsg = stringResource(R.string.period_url_empty)
    val unsupportedSchemeMsg = stringResource(R.string.period_url_unsupported_scheme)
    val noBrowserMsg = stringResource(R.string.period_no_browser_available)

    val screenTitle = when (selectedPeriod) {
        EntryPeriod.DAILY -> stringResource(R.string.period_screen_daily_title, dailyLinks.size)
        EntryPeriod.WEEKLY -> stringResource(R.string.period_screen_weekly_title, weeklyLinks.size)
        EntryPeriod.MONTHLY -> stringResource(R.string.period_screen_monthly_title, monthlyLinks.size)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = screenTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    IconButton(
                        enabled = !isRefreshing,
                        onClick = onRefresh
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = stringResource(R.string.action_refresh)
                            )
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 12.dp)
        ) {
            if (isRefreshing) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                FilterChip(
                    selected = selectedPeriod == EntryPeriod.DAILY,
                    onClick = { selectedPeriod = EntryPeriod.DAILY },
                    label = { Text(stringResource(R.string.period_filter_daily, dailyLinks.size)) }
                )
                FilterChip(
                    selected = selectedPeriod == EntryPeriod.WEEKLY,
                    onClick = { selectedPeriod = EntryPeriod.WEEKLY },
                    label = { Text(stringResource(R.string.period_filter_weekly, weeklyLinks.size)) }
                )
                FilterChip(
                    selected = selectedPeriod == EntryPeriod.MONTHLY,
                    onClick = { selectedPeriod = EntryPeriod.MONTHLY },
                    label = { Text(stringResource(R.string.period_filter_monthly, monthlyLinks.size)) }
                )
            }

            if (filteredLinks.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Text(
                        text = stringResource(R.string.links_empty_found),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(
                        items = filteredLinks,
                        key = { if (it.id != 0) "id:${it.id}" else "url:${it.url}|${cleanNonNullText(it.created)}" }
                    ) { item ->
                        val displayCreated = cleanNonNullText(item.created)
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    openExternalUrl(
                                        context = context,
                                        rawUrl = item.url,
                                        scope = scope,
                                        snackbarHostState = snackbarHostState,
                                        emptyUrlMessage = emptyUrlMsg,
                                        unsupportedSchemeMessage = unsupportedSchemeMsg,
                                        noBrowserMessage = noBrowserMsg
                                    )
                                }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = item.title.ifBlank { item.url },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = if (item.isPrivate) Icons.Default.Lock else Icons.Default.Public,
                                            contentDescription = if (item.isPrivate) privateLabel else publicLabel,
                                            modifier = Modifier
                                                .padding(start = 6.dp)
                                                .size(20.dp)
                                        )
                                        IconButton(
                                            onClick = {
                                                clipboardManager.setText(AnnotatedString(item.url))
                                                scope.launch {
                                                    snackbarHostState.showSnackbar(urlCopiedMsg)
                                                }
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.ContentCopy,
                                                contentDescription = stringResource(R.string.links_copy_url),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                openExternalUrl(
                                                    context = context,
                                                    rawUrl = item.url,
                                                    scope = scope,
                                                    snackbarHostState = snackbarHostState,
                                                    emptyUrlMessage = emptyUrlMsg,
                                                    unsupportedSchemeMessage = unsupportedSchemeMsg,
                                                    noBrowserMessage = noBrowserMsg
                                                )
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                                contentDescription = stringResource(R.string.links_open_browser_cd),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onShareLink(item) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Share,
                                                contentDescription = stringResource(R.string.links_action_share),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = item.url,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )

                                if (displayCreated.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = displayCreated,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                if (item.description.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = item.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (item.tags.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        item.tags.forEach { tag ->
                                            AssistChip(
                                                onClick = {},
                                                label = { Text("#$tag") }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}