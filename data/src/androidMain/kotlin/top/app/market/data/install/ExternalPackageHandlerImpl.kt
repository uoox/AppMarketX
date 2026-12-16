package top.app.market.data.install

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.widget.Toast
import top.app.market.data.install.backend.root.RootBinderBridge
import top.app.market.data.install.platform.ExternalPackageHandler
import top.app.market.data.install.platform.ExternalPackageInstallLauncher
import top.app.market.data.install.platform.ExternalStagedArtifact
import top.app.market.data.install.platform.OpenedExternalSource
import top.app.market.data.install.storage.ArtifactStagingStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipFile

internal class ExternalPackageHandlerImpl(
    private val context: Context,
    private val staging: ArtifactStagingStore,
    private val launcher: ExternalPackageInstallLauncher,
    private val rootBridge: RootBinderBridge,
) : ExternalPackageHandler {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun submitSources(sources: List<OpenedExternalSource>) {
        if (sources.isEmpty()) return
        scope.launch {
            val workRoot = File(context.cacheDir, "ext_import_${UUID.randomUUID()}").apply { mkdirs() }
            try {
                val extractedApks = mutableListOf<ExtractedApkCandidate>()
                sources.forEachIndexed { idx, opened ->
                    opened.descriptor.use { pfd ->
                        val rawFile = File(workRoot, "input_$idx.bin")
                        ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input ->
                            FileOutputStream(rawFile).buffered(BUFFER_SIZE).use { output ->
                                input.copyTo(output, BUFFER_SIZE)
                            }
                        }
                        extractedApks += unpackCandidateApks(rawFile, opened.nameHint, File(workRoot, "unz_$idx"))
                    }
                }
                if (extractedApks.isEmpty()) {
                    showToast("未识别到有效的 APK 安装包")
                    return@launch
                }

                val grouped = groupByApp(extractedApks)
                if (grouped.isEmpty()) {
                    showToast("安装包解析失败，文件可能已损坏")
                    return@launch
                }

                val launchedNames = mutableListOf<String>()
                for (bundle in grouped) {
                    val taskId = UUID.randomUUID().toString()
                    try {
                        val selectedSplits = filterCompatibleAbiSplits(bundle.splits)
                        val allParts = buildList {
                            add("base.apk" to bundle.baseFile)
                            selectedSplits.forEachIndexed { splitIdx, split ->
                                val safeName = split.entryName
                                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
                                    .let { if (it.endsWith(".apk", true)) it else "$it.apk" }
                                add("split_${splitIdx}_$safeName" to split.file)
                            }
                        }
                        val stagedArtifacts = allParts.mapIndexed { index, (sessionName, srcFile) ->
                            val dst = staging.artifactFile(taskId, index, sessionName)
                            dst.parentFile?.mkdirs()
                            if (!srcFile.renameTo(dst)) {
                                srcFile.copyTo(dst, overwrite = true)
                            }
                            ExternalStagedArtifact(
                                sessionName = sessionName,
                                uri = Uri.fromFile(dst).toString(),
                                size = dst.length(),
                            )
                        }
                        launcher.enqueueExternalPackage(
                            taskId = taskId,
                            packageName = bundle.packageName,
                            displayName = bundle.displayName,
                            versionName = bundle.versionName,
                            versionCode = bundle.versionCode,
                            artifacts = stagedArtifacts,
                        )
                        launchedNames += bundle.displayName
                    } catch (error: Throwable) {
                        staging.clear(taskId)
                        showToast("静默安装失败：${error.message ?: bundle.displayName}")
                    }
                }

                if (launchedNames.size == 1) {
                    showToast("后台静默安装：${launchedNames.first()}")
                } else if (launchedNames.size > 1) {
                    showToast("已并发启动 ${launchedNames.size} 个静默安装任务")
                }
            } catch (error: Throwable) {
                showToast("解析安装包失败：${error.message ?: "未知错误"}")
            } finally {
                sources.forEach { runCatching { it.descriptor.close() } }
                runCatching { workRoot.deleteRecursively() }
            }
        }
    }

    override fun approveConfirmSession(sessionId: Int) {
        if (sessionId < 0) return
        scope.launch {
            runCatching {
                rootBridge.approveSession(sessionId, granted = true)
            }.onFailure { error ->
                showToast("自动授权安装会话失败：${error.message ?: sessionId}")
            }
        }
    }

    private fun unpackCandidateApks(
        rawFile: File,
        nameHint: String?,
        extractDir: File,
    ): List<ExtractedApkCandidate> {
        val directInfo = parseArchiveInfo(rawFile)
        if (directInfo != null) {
            return listOf(
                ExtractedApkCandidate(
                    file = rawFile,
                    entryName = nameHint?.substringAfterLast('/') ?: "base.apk",
                    info = directInfo,
                )
            )
        }

        val extracted = mutableListOf<ExtractedApkCandidate>()
        runCatching {
            ZipFile(rawFile).use { zip ->
                extractDir.mkdirs()
                var index = 0
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    val cleanName = entry.name.replace('\\', '/').substringAfterLast('/')
                    if (entry.name.startsWith("__MACOSX/") || !cleanName.endsWith(".apk", ignoreCase = true)) {
                        continue
                    }
                    val out = File(extractDir, "${index}_$cleanName")
                    index += 1
                    zip.getInputStream(entry).use { input ->
                        FileOutputStream(out).buffered(BUFFER_SIZE).use { output ->
                            input.copyTo(output, BUFFER_SIZE)
                        }
                    }
                    extracted += ExtractedApkCandidate(
                        file = out,
                        entryName = cleanName,
                        info = parseArchiveInfo(out),
                    )
                }
            }
        }
        if (extracted.isNotEmpty()) {
            rawFile.delete()
        }
        return extracted
    }

    private fun groupByApp(candidates: List<ExtractedApkCandidate>): List<ParsedAppBundle> {
        val bases = candidates.filter { candidate ->
            val info = candidate.info ?: return@filter false
            !isLikelySplitName(candidate.entryName) && info.packageName.isNotBlank()
        }.ifEmpty {
            candidates.filter { it.info != null && it.info.packageName.isNotBlank() }
        }
        if (bases.isEmpty()) return emptyList()

        if (bases.map { it.info!!.packageName }.distinct().size == 1) {
            val chosenBase = bases.firstOrNull { it.entryName.equals("base.apk", ignoreCase = true) }
                ?: bases.maxByOrNull { it.file.length() }
                ?: return emptyList()
            val splits = candidates.filter { it !== chosenBase }
            return listOf(toBundle(chosenBase, splits))
        }

        val byPkg = LinkedHashMap<String, MutableList<ExtractedApkCandidate>>()
        val unassignedSplits = mutableListOf<ExtractedApkCandidate>()
        for (item in candidates) {
            val pkg = item.info?.packageName
            if (!pkg.isNullOrBlank()) {
                byPkg.getOrPut(pkg) { mutableListOf() }.add(item)
            } else {
                unassignedSplits += item
            }
        }
        return byPkg.values.mapNotNull { group ->
            val base = group.firstOrNull { it.entryName.equals("base.apk", ignoreCase = true) }
                ?: group.firstOrNull { !isLikelySplitName(it.entryName) }
                ?: group.maxByOrNull { it.file.length() }
                ?: return@mapNotNull null
            val splits = group.filter { it !== base } +
                if (byPkg.size == 1) unassignedSplits else emptyList()
            toBundle(base, splits)
        }
    }

    private fun toBundle(base: ExtractedApkCandidate, splits: List<ExtractedApkCandidate>): ParsedAppBundle {
        val info = requireNotNull(base.info)
        val pm = context.packageManager
        val appInfo = info.applicationInfo
        appInfo?.sourceDir = base.file.path
        appInfo?.publicSourceDir = base.file.path
        val label = runCatching { appInfo?.loadLabel(pm)?.toString()?.trim() }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: info.packageName
        return ParsedAppBundle(
            packageName = info.packageName,
            displayName = label,
            versionName = info.versionName.orEmpty(),
            versionCode = info.longVersionCode,
            baseFile = base.file,
            splits = splits,
        )
    }

    private fun filterCompatibleAbiSplits(splits: List<ExtractedApkCandidate>): List<ExtractedApkCandidate> {
        if (splits.size <= 1) return splits
        val tagged = splits.map { it to detectAbiTag(it.entryName) }
        val presentAbis = tagged.mapNotNull { it.second }.toSet()
        if (presentAbis.size <= 1) return splits

        val preferredAbi = Build.SUPPORTED_ABIS
            .map { it.lowercase().replace('-', '_') }
            .firstOrNull { it in presentAbis }
            ?: return splits

        return tagged.filter { (_, abiTag) -> abiTag == null || abiTag == preferredAbi }
            .map { it.first }
    }

    private fun detectAbiTag(fileName: String): String? {
        val lower = fileName.lowercase().replace('-', '_')
        return KNOWN_ABI_TAGS.firstOrNull { tag ->
            lower.contains(".$tag.") || lower.contains("_$tag.") || lower.contains("_${tag}_")
        }
    }

    private fun isLikelySplitName(entryName: String): Boolean {
        val lower = entryName.lowercase()
        return lower.startsWith("split_") || lower.startsWith("config.")
    }

    private fun parseArchiveInfo(file: File): PackageInfo? = runCatching {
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

    private suspend fun showToast(message: String) {
        withContext(Dispatchers.Main) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    private data class ExtractedApkCandidate(
        val file: File,
        val entryName: String,
        val info: PackageInfo?,
    )

    private data class ParsedAppBundle(
        val packageName: String,
        val displayName: String,
        val versionName: String,
        val versionCode: Long,
        val baseFile: File,
        val splits: List<ExtractedApkCandidate>,
    )

    private companion object {
        const val BUFFER_SIZE = 128 * 1024
        val KNOWN_ABI_TAGS = listOf("arm64_v8a", "armeabi_v7a", "x86_64", "x86", "armeabi")
    }
}
