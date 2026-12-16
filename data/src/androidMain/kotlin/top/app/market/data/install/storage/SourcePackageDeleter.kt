package top.app.market.data.install.storage

import android.content.ContentUris
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.app.market.data.install.backend.PrivilegedShellRunner
import java.io.File

internal data class SourceDeleteTarget(
    val uri: String? = null,
    val path: String? = null,
    val displayName: String? = null,
    val size: Long = -1L,
)

internal class SourcePackageDeleter(
    private val context: Context,
    private val shell: PrivilegedShellRunner,
) {
    fun captureTarget(uri: Uri?, nameHint: String?, sizeHint: Long = -1L): SourceDeleteTarget {
        if (uri == null) return SourceDeleteTarget(displayName = nameHint, size = sizeHint)
        var displayName = nameHint
        var size = sizeHint
        var resolvedPath: String? = null

        when (uri.scheme) {
            "file" -> {
                resolvedPath = uri.path
                val f = resolvedPath?.let(::File)
                if (displayName.isNullOrBlank()) displayName = f?.name
                if (size <= 0L && f?.isFile == true) size = f.length()
            }

            "content" -> {
                runCatching {
                    val cols = buildList {
                        add(OpenableColumns.DISPLAY_NAME)
                        add(OpenableColumns.SIZE)
                        add("_data")
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            add(MediaStore.MediaColumns.RELATIVE_PATH)
                        }
                    }.toTypedArray()
                    context.contentResolver.query(uri, cols, null, null, null)?.use { c ->
                        if (c.moveToFirst()) {
                            val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                            val dataIdx = c.getColumnIndex("_data")
                            val relIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                            } else -1
                            if (nameIdx >= 0 && displayName.isNullOrBlank()) displayName = c.getString(nameIdx)
                            if (sizeIdx >= 0 && size <= 0L) size = c.getLong(sizeIdx)
                            if (dataIdx >= 0) {
                                resolvedPath = c.getString(dataIdx)?.takeIf { it.isNotBlank() }
                            }
                            if (resolvedPath == null && relIdx >= 0 && !displayName.isNullOrBlank()) {
                                val rel = c.getString(relIdx)?.trim('/')
                                if (!rel.isNullOrBlank()) {
                                    resolvedPath = "/storage/emulated/0/$rel/$displayName"
                                }
                            }
                        }
                    }
                }
                if (resolvedPath == null) {
                    resolvedPath = resolveDocumentPath(uri)
                }
                if (resolvedPath == null && !displayName.isNullOrBlank()) {
                    val auth = uri.authority.orEmpty().lowercase()
                    val uriPath = uri.path.orEmpty().lowercase()
                    if ("fileprovider" in auth && ("/download/" in uriPath || "/downloads/" in uriPath)) {
                        resolvedPath = "/storage/emulated/0/Download/$displayName"
                    }
                }
            }
        }
        return SourceDeleteTarget(
            uri = uri.toString(),
            path = normalizeStoragePath(resolvedPath),
            displayName = displayName,
            size = size,
        )
    }

    suspend fun deleteTarget(target: SourceDeleteTarget): Boolean = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val parsed = target.uri?.let { runCatching { Uri.parse(it) }.getOrNull() }

        if (parsed != null && parsed.scheme == "content") {
            val docDeleted = runCatching {
                DocumentsContract.isDocumentUri(context, parsed) && DocumentsContract.deleteDocument(resolver, parsed)
            }.getOrDefault(false)
            if (docDeleted) return@withContext true

            val crDeleted = runCatching { resolver.delete(parsed, null, null) > 0 }.getOrDefault(false)
            if (crDeleted) return@withContext true
        }

        val path = normalizeStoragePath(target.path)
        if (path != null && PrivilegedShellRunner.isSafeUserStoragePath(path) && PrivilegedShellRunner.hasPackageExtension(path)) {
            val file = File(path)
            if (file.isFile && runCatching { file.delete() }.getOrDefault(false)) {
                notifyMediaRemoved(path)
                return@withContext true
            }
            if (shell.deleteSafeUserFile(path)) {
                notifyMediaRemoved(path)
                return@withContext true
            }
        }

        val name = target.displayName
        if (!name.isNullOrBlank() && target.size > 0L &&
            PrivilegedShellRunner.isSafeFileName(name) &&
            PrivilegedShellRunner.hasPackageExtension(name)
        ) {
            if (deleteViaMediaStore(name, target.size)) return@withContext true
            val found = findExactMatchViaShell(name, target.size)
            if (found != null && shell.deleteSafeUserFile(found)) {
                notifyMediaRemoved(found)
                return@withContext true
            }
        }
        false
    }

    private fun deleteViaMediaStore(displayName: String, size: Long): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return runCatching {
            val count = context.contentResolver.delete(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                "${MediaStore.Downloads.DISPLAY_NAME} = ? AND ${MediaStore.Downloads.SIZE} = ?",
                arrayOf(displayName, size.toString()),
            )
            count > 0
        }.getOrDefault(false)
    }

    private suspend fun findExactMatchViaShell(displayName: String, size: Long): String? {
        val roots = FALLBACK_SEARCH_ROOTS.joinToString(" ") { PrivilegedShellRunner.shellQuote(it) }
        val cmd = "for d in $roots; do [ -d \"\$d\" ] && find \"\$d\" -maxdepth 3 -type f -name ${PrivilegedShellRunner.shellQuote(displayName)} -exec stat -c '%s|%n' {} + 2>/dev/null; done"
        val (code, out) = shell.runOptional(cmd) ?: return null
        if (code != 0 && out.isBlank()) return null
        for (line in out.lineSequence()) {
            val sep = line.indexOf('|')
            if (sep <= 0) continue
            val fSize = line.substring(0, sep).trim().toLongOrNull() ?: continue
            val fPath = normalizeStoragePath(line.substring(sep + 1).trim()) ?: continue
            if (fSize == size && PrivilegedShellRunner.isSafeUserStoragePath(fPath)) {
                return fPath
            }
        }
        return null
    }

    private fun resolveDocumentPath(uri: Uri): String? = runCatching {
        if (!DocumentsContract.isDocumentUri(context, uri)) return null
        val docId = DocumentsContract.getDocumentId(uri)
        when (uri.authority) {
            "com.android.externalstorage.documents" -> {
                val parts = docId.split(':', limit = 2)
                if (parts.size == 2 && parts[0].equals("primary", ignoreCase = true)) {
                    "/storage/emulated/0/${parts[1]}"
                } else null
            }

            "com.android.providers.downloads.documents" -> {
                if (docId.startsWith("raw:")) return docId.removePrefix("raw:")
                val id = docId.removePrefix("msf:").toLongOrNull() ?: return null
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val dlUri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id)
                    context.contentResolver.query(
                        dlUri,
                        arrayOf("_data", MediaStore.Downloads.RELATIVE_PATH, MediaStore.Downloads.DISPLAY_NAME),
                        null,
                        null,
                        null,
                    )?.use { c ->
                        if (c.moveToFirst()) {
                            c.getString(0)?.takeIf { it.isNotBlank() }?.let { return it }
                            val rel = c.getString(1)?.trim('/')
                            val name = c.getString(2)
                            if (!rel.isNullOrBlank() && !name.isNullOrBlank()) {
                                return "/storage/emulated/0/$rel/$name"
                            }
                        }
                    }
                }
                null
            }

            else -> null
        }
    }.getOrNull()

    private fun notifyMediaRemoved(path: String) {
        runCatching { MediaScannerConnection.scanFile(context, arrayOf(path), null, null) }
    }

    companion object {
        fun normalizeStoragePath(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            val trimmed = raw.trim()
            return when {
                trimmed.startsWith("/sdcard/") -> "/storage/emulated/0/${trimmed.removePrefix("/sdcard/")}"
                trimmed.startsWith("/data/media/0/") -> "/storage/emulated/0/${trimmed.removePrefix("/data/media/0/")}"
                else -> trimmed
            }
        }

        private val FALLBACK_SEARCH_ROOTS = listOf(
            "/storage/emulated/0/Download",
            "/storage/emulated/0/Documents",
            "/storage/emulated/0/Android/data/com.tencent.mm/MicroMsg/Download",
            "/storage/emulated/0/Android/data/com.tencent.mobileqq/Tencent/QQfile_recv",
            "/storage/emulated/0/Android/data/org.telegram.messenger/files/Telegram",
        )
    }
}
