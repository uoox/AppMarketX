package top.app.market.data.install

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import top.app.market.data.install.backend.InstallerBackendSelector
import top.app.market.data.install.backend.PackageInstallerAccess
import top.app.market.data.install.backend.root.RootBinderBridge
import top.app.market.data.install.network.ArtifactSourceReader
import top.app.market.data.install.platform.InstallStatusIntentFactory
import top.app.market.data.install.storage.MediaStorePackageStore
import top.app.market.data.platform.debugLog
import top.app.market.domain.model.install.InstallEvent
import top.app.market.domain.model.install.InstallFailureCode
import top.app.market.domain.model.install.InstallOptions
import top.app.market.domain.model.install.InstallRequest
import top.app.market.domain.model.install.InstallSource
import top.app.market.domain.model.installer.InstallerAttributionResolver
import top.app.market.domain.model.installer.InstallerFallbackMode
import top.app.market.domain.model.installer.InstallerFallbackResolver
import top.app.market.domain.model.installer.InstallerFallbackTarget
import top.app.market.domain.model.installer.InstallerMode
import top.app.market.domain.repository.InstallRepository
import top.app.market.domain.repository.InstallerDiscoveryRepository
import top.app.market.domain.repository.InstallerPreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

internal class AndroidInstallRepositoryImpl(
    private val context: Context,
    private val preferences: InstallerPreferencesRepository,
    private val backends: InstallerBackendSelector,
    private val sourceReader: ArtifactSourceReader,
    private val stagingDownloader: PackageStagingDownloader,
    private val packageStore: MediaStorePackageStore,
    private val statusIntentFactory: InstallStatusIntentFactory,
    private val discovery: InstallerDiscoveryRepository,
    private val thirdPartyInstaller: ThirdPartyInstallEngine,
    private val rootBridge: RootBinderBridge,
) : InstallRepository {
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val remoteStageSlots = DynamicPermitPool(InstallerPreferencesRepository.DEFAULT_CONCURRENT_DOWNLOADS)
    private val sessionWriteSlots = DynamicPermitPool(InstallerPreferencesRepository.DEFAULT_CONCURRENT_INSTALLS)

    @SuppressLint("RequestInstallPackagesPolicy")
    override fun install(request: InstallRequest): Flow<InstallEvent> = channelFlow {
        require(request.artifacts.isNotEmpty()) { "Install request has no artifacts" }
        val job = currentCoroutineContext().job
        check(activeJobs.putIfAbsent(request.id, job) == null) { "Install task ${request.id} is already active" }

        var pendingPackage: MediaStorePackageStore.PendingSavedPackage? = null
        var published = false
        var session: PackageInstaller.Session? = null
        // openSession / prepare 可能在 session 句柄拿到之前抛错，回收必须以 id 为准
        var sessionId: Int? = null
        var committed = false
        var access: PackageInstallerAccess? = null
        try {
            val options = request.optionsOverride ?: preferences.installOptions()
            remoteStageSlots.updateLimit(preferences.maxConcurrentDownloads())
            sessionWriteSlots.updateLimit(preferences.maxConcurrentInstalls())
            var mode = preferences.mode()
            if (mode == InstallerMode.THIRD_PARTY) {
                val packageName = preferences.thirdPartyInstallerPackage()
                val isAvailable = packageName.isNotBlank() && runCatching {
                    discovery.listCandidates().any { it.packageName == packageName }
                }.getOrDefault(false)
                if (isAvailable) {
                    if (options.block64To32Downgrade && request.artifacts.all { it.source is InstallSource.Local }) {
                        ensureNot64To32Downgrade(
                            options = options,
                            packageName = request.packageName,
                            abiInspection = AbiInspector.inspectRequest(request, emptyList()),
                        )
                    }
                    thirdPartyInstaller.install(request, packageName).collect { send(it) }
                    return@channelFlow
                }
                preferences.setMode(InstallerMode.STANDARD)
                mode = InstallerMode.STANDARD
            }
            send(InstallEvent.Preparing)
            val hasRemoteArtifacts = request.artifacts.any { it.source !is InstallSource.Local }
            val staged = if (hasRemoteArtifacts) {
                remoteStageSlots.withPermit {
                    stagingDownloader.stage(request) { completed, total ->
                        send(InstallEvent.Progress(completed, total))
                    }
                }
            } else {
                stagingDownloader.stage(request) { completed, total ->
                    send(InstallEvent.Progress(completed, total))
                }
            }

            val abiInspection = AbiInspector.inspectRequest(request, staged)
            ensureNot64To32Downgrade(
                options = options,
                packageName = request.packageName,
                abiInspection = abiInspection,
                clearStagingOnBlock = true,
                requestId = request.id,
            )

            sessionWriteSlots.acquire()
            var sessionSlotHeld = true
            try {
                val resolvedCallerPackage = resolveCallerPackageName(request)
                access = try {
                    backends.get(mode).open(resolvedCallerPackage)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    val failure = error.toInstallFailure()
                    val fallbackMode = preferences.fallbackMode()
                    val fallbackPackage = preferences.fallbackThirdPartyPackage()
                    val candidates = if (fallbackMode == InstallerFallbackMode.THIRD_PARTY && fallbackPackage.isNotBlank()) {
                        runCatching { discovery.listCandidates() }.getOrDefault(emptyList())
                    } else {
                        emptyList()
                    }
                    val target = InstallerFallbackResolver.resolve(
                        primaryMode = mode,
                        failureCode = failure.code,
                        fallbackMode = fallbackMode,
                        fallbackThirdPartyPackage = fallbackPackage,
                        isThirdPartyAvailable = { pkg -> candidates.any { it.packageName == pkg } },
                    ) ?: throw error

                    when (target) {
                        is InstallerFallbackTarget.ThirdParty -> {
                            debugLog("Installer") {
                                "Privileged mode $mode unavailable (${failure.code}), falling back to ${target.packageName}"
                            }
                            sessionSlotHeld = false
                            sessionWriteSlots.release()
                            thirdPartyInstaller.install(
                                request = request,
                                installerPackageName = target.packageName,
                                preStaged = staged,
                                resetModeOnLaunchFailure = false,
                            ).collect { send(it) }
                            return@channelFlow
                        }

                        InstallerFallbackTarget.Standard -> {
                            debugLog("Installer") {
                                "Privileged mode $mode unavailable (${failure.code}), falling back to STANDARD"
                            }
                            mode = InstallerMode.STANDARD
                            backends.get(InstallerMode.STANDARD).open(resolvedCallerPackage)
                        }
                    }
                }
                if (mode == InstallerMode.ROOT && options.disableVerification) {
                    runCatching { rootBridge.disableVerificationForUid(Process.myUid()) }
                }
                pendingPackage = request.takeIf {
                    it.saveToDownloads && it.sourceSavedPackageId == null
                }?.let { packageStore.createPending(it) }

                val abiOverride = if ((mode == InstallerMode.ROOT || mode == InstallerMode.SHIZUKU) && options.smartAbiOverride) {
                    abiInspection.overrideAbi
                } else {
                    null
                }
                val params = createSessionParams(
                    request = request,
                    mode = mode,
                    options = options,
                    userActionNotRequired = shouldRequestUserActionNotRequired(mode),
                    installerPackageName = access.installerPackageName,
                    abiOverride = abiOverride,
                )
                val createdSessionId = access.packageInstaller.createSession(params)
                sessionId = createdSessionId
                session = access.packageInstaller.openSession(createdSessionId).also(access::prepare)

                val total = request.artifacts.map { it.transferSize }
                    .takeIf { sizes -> sizes.all { it > 0L } }
                    ?.sum()
                    ?: -1L
                var completed = 0L
                var lastProgressMarker = -1L
                request.artifacts.forEachIndexed { index, artifact ->
                    session.openWrite(artifact.name, 0L, artifact.size.takeIf { it > 0L } ?: -1L).use { sessionOutput ->
                        val savedOutput = pendingPackage?.openOutput(index)
                        savedOutput.use { savedOutput ->
                            val outputs = buildList {
                                add(sessionOutput)
                                savedOutput?.let(::add)
                            }
                            sourceReader.copyTo(artifact, staged[index], outputs) { count ->
                                completed += count
                                val marker = progressMarker(completed, total)
                                if (marker != lastProgressMarker) {
                                    lastProgressMarker = marker
                                    send(InstallEvent.Progress(completed, total))
                                }
                            }
                            savedOutput?.flush()
                            session.fsync(sessionOutput)
                        }
                    }
                }

                val savedPackage = pendingPackage?.publish()
                published = savedPackage != null
                send(InstallEvent.SessionReady(createdSessionId, savedPackage?.id, mode))
                session.commit(
                    statusIntentFactory.create(request.id, createdSessionId, request.packageName, request.displayName)
                )
                committed = true
                stagingDownloader.clear(request.id)
                send(InstallEvent.Committed(createdSessionId, savedPackage?.id))
            } finally {
                if (sessionSlotHeld) {
                    sessionWriteSlots.release()
                }
            }
        } finally {
            withContext(NonCancellable) {
                runCatching { session?.close() }
                if (!committed) {
                    sessionId?.let { id -> runCatching { access?.packageInstaller?.abandonSession(id) } }
                }
                if (!published) runCatching { pendingPackage?.rollback() }
                runCatching { access?.close() }
                activeJobs.remove(request.id, job)
            }
        }
    }.catch { error ->
        if (error is CancellationException) throw error
        val failure = error.toInstallFailure()
        emit(InstallEvent.Failed(failure.code, failure.message ?: "Installation failed"))
    }.flowOn(Dispatchers.IO)

    override suspend fun cancel(id: String) {
        activeJobs[id]?.cancel()
    }

    override suspend fun reclaimSessions(retainedSessionIds: Set<Int>) = withContext(Dispatchers.IO) {
        val sessions = runCatching { context.packageManager.packageInstaller.mySessions }.getOrNull() ?: return@withContext
        sessions.asSequence()
            .map { it.sessionId }
            .filter { it !in retainedSessionIds }
            .forEach { id ->
                runCatching { context.packageManager.packageInstaller.abandonSession(id) }
                    .onSuccess { debugLog("Installer") { "Abandoned orphaned session $id" } }
            }
    }

    private suspend fun ensureNot64To32Downgrade(
        options: InstallOptions,
        packageName: String,
        abiInspection: AbiInspection,
        clearStagingOnBlock: Boolean = false,
        requestId: String = "",
    ) {
        if (!options.block64To32Downgrade) return
        val supported64 = Build.SUPPORTED_64_BIT_ABIS.toSet()
        val installedAbi = resolveInstalledPrimaryAbi(packageName)
        if (AbiInspector.is32BitDowngrade(supported64, installedAbi, abiInspection.abis)) {
            if (clearStagingOnBlock && requestId.isNotEmpty()) {
                stagingDownloader.clear(requestId)
            }
            throw InstallPipelineException(
                InstallFailureCode.INTEGRITY,
                "已开启「不将 64 位的应用更新到 32 位」：当前已安装 64 位版本，新包仅含 ${abiInspection.summary} 原生库",
            )
        }
    }

    private fun resolveInstalledPrimaryAbi(packageName: String): String? {
        val primary64 = Build.SUPPORTED_64_BIT_ABIS.firstOrNull() ?: return null
        val appInfo = runCatching {
            context.packageManager.getApplicationInfo(packageName, 0)
        }.getOrNull() ?: return null
        val (abi, bits) = AbiInspector.resolveInstalledAbi(appInfo)
        if (abi.isNotEmpty()) return abi
        return if (bits == 64) primary64 else null
    }

    private fun progressMarker(completed: Long, total: Long): Long =
        if (total > 0L) (completed.coerceAtMost(total) * 100L) / total
        else completed / PROGRESS_STEP_BYTES

    private suspend fun resolveCallerPackageName(request: InstallRequest): String {
        val attributionMode = preferences.attributionMode()
        val customPackage = preferences.attributionCustomPackage()
        return InstallerAttributionResolver.resolve(
            mode = attributionMode,
            marketSource = request.marketSource,
            customPackage = customPackage,
            fallbackPackageName = context.packageName,
        )
    }

    private suspend fun shouldRequestUserActionNotRequired(mode: InstallerMode): Boolean {
        if (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            mode != InstallerMode.STANDARD ||
            !preferences.userActionNotRequiredConfigurable()
        ) {
            return false
        }
        return preferences.userActionNotRequiredEnabled()
    }

    private fun createSessionParams(
        request: InstallRequest,
        mode: InstallerMode,
        options: InstallOptions,
        userActionNotRequired: Boolean,
        installerPackageName: String,
        abiOverride: String?,
    ): PackageInstaller.SessionParams =
        PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(request.packageName)
            request.artifacts.map { it.size }
                .takeIf { sizes -> sizes.isNotEmpty() && sizes.all { it > 0L } }
                ?.sum()
                ?.let(::setSize)
            setInstallReason(PackageManager.INSTALL_REASON_USER)
            request.artifacts.firstNotNullOfOrNull { artifact ->
                when (val source = artifact.source) {
                    is InstallSource.Remote -> source.url
                    is InstallSource.Delta -> source.patch.url
                    is InstallSource.Local -> null
                }
            }?.let { setOriginatingUri(Uri.parse(it)) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (userActionNotRequired) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                setInstallScenario(PackageManager.INSTALL_SCENARIO_FAST)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val isLocalOnly = request.artifacts.all { it.source is InstallSource.Local }
                setPackageSource(
                    if (isLocalOnly) PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE
                    else PackageInstaller.PACKAGE_SOURCE_STORE
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                setInstallerPackageName(installerPackageName)
            }
            val privileged = mode == InstallerMode.ROOT || mode == InstallerMode.SHIZUKU
            runCatching { applyInstallFlags(privileged = privileged, options = options) }
            if (!abiOverride.isNullOrBlank()) {
                runCatching { applyAbiOverride(abiOverride) }
            }
        }

    private companion object {
        const val PROGRESS_STEP_BYTES = 1024L * 1024L
    }
}

