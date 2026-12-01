package com.ethiopiyano.research.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class ResearchSection {
    CHRISTIAN,
    ISLAM
}

enum class SyncStatus {
    SYNCED,
    PENDING_UPLOAD,
    CONFLICT
}

@Entity(
    tableName = "folders",
    indices = [
        Index("researchSection"),
        Index("parentId"),
        Index("deletedAt"),
        Index("syncStatus")
    ]
)
data class FolderEntity(
    @PrimaryKey val id: String,
    val researchSection: ResearchSection = ResearchSection.CHRISTIAN,
    val parentId: String? = null,
    val name: String,
    val sortOrder: Int = 0,
    val isExpanded: Boolean = true,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncStatus: SyncStatus = SyncStatus.PENDING_UPLOAD
)

@Entity(
    tableName = "documents",
    indices = [
        Index("researchSection"),
        Index("folderId"),
        Index("isFavorite"),
        Index("deletedAt"),
        Index("updatedAt"),
        Index("syncStatus")
    ]
)
data class DocumentEntity(
    @PrimaryKey val id: String,
    val researchSection: ResearchSection = ResearchSection.CHRISTIAN,
    val folderId: String? = null,
    val title: String,
    val contentJson: String,
    val plainText: String,
    val isFavorite: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncStatus: SyncStatus = SyncStatus.PENDING_UPLOAD,
    val conflictBaseUpdatedAt: Long? = null
)

@Entity(
    tableName = "tags",
    indices = [Index("name"), Index("deletedAt")]
)
data class TagEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncStatus: SyncStatus = SyncStatus.PENDING_UPLOAD
)

@Entity(
    tableName = "document_tags",
    primaryKeys = ["documentId", "tagId"],
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TagEntity::class,
            parentColumns = ["id"],
            childColumns = ["tagId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("documentId"), Index("tagId")]
)
data class DocumentTagCrossRef(
    val documentId: String,
    val tagId: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "attachments",
    indices = [
        Index("documentId"),
        Index("deletedAt"),
        Index("syncStatus")
    ]
)
data class AttachmentEntity(
    @PrimaryKey val id: String,
    val documentId: String? = null,
    val fileName: String,
    val mimeType: String,
    val fileSize: Long,
    val localPath: String,
    val remotePath: String? = null,
    val isInlineImage: Boolean = false,
    val caption: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncStatus: SyncStatus = SyncStatus.PENDING_UPLOAD
)

@Entity(tableName = "sync_metadata")
data class SyncMetadataEntity(
    @PrimaryKey val key: String = "default",
    val lastSyncAt: Long = 0L,
    val lastError: String? = null,
    val isSyncing: Boolean = false
)
