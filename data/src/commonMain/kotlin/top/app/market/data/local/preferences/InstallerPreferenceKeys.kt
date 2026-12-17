package top.app.market.data.local.preferences

import top.app.market.data.local.BooleanPreferenceKey
import top.app.market.data.local.StringPreferenceKey

private const val Namespace = "installer_prefs"

internal object InstallerPreferenceKeys {
    val Mode = StringPreferenceKey(Namespace, "mode")
    val ThirdPartyInstallerPackage = StringPreferenceKey(Namespace, "custom_pkg")
    val FallbackMode = StringPreferenceKey(Namespace, "fallback_mode")
    val FallbackThirdPartyPackage = StringPreferenceKey(Namespace, "fallback_third_party_pkg")
    val SaveToDownloads = BooleanPreferenceKey(Namespace, "save_to_downloads", default = false)
    val AutoLaunchConfirmUi = BooleanPreferenceKey(Namespace, "auto_launch_confirm_ui", default = true)
    val SaveToDownloadsMigrated = BooleanPreferenceKey(Namespace, "save_to_downloads_migrated")
    val LegacyDeleteAfterInstall = BooleanPreferenceKey(Namespace, "delete_after_install", default = true)
    val UserActionNotRequired = BooleanPreferenceKey(Namespace, "user_action_not_required", default = false)
    val DeltaUpdate = BooleanPreferenceKey(Namespace, "delta_update", default = true)
    val DeltaFallbackNotice = BooleanPreferenceKey(Namespace, "delta_fallback_notice", default = true)
    val XiaomiIslandOptimization = BooleanPreferenceKey(Namespace, "xiaomi_island_optimization")
    val AttributionMode = StringPreferenceKey(Namespace, "attribution_mode")
    val AttributionCustomPackage = StringPreferenceKey(Namespace, "attribution_custom_pkg")
    val ExternalSilentInstall = BooleanPreferenceKey(Namespace, "external_silent_install", default = true)
    val ExternalConfirmOnMismatch = BooleanPreferenceKey(Namespace, "external_confirm_on_mismatch", default = true)
    val AutoApproveConfirmSessions = BooleanPreferenceKey(Namespace, "auto_approve_confirm_sessions", default = true)
    val AutoDeleteSourceApk = BooleanPreferenceKey(Namespace, "auto_delete_source_apk", default = true)
    val DisableVerification = BooleanPreferenceKey(Namespace, "disable_verification", default = true)
    val AllowDowngrade = BooleanPreferenceKey(Namespace, "allow_downgrade", default = true)
    val AllowTestOnly = BooleanPreferenceKey(Namespace, "allow_test_only", default = true)
    val BypassLowTargetSdk = BooleanPreferenceKey(Namespace, "bypass_low_target_sdk", default = true)
    val GrantAllPermissions = BooleanPreferenceKey(Namespace, "grant_all_permissions", default = false)
    val DontKillApp = BooleanPreferenceKey(Namespace, "dont_kill_app", default = false)
    val InstallAllUsers = BooleanPreferenceKey(Namespace, "install_all_users", default = false)
    val SmartAbiOverride = BooleanPreferenceKey(Namespace, "smart_abi_override", default = true)
    val Block64To32Downgrade = BooleanPreferenceKey(Namespace, "block_64_to_32_downgrade", default = true)
    val DexoptModeKey = StringPreferenceKey(Namespace, "dexopt_mode")
    val MaxConcurrentDownloads = StringPreferenceKey(Namespace, "max_concurrent_downloads")
    val MaxConcurrentInstalls = StringPreferenceKey(Namespace, "max_concurrent_installs")
}
