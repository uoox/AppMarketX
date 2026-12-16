package top.app.market.data.install

import android.net.Uri
import android.os.Build
import top.app.market.domain.model.install.InstallRequest
import top.app.market.domain.model.install.InstallSource
import java.io.File
import java.util.zip.ZipFile

internal data class AbiInspection(
    val summary: String,
    val abis: Set<String>,
    val overrideAbi: String?,
)

internal object AbiInspector {
    fun resolveAbiOverride(request: InstallRequest, staged: List<File?>): String? =
        inspectRequest(request, staged).overrideAbi

    fun inspectRequest(request: InstallRequest, staged: List<File?>): AbiInspection {
        val files = request.artifacts.mapIndexedNotNull { index, artifact ->
            staged.getOrNull(index)?.takeIf(File::isFile)
                ?: (artifact.source as? InstallSource.Local)
                    ?.uri
                    ?.let { runCatching { Uri.parse(it) }.getOrNull() }
                    ?.takeIf { it.scheme == "file" || it.scheme == null }
                    ?.path
                    ?.let(::File)
                    ?.takeIf(File::isFile)
        }
        return inspect(files)
    }

    fun is32BitDowngrade(
        supported64BitAbis: Set<String>,
        installedPrimaryAbi: String?,
        packageAbis: Set<String>,
    ): Boolean {
        if (supported64BitAbis.isEmpty()) return false
        if (installedPrimaryAbi == null || installedPrimaryAbi !in supported64BitAbis) return false
        if (packageAbis.isEmpty()) return false
        return packageAbis.none { it in supported64BitAbis }
    }

    fun inspect(apkFiles: List<File>): AbiInspection {
        val libsByAbi = LinkedHashMap<String, MutableSet<String>>()
        for (apkFile in apkFiles) {
            if (!apkFile.isFile) continue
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
        }
        if (libsByAbi.isEmpty()) {
            return AbiInspection(summary = "Pure DEX (64-bit)", abis = emptySet(), overrideAbi = null)
        }

        val orderedAbis = libsByAbi.keys.toSet()
        val summary = orderedAbis.sortedWith(compareBy { ABI_SORT_ORDER.indexOf(it).let { i -> if (i < 0) 99 else i } })
            .joinToString(" / ")

        val supported = Build.SUPPORTED_ABIS.toSet()
        val primary64 = Build.SUPPORTED_64_BIT_ABIS.firstOrNull()
        val overrideAbi = when {
            primary64 != null && primary64 in libsByAbi -> {
                val libs64 = libsByAbi[primary64].orEmpty()
                val libs32 = buildSet {
                    addAll(libsByAbi["armeabi-v7a"].orEmpty())
                    addAll(libsByAbi["armeabi"].orEmpty())
                }
                if (libs32.isEmpty() || libs64.containsAll(libs32)) primary64 else null
            }

            libsByAbi.keys.any { it in supported } -> null
            "armeabi" in libsByAbi && "armeabi-v7a" in supported -> "armeabi-v7a"
            "armeabi-v7a" in libsByAbi -> "armeabi-v7a"
            "armeabi" in libsByAbi -> "armeabi"
            else -> libsByAbi.keys.firstOrNull()
        }
        return AbiInspection(summary = summary, abis = orderedAbis, overrideAbi = overrideAbi)
    }

    private val ABI_SORT_ORDER = listOf("arm64-v8a", "armeabi-v7a", "armeabi", "x86_64", "x86")
}
