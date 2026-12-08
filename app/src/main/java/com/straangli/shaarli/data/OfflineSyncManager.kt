package com.straangli.shaarli.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.straangli.shaarli.ShaarliDiagLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

enum class PendingActionType {
    ADD,
    EDIT,
    DELETE
}

data class PendingLinkOperation(
    val opId: String,
    val type: PendingActionType,
    val link: ShaarliLink,
    val createdAtMs: Long = System.currentTimeMillis()
)

fun ShaarliLink.toNewShaarliLink(): NewShaarliLink = NewShaarliLink(
    url = url,
    title = title,
    description = description,
    tags = tags,
    isPrivate = isPrivate
)

private fun ensureTodayDateTag(
    tags: List<String>,
    date: LocalDate = LocalDate.now(ZoneOffset.UTC)
): List<String> {
    val dateTag = date.format(DateTimeFormatter.BASIC_ISO_DATE) // AAAAMMJJ en UTC
    val normalized = tags
        .flatMap { it.split(',', ' ') }
        .map { it.trim().removePrefix("#") }
        .filter { it.isNotEmpty() }

    return if (normalized.any { it.equals(dateTag, ignoreCase = true) }) {
        normalized
    } else {
        normalized + dateTag
    }
}

class OfflineSyncManager(
    context: Context,
    private val remoteAddLink: suspend (ShaarliLink) -> Result<ShaarliLink>,
    private val remoteEditLink: suspend (ShaarliLink) -> Result<ShaarliLink>,
    private val remoteDeleteLink: suspend (ShaarliLink) -> Result<Unit>,
    private val remoteFetchAllLinks: suspend () -> Result<List<ShaarliLink>>
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateMutex = Mutex()
    private val syncMutex = Mutex()

    private val linksCacheFile = File(appContext.filesDir, "shaarli_links_cache.json")
    private val queueFile = File(appContext.filesDir, "shaarli_pending_queue.json")

    private val _cachedLinks = MutableStateFlow<List<ShaarliLink>>(emptyList())
    val cachedLinks: StateFlow<List<ShaarliLink>> = _cachedLinks.asStateFlow()

    private val _pendingOperations = MutableStateFlow<List<PendingLinkOperation>>(emptyList())
    val pendingOperations: StateFlow<List<PendingLinkOperation>> = _pendingOperations.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _isOnline = MutableStateFlow(checkCurrentConnectivity())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    init {
        loadFromDisk()
        registerNetworkCallback()
        if (_isOnline.value) {
            scope.launch { flushQueueAndRefresh(refreshRemote = false) }
        }
    }

    fun checkCurrentConnectivity(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun registerNetworkCallback() {
        try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            connectivityManager = cm

            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val online = checkCurrentConnectivity()
                    _isOnline.value = online
                    ShaarliDiagLog.diag("NET_AVAILABLE online=$online")
                    if (online) {
                        scope.launch {
                            flushQueueAndRefresh(refreshRemote = true)
                        }
                    }
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    val online = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                        networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    val wasOnline = _isOnline.value
                    _isOnline.value = online
                    if (!wasOnline && online) {
                        ShaarliDiagLog.diag("NET_VALIDATED_RECONNECTED")
                        scope.launch {
                            flushQueueAndRefresh(refreshRemote = true)
                        }
                    }
                }

                override fun onLost(network: Network) {
                    _isOnline.value = checkCurrentConnectivity()
                    ShaarliDiagLog.diag("NET_LOST")
                }
            }
            networkCallback = callback

            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, callback)
        } catch (_: SecurityException) {
            ShaarliDiagLog.diag("NET_CALLBACK_NO_PERMISSION")
        } catch (_: Exception) {
            ShaarliDiagLog.diag("NET_CALLBACK_ERR")
        }
    }

    fun unregisterNetworkCallback() {
        val cm = connectivityManager ?: return
        val cb = networkCallback ?: return
        runCatching { cm.unregisterNetworkCallback(cb) }
        networkCallback = null
    }

    private fun loadFromDisk() {
        val loadedLinks = if (linksCacheFile.exists()) {
            runCatching { parseLinksJson(linksCacheFile.readText(Charsets.UTF_8)) }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val loadedQueue = if (queueFile.exists()) {
            runCatching { parseQueueJson(queueFile.readText(Charsets.UTF_8)) }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        _cachedLinks.value = loadedLinks
        _pendingOperations.value = loadedQueue
    }

    private fun saveLinksToDisk(links: List<ShaarliLink>) {
        _cachedLinks.value = links
        runCatching { linksCacheFile.writeText(serializeLinksJson(links), Charsets.UTF_8) }
    }

    private fun saveQueueToDisk(queue: List<PendingLinkOperation>) {
        _pendingOperations.value = queue
        runCatching { queueFile.writeText(serializeQueueJson(queue), Charsets.UTF_8) }
    }

    suspend fun createLinkOfflineFirst(draft: ShaarliLink): ShaarliLink {
        val taggedDraft = draft.copy(tags = ensureTodayDateTag(draft.tags))
        val localLink = if (taggedDraft.id <= 0) {
            taggedDraft.copy(id = -((System.currentTimeMillis() % 1_000_000_000L).toInt().coerceAtLeast(1)))
        } else {
            taggedDraft
        }

        stateMutex.withLock {
            saveLinksToDisk(listOf(localLink) + _cachedLinks.value.filterNot { it.id == localLink.id })
        }

        if (checkCurrentConnectivity()) {
            val remoteResult = remoteAddLink(localLink)
            if (remoteResult.isSuccess) {
                val synced = remoteResult.getOrThrow().copy(
                    tags = ensureTodayDateTag(remoteResult.getOrThrow().tags)
                )
                stateMutex.withLock {
                    saveLinksToDisk(
                        _cachedLinks.value.map { if (it.id == localLink.id) synced else it }
                    )
                }
                ShaarliDiagLog.diag("OFFLINE_ADD_SYNCED id=${synced.id} tags=${synced.tags}")
                return synced
            }
        }

        enqueueOperation(PendingActionType.ADD, localLink)
        ShaarliDiagLog.diag("OFFLINE_ADD_QUEUED tempId=${localLink.id} tags=${localLink.tags}")
        return localLink
    }

    suspend fun updateLinkOfflineFirst(updated: ShaarliLink): ShaarliLink {
        stateMutex.withLock {
            saveLinksToDisk(
                _cachedLinks.value.map { if (it.id == updated.id || it.url == updated.url) updated else it }
            )
        }

        if (checkCurrentConnectivity()) {
            val remoteResult = remoteEditLink(updated)
            if (remoteResult.isSuccess) {
                val synced = remoteResult.getOrThrow()
                stateMutex.withLock {
                    saveLinksToDisk(
                        _cachedLinks.value.map { if (it.id == updated.id || it.url == synced.url) synced else it }
                    )
                }
                ShaarliDiagLog.diag("OFFLINE_EDIT_SYNCED id=${synced.id}")
                return synced
            }
        }

        enqueueOperation(PendingActionType.EDIT, updated)
        ShaarliDiagLog.diag("OFFLINE_EDIT_QUEUED id=${updated.id}")
        return updated
    }

    suspend fun deleteLinkOfflineFirst(target: ShaarliLink) {
        val isLocalOnly = target.id <= 0

        stateMutex.withLock {
            saveLinksToDisk(_cachedLinks.value.filterNot { it.id == target.id && it.url == target.url })
            if (isLocalOnly) {
                val cleanedQueue = _pendingOperations.value.filterNot { op ->
                    op.link.id == target.id || (target.url.isNotBlank() && op.link.url == target.url)
                }
                saveQueueToDisk(cleanedQueue)
            }
        }

        if (isLocalOnly) {
            ShaarliDiagLog.diag("OFFLINE_DEL_LOCAL_ONLY id=${target.id} url=${target.url}")
            return
        }

        if (checkCurrentConnectivity()) {
            val remoteResult = remoteDeleteLink(target)
            if (remoteResult.isSuccess) {
                ShaarliDiagLog.diag("OFFLINE_DEL_SYNCED id=${target.id}")
                return
            }
        }

        enqueueOperation(PendingActionType.DELETE, target)
        ShaarliDiagLog.diag("OFFLINE_DEL_QUEUED id=${target.id}")
    }

    private suspend fun enqueueOperation(type: PendingActionType, link: ShaarliLink) {
        stateMutex.withLock {
            val op = PendingLinkOperation(
                opId = UUID.randomUUID().toString(),
                type = type,
                link = link
            )
            saveQueueToDisk(_pendingOperations.value + op)
        }
    }

    suspend fun flushQueueAndRefresh(refreshRemote: Boolean = true): Result<List<ShaarliLink>> {
        if (!checkCurrentConnectivity()) {
            ShaarliDiagLog.diag("OFFLINE_FLUSH_SKIP offline pending=${_pendingOperations.value.size}")
            return Result.success(_cachedLinks.value)
        }

        return syncMutex.withLock {
            _isSyncing.value = true
            try {
                val remaining = mutableListOf<PendingLinkOperation>()
                val currentOps = _pendingOperations.value
                ShaarliDiagLog.diag("OFFLINE_FLUSH_START count=${currentOps.size}")

                for (op in currentOps) {
                    val result: Result<*> = when (op.type) {
                        PendingActionType.ADD -> remoteAddLink(op.link)
                        PendingActionType.EDIT -> remoteEditLink(op.link)
                        PendingActionType.DELETE -> {
                            if (op.link.id <= 0) {
                                ShaarliDiagLog.diag("OFFLINE_FLUSH_SKIP_LOCAL_DEL id=${op.link.id}")
                                Result.success(Unit)
                            } else {
                                remoteDeleteLink(op.link)
                            }
                        }
                    }
                    if (result.isSuccess) {
                        ShaarliDiagLog.diag("OFFLINE_FLUSH_OK type=${op.type} id=${op.link.id}")
                    } else {
                        val reason = result.exceptionOrNull()?.message.orEmpty().take(120)
                        ShaarliDiagLog.diag("OFFLINE_FLUSH_ERR type=${op.type} id=${op.link.id} err=$reason")
                        remaining += op
                    }
                }

                stateMutex.withLock {
                    saveQueueToDisk(remaining)
                }

                if (refreshRemote && remaining.isEmpty()) {
                    val fetched = remoteFetchAllLinks()
                    if (fetched.isSuccess) {
                        val serverLinks = fetched.getOrThrow()
                        stateMutex.withLock {
                            saveLinksToDisk(serverLinks)
                        }
                        ShaarliDiagLog.diag("OFFLINE_REFRESH_OK count=${serverLinks.size}")
                        return@withLock Result.success(serverLinks)
                    }
                }

                Result.success(_cachedLinks.value)
            } finally {
                _isSyncing.value = false
            }
        }
    }

    private fun linkToJson(link: ShaarliLink): JSONObject = JSONObject().apply {
        put("id", link.id)
        put("title", link.title)
        put("url", link.url)
        put("description", link.description)
        put("tags", JSONArray(link.tags))
        put("private", link.isPrivate)
        put("created", link.created)
    }

    private fun jsonToLink(obj: JSONObject): ShaarliLink {
        val tagsArray = obj.optJSONArray("tags") ?: JSONArray()
        val tags = buildList {
            for (i in 0 until tagsArray.length()) {
                val tag = tagsArray.optString(i, "").trim()
                if (tag.isNotEmpty()) add(tag)
            }
        }
        val rawUrl = obj.optString("url", "")
        return ShaarliLink(
            id = obj.optInt("id", 0),
            title = obj.optString("title", "").ifBlank { rawUrl },
            url = rawUrl,
            description = obj.optString("description", ""),
            tags = tags,
            isPrivate = if (obj.has("private")) {
                obj.optBoolean("private", false)
            } else {
                obj.optBoolean("isPrivate", false)
            },
            created = obj.optString("created", "")
        )
    }

    private fun serializeLinksJson(links: List<ShaarliLink>): String =
        JSONArray().apply { links.forEach { put(linkToJson(it)) } }.toString()

    private fun parseLinksJson(raw: String): List<ShaarliLink> {
        val arr = JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { add(jsonToLink(it)) }
            }
        }
    }

    private fun serializeQueueJson(queue: List<PendingLinkOperation>): String =
        JSONArray().apply {
            queue.forEach { op ->
                put(
                    JSONObject().apply {
                        put("opId", op.opId)
                        put("type", op.type.name)
                        put("link", linkToJson(op.link))
                        put("createdAtMs", op.createdAtMs)
                    }
                )
            }
        }.toString()

    private fun parseQueueJson(raw: String): List<PendingLinkOperation> {
        val arr = JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val type = runCatching { PendingActionType.valueOf(obj.optString("type")) }.getOrNull() ?: continue
                val linkObj = obj.optJSONObject("link") ?: continue
                add(
                    PendingLinkOperation(
                        opId = obj.optString("opId", UUID.randomUUID().toString()),
                        type = type,
                        link = jsonToLink(linkObj),
                        createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis())
                    )
                )
            }
        }
    }
}