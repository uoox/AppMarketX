# AppMarket X — Agent Development Guide

AppMarket X (`cc.uoox.appmarket`) is a clean-by-default, high-concurrency Root package updater, OPPO-default multi-source app store, and full-featured system-wide APK/bundle installer built on Kotlin Multiplatform + Compose Multiplatform + COUI (`io.github.suqi8.coui.kmp.*`).

## Module Layout

- `domain/`: Platform-independent models (`InstallOptions`, `DexoptMode`, `InstallLogEntry`, `LocalPackageFile`, `AppSource.Default = setOf(OPPO)`, `DefaultUpdateSource = OPPO`, `HomePage` default `UPDATES`), source capability contracts, and repository interfaces (`InstallerPreferencesRepository`, `PackageToolsRepository`, `InstallLogRepository`, `LocalPackageRepository`, `UpdatePreferencesRepository` with per-app `pinnedUpdateSources`, etc.).
- `data/`:
  - `commonMain/`: Multi-store protocols (`remote/oppo/`, plus fallback stores), KMP DataStore preferences, persistent install logs (`InstallLogRepositoryImpl`, max 200 entries), update history (`RecordingDownloadRepositoryImpl`), and pure-JVM delta patch engines (`patch/`).
  - `androidMain/`: Dynamic two-stage concurrent download & session pipeline (`AndroidDownloadDataSource.kt` outer cap 16 -> `AndroidInstallRepositoryImpl.kt` `DynamicPermitPool` default 6 downloads / 4 session writes, runtime-configurable), persistent ref-counted UID-0 Binder daemon (`RootBinderBridge.kt` + `RootBridgeMain.kt`, with `IBinder.DeathRecipient` and `TRANSACTION_SHELL` 128 KiB stdout cap), unified Root/Shizuku shell runner (`PrivilegedShellRunner.kt`, using reflected `Shizuku.newProcess` kept in `proguard-rules-android.pro`), safe post-install source APK deleter (`SourcePackageDeleter.kt`), separate `pending_obb/<taskId>` staging (`ArtifactStagingStore.kt`), multi-split ZIP ABI inspector (`AbiInspector.kt`), external package extractor/inspector with SHA-256 signature comparison and XAPK `Android/obb/` extraction (`ExternalPackageHandlerImpl.kt`), Root/Shizuku/MediaStore package tools (`AndroidPackageToolsRepositoryImpl.kt`), and full local package scanner (`AndroidLocalPackageRepositoryImpl.kt`).
- `app/shared/`: Shared Compose UI depending only on `projects.domain` (never `projects.data`). Default bottom tabs are `updates` and `search` (+ `Settings`); `today`, `games`, and `apps` are user-toggleable in `ThemeSettingsScreen`. Includes `InstallLogsScreen`, full local package manager (`SavedPackagesScreen`), batch multi-select in `InstalledAppsScreen`, and per-app pinned update sources.
- `app/android/`: Android entry points (`MainActivity` with SAF multi-document picker, `install/ExternalInstallActivity` supporting both zero-UI silent installs and COUI preview/batch confirmation dialogs with `EXTRA_LOCAL_TARGETS`, OBB summary, and inline auto-delete toggle, `InstallForegroundService`, and `InstallNotificationCoordinator`).

## Non-Negotiable Invariants

1. **Clean defaults, user-toggleable tabs**: Keep `DEFAULT_TABS = setOf("updates", "search")` and `HomePage.UPDATES` as defaults, while allowing users to toggle `today`, `games`, `apps`, `updates`, and `search` in `ThemeSettingsScreen`.
2. **Module boundary**: `app:shared` must not depend on `projects.data`. `ExternalInstallActivity` lives in `app:android` and uses `projects.data` + `api(libs.coui.ui)` directly.
3. **Zero personal credentials in source**: Signing reads generic `KEYSTORE_PATH` / `KEYSTORE_PASS` / `KEY_ALIAS` / `KEY_PASSWORD` from untracked `local.properties` or CI secrets only.
4. **Synchronous FD capture on external intents**: `ExternalInstallActivity` must open `ParcelFileDescriptor`s synchronously inside `onCreate` before calling `finish()`, because Android revokes temporary `FLAG_GRANT_READ_URI_PERMISSION` grants as soon as the Activity finishes.
5. **Verification**: Run `./gradlew :domain:desktopTest :data:desktopTest :app:shared:desktopTest :app:android:assembleRelease` before committing changes.
