package top.app.market.domain.repository

import top.app.market.domain.model.install.InstallOptions
import top.app.market.domain.model.installer.DexoptMode
import top.app.market.domain.model.installer.InstallerAttributionMode
import top.app.market.domain.model.installer.InstallerFallbackMode
import top.app.market.domain.model.installer.InstallerMode

/** Persisted installer settings and availability of platform-dependent installer options. */
interface InstallerPreferencesRepository {
    suspend fun mode(): InstallerMode
    suspend fun setMode(mode: InstallerMode)
    suspend fun thirdPartyInstallerPackage(): String
    suspend fun setThirdPartyInstallerPackage(packageName: String)
    suspend fun fallbackMode(): InstallerFallbackMode
    suspend fun setFallbackMode(mode: InstallerFallbackMode)
    suspend fun fallbackThirdPartyPackage(): String
    suspend fun setFallbackThirdPartyPackage(packageName: String)
    suspend fun saveToDownloads(): Boolean
    suspend fun setSaveToDownloads(enabled: Boolean)

    suspend fun autoLaunchConfirmUi(): Boolean
    suspend fun setAutoLaunchConfirmUi(enabled: Boolean)

    fun userActionNotRequiredConfigurable(): Boolean
    suspend fun userActionNotRequiredEnabled(): Boolean
    suspend fun setUserActionNotRequiredEnabled(enabled: Boolean)
    fun deltaUpdateSupported(): Boolean
    suspend fun deltaUpdateEnabled(): Boolean
    suspend fun setDeltaUpdateEnabled(enabled: Boolean)

    /** 增量回退全量时弹提示，用于暴露尚未实现的补丁格式分支。 */
    suspend fun deltaFallbackNoticeEnabled(): Boolean
    suspend fun setDeltaFallbackNoticeEnabled(enabled: Boolean)

    /** 设备支持焦点通知（OS2）或超级岛（OS3），控制开关显隐。 */
    fun focusNotificationSupported(): Boolean

    /** 设备为超级岛（OS3 带岛胶囊）模式，控制开关的标题措辞。 */
    fun xiaomiIslandSupported(): Boolean
    suspend fun xiaomiIslandOptimizationEnabled(): Boolean
    suspend fun setXiaomiIslandOptimizationEnabled(enabled: Boolean)

    suspend fun attributionMode(): InstallerAttributionMode
    suspend fun setAttributionMode(mode: InstallerAttributionMode)
    suspend fun attributionCustomPackage(): String
    suspend fun setAttributionCustomPackage(packageName: String)

    suspend fun externalSilentInstall(): Boolean = true
    suspend fun setExternalSilentInstall(enabled: Boolean) {}
    suspend fun externalConfirmOnMismatch(): Boolean = true
    suspend fun setExternalConfirmOnMismatch(enabled: Boolean) {}
    suspend fun autoApproveConfirmSessions(): Boolean = true
    suspend fun setAutoApproveConfirmSessions(enabled: Boolean) {}
    suspend fun autoDeleteSourceApk(): Boolean = true
    suspend fun setAutoDeleteSourceApk(enabled: Boolean) {}

    suspend fun installOptions(): InstallOptions = InstallOptions()
    suspend fun setInstallOptions(options: InstallOptions) {}

    suspend fun dexoptMode(): DexoptMode = DexoptMode.OFF
    suspend fun setDexoptMode(mode: DexoptMode) {}

    suspend fun maxConcurrentDownloads(): Int = DEFAULT_CONCURRENT_DOWNLOADS
    suspend fun setMaxConcurrentDownloads(count: Int) {}
    suspend fun maxConcurrentInstalls(): Int = DEFAULT_CONCURRENT_INSTALLS
    suspend fun setMaxConcurrentInstalls(count: Int) {}

    companion object {
        const val DEFAULT_CONCURRENT_DOWNLOADS = 6
        const val DEFAULT_CONCURRENT_INSTALLS = 4
        val DOWNLOAD_CONCURRENCY_OPTIONS = listOf(1, 2, 3, 4, 6, 8)
        val INSTALL_CONCURRENCY_OPTIONS = listOf(1, 2, 3, 4, 6)
    }
}
