package top.app.market.domain.model.installer

enum class LocalPackageStatus {
    NOT_INSTALLED,
    UPGRADE,
    INSTALLED,
    OLDER,
    UNKNOWN,
    CORRUPT,
}

enum class LocalPackageOrigin {
    APP_SAVED,
    EXTRACTED,
    DOWNLOADS,
    WECHAT,
    QQ,
    TELEGRAM,
    OTHER,
}

data class LocalPackageFile(
    val id: String,
    val fileName: String,
    val filePath: String?,
    val contentUri: String?,
    val extension: String,
    val origin: LocalPackageOrigin,
    val sizeBytes: Long,
    val modifiedAt: Long,
    val packageName: String?,
    val displayName: String,
    val versionName: String,
    val versionCode: Long,
    val installedVersionName: String?,
    val installedVersionCode: Long?,
    val status: LocalPackageStatus,
    val isDuplicate: Boolean = false,
    val savedPackageId: String? = null,
    val iconUri: String = "",
) {
    val isRedundant: Boolean
        get() = status == LocalPackageStatus.INSTALLED ||
            status == LocalPackageStatus.OLDER ||
            status == LocalPackageStatus.CORRUPT ||
            isDuplicate
}

data class LocalPackageDeleteResult(
    val deletedCount: Int,
    val failedCount: Int,
    val freedBytes: Long,
)
