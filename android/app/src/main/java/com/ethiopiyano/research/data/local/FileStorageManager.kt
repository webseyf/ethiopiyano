package com.ethiopiyano.research.data.local

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import java.io.InputStream
import java.util.UUID

class FileStorageManager(private val context: Context) {

    private val attachmentsDir: File
        get() = File(context.filesDir, "attachments").apply { mkdirs() }

    private val exportsDir: File
        get() = File(context.filesDir, "exports").apply { mkdirs() }

    private val backupsDir: File
        get() = File(context.filesDir, "backups").apply { mkdirs() }

    private val cameraCacheDir: File
        get() = File(context.cacheDir, "camera_images").apply { mkdirs() }

    fun createCameraImageUri(): Pair<Uri, File> {
        val file = File(cameraCacheDir, "cam_${UUID.randomUUID()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return uri to file
    }

    fun copyUriToInternal(uri: Uri, preferredName: String? = null): StoredFileInfo? {
        val resolver = context.contentResolver
        val detectedName = preferredName ?: queryDisplayName(uri) ?: "file_${UUID.randomUUID()}"
        val mimeType = resolver.getType(uri) ?: guessMimeType(detectedName)
        val ext = detectedName.substringAfterLast('.', "")
            .ifBlank { MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType) ?: "bin" }
        val safeBase = detectedName.substringBeforeLast('.')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .take(40)
            .ifBlank { "attachment" }
        val destFile = File(attachmentsDir, "${UUID.randomUUID()}_${safeBase}.$ext")

        return runCatching {
            resolver.openInputStream(uri)?.use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return null

            StoredFileInfo(
                fileName = detectedName,
                mimeType = mimeType,
                fileSize = destFile.length(),
                localPath = destFile.absolutePath
            )
        }.getOrNull()
    }

    fun copyFileToInternal(source: File, originalName: String, mimeType: String): StoredFileInfo? {
        if (!source.exists()) return null
        val ext = originalName.substringAfterLast('.', "jpg")
        val destFile = File(attachmentsDir, "${UUID.randomUUID()}.$ext")
        return runCatching {
            source.copyTo(destFile, overwrite = true)
            StoredFileInfo(
                fileName = originalName,
                mimeType = mimeType,
                fileSize = destFile.length(),
                localPath = destFile.absolutePath
            )
        }.getOrNull()
    }

    fun saveStreamToAttachment(attachmentId: String, fileName: String, input: InputStream): String {
        val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(50)
        val destFile = File(attachmentsDir, "${attachmentId}_$safeName")
        destFile.outputStream().use { out -> input.copyTo(out) }
        return destFile.absolutePath
    }

    fun getExportFile(fileName: String): File = File(exportsDir, fileName)

    fun getBackupFile(fileName: String): File = File(backupsDir, fileName)

    fun getUriForFile(file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    fun openFileIntent(file: File, mimeType: String): Intent {
        val uri = getUriForFile(file)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun shareFileIntent(file: File, mimeType: String, title: String): Intent {
        val uri = getUriForFile(file)
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun deleteFile(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching { File(path).delete() }
    }

    fun calculateStorageStats(): StorageStats {
        val attachmentBytes = attachmentsDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val exportBytes = exportsDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val backupBytes = backupsDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val dbBytes = context.getDatabasePath("ethiopiyano_research.db").let { if (it.exists()) it.length() else 0L }
        return StorageStats(
            attachmentsBytes = attachmentBytes,
            exportsBytes = exportBytes,
            backupsBytes = backupBytes,
            databaseBytes = dbBytes
        )
    }

    private fun queryDisplayName(uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        }.getOrNull()
    }

    private fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }
}

data class StoredFileInfo(
    val fileName: String,
    val mimeType: String,
    val fileSize: Long,
    val localPath: String
)

data class StorageStats(
    val attachmentsBytes: Long,
    val exportsBytes: Long,
    val backupsBytes: Long,
    val databaseBytes: Long
) {
    val totalBytes: Long get() = attachmentsBytes + exportsBytes + backupsBytes + databaseBytes
}

