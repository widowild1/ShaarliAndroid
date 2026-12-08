package com.straangli.shaarli.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.AppBrandLogo
import com.straangli.shaarli.R
import com.straangli.shaarli.ShaarliActionItem
import com.straangli.shaarli.ShaarliRestApiV1
import com.straangli.shaarli.data.ClientBookmarkCache
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityScreen(
    api: ShaarliRestApiV1,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val cache = remember(context) { ClientBookmarkCache(context) }
    val scope = rememberCoroutineScope()

    val cachedInfo = remember { cache.loadInstanceInfo() }
    var instanceInfo by remember { mutableStateOf(cachedInfo) }
    var actions by remember { mutableStateOf<List<ShaarliActionItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var infoError by remember { mutableStateOf<String?>(null) }
    var actionsError by remember { mutableStateOf<String?>(null) }
    var loadJob by remember { mutableStateOf<Job?>(null) }

    fun loadActivitySequentially() {
        loadJob?.cancel()
        loadJob = scope.launch {
            isLoading = true
            infoError = null
            actionsError = null

            cache.loadInstanceInfo()?.let { cached ->
                instanceInfo = cached
            }

            api.fetchInfo()
                .onSuccess { info ->
                    val mergedInfo = info.copy(
                        version = info.version.ifBlank { instanceInfo?.version.orEmpty() },
                        title = info.title.ifBlank { instanceInfo?.title.orEmpty() }
                    )
                    instanceInfo = mergedInfo
                    cache.saveInstanceInfo(mergedInfo)
                    infoError = null
                }
                .onFailure { err ->
                    val errMsg = err.message ?: "Impossible de charger les informations de l'instance"
                    if (instanceInfo == null || errMsg.contains("401", ignoreCase = true)) {
                        infoError = errMsg
                    }
                }

            delay(600L)

            api.fetchActions(offset = 0, limit = 30)
                .onSuccess { fetchedActions ->
                    actions = fetchedActions
                    actionsError = null
                }
                .onFailure { err ->
                    val errMsg = err.message ?: "Journal d'actions indisponible"
                    if (actions.isEmpty() || errMsg.contains("401", ignoreCase = true)) {
                        actionsError = errMsg
                    }
                }

            isLoading = false
        }
    }

    LaunchedEffect(api) {
        loadActivitySequentially()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AppBrandLogo(size = 28.dp)
                        Text(
                            text = stringResource(R.string.activity_screen_title),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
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
                        onClick = { loadActivitySequentially() },
                        enabled = !isLoading
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.action_refresh)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 12.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            val defaultInstanceTitle = stringResource(R.string.activity_default_instance_title)
            val unknownVersion = stringResource(R.string.activity_version_unknown)

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = instanceInfo?.title?.ifBlank { defaultInstanceTitle } ?: defaultInstanceTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    instanceInfo?.let { info ->
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = context.getString(
                                R.string.activity_version_label,
                                info.version.ifBlank { unknownVersion }
                            ),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        info.globalCounter?.let { pub ->
                            Text(
                                text = context.getString(R.string.activity_public_links_label, pub),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        info.privateCounter?.let { priv ->
                            Text(
                                text = context.getString(R.string.activity_private_links_label, priv),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        info.timezone?.let { tz ->
                            Text(
                                text = context.getString(R.string.activity_timezone_label, tz),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    if (infoError != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = infoError.orEmpty(),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.activity_actions_journal_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.height(18.dp))
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (actionsError != null && actions.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Text(
                        text = actionsError.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else if (actions.isEmpty() && !isLoading) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Text(stringResource(R.string.activity_no_recent_actions))
                }
            } else {
                val defaultActionType = stringResource(R.string.activity_default_action_type)
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(actions) { item ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = item.type.ifBlank { defaultActionType },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium
                                )
                                if (item.target.isNotBlank()) {
                                    Text(
                                        text = item.target,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (item.datetime.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = item.datetime,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
