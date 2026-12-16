package top.app.market.domain.repository

import top.app.market.domain.model.installer.DexoptMode

interface PackageToolsRepository {
    val supported: Boolean get() = false
    suspend fun checkRootStatus(): Boolean = false
    suspend fun checkShizukuStatus(): Boolean = false
    suspend fun silentUninstall(packageName: String, keepData: Boolean = false): Result<Unit> =
        Result.failure(UnsupportedOperationException("Unsupported platform"))

    suspend fun extractApk(packageName: String, displayName: String, versionName: String): Result<String> =
        Result.failure(UnsupportedOperationException("Unsupported platform"))

    suspend fun clearAppCache(packageName: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("Unsupported platform"))

    suspend fun compileApp(packageName: String, mode: DexoptMode): Result<Unit> =
        Result.failure(UnsupportedOperationException("Unsupported platform"))

    suspend fun deployObbFiles(packageName: String, stagedFiles: List<String>): Result<Int> =
        Result.failure(UnsupportedOperationException("Unsupported platform"))
}
