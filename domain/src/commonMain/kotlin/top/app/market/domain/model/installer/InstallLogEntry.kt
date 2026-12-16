package top.app.market.domain.model.installer

enum class InstallLogAction(val key: String) {
    INSTALL("install"),
    UNINSTALL("uninstall"),
    OBB("obb"),
    DEXOPT("dexopt"),
    DELETE_APK("delete_apk"),
    EXTRACT("extract"),
    CLEAR_CACHE("clear_cache");

    companion object {
        fun fromKey(key: String?): InstallLogAction = entries.firstOrNull { it.key == key } ?: INSTALL
    }
}

data class InstallLogEntry(
    val id: String,
    val timestamp: Long,
    val packageName: String,
    val displayName: String,
    val versionName: String = "",
    val versionCode: Long = 0L,
    val action: InstallLogAction,
    val success: Boolean,
    val statusCode: Int? = null,
    val mode: String = "",
    val message: String = "",
)
