package com.ethiopiyano.research.data.local

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Junction
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class DocumentWithTags(
    @Embedded val document: DocumentEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = DocumentTagCrossRef::class,
            parentColumn = "documentId",
            entityColumn = "tagId"
        )
    )
    val tags: List<TagEntity>
)

@Dao
interface FolderDao {
    @Query("SELECT * FROM folders WHERE deletedAt IS NULL AND researchSection = :section ORDER BY sortOrder ASC, name ASC")
    fun observeBySection(section: ResearchSection): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders WHERE deletedAt IS NULL ORDER BY sortOrder ASC, name ASC")
    fun observeAllActive(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders WHERE deletedAt IS NULL ORDER BY sortOrder ASC, name ASC")
    suspend fun getAllActive(): List<FolderEntity>

    @Query("SELECT * FROM folders WHERE deletedAt IS NULL AND researchSection = :section ORDER BY sortOrder ASC, name ASC")
    suspend fun getBySection(section: ResearchSection): List<FolderEntity>

    @Query("SELECT * FROM folders")
    suspend fun getAllIncludingDeleted(): List<FolderEntity>

    @Query("SELECT * FROM folders WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): FolderEntity?

    @Query("SELECT * FROM folders WHERE syncStatus != :synced")
    suspend fun getPendingSync(synced: SyncStatus = SyncStatus.SYNCED): List<FolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(folder: FolderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(folders: List<FolderEntity>)

    @Query("UPDATE folders SET isExpanded = :expanded WHERE id = :id")
    suspend fun setExpanded(id: String, expanded: Boolean)
}

@Dao
interface DocumentDao {
    @Transaction
    @Query("SELECT * FROM documents WHERE deletedAt IS NULL AND researchSection = :section ORDER BY updatedAt DESC")
    fun observeBySectionWithTags(section: ResearchSection): Flow<List<DocumentWithTags>>

    @Transaction
    @Query("SELECT * FROM documents WHERE deletedAt IS NULL ORDER BY updatedAt DESC")
    fun observeAllActiveWithTags(): Flow<List<DocumentWithTags>>

    @Transaction
    @Query("SELECT * FROM documents WHERE id = :id LIMIT 1")
    fun observeByIdWithTags(id: String): Flow<DocumentWithTags?>

    @Query("SELECT * FROM documents WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DocumentEntity?

    @Query("SELECT * FROM documents WHERE deletedAt IS NULL")
    suspend fun getAllActive(): List<DocumentEntity>

    @Query("SELECT * FROM documents")
    suspend fun getAllIncludingDeleted(): List<DocumentEntity>

    @Query("SELECT * FROM documents WHERE deletedAt IS NULL AND folderId = :folderId")
    suspend fun getByFolderId(folderId: String): List<DocumentEntity>

    @Query("SELECT * FROM documents WHERE syncStatus != :synced")
    suspend fun getPendingSync(synced: SyncStatus = SyncStatus.SYNCED): List<DocumentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(document: DocumentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(documents: List<DocumentEntity>)

    @Query(
        """
        SELECT DISTINCT d.* FROM documents d
        LEFT JOIN folders f ON d.folderId = f.id
        LEFT JOIN document_tags dt ON d.id = dt.documentId
        LEFT JOIN tags t ON dt.tagId = t.id AND t.deletedAt IS NULL
        LEFT JOIN attachments a ON d.id = a.documentId AND a.deletedAt IS NULL
        WHERE d.deletedAt IS NULL AND d.researchSection = :section AND (
            d.title LIKE '%' || :query || '%' OR
            d.plainText LIKE '%' || :query || '%' OR
            f.name LIKE '%' || :query || '%' OR
            t.name LIKE '%' || :query || '%' OR
            a.fileName LIKE '%' || :query || '%'
        )
        ORDER BY d.updatedAt DESC
        """
    )
    fun searchInSection(section: ResearchSection, query: String): Flow<List<DocumentEntity>>
}

@Dao
interface TagDao {
    @Query("SELECT * FROM tags WHERE deletedAt IS NULL ORDER BY name ASC")
    fun observeAllActive(): Flow<List<TagEntity>>

    @Query("SELECT * FROM tags")
    suspend fun getAllIncludingDeleted(): List<TagEntity>

    @Query("SELECT * FROM tags WHERE LOWER(name) = LOWER(:name) AND deletedAt IS NULL LIMIT 1")
    suspend fun findByName(name: String): TagEntity?

    @Query("SELECT * FROM document_tags")
    suspend fun getAllCrossRefs(): List<DocumentTagCrossRef>

    @Query("SELECT tagId FROM document_tags WHERE documentId = :documentId")
    suspend fun getTagIdsForDocument(documentId: String): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(tag: TagEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tags: List<TagEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCrossRef(crossRef: DocumentTagCrossRef)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCrossRefs(crossRefs: List<DocumentTagCrossRef>)

    @Query("DELETE FROM document_tags WHERE documentId = :documentId AND tagId = :tagId")
    suspend fun deleteCrossRef(documentId: String, tagId: String)

    @Query("DELETE FROM document_tags WHERE documentId = :documentId")
    suspend fun deleteCrossRefsForDocument(documentId: String)
}

@Dao
interface AttachmentDao {
    @Query("SELECT * FROM attachments WHERE documentId = :documentId AND deletedAt IS NULL ORDER BY createdAt ASC")
    fun observeForDocument(documentId: String): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachments WHERE deletedAt IS NULL")
    suspend fun getAllActive(): List<AttachmentEntity>

    @Query("SELECT * FROM attachments")
    suspend fun getAllIncludingDeleted(): List<AttachmentEntity>

    @Query("SELECT * FROM attachments WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AttachmentEntity?

    @Query("SELECT * FROM attachments WHERE syncStatus != :synced")
    suspend fun getPendingSync(synced: SyncStatus = SyncStatus.SYNCED): List<AttachmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(attachment: AttachmentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(attachments: List<AttachmentEntity>)
}

@Dao
interface SyncMetadataDao {
    @Query("SELECT * FROM sync_metadata WHERE `key` = 'default' LIMIT 1")
    fun observe(): Flow<SyncMetadataEntity?>

    @Query("SELECT * FROM sync_metadata WHERE `key` = 'default' LIMIT 1")
    suspend fun get(): SyncMetadataEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(meta: SyncMetadataEntity)
}