@SuppressLint("DiscouragedPrivateApi")
private fun PackageInstaller.SessionParams.applyInstallFlags(
    privileged: Boolean,
    options: InstallOptions,
) {
    val installFlagsField = PackageInstaller.SessionParams::class.java
        .getDeclaredField("installFlags")
        .apply { isAccessible = true }
    var flags = installFlagsField.getInt(this) or INSTALL_REPLACE_EXISTING
    if (privileged) {
        if (options.allowTestOnly) flags = flags or INSTALL_ALLOW_TEST
        if (options.installAllUsers) flags = flags or INSTALL_ALL_USERS
        if (options.allowDowngrade) flags = flags or INSTALL_REQUEST_DOWNGRADE or INSTALL_ALLOW_DOWNGRADE
        if (options.grantAllPermissions) flags = flags or INSTALL_GRANT_ALL_REQUESTED_PERMISSIONS
        if (options.dontKillApp) flags = flags or INSTALL_DONT_KILL_APP
        if (options.disableVerification) flags = flags or INSTALL_DISABLE_VERIFICATION
        if (options.bypassLowTargetSdk && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            flags = flags or INSTALL_BYPASS_LOW_TARGET_SDK_BLOCK
        }
    }
    installFlagsField.setInt(this, flags)
}

@SuppressLint("DiscouragedPrivateApi")
private fun PackageInstaller.SessionParams.applyAbiOverride(abi: String) {
    val field = PackageInstaller.SessionParams::class.java
        .getDeclaredField("abiOverride")
        .apply { isAccessible = true }
    field.set(this, abi)
}

private const val INSTALL_REPLACE_EXISTING = 0x00000002
private const val INSTALL_ALLOW_TEST = 0x00000004
private const val INSTALL_ALL_USERS = 0x00000040
private const val INSTALL_REQUEST_DOWNGRADE = 0x00000080
private const val INSTALL_GRANT_ALL_REQUESTED_PERMISSIONS = 0x00000100
private const val INSTALL_DONT_KILL_APP = 0x00001000
private const val INSTALL_DISABLE_VERIFICATION = 0x00080000
private const val INSTALL_ALLOW_DOWNGRADE = 0x00100000
private const val INSTALL_BYPASS_LOW_TARGET_SDK_BLOCK = 0x01000000
