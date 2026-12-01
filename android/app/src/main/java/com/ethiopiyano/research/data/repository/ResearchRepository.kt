package com.ethiopiyano.research.data.repository

import android.net.Uri
import com.ethiopiyano.research.data.local.*
import com.ethiopiyano.research.data.model.DocumentBlock
import com.ethiopiyano.research.data.model.RichContentCodec
import com.ethiopiyano.research.data.model.TextBlock
import com.ethiopiyano.research.data.remote.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.io.File
import java.util.UUID

data class SyncStateSummary(
    val lastSyncAt: Long = 0L,
    val isSyncing: Boolean = false,
    val lastError: String? = null,
    val pendingCount: Int = 0,
    val conflictCount: Int = 0
)

class ResearchRepository(
    private val db: EthiopiyanoDatabase,
    private val fileStorage: FileStorageManager,
    private val prefs: PreferencesManager,
    private val supabase: SupabaseClient
) {
    private val folderDao = db.folderDao()
    private val documentDao = db.documentDao()
    private val tagDao = db.tagDao()
    private val attachmentDao = db.attachmentDao()
    private val syncMetaDao = db.syncMetadataDao()

    fun observeFolders(section: ResearchSection): Flow<List<FolderEntity>> =
        folderDao.observeBySection(section)

    fun observeDocumentsWithTags(section: ResearchSection): Flow<List<DocumentWithTags>> =
        documentDao.observeBySectionWithTags(section)

    fun observeDocumentWithTags(id: String): Flow<DocumentWithTags?> =
        documentDao.observeByIdWithTags(id)

    fun observeAttachmentsForDocument(documentId: String): Flow<List<AttachmentEntity>> =
        attachmentDao.observeForDocument(documentId)

    fun searchInSection(section: ResearchSection, query: String): Flow<List<DocumentEntity>> =
        documentDao.searchInSection(section, query.trim())

    fun observeSyncState(): Flow<SyncStateSummary> = combine(
        syncMetaDao.observe(),
        folderDao.observeAllActive(),
        documentDao.observeAllActiveWithTags()
    ) { meta, folders, docs ->
        val pending = folders.count { it.syncStatus == SyncStatus.PENDING_UPLOAD } +
            docs.count { it.document.syncStatus == SyncStatus.PENDING_UPLOAD }
        val conflicts = docs.count { it.document.syncStatus == SyncStatus.CONFLICT }
        SyncStateSummary(
            lastSyncAt = meta?.lastSyncAt ?: 0L,
            isSyncing = meta?.isSyncing ?: false,
            lastError = meta?.lastError,
            pendingCount = pending,
            conflictCount = conflicts
        )
    }

    // --- Folders ---

    suspend fun createFolder(
        section: ResearchSection,
        name: String,
        parentId: String? = null
    ): FolderEntity {
        val now = System.currentTimeMillis()
        val siblings = folderDao.getBySection(section).filter { it.parentId == parentId }
        val nextOrder = (siblings.maxOfOrNull { it.sortOrder } ?: -1) + 1
        val folder = FolderEntity(
            id = UUID.randomUUID().toString(),
            researchSection = section,
            parentId = parentId,
            name = name.trim().ifBlank { "Untitled Folder" },
            sortOrder = nextOrder,
            isExpanded = true,
            createdAt = now,
            updatedAt = now,
            syncStatus = SyncStatus.PENDING_UPLOAD
        )
        folderDao.upsert(folder)
        return folder
    }

    suspend fun renameFolder(folderId: String, newName: String) {
        val folder = folderDao.getById(folderId) ?: return
        folderDao.upsert(
            folder.copy(
                name = newName.trim().ifBlank { folder.name },
                updatedAt = System.currentTimeMillis(),
                syncStatus = SyncStatus.PENDING_UPLOAD
            )
        )
    }

    suspend fun toggleFolderExpanded(folderId: String, expanded: Boolean) {
        folderDao.setExpanded(folderId, expanded)
    }

    suspend fun moveFolder(folderId: String, newParentId: String?): Boolean {
        if (folderId == newParentId) return false
        val folder = folderDao.getById(folderId) ?: return false
        val all = folderDao.getBySection(folder.researchSection)
        if (newParentId != null && isDescendant(all, candidateId = newParentId, ancestorId = folderId)) {
            return false
        }
        folderDao.upsert(
            folder.copy(
                parentId = newParentId,
                updatedAt = System.currentTimeMillis(),
                syncStatus = SyncStatus.PENDING_UPLOAD
            )
        )
        return true
    }

    suspend fun reorderFolder(folderId: String, moveUp: Boolean) {
        val target = folderDao.getById(folderId) ?: return
        val siblings = folderDao.getBySection(target.researchSection)
            .filter { it.parentId == target.parentId }
            .sortedWith(compareBy<FolderEntity> { it.sortOrder }.thenBy { it.name })
            .toMutableList()
        val idx = siblings.indexOfFirst { it.id == folderId }
        if (idx < 0) return
        val swapIdx = if (moveUp) idx - 1 else idx + 1
        if (swapIdx !in siblings.indices) return
        val item = siblings.removeAt(idx)
        siblings.add(swapIdx, item)
        val now = System.currentTimeMillis()
        siblings.forEachIndexed { index, folder ->
            if (folder.sortOrder != index) {
                folderDao.upsert(
                    folder.copy(
                        sortOrder = index,
                        updatedAt = now,
                        syncStatus = SyncStatus.PENDING_UPLOAD
                    )
                )
            }
        }
    }

    suspend fun deleteFolder(folderId: String, deleteContainedDocuments: Boolean) {
        val now = System.currentTimeMillis()
        val target = folderDao.getById(folderId) ?: return
        val allFolders = folderDao.getBySection(target.researchSection)
        val toDeleteIds = collectSubtreeFolderIds(allFolders, folderId)

        for (fid in toDeleteIds) {
            val docs = documentDao.getByFolderId(fid)
            for (doc in docs) {
                if (deleteContainedDocuments) {
                    documentDao.upsert(
                        doc.copy(
                            deletedAt = now,
                            updatedAt = now,
                            syncStatus = SyncStatus.PENDING_UPLOAD
                        )
                    )
                } else {
                    documentDao.upsert(
                        doc.copy(
                            folderId = null,
                            updatedAt = now,
                            syncStatus = SyncStatus.PENDING_UPLOAD
                        )
                    )
                }
            }
            folderDao.getById(fid)?.let { f ->
                folderDao.upsert(
                    f.copy(
                        deletedAt = now,
                        updatedAt = now,
                        syncStatus = SyncStatus.PENDING_UPLOAD
                    )
                )
            }
        }
    }

    private fun isDescendant(all: List<FolderEntity>, candidateId: String, ancestorId: String): Boolean {
        var current: String? = candidateId
        val byId = all.associateBy { it.id }
        val visited = mutableSetOf<String>()
        while (current != null && visited.add(current)) {
            if (current == ancestorId) return true
            current = byId[current]?.parentId
        }
        return false
    }

    private fun collectSubtreeFolderIds(all: List<FolderEntity>, rootId: String): List<String> {
        val result = mutableListOf<String>()
        val queue = ArrayDeque<String>()
        queue.add(rootId)
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            result.add(id)
            all.filter { it.parentId == id }.forEach { queue.add(it.id) }
        }
        return result
    }

    // --- Documents ---

    suspend fun createDocument(
        section: ResearchSection,
        title: String = "",
        folderId: String? = null,
        initialBlocks: List<DocumentBlock> = listOf(TextBlock())
    ): DocumentEntity {
        val now = System.currentTimeMillis()
        val doc = DocumentEntity(
            id = UUID.randomUUID().toString(),
            researchSection = section,
            folderId = folderId,
            title = title,
            contentJson = RichContentCodec.encode(initialBlocks),
            plainText = RichContentCodec.extractPlainText(initialBlocks),
            isFavorite = false,
            createdAt = now,
            updatedAt = now,
            syncStatus = SyncStatus.PENDING_UPLOAD
        )
        documentDao.upsert(doc)
        return doc
    }

    suspend fun saveDocumentContent(
        documentId: String,
        title: String,
        blocks: List<DocumentBlock>,
        folderId: String?
    ) {
        val current = documentDao.getById(documentId) ?: return
        val normalized = RichContentCodec.normalizeBlocks(blocks)
        val encoded = RichContentCodec.encode(normalized)
        val plain = RichContentCodec.extractPlainText(normalized)
        if (current.title == title &&
            current.contentJson == encoded &&
            current.folderId == folderId
        ) {
            return
        }
        documentDao.upsert(
            current.copy(
                title = title,
                contentJson = encoded,
                plainText = plain,
                folderId = folderId,
                updatedAt = System.currentTimeMillis(),
                syncStatus = SyncStatus.PENDING_UPLOAD
            )
        )
    }

    suspend fun toggleFavorite(documentId: String) {
        val doc = documentDao.getById(documentId) ?: return
        documentDao.upsert(
            doc.copy(
                isFavorite = !doc.isFavorite,
                updatedAt = System.currentTimeMillis(),
                syncStatus = SyncStatus.PENDING_UPLOAD
            )
        )
    }

    suspend fun moveDocument(documentId: String, newFolderId: String?) {
        val doc = documentDao.getById(documentId) ?: return
        documentDao.upsert(
            doc.copy(
                folderId = newFolderId,
                updatedAt = System.currentTimeMillis(),
                syncStatus = SyncStatus.PENDING_UPLOAD
            )
        )
    }

    suspend fun deleteDocument(documentId: String) {
        val doc = documentDao.getById(documentId) ?: return
        val now = System.currentTimeMillis()
        documentDao.upsert(
            doc.copy(
                deletedAt = now,
                updatedAt = now,
                syncStatus = SyncStatus.PENDING_UPLOAD
            )
        )
    }

    // --- Tags ---

    suspend fun addTagToDocument(documentId: String, tagName: String) {
        val cleaned = tagName.trim()
        if (cleaned.isBlank()) return
        val existing = tagDao.findByName(cleaned)
        val now = System.currentTimeMillis()
        val tag = existing ?: TagEntity(
            id = UUID.randomUUID().toString(),
            name = cleaned,
            createdAt = now,
            updatedAt = now,
            syncStatus = SyncStatus.PENDING_UPLOAD
        ).also { tagDao.upsert(it) }

        tagDao.insertCrossRef(DocumentTagCrossRef(documentId = documentId, tagId = tag.id, createdAt = now))
        documentDao.getById(documentId)?.let { doc ->
            documentDao.upsert(doc.copy(updatedAt = now, syncStatus = SyncStatus.PENDING_UPLOAD))
        }
    }

    suspend fun removeTagFromDocument(documentId: String, tagId: String) {
        tagDao.deleteCrossRef(documentId, tagId)
        documentDao.getById(documentId)?.let { doc ->
            documentDao.upsert(
                doc.copy(
                    updatedAt = System.currentTimeMillis(),
                    syncStatus = SyncStatus.PENDING_UPLOAD
                )
            )
        }
    }

    // --- Attachments ---

    suspend fun attachUriToDocument(
        documentId: String,
        uri: Uri,
        isInlineImage: Boolean,
        caption: String? = null
    ): AttachmentEntity? {
        val stored = fileStorage.copyUriToInternal(uri) ?: return null
        return createAttachmentRecord(documentId, stored, isInlineImage, caption)
    }

    suspend fun attachFileToDocument(
        documentId: String,
        file: File,
        originalName: String,
        mimeType: String,
        isInlineImage: Boolean,
        caption: String? = null
    ): AttachmentEntity? {
        val stored = fileStorage.copyFileToInternal(file, originalName, mimeType) ?: return null
        return createAttachmentRecord(documentId, stored, isInlineImage, caption)
    }

    private suspend fun createAttachmentRecord(
        documentId: String,
        stored: StoredFileInfo,
        isInlineImage: Boolean,
        caption: String?
    ): AttachmentEntity {
        val now = System.currentTimeMillis()
        val entity = AttachmentEntity(
            id = UUID.randomUUID().toString(),
            documentId = documentId,
            fileName = stored.fileName,
            mimeType = stored.mimeType,
            fileSize = stored.fileSize,
            localPath = stored.localPath,
            isInlineImage = isInlineImage,
            caption = caption,
            createdAt = now,
            updatedAt = now,
            syncStatus = SyncStatus.PENDING_UPLOAD
        )
        attachmentDao.upsert(entity)
        return entity
    }

    suspend fun deleteAttachment(attachmentId: String) {
        val att = attachmentDao.getById(attachmentId) ?: return
        val now = System.currentTimeMillis()
        attachmentDao.upsert(
            att.copy(
                deletedAt = now,
                updatedAt = now,
                syncStatus = SyncStatus.PENDING_UPLOAD
            )
        )
    }

    // --- Supabase Synchronization ---

    suspend fun syncNow(): Result<Unit> {
        var session = prefs.getSession()
        var token = session.accessToken ?: return Result.failure(IllegalStateException("Not logged in"))
        val userId = session.userId ?: return Result.failure(IllegalStateException("Missing user ID"))

        // Refresh token proactively if refreshToken exists
        if (!session.refreshToken.isNullOrBlank()) {
            supabase.refreshSession(session.refreshToken!!).onSuccess { refreshed ->
                val newAccess = refreshed.accessToken
                val newUserId = refreshed.user?.id ?: userId
                if (!newAccess.isNullOrBlank()) {
                    token = newAccess
                    prefs.saveAuth(
                        accessToken = newAccess,
                        refreshToken = refreshed.refreshToken ?: session.refreshToken,
                        userId = newUserId,
                        name = session.userName,
                        email = session.userEmail
                    )
                }
            }
        }

        val currentMeta = syncMetaDao.get() ?: SyncMetadataEntity()
        syncMetaDao.upsert(currentMeta.copy(isSyncing = true, lastError = null))

        return runCatching {
            val sinceMs = currentMeta.lastSyncAt
            val syncStartedAt = System.currentTimeMillis()

            // 1. Pull remote changes first to detect conflicts safely
            val remoteFolders = supabase.pullFolders(token, sinceMs)
            val remoteTags = supabase.pullTags(token, sinceMs)
            val remoteDocs = supabase.pullDocuments(token, sinceMs)
            val remoteDocTags = supabase.pullDocumentTags(token)
            val remoteAttachments = supabase.pullAttachments(token, sinceMs)

            // 2. Upload pending local attachments to Supabase Storage
            val pendingAtts = attachmentDao.getPendingSync()
            for (att in pendingAtts) {
                if (att.deletedAt == null && att.remotePath == null) {
                    val file = File(att.localPath)
                    if (file.exists()) {
                        val remotePath = supabase.uploadStorageFile(token, userId, att.id, file, att.mimeType)
                        attachmentDao.upsert(att.copy(remotePath = remotePath))
                    }
                }
            }

            // 3. Push local pending folders & tags
            val pendingFolders = folderDao.getPendingSync()
            if (pendingFolders.isNotEmpty()) {
                supabase.upsertFolders(
                    token,
                    pendingFolders.map {
                        SupabaseFolderDto(
                            id = it.id,
                            userId = userId,
                            researchSection = it.researchSection.name,
                            parentId = it.parentId,
                            name = it.name,
                            sortOrder = it.sortOrder,
                            createdAtMs = it.createdAt,
                            updatedAtMs = it.updatedAt,
                            deletedAtMs = it.deletedAt
                        )
                    }
                )
                pendingFolders.forEach { folderDao.upsert(it.copy(syncStatus = SyncStatus.SYNCED)) }
            }

            val pendingTags = tagDao.getAllIncludingDeleted().filter { it.syncStatus != SyncStatus.SYNCED }
            if (pendingTags.isNotEmpty()) {
                supabase.upsertTags(
                    token,
                    pendingTags.map {
                        SupabaseTagDto(
                            id = it.id,
                            userId = userId,
                            name = it.name,
                            createdAtMs = it.createdAt,
                            updatedAtMs = it.updatedAt,
                            deletedAtMs = it.deletedAt
                        )
                    }
                )
                pendingTags.forEach { tagDao.upsert(it.copy(syncStatus = SyncStatus.SYNCED)) }
            }

            // 4. Push local pending documents (skipping any that have newer remote edits -> mark CONFLICT)
            val remoteDocsById = remoteDocs.associateBy { it.id }
            val pendingDocs = documentDao.getPendingSync().filter { it.syncStatus != SyncStatus.CONFLICT }
            val docsToPush = mutableListOf<DocumentEntity>()
            for (localDoc in pendingDocs) {
                val remote = remoteDocsById[localDoc.id]
                if (remote != null && sinceMs > 0 && remote.updatedAtMs > localDoc.updatedAt) {
                    documentDao.upsert(
                        localDoc.copy(
                            syncStatus = SyncStatus.CONFLICT,
                            conflictBaseUpdatedAt = remote.updatedAtMs
                        )
                    )
                } else {
                    docsToPush.add(localDoc)
                }
            }

            if (docsToPush.isNotEmpty()) {
                supabase.upsertDocuments(
                    token,
                    docsToPush.map {
                        SupabaseDocumentDto(
                            id = it.id,
                            userId = userId,
                            folderId = it.folderId,
                            researchSection = it.researchSection.name,
                            title = it.title,
                            contentJson = it.contentJson,
                            plainText = it.plainText,
                            isFavorite = it.isFavorite,
                            createdAtMs = it.createdAt,
                            updatedAtMs = it.updatedAt,
                            deletedAtMs = it.deletedAt
                        )
                    }
                )
                for (doc in docsToPush) {
                    val tagIds = tagDao.getTagIdsForDocument(doc.id)
                    supabase.replaceDocumentTags(token, userId, doc.id, tagIds)
                    documentDao.upsert(doc.copy(syncStatus = SyncStatus.SYNCED))
                }
            }

            // 5. Push attachment metadata
            val updatedPendingAtts = attachmentDao.getPendingSync()
            if (updatedPendingAtts.isNotEmpty()) {
                supabase.upsertAttachments(
                    token,
                    updatedPendingAtts.map {
                        SupabaseAttachmentDto(
                            id = it.id,
                            userId = userId,
                            documentId = it.documentId,
                            fileName = it.fileName,
                            mimeType = it.mimeType,
                            fileSize = it.fileSize,
                            remotePath = it.remotePath,
                            isInlineImage = it.isInlineImage,
                            caption = it.caption,
                            createdAtMs = it.createdAt,
                            updatedAtMs = it.updatedAt,
                            deletedAtMs = it.deletedAt
                        )
                    }
                )
                updatedPendingAtts.forEach { attachmentDao.upsert(it.copy(syncStatus = SyncStatus.SYNCED)) }
            }

            // 6. Apply pulled remote changes locally
            for (rf in remoteFolders) {
                val local = folderDao.getById(rf.id)
                if (local == null || local.syncStatus == SyncStatus.SYNCED || rf.updatedAtMs >= local.updatedAt) {
                    folderDao.upsert(
                        FolderEntity(
                            id = rf.id,
                            researchSection = runCatching { ResearchSection.valueOf(rf.researchSection) }
                                .getOrDefault(ResearchSection.CHRISTIAN),
                            parentId = rf.parentId,
                            name = rf.name,
                            sortOrder = rf.sortOrder,
                            isExpanded = local?.isExpanded ?: true,
                            createdAt = rf.createdAtMs,
                            updatedAt = rf.updatedAtMs,
                            deletedAt = rf.deletedAtMs,
                            syncStatus = SyncStatus.SYNCED
                        )
                    )
                }
            }

            for (rt in remoteTags) {
                tagDao.upsert(
                    TagEntity(
                        id = rt.id,
                        name = rt.name,
                        createdAt = rt.createdAtMs,
                        updatedAt = rt.updatedAtMs,
                        deletedAt = rt.deletedAtMs,
                        syncStatus = SyncStatus.SYNCED
                    )
                )
            }

            val tagsByDocId = remoteDocTags.groupBy { it.documentId }
            for (rd in remoteDocs) {
                val local = documentDao.getById(rd.id)
                if (local == null || local.syncStatus == SyncStatus.SYNCED || rd.updatedAtMs >= local.updatedAt) {
                    documentDao.upsert(
                        DocumentEntity(
                            id = rd.id,
                            researchSection = runCatching { ResearchSection.valueOf(rd.researchSection) }
                                .getOrDefault(ResearchSection.CHRISTIAN),
                            folderId = rd.folderId,
                            title = rd.title,
                            contentJson = rd.contentJson,
                            plainText = rd.plainText,
                            isFavorite = rd.isFavorite,
                            createdAt = rd.createdAtMs,
                            updatedAt = rd.updatedAtMs,
                            deletedAt = rd.deletedAtMs,
                            syncStatus = SyncStatus.SYNCED
                        )
                    )
                    tagDao.deleteCrossRefsForDocument(rd.id)
                    val docTagIds = tagsByDocId[rd.id].orEmpty().map { it.tagId }
                    tagDao.insertCrossRefs(docTagIds.map { DocumentTagCrossRef(rd.id, it) })
                }
            }

            for (ra in remoteAttachments) {
                val local = attachmentDao.getById(ra.id)
                var localPath = local?.localPath.orEmpty()
                if ((localPath.isBlank() || !File(localPath).exists()) && ra.deletedAtMs == null && !ra.remotePath.isNullOrBlank()) {
                    supabase.downloadStorageFile(token, ra.remotePath) { stream ->
                        localPath = fileStorage.saveStreamToAttachment(ra.id, ra.fileName, stream)
                    }
                }
                attachmentDao.upsert(
                    AttachmentEntity(
                        id = ra.id,
                        documentId = ra.documentId,
                        fileName = ra.fileName,
                        mimeType = ra.mimeType,
                        fileSize = ra.fileSize,
                        localPath = localPath,
                        remotePath = ra.remotePath,
                        isInlineImage = ra.isInlineImage,
                        caption = ra.caption,
                        createdAt = ra.createdAtMs,
                        updatedAt = ra.updatedAtMs,
                        deletedAt = ra.deletedAtMs,
                        syncStatus = SyncStatus.SYNCED
                    )
                )
            }

            syncMetaDao.upsert(
                SyncMetadataEntity(
                    lastSyncAt = syncStartedAt,
                    lastError = null,
                    isSyncing = false
                )
            )
        }.onFailure { err ->
            syncMetaDao.upsert(
                currentMeta.copy(
                    isSyncing = false,
                    lastError = err.message ?: "Sync failed"
                )
            )
        }
    }

    suspend fun resolveConflictKeepLocal(documentId: String) {
        val doc = documentDao.getById(documentId) ?: return
        documentDao.upsert(
            doc.copy(
                updatedAt = System.currentTimeMillis(),
                syncStatus = SyncStatus.PENDING_UPLOAD,
                conflictBaseUpdatedAt = null
            )
        )
    }
}
