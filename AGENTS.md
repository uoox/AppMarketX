# AppMarket X — Agent Development Guide

AppMarket X (`cc.uoox.appmarket`) is a stripped-down, high-concurrency Root package updater, OPPO-default app searcher, and system-wide silent APK/bundle installer built on Kotlin Multiplatform + Compose Multiplatform + COUI (`io.github.suqi8.coui.kmp.*`).

## Module Layout

- `domain/`: Platform-independent models, source capability contracts, and repository interfaces (`AppSource.Default = setOf(OPPO)`, `DefaultUpdateSource = OPPO`, `HomePage` default `UPDATES`).
- `data/`:
  - `commonMain/`: Multi-store protocols (`remote/oppo/OppoApi.kt`, `OppoProto.kt`, `OppoSigner.kt`, plus fallback stores), KMP DataStore preferences, and pure-JVM delta patch engines (`patch/`).
  - `androidMain/`: Two-stage concurrent download & session pipeline (`AndroidDownloadDataSource.kt` with 8 active slots -> `AndroidInstallRepositoryImpl.kt` with 6 remote staging slots + 4 concurrent `PackageInstaller.Session` write slots), persistent ref-counted UID-0 Binder daemon (`RootBinderBridge.kt` + `RootBridgeMain.kt`), ZIP native-ABI inspector (`AbiInspector.kt`), and external APK / `.apk.1` / `.apks` / `.xapk` / `.apkm` extractor (`ExternalPackageHandlerImpl.kt`).
- `app/shared/`: Shared Compose UI (`UpdatesScreen`, `SearchScreen`, `SettingsScreen`; recommendation/ranking tabs `Today`, `Games`, `Apps` are intentionally disabled from navigation).
- `app/android/`: Android entry points (`MainActivity`, zero-UI translucent trampoline `install/ExternalInstallActivity`, foreground service `InstallForegroundService`, and notification coordinator).

## Non-Negotiable Invariants

1. **Zero bloat**: Do not re-enable `Today`, `Games`, or `Apps` recommendation/ranking tabs in `MainScreen` or `ThemePreferencesRepositoryImpl`.
2. **Zero personal credentials in source**: Signing reads generic `KEYSTORE_PATH` / `KEYSTORE_PASS` / `KEY_ALIAS` / `KEY_PASSWORD` from untracked `local.properties` or CI secrets only.
3. **Synchronous FD capture on external intents**: `ExternalInstallActivity` must open `ParcelFileDescriptor`s synchronously inside `onCreate` before calling `finish()`, because Android revokes temporary `FLAG_GRANT_READ_URI_PERMISSION` grants as soon as the trampoline Activity finishes.
4. **Verification**: Run `./gradlew :domain:desktopTest :data:desktopTest :app:shared:desktopTest :app:android:assembleRelease` before committing changes.
