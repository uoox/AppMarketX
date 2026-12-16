package top.app.market.data.install.backend.root

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.Parcel
import android.os.Process
import android.os.RemoteException
import org.json.JSONArray
import org.json.JSONObject
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.io.File
import java.util.zip.ZipFile

@Suppress("DEPRECATION")
internal object RootBridgeMain {
    @JvmStatic
    fun main(args: Array<String>) {
        require(args.isNotEmpty())
        HiddenApiBypass.addHiddenApiExemptions("")
        if (Looper.getMainLooper() == null) Looper.prepareMainLooper()
        if (args[0] == "--inspect") {
            println(inspectPackageFiles(systemContext(), args.drop(1)))
            return
        }
        require(args.size >= 2)
        startParentWatchdog()

        val packageName = args[0]
        val token = args[1]
        val ctx = systemContext()
        val extras = Bundle().apply {
            putString(EXTRA_TOKEN, token)
            putBinder(EXTRA_BINDER, RootTransactionServer(ctx))
        }
        ctx.sendBroadcast(
            Intent(ACTION_ROOT_BRIDGE_READY)
                .setPackage(packageName)
                .putExtras(extras)
        )
        Looper.loop()
    }

    @SuppressLint("DiscouragedPrivateApi", "PrivateApi")
    private fun systemContext(): Context {
        val activityThread = Class.forName("android.app.ActivityThread")
        val thread = activityThread.getDeclaredMethod("systemMain").invoke(null)
        return activityThread.getDeclaredMethod("getSystemContext").invoke(thread) as Context
    }

    private fun startParentWatchdog() {
        Thread({
            runCatching {
                val buffer = ByteArray(128)
                while (System.`in`.read(buffer) >= 0) {
                    // The pipe stays open while the parent app process is alive.
                }
            }
            Process.killProcess(Process.myPid())
        }, "RootBridgeWatchdog").apply {
            isDaemon = true
            start()
        }
    }
}

private class RootTransactionServer(
    private val context: Context,
) : Binder() {
    override fun getInterfaceDescriptor(): String = ROOT_BRIDGE_DESCRIPTOR

    @Throws(RemoteException::class)
    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code == TRANSACTION_EXIT) {
            data.enforceInterface(ROOT_BRIDGE_DESCRIPTOR)
            Process.killProcess(Process.myPid())
            return true
        }
        if (code == TRANSACTION_SHELL) {
            data.enforceInterface(ROOT_BRIDGE_DESCRIPTOR)
            val command = data.readString().orEmpty()
            val (exitCode, output) = runShell(command)
            reply?.writeNoException()
            reply?.writeInt(exitCode)
            reply?.writeString(output)
            return true
        }
        if (code == TRANSACTION_INSPECT_PACKAGES) {
            data.enforceInterface(ROOT_BRIDGE_DESCRIPTOR)
            val paths = data.createStringArrayList().orEmpty()
            val result = inspectPackageFiles(context, paths)
            reply?.writeNoException()
            reply?.writeString(result)
            return true
        }
        if (code != TRANSACTION_PROXY) return super.onTransact(code, data, reply, flags)

        data.enforceInterface(ROOT_BRIDGE_DESCRIPTOR)
        val target = requireNotNull(data.readStrongBinder())
        val targetCode = data.readInt()
        val targetFlags = data.readInt()
        val targetData = Parcel.obtain()
        val identity = Binder.clearCallingIdentity()
        return try {
            targetData.appendFrom(data, data.dataPosition(), data.dataAvail())
            target.transact(targetCode, targetData, reply, targetFlags)
        } finally {
            restoreCallingIdentity(identity)
            targetData.recycle()
        }
    }

    private fun runShell(command: String): Pair<Int, String> {
        val process = ProcessBuilder("/system/bin/sh", "-c", command)
            .redirectErrorStream(true)
            .start()
        val output = StringBuilder()
        val reader = Thread({
            runCatching {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        if (output.length < 131072) {
                            synchronized(output) {
                                if (output.length < 131072) {
                                    if (output.isNotEmpty()) output.append('\n')
                                    output.append(line)
                                }
                            }
                        }
                    }
                }
            }
        }, "RootShellReader").apply {
            isDaemon = true
            start()
        }
        val finished = process.waitFor(120L, java.util.concurrent.TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            runCatching { process.inputStream.close() }
            reader.join(500L)
            return 124 to "Command timed out"
        }
        reader.join(2_000L)
        val text = synchronized(output) { output.toString().trim() }
        return process.exitValue() to text
    }
}

