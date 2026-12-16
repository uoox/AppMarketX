package top.app.market.data.repository

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.app.market.data.install.backend.PrivilegedShellRunner
import top.app.market.data.install.backend.root.RootBinderBridge
import top.app.market.data.install.platform.PackageChangeHandler
import top.app.market.domain.model.installer.DexoptMode
import top.app.market.domain.model.installer.InstallLogAction
import top.app.market.domain.model.installer.InstallLogEntry
import top.app.market.domain.repository.InstallLogRepository
import top.app.market.domain.repository.PackageToolsRepository
import java.io.File
import java.util.UUID
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal class AndroidPackageToolsRepositoryImpl(
    private val context: Context,
    private val rootBridge: RootBinderBridge,
    private val shell: PrivilegedShellRunner,
    private val packageChanges: PackageChangeHandler,
    private val logs: InstallLogRepository,
) : PackageToolsRepository {
    override val supported: Boolean = true

    override suspend fun checkRootStatus(): Boolean =
        runCatching { rootBridge.open().use { true } }.getOrDefault(false)

    override suspend fun checkShizukuStatus(): Boolean = shell.isShizukuReady()

    override suspend fun silentUninstall(packageName: String, keepData: Boolean): Result<Unit> =
        runCatching {
            val out = shell.uninstallPackage(packageName, keepData)
            packageChanges.onPackageChanged(packageName, installed = false)
            logAction(packageName, InstallLogAction.UNINSTALL, true, out)
        }.onFailure { err ->
            logAction(packageName, InstallLogAction.UNINSTALL, false, err.message.orEmpty())
        }

    override suspend fun clearAppCache(packageName: String): Result<Unit> =
        runCatching {
            val out = shell.clearCache(packageName)
            logAction(packageName, InstallLogAction.CLEAR_CACHE, true, out)
        }.onFailure { err ->
            logAction(packageName, InstallLogAction.CLEAR_CACHE, false, err.message.orEmpty())
        }

    override suspend fun compileApp(packageName: String, mode: DexoptMode): Result<Unit> {
        val filter = mode.compilerFilter ?: return Result.success(Unit)
        return runCatching {
            val out = shell.compilePackage(packageName, filter)
            logAction(packageName, InstallLogAction.DEXOPT, true, "$filter: $out")
        }.onFailure { err ->
            logAction(packageName, InstallLogAction.DEXOPT, false, "$filter: ${err.message.orEmpty()}")
        }
    }

    override suspend fun deployObbFiles(packageName: String, stagedFiles: List<String>): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                var deployed = 0
                val errors = mutableListOf<String>()
                for (srcPath in stagedFiles) {
                    val src = File(srcPath)
                    if (!src.isFile) continue
                    val ok = runCatching {
                        shell.deployObb(packageName, src.absolutePath, src.name)
                    }.recoverCatching { shellErr ->
                        val dstDir = File("/storage/emulated/0/Android/obb/$packageName").apply { mkdirs() }
                        val dst = File(dstDir, src.name)
                        if (!dstDir.canWrite()) throw shellErr
                        src.copyTo(dst, overwrite = true)
                        dst.absolutePath
                    }
                    if (ok.isSuccess) {
                        deployed += 1
                        runCatching { src.delete() }
                    } else {
                        errors += "${src.name}: ${ok.exceptionOrNull()?.message ?: "failed"}"
                    }
                }
                if (errors.isNotEmpty() && deployed == 0) {
                    error(errors.joinToString("; "))
                }
                logAction(
                    packageName = packageName,
                    action = InstallLogAction.OBB,
                    success = errors.isEmpty(),
                    message = if (errors.isEmpty()) "Deployed $deployed OBB file(s)" else "Deployed $deployed; ${errors.joinToString("; ")}",
                )
                deployed
            }.onFailure { err ->
                logAction(packageName, InstallLogAction.OBB, false, err.message.orEmpty())
            }
        }

    override suspend fun extractApk(
        packageName: String,
        displayName: String,
        versionName: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val appInfo = context.packageManager.getApplicationInfo(packageName, 0)
            val baseFile = File(appInfo.sourceDir)
            require(baseFile.isFile) { "Base APK is not accessible" }
            val splitFiles = appInfo.splitSourceDirs.orEmpty().map(::File).filter(File::isFile)
            val isSplit = splitFiles.isNotEmpty()
            val safeBase = sanitize("${displayName.ifBlank { packageName }}_${versionName.ifBlank { "apk" }}")
            val fileName = if (isSplit) "$safeBase.apks" else "$safeBase.apk"
            val mimeType = if (isSplit) "application/zip" else "application/vnd.android.package-archive"

            val writeStream: (java.io.OutputStream) -> Unit = { output ->
                if (!isSplit) {
                    baseFile.inputStream().buffered(BUFFER_SIZE).use { input ->
                        input.copyTo(output, BUFFER_SIZE)
                    }
                } else {
                    ZipOutputStream(output.buffered(BUFFER_SIZE)).use { zip ->
                        zip.setLevel(Deflater.BEST_SPEED)
                        writeZipFile(zip, "base.apk", baseFile)
                        splitFiles.forEachIndexed { idx, split ->
                            val entryName = split.name.takeIf { it.endsWith(".apk", true) } ?: "split_$idx.apk"
                            writeZipFile(zip, entryName, split)
                        }
                    }
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/AppMarketX/Extracted/")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Unable to create export file in Downloads")
                try {
                    resolver.openOutputStream(uri)?.use(writeStream) ?: error("Unable to open export stream")
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (error: Throwable) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw error
                }
            } else {
                val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: error("Downloads directory is unavailable")
                val target = File(File(baseDir, "AppMarketX/Extracted").apply { mkdirs() }, fileName)
                target.outputStream().use(writeStream)
            }
            val relPath = "Downloads/AppMarketX/Extracted/$fileName"
            logAction(packageName, InstallLogAction.EXTRACT, true, relPath, displayName)
            relPath
        }.onFailure { err ->
            logAction(packageName, InstallLogAction.EXTRACT, false, err.message.orEmpty(), displayName)
        }
    }

    private suspend fun logAction(
        packageName: String,
        action: InstallLogAction,
        success: Boolean,
        message: String,
        displayName: String = packageName,
    ) {
        runCatching {
            logs.append(
                InstallLogEntry(
                    id = UUID.randomUUID().toString(),
                    timestamp = System.currentTimeMillis(),
                    packageName = packageName,
                    displayName = displayName,
                    action = action,
                    success = success,
                    mode = if (action == InstallLogAction.EXTRACT) "LOCAL" else shell.activeModeLabel(),
                    message = message,
                )
            )
        }
    }

    private fun writeZipFile(zip: ZipOutputStream, entryName: String, file: File) {
        zip.putNextEntry(ZipEntry(entryName).apply { time = file.lastModified() })
        file.inputStream().buffered(BUFFER_SIZE).use { input ->
            input.copyTo(zip, BUFFER_SIZE)
        }
        zip.closeEntry()
    }

    private fun sanitize(value: String): String =
        value.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").trim('_').ifBlank { "app" }

    private companion object {
        const val BUFFER_SIZE = 256 * 1024
    }
}
