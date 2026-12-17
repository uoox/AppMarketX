package top.app.market.data.repository

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import top.app.market.data.install.HyperOsFocusCapability
import top.app.market.data.local.PreferenceChanges
import top.app.market.data.local.PreferencesDataSource
import top.app.market.data.local.preferences.InstallerPreferenceKeys
import top.app.market.domain.model.install.InstallOptions
import top.app.market.domain.model.installer.DexoptMode
import top.app.market.domain.model.installer.InstallerAttributionMode
import top.app.market.domain.model.installer.InstallerFallbackMode
import top.app.market.domain.model.installer.InstallerMode
import top.app.market.domain.repository.InstallerPreferencesRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class InstallerPreferencesRepositoryImpl(
    private val context: Context,
    private val preferences: PreferencesDataSource,
) : InstallerPreferencesRepository {
    private val migrationMutex = Mutex()

    override suspend fun mode(): InstallerMode =
        preferences.read(InstallerPreferenceKeys.Mode)
            ?.takeIf { it.isNotBlank() }
            ?.let(InstallerMode::fromKey)
            ?: InstallerMode.ROOT

    override suspend fun setMode(mode: InstallerMode) {
        preferences.put(InstallerPreferenceKeys.Mode, mode.key)
    }

    override suspend fun thirdPartyInstallerPackage(): String =
        preferences.read(InstallerPreferenceKeys.ThirdPartyInstallerPackage).orEmpty()

    override suspend fun setThirdPartyInstallerPackage(packageName: String) {
        preferences.put(InstallerPreferenceKeys.ThirdPartyInstallerPackage, packageName)
    }

    override suspend fun fallbackMode(): InstallerFallbackMode =
        InstallerFallbackMode.fromKey(preferences.read(InstallerPreferenceKeys.FallbackMode))

    override suspend fun setFallbackMode(mode: InstallerFallbackMode) {
        preferences.put(InstallerPreferenceKeys.FallbackMode, mode.key)
    }

    override suspend fun fallbackThirdPartyPackage(): String =
        preferences.read(InstallerPreferenceKeys.FallbackThirdPartyPackage).orEmpty()

    override suspend fun setFallbackThirdPartyPackage(packageName: String) {
        preferences.put(InstallerPreferenceKeys.FallbackThirdPartyPackage, packageName)
    }

    override suspend fun saveToDownloads(): Boolean {
        migrateSavePreference()
        return preferences.read(InstallerPreferenceKeys.SaveToDownloads)
    }

    override suspend fun setSaveToDownloads(enabled: Boolean) {
        migrateSavePreference()
        preferences.put(InstallerPreferenceKeys.SaveToDownloads, enabled)
    }

    override suspend fun autoLaunchConfirmUi(): Boolean =
        preferences.read(InstallerPreferenceKeys.AutoLaunchConfirmUi)

    override suspend fun setAutoLaunchConfirmUi(enabled: Boolean) {
        preferences.put(InstallerPreferenceKeys.AutoLaunchConfirmUi, enabled)
    }

    override fun userActionNotRequiredConfigurable(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                context.applicationInfo.flags and SYSTEM_APP_FLAGS == 0

    override suspend fun userActionNotRequiredEnabled(): Boolean =
        preferences.read(InstallerPreferenceKeys.UserActionNotRequired)

    override suspend fun setUserActionNotRequiredEnabled(enabled: Boolean) {
        preferences.put(InstallerPreferenceKeys.UserActionNotRequired, enabled)
    }

    override fun deltaUpdateSupported(): Boolean = true

    override suspend fun deltaUpdateEnabled(): Boolean =
        deltaUpdateSupported() && preferences.read(InstallerPreferenceKeys.DeltaUpdate)

    override suspend fun setDeltaUpdateEnabled(enabled: Boolean) {
        preferences.put(InstallerPreferenceKeys.DeltaUpdate, enabled && deltaUpdateSupported())
    }

    override suspend fun deltaFallbackNoticeEnabled(): Boolean =
        preferences.read(InstallerPreferenceKeys.DeltaFallbackNotice)

    override suspend fun setDeltaFallbackNoticeEnabled(enabled: Boolean) {
        preferences.put(InstallerPreferenceKeys.DeltaFallbackNotice, enabled)
    }

    override fun focusNotificationSupported(): Boolean =
        HyperOsFocusCapability.supportsFocus(context)

    override fun xiaomiIslandSupported(): Boolean =
        HyperOsFocusCapability.isIslandMode(context)

    override suspend fun xiaomiIslandOptimizationEnabled(): Boolean =
        preferences.read(InstallerPreferenceKeys.XiaomiIslandOptimization)

    override suspend fun setXiaomiIslandOptimizationEnabled(enabled: Boolean) {
        preferences.put(InstallerPreferenceKeys.XiaomiIslandOptimization, enabled)
    }

    override suspend fun attributionMode(): InstallerAttributionMode =
        InstallerAttributionMode.fromKey(preferences.read(InstallerPreferenceKeys.AttributionMode))

    override suspend fun setAttributionMode(mode: InstallerAttributionMode) {
        preferences.put(InstallerPreferenceKeys.AttributionMode, mode.key)
    }

    override suspend fun attributionCustomPackage(): String =
        preferences.read(InstallerPreferenceKeys.AttributionCustomPackage).orEmpty()

    override suspend fun setAttributionCustomPackage(packageName: String) {
        preferences.put(InstallerPreferenceKeys.AttributionCustomPackage, packageName)
    }

    override suspend fun externalSilentInstall(): Boolean =
        preferences.read(InstallerPreferenceKeys.ExternalSilentInstall)

    override suspend fun setExternalSilentInstall(enabled: Boolean) {
        preferences.put(InstallerPreferenceKeys.ExternalSilentInstall, enabled)
    }

    override suspend fun externalConfirmOnMismatch(): Boolean =
        preferences.read(InstallerPreferenceKeys.ExternalConfirmOnMismatch)

    override suspend fun setExternalConfirmOnMismatch(enabled: Boolean) {
        preferences.put(InstallerPreferenceKeys.ExternalConfirmOnMismatch, enabled)
    }

    override suspend fun autoApproveConfirmSessions(): Boolean =
        preferences.read(InstallerPreferenceKeys.AutoApproveConfirmSessions)

    override suspend fun setAutoApproveConfirmSessions(enabled: Boolean) {
        preferences.put(InstallerPreferenceKeys.AutoApproveConfirmSessions, enabled)
    }

    override suspend fun autoDeleteSourceApk(): Boolean =
        preferences.read(InstallerPreferenceKeys.AutoDeleteSourceApk)

    override suspend fun setAutoDeleteSourceApk(enabled: Boolean) {
        preferences.put(InstallerPreferenceKeys.AutoDeleteSourceApk, enabled)
    }

    override suspend fun installOptions(): InstallOptions = InstallOptions(
        disableVerification = preferences.read(InstallerPreferenceKeys.DisableVerification),
        allowDowngrade = preferences.read(InstallerPreferenceKeys.AllowDowngrade),
        allowTestOnly = preferences.read(InstallerPreferenceKeys.AllowTestOnly),
        bypassLowTargetSdk = preferences.read(InstallerPreferenceKeys.BypassLowTargetSdk),
        grantAllPermissions = preferences.read(InstallerPreferenceKeys.GrantAllPermissions),
        dontKillApp = preferences.read(InstallerPreferenceKeys.DontKillApp),
        installAllUsers = preferences.read(InstallerPreferenceKeys.InstallAllUsers),
        smartAbiOverride = preferences.read(InstallerPreferenceKeys.SmartAbiOverride),
        block64To32Downgrade = preferences.read(InstallerPreferenceKeys.Block64To32Downgrade),
    )

    override suspend fun setInstallOptions(options: InstallOptions) {
        preferences.update(
            InstallerPreferenceKeys.DisableVerification.namespace,
            PreferenceChanges(
                booleans = mapOf(
                    InstallerPreferenceKeys.DisableVerification to options.disableVerification,
                    InstallerPreferenceKeys.AllowDowngrade to options.allowDowngrade,
                    InstallerPreferenceKeys.AllowTestOnly to options.allowTestOnly,
                    InstallerPreferenceKeys.BypassLowTargetSdk to options.bypassLowTargetSdk,
                    InstallerPreferenceKeys.GrantAllPermissions to options.grantAllPermissions,
                    InstallerPreferenceKeys.DontKillApp to options.dontKillApp,
                    InstallerPreferenceKeys.InstallAllUsers to options.installAllUsers,
                    InstallerPreferenceKeys.SmartAbiOverride to options.smartAbiOverride,
                    InstallerPreferenceKeys.Block64To32Downgrade to options.block64To32Downgrade,
                )
            ),
        )
    }

    override suspend fun dexoptMode(): DexoptMode =
        DexoptMode.fromKey(preferences.read(InstallerPreferenceKeys.DexoptModeKey))

    override suspend fun setDexoptMode(mode: DexoptMode) {
        preferences.put(InstallerPreferenceKeys.DexoptModeKey, mode.key)
    }

    override suspend fun maxConcurrentDownloads(): Int =
        preferences.read(InstallerPreferenceKeys.MaxConcurrentDownloads)
            ?.toIntOrNull()
            ?.coerceIn(1, 8)
            ?: InstallerPreferencesRepository.DEFAULT_CONCURRENT_DOWNLOADS

    override suspend fun setMaxConcurrentDownloads(count: Int) {
        preferences.put(InstallerPreferenceKeys.MaxConcurrentDownloads, count.coerceIn(1, 8).toString())
    }

    override suspend fun maxConcurrentInstalls(): Int =
        preferences.read(InstallerPreferenceKeys.MaxConcurrentInstalls)
            ?.toIntOrNull()
            ?.coerceIn(1, 6)
            ?: InstallerPreferencesRepository.DEFAULT_CONCURRENT_INSTALLS

    override suspend fun setMaxConcurrentInstalls(count: Int) {
        preferences.put(InstallerPreferenceKeys.MaxConcurrentInstalls, count.coerceIn(1, 6).toString())
    }

    private suspend fun migrateSavePreference() = migrationMutex.withLock {
        if (preferences.read(InstallerPreferenceKeys.SaveToDownloadsMigrated)) return@withLock
        val legacyDeleteAfterInstall = preferences.read(InstallerPreferenceKeys.LegacyDeleteAfterInstall)
        preferences.update(
            InstallerPreferenceKeys.SaveToDownloads.namespace,
            PreferenceChanges(
                booleans = mapOf(
                    InstallerPreferenceKeys.SaveToDownloads to !legacyDeleteAfterInstall,
                    InstallerPreferenceKeys.SaveToDownloadsMigrated to true,
                    InstallerPreferenceKeys.LegacyDeleteAfterInstall to null,
                )
            ),
        )
    }

    private companion object {
        const val SYSTEM_APP_FLAGS = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
    }
}
