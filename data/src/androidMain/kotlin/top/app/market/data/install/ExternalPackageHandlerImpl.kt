package top.app.market.data.install

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.widget.Toast
import top.app.market.data.install.backend.root.RootBinderBridge
import top.app.market.data.install.platform.ExternalPackageHandler
import top.app.market.data.install.platform.ExternalPackageInstallLauncher
import top.app.market.data.install.platform.ExternalStagedArtifact
import top.app.market.data.install.platform.InspectedExternalApp
import top.app.market.data.install.platform.InspectedExternalBatch
import top.app.market.data.install.platform.OpenedExternalSource
import top.app.market.data.install.storage.ArtifactStagingStore
import top.app.market.domain.model.install.InstallOptions
import top.app.market.domain.repository.InstallerPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile

internal class ExternalPackageHandlerImpl(
    private val context: Context,
    private val staging: ArtifactStagingStore,
    private val launcher: ExternalPackageInstallLauncher,
    private val rootBridge: RootBinderBridge,
    private val preferences: InstallerPreferencesRepository,
) : ExternalPackageHandler {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pendingBatches = ConcurrentHashMap<String, StagedExternalBatch>()

    init {
        scope.launch { sweepStaleImports() }
    }

    override fun submitSources(sources: List<OpenedExternalSource>) {
        if (sources.isEmpty()) return
        scope.launch {
            val workRoot = newWorkRoot()
            try {
                val grouped = extractAndGroup(sources, workRoot, withSignatures = false)
                if (grouped.isEmpty()) {
                    showToast("未识别到有效的 APK 安装包")
                    return@launch
                }
                enqueueBundles(
                    bundles = grouped,
                    options = null,
                    mismatchedPackages = emptySet(),
                    uninstallMismatched = false,
                    silentToast = true,
                )
            } catch (error: Throwable) {
                showToast("解析安装包失败：${error.message ?: "未知错误"}")
            } finally {
                sources.forEach { runCatching { it.descriptor.close() } }
                runCatching { workRoot.deleteRecursively() }
            }
        }
    }

    override suspend fun inspectSources(sources: List<OpenedExternalSource>): Result<InspectedExternalBatch> =
        withContext(Dispatchers.IO) {
            if (sources.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("未选择安装包文件"))
            }
            val workRoot = newWorkRoot()
            var committedToMap = false
            try {
                val grouped = extractAndGroup(sources, workRoot, withSignatures = true)
                if (grouped.isEmpty()) {
                    return@withContext Result.failure(IllegalArgumentException("未识别到有效的 APK 安装包"))
                }
                val batchId = UUID.randomUUID().toString()
                val inspected = grouped.mapIndexed { idx, bundle ->
                    buildInspectedApp(bundle, workRoot, idx)
                }
                pendingBatches[batchId] = StagedExternalBatch(
                    workRoot = workRoot,
                    bundles = grouped,
                    inspected = inspected,
                )
                committedToMap = true
                Result.success(InspectedExternalBatch(batchId = batchId, apps = inspected))
            } catch (error: Throwable) {
                Result.failure(error)
            } finally {
                sources.forEach { runCatching { it.descriptor.close() } }
                if (!committedToMap) {
                    runCatching { workRoot.deleteRecursively() }
                }
            }
        }

    override suspend fun commitBatch(
        batchId: String,
        selectedPackageNames: Set<String>,
        options: InstallOptions?,
        uninstallMismatched: Boolean,
        silentToast: Boolean,
    ): Int = withContext(Dispatchers.IO) {
        val batch = pendingBatches.remove(batchId) ?: return@withContext 0
        try {
            val selected = batch.bundles.filter { it.packageName in selectedPackageNames }
            if (selected.isEmpty()) return@withContext 0
            val mismatched = batch.inspected
                .filter { it.hasSignatureMismatch }
                .mapTo(mutableSetOf()) { it.packageName }
            enqueueBundles(
                bundles = selected,
                options = options,
                mismatchedPackages = mismatched,
                uninstallMismatched = uninstallMismatched,
                silentToast = silentToast,
            )
        } finally {
            runCatching { batch.workRoot.deleteRecursively() }
        }
    }

    override fun discardBatch(batchId: String) {
        val batch = pendingBatches.remove(batchId) ?: return
        scope.launch { runCatching { batch.workRoot.deleteRecursively() } }
    }

    override fun approveConfirmSession(sessionId: Int) {
        if (sessionId < 0) return
        scope.launch {
            val autoApprove = runCatching { preferences.autoApproveConfirmSessions() }.getOrDefault(true)
            if (!autoApprove) return@launch
            runCatching {
                rootBridge.approveSession(sessionId, granted = true)
            }.onFailure { error ->
                showToast("自动授权安装会话失败：${error.message ?: sessionId}")
            }
        }
    }

    private fun newWorkRoot(): File =
        File(context.cacheDir, "$IMPORT_DIR_PREFIX${UUID.randomUUID()}").apply { mkdirs() }

    private fun sweepStaleImports() {
        val cutoff = System.currentTimeMillis() - STALE_IMPORT_AGE_MS
        val activeRoots = pendingBatches.values.mapTo(mutableSetOf()) { it.workRoot.name }
        context.cacheDir.listFiles()?.forEach { entry ->
            if (entry.isDirectory && entry.name.startsWith(IMPORT_DIR_PREFIX) && entry.name !in activeRoots) {
                if (entry.lastModified() < cutoff) {
                    runCatching { entry.deleteRecursively() }
                }
            }
        }
    }

    private fun extractAndGroup(
        sources: List<OpenedExternalSource>,
        workRoot: File,
        withSignatures: Boolean,
    ): List<ParsedAppBundle> {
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
        if (extractedApks.isEmpty()) return emptyList()
        return groupByApp(extractedApks, withSignatures)
    }

    private suspend fun enqueueBundles(
        bundles: List<ParsedAppBundle>,
        options: InstallOptions?,
        mismatchedPackages: Set<String>,
        uninstallMismatched: Boolean,
        silentToast: Boolean,
    ): Int {
        val launchedNames = mutableListOf<String>()
        for (bundle in bundles) {
            if (uninstallMismatched && bundle.packageName in mismatchedPackages) {
                val uninstalled = runCatching {
                    rootBridge.uninstallPackage(bundle.packageName, keepData = false)
                }
                if (uninstalled.isFailure) {
                    showToast("卸载旧版失败：${uninstalled.exceptionOrNull()?.message ?: bundle.displayName}")
                    continue
                }
            }
            val taskId = UUID.randomUUID().toString()
            try {
                val allParts = buildList {
                    add("base.apk" to bundle.baseFile)
                    bundle.selectedSplits.forEachIndexed { splitIdx, split ->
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
                    optionsOverride = options,
                )
                launchedNames += bundle.displayName
            } catch (error: Throwable) {
                staging.clear(taskId)
                showToast("安装失败：${error.message ?: bundle.displayName}")
            }
        }
        if (launchedNames.size == 1) {
            showToast(if (silentToast) "后台静默安装：${launchedNames.first()}" else "已开始安装：${launchedNames.first()}")
        } else if (launchedNames.size > 1) {
            showToast(if (silentToast) "已并发启动 ${launchedNames.size} 个静默安装任务" else "已并发启动 ${launchedNames.size} 个安装任务")
        }
        return launchedNames.size
    }

    private fun buildInspectedApp(bundle: ParsedAppBundle, workRoot: File, index: Int): InspectedExternalApp {
        val pm = context.packageManager
        val installedInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    bundle.packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(bundle.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            }
        }.getOrNull()

        val apkDigests = extractSigningDigests(bundle.archiveInfo)
        val installedDigests = installedInfo?.let(::extractSigningDigests).orEmpty()
        val signatureMatches = when {
            installedInfo == null -> null
            apkDigests.isEmpty() || installedDigests.isEmpty() -> null
            else -> apkDigests.any { it in installedDigests }
        }

        val allFiles = buildList {
            add(bundle.baseFile)
            bundle.selectedSplits.forEach { add(it.file) }
        }
        val totalSize = allFiles.sumOf { it.length().coerceAtLeast(0L) }
        val abiInspection = AbiInspector.inspect(allFiles)
        val appInfo = bundle.archiveInfo.applicationInfo
        val iconPath = saveArchiveIcon(appInfo, workRoot, index)

        return InspectedExternalApp(
            packageName = bundle.packageName,
            displayName = bundle.displayName,
            versionName = bundle.versionName,
            versionCode = bundle.versionCode,
            installedVersionName = installedInfo?.versionName,
            installedVersionCode = installedInfo?.longVersionCode,
            totalSizeBytes = totalSize,
            splitCount = bundle.selectedSplits.size,
            minSdk = appInfo?.minSdkVersion ?: 0,
            targetSdk = appInfo?.targetSdkVersion ?: 0,
            abiSummary = abiInspection.summary,
            abiOverride = abiInspection.overrideAbi,
            signatureSha256 = apkDigests.firstOrNull(),
            installedSignatureSha256 = installedDigests.firstOrNull(),
            signatureMatches = signatureMatches,
            iconPath = iconPath,
        )
    }

    private fun extractSigningDigests(info: PackageInfo): Set<String> {
        val signingInfo = info.signingInfo ?: return emptySet()
        val signers = if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners
        } else {
            signingInfo.signingCertificateHistory
        } ?: return emptySet()
        val md = MessageDigest.getInstance("SHA-256")
        return signers.mapTo(LinkedHashSet()) { sig ->
            val digest = md.digest(sig.toByteArray())
            digest.joinToString(":") { "%02X".format(it) }
        }
    }

    private fun saveArchiveIcon(
        appInfo: android.content.pm.ApplicationInfo?,
        workRoot: File,
        index: Int,
    ): String? {
        if (appInfo == null) return null
        return runCatching {
            val drawable = appInfo.loadIcon(context.packageManager) ?: return null
            val bitmap = if (drawable is BitmapDrawable && drawable.bitmap != null &&
                drawable.bitmap.width <= 128 && drawable.bitmap.height <= 128
            ) {
                drawable.bitmap
            } else {
                val bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                drawable.setBounds(0, 0, canvas.width, canvas.height)
                drawable.draw(canvas)
                bmp
            }
            val file = File(workRoot, "icon_$index.png")
            FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 90, out) }
            file.absolutePath
        }.getOrNull()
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

    private fun groupByApp(
        candidates: List<ExtractedApkCandidate>,
        withSignatures: Boolean,
    ): List<ParsedAppBundle> {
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
            return listOf(toBundle(chosenBase, splits, withSignatures))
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
            toBundle(base, splits, withSignatures)
        }
    }

    private fun toBundle(
        base: ExtractedApkCandidate,
        splits: List<ExtractedApkCandidate>,
        withSignatures: Boolean,
    ): ParsedAppBundle {
        val info = if (withSignatures) {
            parseArchiveInfo(base.file, PackageManager.GET_SIGNING_CERTIFICATES) ?: requireNotNull(base.info)
        } else {
            requireNotNull(base.info)
        }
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
            selectedSplits = filterCompatibleAbiSplits(splits),
            archiveInfo = info,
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
        return ABI_TAG_REGEX.find(lower)?.groupValues?.getOrNull(1)
    }

    private fun isLikelySplitName(entryName: String): Boolean {
        val lower = entryName.lowercase()
        return lower.startsWith("split_") || lower.startsWith("config.")
    }

    private fun parseArchiveInfo(file: File, flags: Int = 0): PackageInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageArchiveInfo(
                file.path,
                PackageManager.PackageInfoFlags.of(flags.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageArchiveInfo(file.path, flags)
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
        val selectedSplits: List<ExtractedApkCandidate>,
        val archiveInfo: PackageInfo,
    )

    private data class StagedExternalBatch(
        val workRoot: File,
        val bundles: List<ParsedAppBundle>,
        val inspected: List<InspectedExternalApp>,
    )

    private companion object {
        const val BUFFER_SIZE = 128 * 1024
        const val IMPORT_DIR_PREFIX = "ext_import_"
        const val STALE_IMPORT_AGE_MS = 15 * 60 * 1000L
        val ABI_TAG_REGEX = Regex("(?:^|[._-])(arm64_v8a|armeabi_v7a|x86_64|x86|armeabi)(?:$|[._-])")
    }
}
