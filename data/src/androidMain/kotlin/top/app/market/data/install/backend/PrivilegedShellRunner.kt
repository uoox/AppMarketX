package top.app.market.data.install.backend

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import rikka.shizuku.Shizuku
import top.app.market.data.install.backend.root.RootBinderBridge
import top.app.market.data.install.backend.root.RootBridgeMain
import top.app.market.domain.model.installer.InstallerMode
import top.app.market.domain.repository.InstallerPreferencesRepository
import java.io.InputStream
import java.util.concurrent.TimeUnit

internal data class PrivilegedPackageMeta(
    val packageName: String?,
    val displayName: String?,
    val versionName: String,
    val versionCode: Long,
    val corrupt: Boolean,
)

internal class PrivilegedShellRunner(
    private val rootBridge: RootBinderBridge,
    private val preferences: InstallerPreferencesRepository,
) {
    fun isShizukuReady(): Boolean = runCatching {
        Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    suspend fun activeModeLabel(): String = when (preferences.mode()) {
        InstallerMode.ROOT -> "ROOT"
        InstallerMode.SHIZUKU -> "SHIZUKU"
        else -> if (isShizukuReady()) "SHIZUKU" else "ROOT"
    }

    suspend fun run(command: String): Pair<Int, String> = withContext(Dispatchers.IO) {
        when (preferences.mode()) {
            InstallerMode.ROOT -> rootBridge.runRootShell(command)
            InstallerMode.SHIZUKU -> runShizukuShell(command)
            else -> {
                if (isShizukuReady()) runShizukuShell(command)
                else rootBridge.runRootShell(command)
            }
        }
    }

    suspend fun inspectPackages(context: Context, paths: List<String>): Map<String, PrivilegedPackageMeta> =
        withContext(Dispatchers.IO) {
            val safePaths = paths.filter(::isSafeUserStoragePath).distinct()
            if (safePaths.isEmpty()) return@withContext emptyMap()
            val mode = preferences.mode()
            val result = HashMap<String, PrivilegedPackageMeta>(safePaths.size)
            val useRoot = mode == InstallerMode.ROOT
            val useShizuku = !useRoot && isShizukuReady()
            if (!useRoot && !useShizuku) return@withContext emptyMap()
            val chunkSize = if (useRoot) 50 else 25
            for (chunk in safePaths.chunked(chunkSize)) {
                val rawJson = if (useRoot) {
                    runCatching { rootBridge.inspectPackages(chunk) }.getOrNull()
                } else {
                    val quotedArgs = chunk.joinToString(" ") { shellQuote(it) }
                    val cmd = listOf(
                        "/system/bin/app_process",
                        "-Djava.class.path=${shellQuote(context.packageCodePath)}",
                        "/system/bin",
                        RootBridgeMain::class.java.name,
                        "--inspect",
                    ).joinToString(" ") + " " + quotedArgs
                    runCatching { runShizukuShell(cmd) }.getOrNull()
                        ?.takeIf { it.first == 0 }
                        ?.second
                } ?: continue
                val start = rawJson.indexOf('[')
                if (start < 0) continue
                runCatching {
                    val arr = JSONArray(rawJson.substring(start))
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val p = obj.optString("p")
                        if (p.isBlank()) continue
                        result[p] = PrivilegedPackageMeta(
                            packageName = obj.optString("pkg").takeIf { it.isNotBlank() },
                            displayName = obj.optString("l").takeIf { it.isNotBlank() },
                            versionName = obj.optString("vn"),
                            versionCode = obj.optLong("vc", 0L),
                            corrupt = obj.optBoolean("c", false),
                        )
                    }
                }
            }
            result
        }

    suspend fun runOptional(command: String): Pair<Int, String>? = withContext(Dispatchers.IO) {
        when (preferences.mode()) {
            InstallerMode.ROOT -> runCatching { rootBridge.runRootShell(command) }.getOrNull()
            InstallerMode.SHIZUKU -> if (isShizukuReady()) runCatching { runShizukuShell(command) }.getOrNull() else null
            else -> if (isShizukuReady()) {
                runCatching { runShizukuShell(command) }.getOrNull()
            } else {
                null
            }
        }
    }

    @SuppressLint("PrivateApi")
    suspend fun runShizukuShell(command: String): Pair<Int, String> = withContext(Dispatchers.IO) {
        check(isShizukuReady()) { "Shizuku 未运行或未授权" }
        val method = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java,
        ).apply { isAccessible = true }
        val process = method.invoke(null, arrayOf("/system/bin/sh", "-c", command), null, null) as Process
        val output = StringBuilder()
        val outThread = readStreamAsync(process.inputStream, output, "ShizukuShellOut")
        val errThread = readStreamAsync(process.errorStream, output, "ShizukuShellErr")
        val finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        if (!finished) {
            process.destroy()
            runCatching { process.inputStream.close() }
            runCatching { process.errorStream.close() }
            outThread.join(500L)
            errThread.join(500L)
            return@withContext 124 to "Command timed out"
        }
        outThread.join(2_000L)
        errThread.join(2_000L)
        val text = synchronized(output) { output.toString().trim() }
        process.exitValue() to text
    }

    suspend fun uninstallPackage(packageName: String, keepData: Boolean): String {
        require(PACKAGE_NAME_REGEX.matches(packageName)) { "Invalid package name: $packageName" }
        val keepFlag = if (keepData) "-k " else ""
        val (code, output) = run("pm uninstall ${keepFlag}--user current $packageName")
        if (code != 0) error(output.ifBlank { "Uninstall failed ($code)" })
        return output.ifBlank { "Success" }
    }

    suspend fun clearCache(packageName: String): String {
        require(PACKAGE_NAME_REGEX.matches(packageName)) { "Invalid package name: $packageName" }
        val (code, output) = run("pm clear --cache-only --user current $packageName")
        if (code == 0) return output.ifBlank { "Success" }
        if (preferences.mode() == InstallerMode.SHIZUKU) {
            error(output.ifBlank { "Clear cache failed ($code)" })
        }
        val (rmCode, rmOut) = run(
            "rm -rf /data/user/0/$packageName/cache/* /data/user/0/$packageName/code_cache/* /sdcard/Android/data/$packageName/cache/*"
        )
        if (rmCode != 0) error(rmOut.ifBlank { "Clear cache failed ($rmCode)" })
        return rmOut.ifBlank { "Success" }
    }

    suspend fun compilePackage(packageName: String, filter: String): String {
        require(PACKAGE_NAME_REGEX.matches(packageName)) { "Invalid package name: $packageName" }
        require(filter in ALLOWED_DEXOPT_FILTERS) { "Invalid dexopt filter: $filter" }
        val (code, output) = run("cmd package compile -m $filter -f $packageName")
        if (code != 0) error(output.ifBlank { "Compile failed ($code)" })
        return output.ifBlank { "Success" }
    }

    suspend fun deployObb(packageName: String, srcPath: String, fileName: String): String {
        require(PACKAGE_NAME_REGEX.matches(packageName)) { "Invalid package name: $packageName" }
        require(isSafeFileName(fileName) && fileName.endsWith(".obb", ignoreCase = true)) {
            "Invalid OBB filename: $fileName"
        }
        val dstDir = "/storage/emulated/0/Android/obb/$packageName"
        val dstPath = "$dstDir/$fileName"
        val cmd = "mkdir -p ${shellQuote(dstDir)} && cp -f ${shellQuote(srcPath)} ${shellQuote(dstPath)} && chmod 0644 ${shellQuote(dstPath)}"
        val (code, output) = run(cmd)
        if (code != 0) error(output.ifBlank { "OBB deploy failed ($code)" })
        return dstPath
    }

    suspend fun copyReadableTo(srcPath: String, dstPath: String) {
        require(isSafeUserStoragePath(srcPath)) { "Unsafe source path" }
        val cmd = "cp -f ${shellQuote(srcPath)} ${shellQuote(dstPath)} && chmod 0644 ${shellQuote(dstPath)}"
        val (code, output) = run(cmd)
        if (code != 0) error(output.ifBlank { "Copy failed ($code)" })
    }

    suspend fun deleteSafeUserFile(path: String): Boolean {
        if (!isSafeUserStoragePath(path) || !hasPackageExtension(path)) return false
        val result = runOptional("rm -f ${shellQuote(path)} && [ ! -e ${shellQuote(path)} ]") ?: return false
        return result.first == 0
    }

    private fun readStreamAsync(stream: InputStream, target: StringBuilder, name: String): Thread =
        Thread({
            runCatching {
                stream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        if (target.length < MAX_OUTPUT_CHARS) {
                            synchronized(target) {
                                if (target.length < MAX_OUTPUT_CHARS) {
                                    if (target.isNotEmpty()) target.append('\n')
                                    target.append(line)
                                }
                            }
                        }
                    }
                }
            }
        }, name).apply {
            isDaemon = true
            start()
        }

    companion object {
        private const val TIMEOUT_SECONDS = 120L
        private const val MAX_OUTPUT_CHARS = 131_072
        private val PACKAGE_NAME_REGEX = Regex("^[A-Za-z0-9._]+$")
        private val ALLOWED_DEXOPT_FILTERS = setOf("verify", "speed-profile", "speed")
        private val ALLOWED_EXTENSIONS = listOf(".apk", ".apks", ".xapk", ".apkm", ".apk.1")
        private val SAFE_ROOTS = listOf("/storage/emulated/0/", "/sdcard/", "/data/media/0/")

        fun shellQuote(value: String): String =
            if (value.isNotEmpty() && value.all { it.isLetterOrDigit() || it in "-._/:=" }) value
            else "'${value.replace("'", "'\\''")}'"

        fun isSafeFileName(name: String): Boolean =
            name.isNotBlank() && '/' !in name && '\\' !in name && '\u0000' !in name && '\n' !in name && name != "." && name != ".."

        fun isSafeUserStoragePath(path: String): Boolean {
            if (path.isBlank() || '\u0000' in path || '\n' in path) return false
            if (path.split('/').any { it == ".." }) return false
            return SAFE_ROOTS.any { path.startsWith(it) }
        }

        fun hasPackageExtension(nameOrPath: String): Boolean {
            val lower = nameOrPath.lowercase()
            return ALLOWED_EXTENSIONS.any { lower.endsWith(it) }
        }
    }
}
