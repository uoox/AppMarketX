package top.app.market.data.install.platform

import android.content.IntentSender
import android.os.ParcelFileDescriptor
import top.app.market.domain.model.install.InstallOptions

interface InstallTaskLauncher {
    fun start(taskId: String)
}

interface SavedPackageInstallLauncher {
    suspend fun installSavedPackage(savedPackageId: String)
}

data class ExternalStagedArtifact(
    val sessionName: String,
    val uri: String,
    val size: Long,
)

interface ExternalPackageInstallLauncher {
    suspend fun enqueueExternalPackage(
        taskId: String,
        packageName: String,
        displayName: String,
        versionName: String,
        versionCode: Long,
        artifacts: List<ExternalStagedArtifact>,
        optionsOverride: InstallOptions? = null,
        sourceDeleteUri: String? = null,
        sourceDeletePath: String? = null,
        sourceDeleteName: String? = null,
        sourceDeleteSize: Long = -1L,
        stagedObbFiles: List<String> = emptyList(),
    )
}

data class OpenedExternalSource(
    val descriptor: ParcelFileDescriptor?,
    val nameHint: String?,
    val sourceUri: String? = null,
    val privilegedPath: String? = null,
    val sizeHint: Long = -1L,
)

data class InspectedExternalApp(
    val packageName: String,
    val displayName: String,
    val versionName: String,
    val versionCode: Long,
    val installedVersionName: String?,
    val installedVersionCode: Long?,
    val totalSizeBytes: Long,
    val splitCount: Int,
    val minSdk: Int,
    val targetSdk: Int,
    val abiSummary: String,
    val abiOverride: String?,
    val signatureSha256: String?,
    val installedSignatureSha256: String?,
    val signatureMatches: Boolean?,
    val iconPath: String?,
    val obbCount: Int = 0,
    val obbSizeBytes: Long = 0L,
    val installedAbiBits: Int = 0,
    val packageAbiBits: Int = 0,
) {
    val isInstalled: Boolean get() = installedVersionCode != null
    val isDowngrade: Boolean get() = installedVersionCode != null && versionCode > 0L && versionCode < installedVersionCode
    val isReinstall: Boolean get() = installedVersionCode != null && versionCode > 0L && versionCode == installedVersionCode
    val hasSignatureMismatch: Boolean get() = signatureMatches == false
    val is64To32Downgrade: Boolean get() = installedAbiBits == 64 && packageAbiBits == 32
}

data class InspectedExternalBatch(
    val batchId: String,
    val apps: List<InspectedExternalApp>,
) {
    val hasRisk: Boolean get() = apps.any { it.hasSignatureMismatch || it.isDowngrade || it.is64To32Downgrade }
}

interface ExternalPackageHandler {
    fun submitSources(sources: List<OpenedExternalSource>, deleteSourcesAfterInstall: Boolean = false)
    suspend fun inspectSources(sources: List<OpenedExternalSource>): Result<InspectedExternalBatch>
    suspend fun commitBatch(
        batchId: String,
        selectedPackageNames: Set<String>,
        options: InstallOptions?,
        uninstallMismatched: Boolean = false,
        deleteSourcesAfterInstall: Boolean = false,
        silentToast: Boolean = true,
    ): Int
    fun discardBatch(batchId: String)
    fun approveConfirmSession(sessionId: Int)
}

interface InstallStatusIntentFactory {
    fun create(taskId: String, sessionId: Int, packageName: String, displayName: String): IntentSender
}

interface ExternalInstallerLauncher {
    fun launch(packageName: String, artifactUris: List<String>)
}

interface InstallTaskProcessor {
    suspend fun process(taskId: String)
    suspend fun onUnhandledFailure(taskId: String, error: Throwable)
    fun cancelTask(taskId: String)
}

interface InstallResultHandler {
    suspend fun onPendingUserAction(taskId: String)
    suspend fun onResult(taskId: String, status: Int, message: String?)
    suspend fun onPackageChanged(packageName: String)
}
