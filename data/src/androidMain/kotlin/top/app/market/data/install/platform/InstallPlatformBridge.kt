package top.app.market.data.install.platform

import android.content.IntentSender
import android.os.ParcelFileDescriptor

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
    )
}

data class OpenedExternalSource(
    val descriptor: ParcelFileDescriptor,
    val nameHint: String?,
)

interface ExternalPackageHandler {
    fun submitSources(sources: List<OpenedExternalSource>)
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
