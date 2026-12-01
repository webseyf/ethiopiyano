package com.ethiopiyano.research.export

import android.content.Context
import android.net.Uri
import com.ethiopiyano.research.data.local.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@Serializable
data class BackupPayload(
    val version: Int = 2,
    val exportedAt: Long,
    val folders: List<BackupFolder>,
    val documents: List<BackupDocument>,
    val tags: List<BackupTag>,
    val documentTags: List<BackupDocTag>,
    val attachments: List<BackupAttachment>
)

@Serializable
data class BackupFolder(
    val id: String,
    val researchSection: String = ResearchSection.CHRISTIAN.name,
    val parentId: String?,
    val name: String,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?
)

@Serializable
data class BackupDocument(
    val id: String,
    val researchSection: String = ResearchSection.CHRISTIAN.name,
    val folderId: String?,
    val title: String,
    val contentJson: String,
    val plainText: String,
    val isFavorite: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?
)

@Serializable
data class BackupTag(
    val id: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?
)

@Serializable
data class BackupDocTag(
    val documentId: String,
    val tagId: String,
    val createdAt: Long
)

@Serializable
data class BackupAttachment(
    val id: String,
    val documentId: String?,
    val fileName: String,
    val mimeType: String,
    val fileSize: Long,
    val zipEntryName: String,
    val isInlineImage: Boolean,
    val caption: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?
)

