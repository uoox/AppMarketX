package top.app.market.install

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageInstaller
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import top.app.market.data.install.platform.ExternalPackageHandler
import top.app.market.data.install.platform.OpenedExternalSource
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class ExternalInstallActivity : Activity(), KoinComponent {
    private val handler: ExternalPackageHandler by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }

        try {
            dispatchIncomingIntent(intent)
        } finally {
            finish()
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                @Suppress("DEPRECATION")
                overridePendingTransition(0, 0)
            }
        }
    }

    private fun dispatchIncomingIntent(incoming: Intent?) {
        if (incoming == null) return
        if (incoming.action == ACTION_CONFIRM_INSTALL) {
            val sessionId = incoming.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
            if (sessionId >= 0) {
                handler.approveConfirmSession(sessionId)
            }
            return
        }

        val uris = collectUris(incoming)
        if (uris.isEmpty()) return

        val opened = mutableListOf<OpenedExternalSource>()
        for (uri in uris) {
            val pfd = runCatching { contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
            if (pfd != null) {
                opened += OpenedExternalSource(
                    descriptor = pfd,
                    nameHint = queryDisplayName(uri) ?: uri.lastPathSegment,
                )
            }
        }
        if (opened.isEmpty()) {
            Toast.makeText(this, "无法读取安装包文件", Toast.LENGTH_SHORT).show()
            return
        }
        handler.submitSources(opened)
    }

    private fun collectUris(incoming: Intent): List<Uri> {
        val result = LinkedHashSet<Uri>()
        incoming.data?.let(result::add)

        when (incoming.action) {
            Intent.ACTION_SEND -> {
                val stream = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    incoming.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    incoming.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                stream?.let(result::add)
            }

            Intent.ACTION_SEND_MULTIPLE -> {
                val streams = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    incoming.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    incoming.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                streams?.forEach(result::add)
            }
        }

        val clip = incoming.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i)?.uri?.let(result::add)
            }
        }
        return result.toList()
    }

    private fun queryDisplayName(uri: Uri): String? {
        if (uri.scheme != "content") return uri.lastPathSegment
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor: Cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }

    private companion object {
        const val ACTION_CONFIRM_INSTALL = "android.content.pm.action.CONFIRM_INSTALL"
    }
}
