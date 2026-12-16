package top.app.market.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import top.app.market.domain.model.installer.InstallLogEntry
import top.app.market.domain.repository.InstallLogRepository
import top.app.market.platform.UiPlatform
import top.app.market.resources.Res
import top.app.market.resources.install_logs_copied
import top.app.market.ui.util.formatTimeHm
import top.app.market.ui.util.localDateOf

enum class InstallLogFilter { ALL, SUCCESS, FAILED }

@Immutable
data class InstallLogsUiState(
    val filter: InstallLogFilter = InstallLogFilter.ALL,
    val totalCount: Int = 0,
    val failedCount: Int = 0,
    val entries: List<InstallLogEntry> = emptyList(),
)

class InstallLogsViewModel(
    private val logs: InstallLogRepository,
    private val uiPlatform: UiPlatform,
) : ViewModel() {
    private val _filter = MutableStateFlow(InstallLogFilter.ALL)

    val uiState: StateFlow<InstallLogsUiState> = combine(logs.entries, _filter) { all, filter ->
        val filtered = when (filter) {
            InstallLogFilter.ALL -> all
            InstallLogFilter.SUCCESS -> all.filter { it.success }
            InstallLogFilter.FAILED -> all.filterNot { it.success }
        }
        InstallLogsUiState(
            filter = filter,
            totalCount = all.size,
            failedCount = all.count { !it.success },
            entries = filtered,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, InstallLogsUiState())

    fun setFilter(filter: InstallLogFilter) {
        _filter.value = filter
    }

    fun clear() {
        viewModelScope.launch { logs.clear() }
    }

    fun copyEntry(entry: InstallLogEntry) {
        copyText(formatEntry(entry))
    }

    fun copyAll() {
        val current = uiState.value.entries
        if (current.isEmpty()) return
        copyText(current.joinToString("\n") { formatEntry(it) })
    }

    private fun copyText(text: String) {
        if (!uiPlatform.copyToClipboard(text)) return
        viewModelScope.launch {
            uiPlatform.showToast(getString(Res.string.install_logs_copied))
        }
    }

    private fun formatEntry(entry: InstallLogEntry): String = buildString {
        append(localDateOf(entry.timestamp))
        append(' ')
        append(formatTimeHm(entry.timestamp))
        append(" [")
        append(entry.action.name)
        append("] ")
        append(if (entry.success) "OK" else "FAIL")
        if (entry.statusCode != null) append(" (code=${entry.statusCode})")
        if (entry.mode.isNotBlank()) append(" [${entry.mode}]")
        append(' ')
        append(entry.displayName)
        if (entry.packageName.isNotBlank()) append(" (${entry.packageName})")
        if (entry.versionName.isNotBlank()) append(" v${entry.versionName}")
        if (entry.message.isNotBlank()) append(" — ${entry.message}")
    }
}
