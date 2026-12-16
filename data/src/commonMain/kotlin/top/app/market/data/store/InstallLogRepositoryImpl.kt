package top.app.market.data.store

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.app.market.data.local.PreferencesDataSource
import top.app.market.data.local.preferences.HistoryPreferenceKeys
import top.app.market.domain.model.installer.InstallLogAction
import top.app.market.domain.model.installer.InstallLogEntry
import top.app.market.domain.repository.InstallLogRepository

internal class InstallLogRepositoryImpl(
    private val preferences: PreferencesDataSource,
    private val scope: CoroutineScope,
    private val json: Json,
) : InstallLogRepository {
    private val serialDispatcher = Dispatchers.Default.limitedParallelism(1)
    private val mutex = Mutex()
    private var loaded = false

    private val _entries = MutableStateFlow<List<InstallLogEntry>>(emptyList())
    override val entries: StateFlow<List<InstallLogEntry>> = _entries.asStateFlow()

    init {
        scope.launch { serialized { ensureLoaded() } }
    }

    override suspend fun append(entry: InstallLogEntry) = serialized {
        ensureLoaded()
        val updated = (listOf(entry) + _entries.value).take(MAX_ENTRIES)
        preferences.put(HistoryPreferenceKeys.InstallLogs, encode(updated))
        _entries.value = updated
    }

    override suspend fun clear() = serialized {
        preferences.remove(HistoryPreferenceKeys.InstallLogs)
        loaded = true
        _entries.value = emptyList()
    }

    private suspend inline fun <T> serialized(crossinline block: suspend () -> T): T =
        withContext(serialDispatcher) { mutex.withLock { block() } }

    private suspend fun ensureLoaded() {
        if (loaded) return
        val raw = preferences.read(HistoryPreferenceKeys.InstallLogs)?.takeIf { it.isNotBlank() }
        val arr = raw?.let { runCatching { json.parseToJsonElement(it) as? JsonArray }.getOrNull() }
        _entries.value = arr?.mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            val id = o.str("id")
            val pkg = o.str("packageName")
            if (id.isBlank() || pkg.isBlank()) return@mapNotNull null
            InstallLogEntry(
                id = id,
                timestamp = o.long("timestamp"),
                packageName = pkg,
                displayName = o.str("displayName", pkg),
                versionName = o.str("versionName"),
                versionCode = o.long("versionCode"),
                action = InstallLogAction.fromKey(o.str("action")),
                success = o.bool("success"),
                statusCode = o.primitive("statusCode")?.content?.toIntOrNull(),
                mode = o.str("mode"),
                message = o.str("message"),
            )
        }.orEmpty()
        loaded = true
    }

    private fun encode(items: List<InstallLogEntry>): String = buildJsonArray {
        items.forEach { e ->
            add(
                buildJsonObject {
                    put("id", e.id)
                    put("timestamp", e.timestamp)
                    put("packageName", e.packageName)
                    put("displayName", e.displayName)
                    put("versionName", e.versionName)
                    put("versionCode", e.versionCode)
                    put("action", e.action.key)
                    put("success", e.success)
                    e.statusCode?.let { put("statusCode", it) }
                    put("mode", e.mode)
                    put("message", e.message.take(MAX_MESSAGE_LENGTH))
                }
            )
        }
    }.toString()

    private companion object {
        const val MAX_ENTRIES = 200
        const val MAX_MESSAGE_LENGTH = 1024
    }
}