class BackupManager(
    private val context: Context,
    private val db: EthiopiyanoDatabase,
    private val fileStorage: FileStorageManager
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    suspend fun createFullBackupZip(): File {
        val outFile = fileStorage.getBackupFile("ethiopiyano_backup_${System.currentTimeMillis()}.zip")
        val folders = db.folderDao().getAllIncludingDeleted()
        val docs = db.documentDao().getAllIncludingDeleted()
        val tags = db.tagDao().getAllIncludingDeleted()
        val crossRefs = db.tagDao().getAllCrossRefs()
        val attachments = db.attachmentDao().getAllIncludingDeleted()

        val payload = BackupPayload(
            exportedAt = System.currentTimeMillis(),
            folders = folders.map {
                BackupFolder(it.id, it.researchSection.name, it.parentId, it.name, it.sortOrder, it.createdAt, it.updatedAt, it.deletedAt)
            },
            documents = docs.map {
                BackupDocument(
                    it.id, it.researchSection.name, it.folderId, it.title, it.contentJson,
                    it.plainText, it.isFavorite, it.createdAt, it.updatedAt, it.deletedAt
                )
            },
            tags = tags.map {
                BackupTag(it.id, it.name, it.createdAt, it.updatedAt, it.deletedAt)
            },
            documentTags = crossRefs.map {
                BackupDocTag(it.documentId, it.tagId, it.createdAt)
            },
            attachments = attachments.map {
                BackupAttachment(
                    it.id, it.documentId, it.fileName, it.mimeType,
                    it.fileSize, "files/${it.id}_${it.fileName}", it.isInlineImage,
                    it.caption, it.createdAt, it.updatedAt, it.deletedAt
                )
            }
        )

        ZipOutputStream(outFile.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("backup.json"))
            zip.write(json.encodeToString(payload).toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            for (att in attachments) {
                val f = File(att.localPath)
                if (f.exists()) {
                    zip.putNextEntry(ZipEntry("files/${att.id}_${att.fileName}"))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        return outFile
    }

    suspend fun restoreBackupFromUri(uri: Uri): Result<Int> = runCatching {
        val tempFiles = mutableMapOf<String, File>()
        var payload: BackupPayload? = null

        val input = context.contentResolver.openInputStream(uri)
            ?: error("Unable to open backup file")

        input.use { stream ->
            ZipInputStream(stream).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        if (entry.name == "backup.json") {
                            val text = zip.readBytes().toString(Charsets.UTF_8)
                            payload = json.decodeFromString<BackupPayload>(text)
                        } else if (entry.name.startsWith("files/")) {
                            val fileName = entry.name.removePrefix("files/")
                            val dest = File(context.filesDir, "attachments/$fileName").apply {
                                parentFile?.mkdirs()
                            }
                            dest.outputStream().use { out -> zip.copyTo(out) }
                            tempFiles[entry.name] = dest
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }

        val data = payload ?: error("Invalid backup archive: missing backup.json")

        db.folderDao().upsertAll(data.folders.map {
            FolderEntity(
                id = it.id,
                researchSection = runCatching { ResearchSection.valueOf(it.researchSection) }
                    .getOrDefault(ResearchSection.CHRISTIAN),
                parentId = it.parentId,
                name = it.name,
                sortOrder = it.sortOrder,
                isExpanded = true,
                createdAt = it.createdAt,
                updatedAt = it.updatedAt,
                deletedAt = it.deletedAt,
                syncStatus = SyncStatus.PENDING_UPLOAD
            )
        })

        db.tagDao().upsertAll(data.tags.map {
            TagEntity(
                id = it.id,
                name = it.name,
                createdAt = it.createdAt,
                updatedAt = it.updatedAt,
                deletedAt = it.deletedAt,
                syncStatus = SyncStatus.PENDING_UPLOAD
            )
        })

        db.documentDao().upsertAll(data.documents.map {
            DocumentEntity(
                id = it.id,
                researchSection = runCatching { ResearchSection.valueOf(it.researchSection) }
                    .getOrDefault(ResearchSection.CHRISTIAN),
                folderId = it.folderId,
                title = it.title,
                contentJson = it.contentJson,
                plainText = it.plainText,
                isFavorite = it.isFavorite,
                createdAt = it.createdAt,
                updatedAt = it.updatedAt,
                deletedAt = it.deletedAt,
                syncStatus = SyncStatus.PENDING_UPLOAD
            )
        })

        db.tagDao().insertCrossRefs(data.documentTags.map {
            DocumentTagCrossRef(it.documentId, it.tagId, it.createdAt)
        })

        db.attachmentDao().upsertAll(data.attachments.map {
            val restoredPath = tempFiles[it.zipEntryName]?.absolutePath ?: ""
            AttachmentEntity(
                id = it.id,
                documentId = it.documentId,
                fileName = it.fileName,
                mimeType = it.mimeType,
                fileSize = it.fileSize,
                localPath = restoredPath,
                remotePath = null,
                isInlineImage = it.isInlineImage,
                caption = it.caption,
                createdAt = it.createdAt,
                updatedAt = it.updatedAt,
                deletedAt = it.deletedAt,
                syncStatus = SyncStatus.PENDING_UPLOAD
            )
        })

        data.documents.count { it.deletedAt == null }
    }

    suspend fun exportFolderAsZip(folder: FolderEntity): File {
        val safeName = folder.name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(35)
        val outFile = fileStorage.getExportFile("folder_${safeName}_${System.currentTimeMillis()}.zip")
        val allFolders = db.folderDao().getBySection(folder.researchSection)
        val allDocs = db.documentDao().getAllActive()
        val allAttachments = db.attachmentDao().getAllActive()

        val targetIds = mutableSetOf(folder.id)
        var added = true
        while (added) {
            added = false
            for (f in allFolders) {
                if (f.parentId in targetIds && f.id !in targetIds) {
                    targetIds.add(f.id)
                    added = true
                }
            }
        }

        val docs = allDocs.filter { it.folderId in targetIds }
        ZipOutputStream(outFile.outputStream()).use { zip ->
            for (doc in docs) {
                val docFileName = "${doc.title.ifBlank { doc.id }.replace(Regex("[^A-Za-z0-9._-]"), "_")}.txt"
                zip.putNextEntry(ZipEntry("documents/$docFileName"))
                val text = "${doc.title}\n${"=".repeat(doc.title.length.coerceAtLeast(10))}\n\n${doc.plainText}"
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()

                allAttachments.filter { it.documentId == doc.id }.forEach { att ->
                    val f = File(att.localPath)
                    if (f.exists()) {
                        zip.putNextEntry(ZipEntry("attachments/${att.fileName}"))
                        f.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
            }
        }
        return outFile
    }
}
