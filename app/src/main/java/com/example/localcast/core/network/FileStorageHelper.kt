package com.example.localcast.core.network

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.example.localcast.core.model.FileCategory
import com.example.localcast.core.model.PendingAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Locale

object FileStorageHelper {

    fun sanitizeFileName(raw: String): String {
        val stripped = raw
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace(Regex("[\\r\\n\\t:*?\"<>|]"), "_")
            .trim()
        return stripped.ifBlank { "archivo_${System.currentTimeMillis()}" }.take(180)
    }

    fun isApkFile(fileName: String, mimeType: String?): Boolean {
        return fileName.endsWith(".apk", ignoreCase = true) ||
            mimeType.equals("application/vnd.android.package-archive", ignoreCase = true)
    }

    suspend fun inspectUri(context: Context, uri: Uri): PendingAttachment? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var displayName: String? = null
        var fileSize = -1L

        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                            displayName = cursor.getString(nameIdx)
                        }
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            fileSize = cursor.getLong(sizeIdx)
                        }
                    }
                }
        }

        val mime = resolver.getType(uri)
            ?: MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(displayName?.substringAfterLast('.', "")?.lowercase(Locale.ROOT))
            ?: "application/octet-stream"

        val safeName = sanitizeFileName(displayName ?: uri.lastPathSegment ?: "archivo")
        val resolvedSize = if (fileSize >= 0L) fileSize else 0L

        PendingAttachment(
            uriString = uri.toString(),
            fileName = safeName,
            fileSize = resolvedSize,
            mimeType = mime,
            category = FileCategory.detect(safeName, mime),
        )
    }

    suspend fun computeSha256(contentResolver: ContentResolver, uri: Uri): String = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        contentResolver.openInputStream(uri)?.use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        } ?: return@withContext ""
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun getDefaultReceiveDir(context: Context): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        val dir = File(base, "LocalCast")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    data class OutputTarget(
        val uri: Uri,
        val displayPath: String,
        val openStream: () -> OutputStream,
        val deletePartial: () -> Unit,
    )

    fun createOutputTarget(
        context: Context,
        treeUriString: String?,
        rawFileName: String,
        mimeType: String,
    ): OutputTarget {
        val safeName = sanitizeFileName(rawFileName)

        // Try user-selected SAF destination tree first
        if (!treeUriString.isNullOrBlank()) {
            val treeUri = runCatching { Uri.parse(treeUriString) }.getOrNull()
            if (treeUri != null) {
                val created = runCatching {
                    val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
                    val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
                    val createdUri = DocumentsContract.createDocument(
                        context.contentResolver,
                        parentDocUri,
                        mimeType.ifBlank { "application/octet-stream" },
                        safeName,
                    )
                    createdUri?.let { docUri ->
                        OutputTarget(
                            uri = docUri,
                            displayPath = safeName,
                            openStream = {
                                context.contentResolver.openOutputStream(docUri, "w")
                                    ?: error("No se pudo abrir flujo de salida SAF")
                            },
                            deletePartial = {
                                runCatching { DocumentsContract.deleteDocument(context.contentResolver, docUri) }
                            },
                        )
                    }
                }.getOrNull()
                if (created != null) return created
            }
        }

        // Fallback: app-specific Downloads/LocalCast directory (zero broad permissions)
        val dir = getDefaultReceiveDir(context)
        val targetFile = uniqueFile(dir, safeName)
        val contentUri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", targetFile)
        }.getOrElse { Uri.fromFile(targetFile) }

        return OutputTarget(
            uri = contentUri,
            displayPath = targetFile.absolutePath,
            openStream = { targetFile.outputStream() },
            deletePartial = { runCatching { targetFile.delete() } },
        )
    }

    private fun uniqueFile(dir: File, fileName: String): File {
        var candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val dot = fileName.lastIndexOf('.')
        val base = if (dot > 0) fileName.substring(0, dot) else fileName
        val ext = if (dot > 0) fileName.substring(dot) else ""
        var index = 1
        while (candidate.exists()) {
            candidate = File(dir, "${base}_($index)$ext")
            index++
        }
        return candidate
    }

    fun treeDisplayName(treeUri: Uri): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return "Carpeta seleccionada"
        return docId.substringAfter(':', docId).ifBlank { "Carpeta seleccionada" }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var idx = 0
        while (value >= 1024.0 && idx < units.lastIndex) {
            value /= 1024.0
            idx++
        }
        return if (idx == 0) "${bytes} B" else String.format(Locale.US, "%.1f %s", value, units[idx])
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 KB/s"
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun formatEta(seconds: Long): String {
        if (seconds < 0L) return "—"
        if (seconds < 60L) return "${seconds}s"
        val mins = seconds / 60L
        val secs = seconds % 60L
        if (mins < 60L) return "${mins}m ${secs}s"
        val hrs = mins / 60L
        return "${hrs}h ${mins % 60L}m"
    }
}