internal fun inspectPackageFiles(context: Context, paths: List<String>): String {
    val pm = context.packageManager
    val out = JSONArray()
    for (rawPath in paths) {
        val file = resolveReadableFile(rawPath) ?: continue
        val obj = JSONObject().put("p", rawPath)
        if (file.length() == 0L) {
            out.put(obj.put("c", true))
            continue
        }
        val lower = file.name.lowercase()
        if (lower.endsWith(".apk") || lower.endsWith(".apk.1")) {
            val info = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageArchiveInfo(file.path, PackageManager.PackageInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(file.path, 0)
                }
            }.getOrNull()
            if (info != null && info.packageName.isNotBlank()) {
                val appInfo = info.applicationInfo
                appInfo?.sourceDir = file.path
                appInfo?.publicSourceDir = file.path
                val label = runCatching { appInfo?.loadLabel(pm)?.toString()?.trim() }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                obj.put("pkg", info.packageName)
                if (label != null) obj.put("l", label)
                obj.put("vn", info.versionName.orEmpty())
                obj.put("vc", info.longVersionCode)
                obj.put("c", false)
            } else {
                val validZip = runCatching { ZipFile(file).use { it.size() > 0 } }.getOrDefault(false)
                obj.put("c", !validZip)
            }
            out.put(obj)
        } else {
            runCatching {
                ZipFile(file).use { zip ->
                    val metaEntry = zip.getEntry("manifest.json")
                        ?: zip.getEntry("info.json")
                        ?: zip.getEntry("meta.sai_v2.json")
                        ?: zip.getEntry("meta.sai_v1.json")
                    if (metaEntry != null && metaEntry.size in 1..(256 * 1024)) {
                        val meta = JSONObject(zip.getInputStream(metaEntry).bufferedReader().use { it.readText() })
                        val pkg = meta.optString("package_name")
                            .ifBlank { meta.optString("pname") }
                            .ifBlank { meta.optString("package") }
                        val label = meta.optString("name")
                            .ifBlank { meta.optString("app_name") }
                            .ifBlank { meta.optString("label") }
                        val vn = meta.optString("version_name")
                            .ifBlank { meta.optString("release_version") }
                        val vc = meta.optString("version_code")
                            .ifBlank { meta.optString("versioncode") }
                            .toLongOrNull()
                            ?: meta.optLong("version_code", 0L)
                        if (pkg.isNotBlank()) obj.put("pkg", pkg)
                        if (label.isNotBlank()) obj.put("l", label)
                        if (vn.isNotBlank()) obj.put("vn", vn)
                        if (vc > 0L) obj.put("vc", vc)
                        obj.put("c", false)
                    } else {
                        obj.put("c", zip.size() == 0)
                    }
                }
            }.onFailure {
                obj.put("c", true)
            }
            out.put(obj)
        }
    }
    return out.toString()
}

private fun resolveReadableFile(rawPath: String): File? {
    File(rawPath).takeIf { it.isFile && it.canRead() }?.let { return it }
    val prefix = "/storage/emulated/0/"
    if (rawPath.startsWith(prefix)) {
        val alt = "/data/media/0/" + rawPath.removePrefix(prefix)
        File(alt).takeIf { it.isFile && it.canRead() }?.let { return it }
    }
    return null
}
