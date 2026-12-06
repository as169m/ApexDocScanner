package com.example.apexscan.core.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DocumentDao {
    @Query("SELECT * FROM documents WHERE deleted_at IS NULL AND is_locked = 0 AND is_archived = 0 ORDER BY updated_at DESC")
    fun observeActiveDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE deleted_at IS NULL AND is_locked = 0 ORDER BY last_opened_at DESC LIMIT :limit")
    fun observeRecentDocuments(limit: Int = 12): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE deleted_at IS NULL AND is_favorite = 1 AND is_locked = 0 ORDER BY updated_at DESC")
    fun observeFavoriteDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE deleted_at IS NULL AND is_locked = 1 ORDER BY updated_at DESC")
    fun observeLockedDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE deleted_at IS NOT NULL ORDER BY deleted_at DESC")
    fun observeTrashedDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE folder_id = :folderId AND deleted_at IS NULL AND is_locked = 0 ORDER BY updated_at DESC")
    fun observeDocumentsInFolder(folderId: Long): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE id = :id")
    fun observeDocumentById(id: Long): Flow<DocumentEntity?>

    @Query("SELECT * FROM documents WHERE id = :id")
    suspend fun getDocumentById(id: Long): DocumentEntity?

    @Query("SELECT * FROM documents")
    suspend fun getAllDocumentsSnapshot(): List<DocumentEntity>

    @Query(
        """
        SELECT DISTINCT d.* FROM documents d
        LEFT JOIN document_pages p ON p.document_id = d.id
        LEFT JOIN ocr_results o ON o.page_id = p.id
        WHERE d.deleted_at IS NULL AND d.is_locked = 0
        AND (
            d.name LIKE '%' || :query || '%'
            OR d.description LIKE '%' || :query || '%'
            OR d.document_type LIKE '%' || :query || '%'
            OR o.recognized_text LIKE '%' || :query || '%'
        )
        ORDER BY d.updated_at DESC
        """
    )
    fun searchDocuments(query: String): Flow<List<DocumentEntity>>

    @Query(
        """
        SELECT DISTINCT d.* FROM documents d
        INNER JOIN document_pages p ON p.document_id = d.id
        INNER JOIN ocr_results o ON o.page_id = p.id
        INNER JOIN ocr_results_fts fts ON o.id = fts.rowid
        WHERE d.deleted_at IS NULL AND d.is_locked = 0
        AND ocr_results_fts MATCH :ftsQuery
        ORDER BY d.updated_at DESC
        """
    )
    suspend fun searchDocumentsFts(ftsQuery: String): List<DocumentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(document: DocumentEntity): Long

    @Update
    suspend fun update(document: DocumentEntity)

    @Query("UPDATE documents SET is_favorite = :favorite, updated_at = :now WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean, now: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET is_locked = :locked, updated_at = :now WHERE id = :id")
    suspend fun setLocked(id: Long, locked: Boolean, now: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET is_archived = :archived, updated_at = :now WHERE id = :id")
    suspend fun setArchived(id: Long, archived: Boolean, now: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET folder_id = :folderId, updated_at = :now WHERE id = :id")
    suspend fun moveToFolder(id: Long, folderId: Long?, now: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET deleted_at = :deletedAt, updated_at = :now WHERE id = :id")
    suspend fun softDelete(id: Long, deletedAt: Long = System.currentTimeMillis(), now: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET deleted_at = NULL, updated_at = :now WHERE id = :id")
    suspend fun restoreFromTrash(id: Long, now: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET last_opened_at = :openedAt WHERE id = :id")
    suspend fun markOpened(id: Long, openedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun deletePermanently(id: Long)

    @Query("SELECT * FROM documents WHERE deleted_at IS NOT NULL AND deleted_at < :cutoffTimestamp")
    suspend fun getExpiredTrashedDocuments(cutoffTimestamp: Long): List<DocumentEntity>
}

@Dao
interface DocumentPageDao {
    @Query("SELECT * FROM document_pages WHERE document_id = :documentId ORDER BY page_number ASC")
    fun observePagesForDocument(documentId: Long): Flow<List<DocumentPageEntity>>

    @Query("SELECT * FROM document_pages WHERE document_id = :documentId ORDER BY page_number ASC")
    suspend fun getPagesForDocument(documentId: Long): List<DocumentPageEntity>

    @Query("SELECT * FROM document_pages WHERE id = :pageId")
    suspend fun getPageById(pageId: Long): DocumentPageEntity?

    @Query("SELECT * FROM document_pages WHERE id = :pageId")
    fun observePageById(pageId: Long): Flow<DocumentPageEntity?>

    @Query("SELECT * FROM document_pages")
    suspend fun getAllPagesSnapshot(): List<DocumentPageEntity>

    @Query("SELECT * FROM document_pages WHERE checksum = :checksum AND checksum != '' LIMIT 1")
    suspend fun findByChecksum(checksum: String): DocumentPageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(page: DocumentPageEntity): Long

    @Update
    suspend fun update(page: DocumentPageEntity)

    @Update
    suspend fun updateAll(pages: List<DocumentPageEntity>)

    @Query("DELETE FROM document_pages WHERE id = :pageId")
    suspend fun deleteById(pageId: Long)
}

@Dao
interface FolderDao {
    @Query("SELECT * FROM folders ORDER BY name ASC")
    fun observeAllFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders")
    suspend fun getAllFoldersSnapshot(): List<FolderEntity>

    @Query("SELECT * FROM folders WHERE id = :id")
    suspend fun getFolderById(id: Long): FolderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(folder: FolderEntity): Long

    @Update
    suspend fun update(folder: FolderEntity)

    @Delete
    suspend fun delete(folder: FolderEntity)

    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface OcrResultDao {
    @Query("SELECT * FROM ocr_results WHERE page_id = :pageId")
    fun observeOcrForPage(pageId: Long): Flow<OcrResultEntity?>

    @Query("SELECT * FROM ocr_results WHERE page_id = :pageId")
    suspend fun getOcrForPage(pageId: Long): OcrResultEntity?

    @Query(
        """
        SELECT o.* FROM ocr_results o
        INNER JOIN document_pages p ON p.id = o.page_id
        WHERE p.document_id = :documentId
        ORDER BY p.page_number ASC
        """
    )
    fun observeOcrForDocument(documentId: Long): Flow<List<OcrResultEntity>>

    @Query(
        """
        SELECT o.* FROM ocr_results o
        INNER JOIN document_pages p ON p.id = o.page_id
        WHERE p.document_id = :documentId
        ORDER BY p.page_number ASC
        """
    )
    suspend fun getOcrForDocument(documentId: Long): List<OcrResultEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(result: OcrResultEntity): Long

    @Query("DELETE FROM ocr_results WHERE page_id = :pageId")
    suspend fun deleteForPage(pageId: Long)
}

@Dao
interface SignatureDao {
    @Query("SELECT * FROM signatures ORDER BY updated_at DESC")
    fun observeAllSignatures(): Flow<List<SignatureEntity>>

    @Query("SELECT * FROM signatures ORDER BY updated_at DESC")
    suspend fun getAllSignaturesSnapshot(): List<SignatureEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(signature: SignatureEntity): Long

    @Update
    suspend fun update(signature: SignatureEntity)

    @Query("DELETE FROM signatures WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface AnnotationDao {
    @Query("SELECT * FROM annotations WHERE page_id = :pageId ORDER BY created_at ASC")
    fun observeAnnotationsForPage(pageId: Long): Flow<List<AnnotationEntity>>

    @Query("SELECT * FROM annotations WHERE page_id = :pageId ORDER BY created_at ASC")
    suspend fun getAnnotationsForPage(pageId: Long): List<AnnotationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(annotation: AnnotationEntity): Long

    @Query("DELETE FROM annotations WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM annotations WHERE page_id = :pageId")
    suspend fun deleteAllForPage(pageId: Long)
}

@Dao
interface TagDao {
    @Query("SELECT * FROM tags ORDER BY name ASC")
    fun observeAllTags(): Flow<List<TagEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTag(tag: TagEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun attachTag(crossRef: DocumentTagCrossRef)

    @Query("DELETE FROM document_tags WHERE document_id = :documentId AND tag_id = :tagId")
    suspend fun detachTag(documentId: Long, tagId: Long)

    @Query(
        """
        SELECT t.* FROM tags t
        INNER JOIN document_tags dt ON dt.tag_id = t.id
        WHERE dt.document_id = :documentId
        ORDER BY t.name ASC
        """
    )
    fun observeTagsForDocument(documentId: Long): Flow<List<TagEntity>>
}

@Dao
interface ExportHistoryDao {
    @Query("SELECT * FROM export_history ORDER BY created_at DESC LIMIT :limit")
    fun observeRecentExports(limit: Int = 25): Flow<List<ExportHistoryEntity>>

    @Query("SELECT * FROM export_history WHERE export_format LIKE '%PDF%' ORDER BY created_at DESC LIMIT :limit")
    fun observeRecentPdfExports(limit: Int = 10): Flow<List<ExportHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ExportHistoryEntity): Long

    @Query("DELETE FROM export_history WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface ScanSessionDao {
    @Query("SELECT * FROM scan_sessions WHERE session_status = 'DRAFT' ORDER BY updated_at DESC LIMIT 1")
    fun observeLatestDraft(): Flow<ScanSessionEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: ScanSessionEntity): Long

    @Query("UPDATE scan_sessions SET session_status = :status, document_id = :documentId, updated_at = :now WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, documentId: Long?, now: Long = System.currentTimeMillis())
}
