package top.app.market.data.install

import android.content.pm.ApplicationInfo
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
    val abiBits: Int = 0,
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
            val deviceBits = if (Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()) 64 else 32
            return AbiInspection(
                summary = "Pure DEX (${deviceBits}-bit)",
                abis = emptySet(),
                overrideAbi = null,
                abiBits = deviceBits,
            )
        }

        val orderedAbis = libsByAbi.keys.toSet()
        val summary = orderedAbis.sortedWith(compareBy { ABI_SORT_ORDER.indexOf(it).let { i -> if (i < 0) 99 else i } })
            .joinToString(" / ")

        val supported = Build.SUPPORTED_ABIS.toSet()
        val supported64 = Build.SUPPORTED_64_BIT_ABIS.toSet()
        val primary64 = Build.SUPPORTED_64_BIT_ABIS.firstOrNull()
        val abiBits = if (supported64.isNotEmpty() && libsByAbi.keys.any { it in supported64 }) 64 else 32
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
        return AbiInspection(summary = summary, abis = orderedAbis, overrideAbi = overrideAbi, abiBits = abiBits)
    }

    fun resolveInstalledAbi(appInfo: ApplicationInfo?): Pair<String, Int> {
        val deviceBits = if (Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()) 64 else 32
        if (appInfo == null) return "" to deviceBits
        val field = primaryCpuAbiField
        if (field != null) {
            val abi = runCatching { field.get(appInfo) as? String }
                .getOrNull()
                ?.trim()
                .orEmpty()
            return if (abi.isNotEmpty()) {
                abi to (if ("64" in abi) 64 else 32)
            } else {
                "" to deviceBits
            }
        }
        return when (appInfo.nativeLibraryDir?.let(::File)?.name) {
            "arm64" -> (Build.SUPPORTED_64_BIT_ABIS.firstOrNull() ?: "arm64-v8a") to 64
            "x86_64" -> "x86_64" to 64
            "arm" -> "armeabi-v7a" to 32
            "x86" -> "x86" to 32
            else -> "" to deviceBits
        }
    }

    private val primaryCpuAbiField = runCatching {
        ApplicationInfo::class.java.getDeclaredField("primaryCpuAbi").apply {
            isAccessible = true
        }
    }.getOrNull()

    private val ABI_SORT_ORDER = listOf("arm64-v8a", "armeabi-v7a", "armeabi", "x86_64", "x86")
}
