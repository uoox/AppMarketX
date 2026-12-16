package top.app.market.data.install

import android.net.Uri
import android.os.Build
import top.app.market.domain.model.install.InstallRequest
import top.app.market.domain.model.install.InstallSource
import java.io.File
import java.util.zip.ZipFile

internal object AbiInspector {
    fun resolveAbiOverride(request: InstallRequest, staged: List<File?>): String? {
        val baseIndex = request.artifacts.indexOfFirst { it.name.equals("base.apk", ignoreCase = true) }
            .takeIf { it >= 0 } ?: 0
        val apkFile = staged.getOrNull(baseIndex)?.takeIf(File::isFile)
            ?: (request.artifacts.getOrNull(baseIndex)?.source as? InstallSource.Local)
                ?.uri
                ?.let { runCatching { Uri.parse(it) }.getOrNull() }
                ?.takeIf { it.scheme == "file" || it.scheme == null }
                ?.path
                ?.let(::File)
                ?.takeIf(File::isFile)
            ?: return null

        val libsByAbi = LinkedHashMap<String, MutableSet<String>>()
        runCatching {
            ZipFile(apkFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val name = entries.nextElement().name
                    if (!name.startsWith("lib/") || !name.endsWith(".so")) continue
                    val slash = name.indexOf('/', startIndex = 4)
                    if (slash <= 4) continue
                    val abi = name.substring(4, slash)
                    val soName = name.substring(slash + 1)
                    if (soName.isNotEmpty() && '/' !in soName) {
                        libsByAbi.getOrPut(abi) { LinkedHashSet() }.add(soName)
                    }
                }
            }
        }
        if (libsByAbi.isEmpty()) return null

        val supported = Build.SUPPORTED_ABIS.toSet()
        val primary64 = Build.SUPPORTED_64_BIT_ABIS.firstOrNull()
        if (primary64 != null && primary64 in libsByAbi) {
            val libs64 = libsByAbi[primary64].orEmpty()
            val libs32 = buildSet {
                addAll(libsByAbi["armeabi-v7a"].orEmpty())
                addAll(libsByAbi["armeabi"].orEmpty())
            }
            if (libs32.isNotEmpty() && libs64.containsAll(libs32)) {
                return primary64
            }
            return null
        }

        if (libsByAbi.keys.any { it in supported }) return null

        if ("armeabi" in libsByAbi && "armeabi-v7a" in supported) {
            return "armeabi-v7a"
        }
        return when {
            "armeabi-v7a" in libsByAbi -> "armeabi-v7a"
            "armeabi" in libsByAbi -> "armeabi"
            else -> libsByAbi.keys.firstOrNull()
        }
    }
}
