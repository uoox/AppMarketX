package top.app.market.domain.repository

import kotlinx.coroutines.flow.StateFlow
import top.app.market.domain.model.installer.InstallLogEntry

interface InstallLogRepository {
    val entries: StateFlow<List<InstallLogEntry>>
    suspend fun append(entry: InstallLogEntry)
    suspend fun clear()
}
