package top.app.market.data.repository

import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import top.app.market.data.install.backend.PrivilegedPackageMeta
import top.app.market.data.install.backend.PrivilegedShellRunner
import top.app.market.data.install.storage.SourceDeleteTarget
import top.app.market.data.install.storage.SourcePackageDeleter
import top.app.market.domain.model.installer.InstallLogAction
import top.app.market.domain.model.installer.InstallLogEntry
import top.app.market.domain.model.installer.LocalPackageDeleteResult
import top.app.market.domain.model.installer.LocalPackageFile
import top.app.market.domain.model.installer.LocalPackageOrigin
import top.app.market.domain.model.installer.LocalPackageStatus
import top.app.market.domain.repository.InstallLogRepository
import top.app.market.domain.repository.LocalPackageRepository
import top.app.market.domain.repository.PackageRepository
import top.app.market.domain.repository.SavedPackageRepository
import java.io.File
import java.util.UUID
import java.util.zip.ZipFile

internal class AndroidLocalPackageRepositoryImpl(
    private val context: Context,
    private val savedPackages: SavedPackageRepository,
    private val packages: PackageRepository,
    private val shell: PrivilegedShellRunner,
    private val deleter: SourcePackageDeleter,
    private val logs: InstallLogRepository,
) : LocalPackageRepository {
    override val supported: Boolean = true

    override suspend fun scan(): List<LocalPackageFile> = withContext(Dispatchers.IO) {
        val candidates = LinkedHashMap<String, RawCandidate>()

        runCatching { savedPackages.list() }.getOrDefault(emptyList()).forEach { saved ->
            val firstUri = saved.artifacts.firstOrNull()?.uri
            val parsedUri = firstUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
            val resolvedPath = parsedUri?.let { deleter.captureTarget(it, saved.fileName, saved.size).path }
            val key = resolvedPath?.lowercase() ?: "saved:${saved.id}"
            candidates[key] = RawCandidate(
                id = "saved:${saved.id}",
                fileName = saved.fileName,
                filePath = resolvedPath,
                contentUri = firstUri,
                sizeBytes = saved.size,
                modifiedAt = saved.modifiedAt,
                origin = LocalPackageOrigin.APP_SAVED,
                savedPackageId = saved.id,
                presetPackageName = saved.packageName.takeIf { it.isNotBlank() },
                presetDisplayName = saved.displayName.takeIf { it.isNotBlank() },
                presetVersionName = saved.versionName,
                presetVersionCode = saved.versionCode,
                iconUri = saved.icon,
            )
        }

        scanMediaStore(candidates)
        scanPrivilegedRoots(candidates)

        val limited = candidates.values
            .sortedByDescending { it.modifiedAt }
            .take(MAX_SCAN_ITEMS)

        val unreadablePaths = limited.mapNotNull { raw ->
            val path = raw.filePath ?: return@mapNotNull null
            if (!raw.presetPackageName.isNullOrBlank()) return@mapNotNull null
            val f = File(path)
            if (f.isFile && f.canRead()) null else path
        }
        val privilegedMeta = if (unreadablePaths.isNotEmpty()) {
            runCatching { shell.inspectPackages(context, unreadablePaths) }.getOrDefault(emptyMap())
        } else {
            emptyMap()
        }

        val parsed = limited.map { inspectCandidate(it, privilegedMeta[it.filePath]) }
        val pkgNames = parsed.mapNotNull { it.packageName }.distinct()
        val installedCodes = if (pkgNames.isEmpty()) emptyMap() else {
            runCatching { packages.installedVersionCodes(pkgNames) }.getOrDefault(emptyMap())
        }
        val installedNames = HashMap<String, String?>()
        pkgNames.forEach { pkg ->
            if (pkg in installedCodes) {
                installedNames[pkg] = runCatching { packages.installedVersionName(pkg) }.getOrNull()
            }
        }

        val withStatus = parsed.map { item ->
            val pkg = item.packageName
            val instCode = pkg?.let { installedCodes[it] }
            val instName = pkg?.let { installedNames[it] }
            val status = when {
                item.corrupt -> LocalPackageStatus.CORRUPT
                pkg.isNullOrBlank() -> LocalPackageStatus.UNKNOWN
                instCode == null -> LocalPackageStatus.NOT_INSTALLED
                item.versionCode > instCode -> LocalPackageStatus.UPGRADE
                item.versionCode == instCode -> LocalPackageStatus.INSTALLED
                item.versionCode > 0L && item.versionCode < instCode -> LocalPackageStatus.OLDER
                else -> LocalPackageStatus.UNKNOWN
            }
            LocalPackageFile(
                id = item.raw.id,
                fileName = item.raw.fileName,
                filePath = item.raw.filePath,
                contentUri = item.raw.contentUri,
                extension = item.extension,
                origin = item.raw.origin,
                sizeBytes = item.raw.sizeBytes,
                modifiedAt = item.raw.modifiedAt,
                packageName = pkg,
                displayName = item.displayName,
                versionName = item.versionName,
                versionCode = item.versionCode,
                installedVersionName = instName,
                installedVersionCode = instCode,
                status = status,
                savedPackageId = item.raw.savedPackageId,
                iconUri = item.raw.iconUri,
            )
        }

        val dupIds = HashSet<String>()
        withStatus
            .filter { it.status != LocalPackageStatus.CORRUPT && !it.packageName.isNullOrBlank() }
            .groupBy { it.packageName!! }
            .values
            .forEach { group ->
                if (group.size > 1) {
                    val ordered = group.sortedWith(
                        compareByDescending<LocalPackageFile> { it.versionCode }
                            .thenByDescending { it.modifiedAt }
                    )
                    ordered.drop(1).forEach { dupIds += it.id }
                }
            }

        withStatus.map { item ->
            if (item.id in dupIds) item.copy(isDuplicate = true) else item
        }
    }

    override suspend fun delete(items: List<LocalPackageFile>): LocalPackageDeleteResult = withContext(Dispatchers.IO) {
        var deleted = 0
        var failed = 0
        var freed = 0L
        for (item in items) {
            val ok = if (item.savedPackageId != null) {
                runCatching { savedPackages.delete(item.savedPackageId!!); true }.getOrDefault(false)
            } else {
                deleter.deleteTarget(
                    SourceDeleteTarget(
                        uri = item.contentUri,
                        path = item.filePath,
                        displayName = item.fileName,
                        size = item.sizeBytes,
                    )
                )
            }
            if (ok) {
                deleted += 1
                freed += item.sizeBytes.coerceAtLeast(0L)
            } else {
                failed += 1
            }
        }
        if (deleted > 0 || failed > 0) {
            runCatching {
                logs.append(
                    InstallLogEntry(
                        id = UUID.randomUUID().toString(),
                        timestamp = System.currentTimeMillis(),
                        packageName = "local.packages",
                        displayName = "安装包管理",
                        action = InstallLogAction.DELETE_APK,
                        success = failed == 0,
                        mode = shell.activeModeLabel(),
                        message = "Deleted $deleted, failed $failed, freed $freed bytes",
                    )
                )
            }
        }
        LocalPackageDeleteResult(deleted, failed, freed)
    }

    private fun scanMediaStore(out: LinkedHashMap<String, RawCandidate>) {
        val collections = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Downloads.EXTERNAL_CONTENT_URI)
            }
            add(MediaStore.Files.getContentUri("external"))
        }
        val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE '%.apk' OR " +
            "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE '%.apks' OR " +
            "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE '%.xapk' OR " +
            "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE '%.apkm' OR " +
            "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE '%.apk.1'"
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            add("_data")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.MediaColumns.RELATIVE_PATH)
            }
        }.toTypedArray()

        for (collection in collections) {
            runCatching {
                context.contentResolver.query(
                    collection,
                    projection,
                    selection,
                    null,
                    "${MediaStore.MediaColumns.DATE_MODIFIED} DESC",
                )?.use { c ->
                    val idIdx = c.getColumnIndex(MediaStore.MediaColumns._ID)
                    val nameIdx = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
                    val modIdx = c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                    val dataIdx = c.getColumnIndex("_data")
                    val relIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                    } else -1
                    while (c.moveToNext()) {
                        val name = if (nameIdx >= 0) c.getString(nameIdx) else null
                        if (name.isNullOrBlank() || !PrivilegedShellRunner.hasPackageExtension(name)) continue
                        val id = if (idIdx >= 0) c.getLong(idIdx) else continue
                        val size = if (sizeIdx >= 0) c.getLong(sizeIdx) else 0L
                        val modSec = if (modIdx >= 0) c.getLong(modIdx) else 0L
                        var path = if (dataIdx >= 0) c.getString(dataIdx) else null
                        if (path.isNullOrBlank() && relIdx >= 0) {
                            val rel = c.getString(relIdx)?.trim('/')
                            if (!rel.isNullOrBlank()) path = "/storage/emulated/0/$rel/$name"
                        }
                        val normalized = SourcePackageDeleter.normalizeStoragePath(path)
                        val uri = ContentUris.withAppendedId(collection, id).toString()
                        val key = normalized?.lowercase() ?: uri
                        val existing = out[key]
                        if (existing == null) {
                            out[key] = RawCandidate(
                                id = key,
                                fileName = name,
                                filePath = normalized,
                                contentUri = uri,
                                sizeBytes = size,
                                modifiedAt = modSec * 1000L,
                                origin = classifyOrigin(normalized),
                            )
                        } else if (existing.contentUri == null) {
                            out[key] = existing.copy(contentUri = uri)
                        }
                    }
                }
            }
        }
    }

    private suspend fun scanPrivilegedRoots(out: LinkedHashMap<String, RawCandidate>) {
        val roots = SCAN_ROOTS.joinToString(" ") { PrivilegedShellRunner.shellQuote(it) }
        val cmd = "for d in $roots; do [ -d \"\$d\" ] && find \"\$d\" -maxdepth 5 -type f \\( -iname '*.apk' -o -iname '*.apks' -o -iname '*.xapk' -o -iname '*.apkm' -o -iname '*.apk.1' \\) -exec stat -c '%s|%Y|%n' {} + 2>/dev/null; done"
        val (code, output) = shell.runOptional(cmd) ?: return
        if (code != 0 && output.isBlank()) return
        for (line in output.lineSequence()) {
            val first = line.indexOf('|')
            if (first <= 0) continue
            val second = line.indexOf('|', first + 1)
            if (second <= first) continue
            val size = line.substring(0, first).trim().toLongOrNull() ?: continue
            val modSec = line.substring(first + 1, second).trim().toLongOrNull() ?: 0L
            val rawPath = line.substring(second + 1).trim()
            val normalized = SourcePackageDeleter.normalizeStoragePath(rawPath) ?: continue
            val name = normalized.substringAfterLast('/')
            if (name.isBlank() || name.startsWith(".pending-")) continue
            if (!PrivilegedShellRunner.hasPackageExtension(name)) continue
            val key = normalized.lowercase()
            if (key !in out) {
                out[key] = RawCandidate(
                    id = key,
                    fileName = name,
                    filePath = normalized,
                    contentUri = null,
                    sizeBytes = size,
                    modifiedAt = modSec * 1000L,
                    origin = classifyOrigin(normalized),
                )
            }
        }
    }

    private fun inspectCandidate(
        raw: RawCandidate,
        privileged: PrivilegedPackageMeta?,
    ): ParsedCandidate {
        val lower = raw.fileName.lowercase()
        val ext = when {
            lower.endsWith(".apk.1") -> "APK.1"
            lower.endsWith(".apks") -> "APKS"
            lower.endsWith(".xapk") -> "XAPK"
            lower.endsWith(".apkm") -> "APKM"
            else -> "APK"
        }
        val fallbackName = raw.presetDisplayName ?: raw.fileName
            .removeSuffix(".apk.1")
            .removeSuffix(".apk")
            .removeSuffix(".apks")
            .removeSuffix(".xapk")
            .removeSuffix(".apkm")

        if (!raw.presetPackageName.isNullOrBlank()) {
            return ParsedCandidate(
                raw = raw,
                extension = ext,
                packageName = raw.presetPackageName,
                displayName = fallbackName,
                versionName = raw.presetVersionName,
                versionCode = raw.presetVersionCode,
                corrupt = false,
            )
        }

        val file = raw.filePath?.let(::File)?.takeIf { it.isFile && it.canRead() }
        if (file == null) {
            if (privileged != null) {
                return ParsedCandidate(
                    raw = raw,
                    extension = ext,
                    packageName = privileged.packageName,
                    displayName = privileged.displayName ?: fallbackName,
                    versionName = privileged.versionName,
                    versionCode = privileged.versionCode,
                    corrupt = privileged.corrupt,
                )
            }
            return ParsedCandidate(raw, ext, null, fallbackName, "", 0L, corrupt = raw.sizeBytes == 0L)
        }
        if (file.length() == 0L) {
            return ParsedCandidate(raw, ext, null, fallbackName, "", 0L, corrupt = true)
        }

        if (ext == "APK" || ext == "APK.1") {
            val info = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getPackageArchiveInfo(
                        file.path,
                        PackageManager.PackageInfoFlags.of(0L),
                    )
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.getPackageArchiveInfo(file.path, 0)
                }
            }.getOrNull()
            if (info != null && info.packageName.isNotBlank()) {
                val appInfo = info.applicationInfo
                appInfo?.sourceDir = file.path
                appInfo?.publicSourceDir = file.path
                val label = runCatching { appInfo?.loadLabel(context.packageManager)?.toString()?.trim() }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: fallbackName
                return ParsedCandidate(
                    raw = raw,
                    extension = ext,
                    packageName = info.packageName,
                    displayName = label,
                    versionName = info.versionName.orEmpty(),
                    versionCode = info.longVersionCode,
                    corrupt = false,
                )
            }
            val validZip = runCatching { ZipFile(file).use { it.size() > 0 } }.getOrDefault(false)
            return ParsedCandidate(raw, ext, null, fallbackName, "", 0L, corrupt = !validZip)
        }

        return runCatching {
            ZipFile(file).use { zip ->
                val metaEntry = zip.getEntry("manifest.json") ?: zip.getEntry("info.json")
                if (metaEntry != null && metaEntry.size in 1..(256 * 1024)) {
                    val text = zip.getInputStream(metaEntry).bufferedReader().use { it.readText() }
                    val obj = JSONObject(text)
                    val pkg = obj.optString("package_name").ifBlank { obj.optString("pname") }.takeIf { it.isNotBlank() }
                    val name = obj.optString("name").ifBlank { obj.optString("app_name") }.ifBlank { fallbackName }
                    val vName = obj.optString("version_name").ifBlank { obj.optString("release_version") }
                    val vCode = obj.optString("version_code").ifBlank { obj.optString("versioncode") }.toLongOrNull()
                        ?: obj.optLong("version_code", 0L)
                    ParsedCandidate(raw, ext, pkg, name, vName, vCode, corrupt = false)
                } else {
                    ParsedCandidate(raw, ext, null, fallbackName, "", 0L, corrupt = zip.size() == 0)
                }
            }
        }.getOrElse {
            ParsedCandidate(raw, ext, null, fallbackName, "", 0L, corrupt = true)
        }
    }

    private fun classifyOrigin(path: String?): LocalPackageOrigin {
        val lower = path.orEmpty().lowercase()
        return when {
            "/download/appmarketx/extracted/" in lower -> LocalPackageOrigin.EXTRACTED
            "/download/appmarket/" in lower -> LocalPackageOrigin.APP_SAVED
            "com.tencent.mm" in lower -> LocalPackageOrigin.WECHAT
            "com.tencent.mobileqq" in lower -> LocalPackageOrigin.QQ
            "telegram" in lower || "nekogram" in lower || "nekox" in lower -> LocalPackageOrigin.TELEGRAM
            "/download/" in lower -> LocalPackageOrigin.DOWNLOADS
            else -> LocalPackageOrigin.OTHER
        }
    }

    private data class RawCandidate(
        val id: String,
        val fileName: String,
        val filePath: String?,
        val contentUri: String?,
        val sizeBytes: Long,
        val modifiedAt: Long,
        val origin: LocalPackageOrigin,
        val savedPackageId: String? = null,
        val presetPackageName: String? = null,
        val presetDisplayName: String? = null,
        val presetVersionName: String = "",
        val presetVersionCode: Long = 0L,
        val iconUri: String = "",
    )

    private data class ParsedCandidate(
        val raw: RawCandidate,
        val extension: String,
        val packageName: String?,
        val displayName: String,
        val versionName: String,
        val versionCode: Long,
        val corrupt: Boolean,
    )

    private companion object {
        const val MAX_SCAN_ITEMS = 500
        val SCAN_ROOTS = listOf(
            "/storage/emulated/0/Download",
            "/storage/emulated/0/Documents",
            "/storage/emulated/0/Bluetooth",
            "/storage/emulated/0/Android/data/com.tencent.mm/MicroMsg/Download",
            "/storage/emulated/0/Android/data/com.tencent.mobileqq/Tencent/QQfile_recv",
            "/storage/emulated/0/Android/data/org.telegram.messenger/files/Telegram",
            "/storage/emulated/0/Android/data/org.telegram.messenger.web/files/Telegram",
            "/storage/emulated/0/Android/data/nekox.messenger/files/Telegram",
            "/storage/emulated/0/Android/data/tw.nekomimi.nekogram/files/Telegram",
        )
    }
}
