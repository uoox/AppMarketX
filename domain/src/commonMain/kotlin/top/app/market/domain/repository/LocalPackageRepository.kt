package top.app.market.domain.repository

import top.app.market.domain.model.installer.LocalPackageDeleteResult
import top.app.market.domain.model.installer.LocalPackageFile

interface LocalPackageRepository {
    val supported: Boolean get() = false
    suspend fun scan(): List<LocalPackageFile> = emptyList()
    suspend fun delete(items: List<LocalPackageFile>): LocalPackageDeleteResult =
        LocalPackageDeleteResult(0, items.size, 0L)
}
