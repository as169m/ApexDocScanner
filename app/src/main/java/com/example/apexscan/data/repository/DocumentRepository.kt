package com.example.apexscan.data.repository

import android.graphics.Bitmap
import com.example.apexscan.core.database.AnnotationEntity
import com.example.apexscan.core.database.ApexDatabase
import com.example.apexscan.core.database.DocumentEntity
import com.example.apexscan.core.database.DocumentPageEntity
import com.example.apexscan.core.database.DocumentTagCrossRef
import com.example.apexscan.core.database.ExportHistoryEntity
import com.example.apexscan.core.database.FolderEntity
import com.example.apexscan.core.database.OcrResultEntity
import com.example.apexscan.core.database.ScanSessionEntity
import com.example.apexscan.core.database.SignatureEntity
import com.example.apexscan.core.database.TagEntity
import com.example.apexscan.core.security.SecurityManager
import com.example.apexscan.core.storage.StorageManager
import com.example.apexscan.domain.model.DocumentCategory
import com.example.apexscan.domain.model.EnhancementParams
import com.example.apexscan.domain.model.FilterType
import com.example.apexscan.domain.model.NamingPattern
import com.example.apexscan.domain.model.NormalizedQuad
import com.example.apexscan.domain.model.StorageSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class DocumentRepository(
    private val db: ApexDatabase,
    private val storage: StorageManager,
    private val security: SecurityManager
) {
    private val docDao = db.documentDao()
    private val pageDao = db.documentPageDao()
    private val folderDao = db.folderDao()
    private val ocrDao = db.ocrResultDao()
    private val signatureDao = db.signatureDao()
    private val annotationDao = db.annotationDao()
    private val tagDao = db.tagDao()
    private val exportDao = db.exportHistoryDao()
    private val sessionDao = db.scanSessionDao()

    fun observeActiveDocuments(): Flow<List<DocumentEntity>> = docDao.observeActiveDocuments()
    fun observeRecentDocuments(limit: Int = 12): Flow<List<DocumentEntity>> = docDao.observeRecentDocuments(limit)
    fun observeFavorites(): Flow<List<DocumentEntity>> = docDao.observeFavoriteDocuments()
    fun observeLockedDocuments(): Flow<List<DocumentEntity>> = docDao.observeLockedDocuments()
    fun observeTrashedDocuments(): Flow<List<DocumentEntity>> = docDao.observeTrashedDocuments()
    fun observeDocumentsInFolder(folderId: Long): Flow<List<DocumentEntity>> = docDao.observeDocumentsInFolder(folderId)
    fun observeDocumentById(id: Long): Flow<DocumentEntity?> = docDao.observeDocumentById(id)
    fun observePages(documentId: Long): Flow<List<DocumentPageEntity>> = pageDao.observePagesForDocument(documentId)
    fun observePage(pageId: Long): Flow<DocumentPageEntity?> = pageDao.observePageById(pageId)
    fun observeFolders(): Flow<List<FolderEntity>> = folderDao.observeAllFolders()
    fun observeSignatures(): Flow<List<SignatureEntity>> = signatureDao.observeAllSignatures()
    fun observeTags(): Flow<List<TagEntity>> = tagDao.observeAllTags()
    fun observeTagsForDocument(docId: Long): Flow<List<TagEntity>> = tagDao.observeTagsForDocument(docId)
    fun observeRecentExports(): Flow<List<ExportHistoryEntity>> = exportDao.observeRecentExports()
    fun observeRecentPdfExports(): Flow<List<ExportHistoryEntity>> = exportDao.observeRecentPdfExports()
    fun observeOcrForDocument(docId: Long): Flow<List<OcrResultEntity>> = ocrDao.observeOcrForDocument(docId)
    fun observeOcrForPage(pageId: Long): Flow<OcrResultEntity?> = ocrDao.observeOcrForPage(pageId)
    fun observeAnnotationsForPage(pageId: Long): Flow<List<AnnotationEntity>> = annotationDao.observeAnnotationsForPage(pageId)
    fun observeLatestDraft(): Flow<ScanSessionEntity?> = sessionDao.observeLatestDraft()

    fun searchDocuments(query: String): Flow<List<DocumentEntity>> = docDao.searchDocuments(query)

    suspend fun searchDocumentsFts(query: String): List<DocumentEntity> = withContext(Dispatchers.IO) {
        val sanitized = query.trim().replace(Regex("[^a-zA-Z0-9\\u0900-\\u097F ]"), " ").trim()
        if (sanitized.isEmpty()) return@withContext emptyList()
        val ftsTerm = sanitized.split(Regex("\\s+")).joinToString(" ") { "$it*" }
        runCatching { docDao.searchDocumentsFts(ftsTerm) }.getOrDefault(emptyList())
    }

    suspend fun generateSmartName(pattern: NamingPattern, category: DocumentCategory = DocumentCategory.OTHER): String {
        val now = Date()
        val dateStamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(now)
        val timeStamp = SimpleDateFormat("HHmmss", Locale.US).format(now)
        return when (pattern) {
            NamingPattern.SCAN_TIMESTAMP -> "Scan_${dateStamp}_$timeStamp"
            NamingPattern.INVOICE_DATE -> "Invoice_$dateStamp"
            NamingPattern.RECEIPT_DATE -> "Receipt_$dateStamp"
            NamingPattern.SEQUENTIAL -> {
                val count = docDao.getAllDocumentsSnapshot().size + 1
                "${category.label.replace(" ", "_")}_%03d".format(count)
            }
        }
    }

    suspend fun createDocument(
        name: String,
        folderId: Long? = null,
        category: DocumentCategory = DocumentCategory.OTHER,
        description: String = ""
    ): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        docDao.insert(
            DocumentEntity(
                folderId = folderId,
                name = name.ifBlank { "Scan_$now" },
                description = description,
                documentType = category.name,
                createdAt = now,
                updatedAt = now,
                lastOpenedAt = now
            )
        )
    }

    suspend fun addPageToDocument(
        documentId: Long,
        originalBitmap: Bitmap,
        processedBitmap: Bitmap,
        cropQuad: NormalizedQuad = NormalizedQuad.FULL,
        filterType: FilterType = FilterType.AUTO_ENHANCE,
        params: EnhancementParams = EnhancementParams(),
        rotation: Int = 0
    ): DocumentPageEntity = withContext(Dispatchers.IO) {
        val existingPages = pageDao.getPagesForDocument(documentId)
        val nextPageNumber = (existingPages.maxOfOrNull { it.pageNumber } ?: 0) + 1
        val docDir = storage.documentFolder(documentId)
        val stamp = "${System.currentTimeMillis()}_$nextPageNumber"
        val origFile = File(docDir, "orig_$stamp.jpg")
        val procFile = File(docDir, "proc_$stamp.jpg")
        val thumbFile = File(docDir, "thumb_$stamp.jpg")

        storage.saveBitmapJpeg(originalBitmap, origFile, 95)
        val procSize = storage.saveBitmapJpeg(processedBitmap, procFile, 90)
        storage.createThumbnail(processedBitmap, thumbFile, 420)
        val checksum = security.sha256File(origFile)

        val page = DocumentPageEntity(
            documentId = documentId,
            pageNumber = nextPageNumber,
            originalImagePath = origFile.absolutePath,
            processedImagePath = procFile.absolutePath,
            thumbnailPath = thumbFile.absolutePath,
            cropCoordinates = cropQuad.toJson(),
            rotation = rotation,
            filterType = filterType.name,
            enhancementParameters = params.toJson(),
            imageWidth = processedBitmap.width,
            imageHeight = processedBitmap.height,
            fileSize = procSize,
            checksum = checksum
        )
        val pageId = pageDao.insert(page)
        refreshDocumentStats(documentId)
        page.copy(id = pageId)
    }

    suspend fun updatePageProcessedImage(
        page: DocumentPageEntity,
        processedBitmap: Bitmap,
        cropQuad: NormalizedQuad,
        filterType: FilterType,
        params: EnhancementParams,
        rotation: Int
    ): DocumentPageEntity = withContext(Dispatchers.IO) {
        val procFile = File(page.processedImagePath)
        val thumbFile = File(page.thumbnailPath)
        val newSize = storage.saveBitmapJpeg(processedBitmap, procFile, 90)
        storage.createThumbnail(processedBitmap, thumbFile, 420)
        val updated = page.copy(
            cropCoordinates = cropQuad.toJson(),
            rotation = rotation,
            filterType = filterType.name,
            enhancementParameters = params.toJson(),
            imageWidth = processedBitmap.width,
            imageHeight = processedBitmap.height,
            fileSize = newSize,
            updatedAt = System.currentTimeMillis()
        )
        pageDao.update(updated)
        refreshDocumentStats(page.documentId)
        updated
    }

    suspend fun duplicatePage(page: DocumentPageEntity): DocumentPageEntity? = withContext(Dispatchers.IO) {
        val orig = storage.decodeSampledBitmap(page.originalImagePath, 2400) ?: return@withContext null
        val proc = storage.decodeSampledBitmap(page.processedImagePath, 2400) ?: orig
        val created = addPageToDocument(
            documentId = page.documentId,
            originalBitmap = orig,
            processedBitmap = proc,
            cropQuad = NormalizedQuad.fromJson(page.cropCoordinates),
            filterType = runCatching { FilterType.valueOf(page.filterType) }.getOrDefault(FilterType.AUTO_ENHANCE),
            params = EnhancementParams.fromJson(page.enhancementParameters),
            rotation = page.rotation
        )
        if (proc !== orig) proc.recycle()
        orig.recycle()
        created
    }

    suspend fun deletePage(page: DocumentPageEntity) = withContext(Dispatchers.IO) {
        pageDao.deleteById(page.id)
        File(page.originalImagePath).delete()
        File(page.processedImagePath).delete()
        File(page.thumbnailPath).delete()
        val remaining = pageDao.getPagesForDocument(page.documentId)
        val reindexed = remaining.mapIndexed { idx, p -> p.copy(pageNumber = idx + 1) }
        pageDao.updateAll(reindexed)
        refreshDocumentStats(page.documentId)
    }

    suspend fun reorderPages(documentId: Long, orderedPageIds: List<Long>) = withContext(Dispatchers.IO) {
        val pages = pageDao.getPagesForDocument(documentId).associateBy { it.id }
        val updated = orderedPageIds.mapIndexedNotNull { idx, id ->
            pages[id]?.copy(pageNumber = idx + 1, updatedAt = System.currentTimeMillis())
        }
        pageDao.updateAll(updated)
        refreshDocumentStats(documentId)
    }

    suspend fun splitPagesToNewDocument(
        sourceDocumentId: Long,
        selectedPageIds: Set<Long>,
        newName: String
    ): Long? = withContext(Dispatchers.IO) {
        val pages = pageDao.getPagesForDocument(sourceDocumentId).filter { it.id in selectedPageIds }
        if (pages.isEmpty()) return@withContext null
        val newDocId = createDocument(newName)
        pages.forEach { page ->
            val orig = storage.decodeSampledBitmap(page.originalImagePath, 2400) ?: return@forEach
            val proc = storage.decodeSampledBitmap(page.processedImagePath, 2400) ?: orig
            addPageToDocument(
                documentId = newDocId,
                originalBitmap = orig,
                processedBitmap = proc,
                cropQuad = NormalizedQuad.fromJson(page.cropCoordinates),
                filterType = runCatching { FilterType.valueOf(page.filterType) }.getOrDefault(FilterType.AUTO_ENHANCE),
                params = EnhancementParams.fromJson(page.enhancementParameters),
                rotation = page.rotation
            )
            if (proc !== orig) proc.recycle()
            orig.recycle()
        }
        newDocId
    }

    suspend fun refreshDocumentStats(documentId: Long) = withContext(Dispatchers.IO) {
        val doc = docDao.getDocumentById(documentId) ?: return@withContext
        val pages = pageDao.getPagesForDocument(documentId)
        val totalBytes = pages.sumOf { it.fileSize }
        val cover = pages.firstOrNull()?.thumbnailPath
        docDao.update(
            doc.copy(
                pageCount = pages.size,
                fileSize = totalBytes,
                coverThumbnailPath = cover,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun getDocumentById(id: Long): DocumentEntity? = withContext(Dispatchers.IO) {
        docDao.getDocumentById(id)
    }

    suspend fun getPages(documentId: Long): List<DocumentPageEntity> = withContext(Dispatchers.IO) {
        pageDao.getPagesForDocument(documentId)
    }

    suspend fun getPageById(pageId: Long): DocumentPageEntity? = withContext(Dispatchers.IO) {
        pageDao.getPageById(pageId)
    }

    suspend fun renameDocument(id: Long, newName: String, description: String? = null, category: DocumentCategory? = null) =
        withContext(Dispatchers.IO) {
            val doc = docDao.getDocumentById(id) ?: return@withContext
            docDao.update(
                doc.copy(
                    name = newName.trim().ifBlank { doc.name },
                    description = description ?: doc.description,
                    documentType = category?.name ?: doc.documentType,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }

    suspend fun setFavorite(id: Long, favorite: Boolean) = withContext(Dispatchers.IO) {
        docDao.setFavorite(id, favorite)
    }

    suspend fun setLocked(id: Long, locked: Boolean) = withContext(Dispatchers.IO) {
        docDao.setLocked(id, locked)
    }

    suspend fun moveToFolder(id: Long, folderId: Long?) = withContext(Dispatchers.IO) {
        docDao.moveToFolder(id, folderId)
    }

    suspend fun markOpened(id: Long) = withContext(Dispatchers.IO) {
        docDao.markOpened(id)
    }

    suspend fun softDeleteDocument(id: Long) = withContext(Dispatchers.IO) {
        docDao.softDelete(id)
    }

    suspend fun restoreDocument(id: Long) = withContext(Dispatchers.IO) {
        docDao.restoreFromTrash(id)
    }

    suspend fun deleteDocumentPermanently(id: Long) = withContext(Dispatchers.IO) {
        docDao.deletePermanently(id)
        storage.deleteDocumentFiles(id)
    }

    suspend fun emptyTrash() = withContext(Dispatchers.IO) {
        val expired = docDao.getExpiredTrashedDocuments(Long.MAX_VALUE)
        expired.forEach { doc ->
            docDao.deletePermanently(doc.id)
            storage.deleteDocumentFiles(doc.id)
        }
    }

    suspend fun purgeExpiredTrash(retentionDays: Int): Int = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - retentionDays.toLong() * 24L * 60L * 60L * 1000L
        val expired = docDao.getExpiredTrashedDocuments(cutoff)
        expired.forEach { doc ->
            docDao.deletePermanently(doc.id)
            storage.deleteDocumentFiles(doc.id)
        }
        expired.size
    }

    suspend fun copyDocument(documentId: Long): Long? = withContext(Dispatchers.IO) {
        val doc = docDao.getDocumentById(documentId) ?: return@withContext null
        val pages = pageDao.getPagesForDocument(documentId)
        val newId = createDocument(
            name = "${doc.name} (Copy)",
            folderId = doc.folderId,
            category = runCatching { DocumentCategory.valueOf(doc.documentType) }.getOrDefault(DocumentCategory.OTHER),
            description = doc.description
        )
        pages.forEach { page ->
            val orig = storage.decodeSampledBitmap(page.originalImagePath, 2400) ?: return@forEach
            val proc = storage.decodeSampledBitmap(page.processedImagePath, 2400) ?: orig
            addPageToDocument(
                documentId = newId,
                originalBitmap = orig,
                processedBitmap = proc,
                cropQuad = NormalizedQuad.fromJson(page.cropCoordinates),
                filterType = runCatching { FilterType.valueOf(page.filterType) }.getOrDefault(FilterType.AUTO_ENHANCE),
                params = EnhancementParams.fromJson(page.enhancementParameters),
                rotation = page.rotation
            )
            if (proc !== orig) proc.recycle()
            orig.recycle()
        }
        newId
    }

    // Folders
    suspend fun createFolder(name: String, color: Long = 0xFF2563EBL, parentId: Long? = null): Long =
        withContext(Dispatchers.IO) {
            folderDao.insert(FolderEntity(parentId = parentId, name = name.trim(), color = color))
        }

    suspend fun renameFolder(folder: FolderEntity, newName: String) = withContext(Dispatchers.IO) {
        folderDao.update(folder.copy(name = newName.trim().ifBlank { folder.name }, updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteFolder(folderId: Long) = withContext(Dispatchers.IO) {
        folderDao.deleteById(folderId)
    }

    // OCR Results
    suspend fun saveOcrResult(pageId: Long, text: String, language: String, boundingBoxesJson: String = "[]") =
        withContext(Dispatchers.IO) {
            val existing = ocrDao.getOcrForPage(pageId)
            val now = System.currentTimeMillis()
            ocrDao.upsert(
                OcrResultEntity(
                    id = existing?.id ?: 0L,
                    pageId = pageId,
                    recognizedText = text,
                    language = language,
                    boundingBoxes = boundingBoxesJson,
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now
                )
            )
        }

    suspend fun getOcrForDocument(documentId: Long): List<OcrResultEntity> = withContext(Dispatchers.IO) {
        ocrDao.getOcrForDocument(documentId)
    }

    // Signatures
    suspend fun saveSignature(name: String, bitmap: Bitmap): Long = withContext(Dispatchers.IO) {
        val file = File(storage.signaturesDir, "sig_${System.currentTimeMillis()}.png")
        storage.saveBitmapPng(bitmap, file)
        signatureDao.insert(SignatureEntity(name = name.trim().ifBlank { "Signature" }, imagePath = file.absolutePath))
    }

    suspend fun renameSignature(signature: SignatureEntity, newName: String) = withContext(Dispatchers.IO) {
        signatureDao.update(signature.copy(name = newName.trim().ifBlank { signature.name }, updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteSignature(signature: SignatureEntity) = withContext(Dispatchers.IO) {
        signatureDao.deleteById(signature.id)
        File(signature.imagePath).delete()
    }

    // Annotations
    suspend fun addAnnotation(annotation: AnnotationEntity): Long = withContext(Dispatchers.IO) {
        annotationDao.insert(annotation)
    }

    suspend fun deleteAnnotation(id: Long) = withContext(Dispatchers.IO) {
        annotationDao.deleteById(id)
    }

    suspend fun clearAnnotationsForPage(pageId: Long) = withContext(Dispatchers.IO) {
        annotationDao.deleteAllForPage(pageId)
    }

    // Export History
    suspend fun recordExport(documentId: Long?, format: String, file: File): Long = withContext(Dispatchers.IO) {
        exportDao.insert(
            ExportHistoryEntity(
                documentId = documentId,
                exportFormat = format,
                filePath = file.absolutePath,
                fileSize = file.length()
            )
        )
    }

    // Scan sessions / draft recovery
    suspend fun saveDraftSession(documentId: Long, scanMode: String): Long = withContext(Dispatchers.IO) {
        sessionDao.insert(ScanSessionEntity(documentId = documentId, scanMode = scanMode, sessionStatus = "DRAFT"))
    }

    suspend fun completeDraftSession(sessionId: Long, documentId: Long) = withContext(Dispatchers.IO) {
        sessionDao.updateStatus(sessionId, "COMPLETED", documentId)
    }

    // Duplicate detection
    suspend fun isDuplicateImage(checksum: String): Boolean = withContext(Dispatchers.IO) {
        checksum.isNotBlank() && pageDao.findByChecksum(checksum) != null
    }

    // Storage & reconciliation
    suspend fun getStorageSummary(): StorageSummary = withContext(Dispatchers.IO) {
        val docs = docDao.getAllDocumentsSnapshot()
        val pages = pageDao.getAllPagesSnapshot()
        storage.calculateStorageSummary(docs.size, pages.size)
    }

    suspend fun reconcileStorage(): Int = withContext(Dispatchers.IO) {
        val ids = docDao.getAllDocumentsSnapshot().map { it.id }.toSet()
        storage.reconcileOrphanedFiles(ids)
    }

    // Backup & Restore (ZIP with JSON manifest + optional AES-256-GCM encryption + Zip-Slip protection)
    suspend fun createBackup(password: String? = null): File = withContext(Dispatchers.IO) {
        val docs = docDao.getAllDocumentsSnapshot().filter { it.deletedAt == null }
        val folders = folderDao.getAllFoldersSnapshot()
        val manifest = JSONObject().apply {
            put("version", BACKUP_VERSION)
            put("createdAt", System.currentTimeMillis())
            put("app", "ApexScan")
            put("folders", JSONArray().apply {
                folders.forEach { f ->
                    put(JSONObject().apply {
                        put("id", f.id)
                        put("name", f.name)
                        put("color", f.color)
                    })
                }
            })
            put("documents", JSONArray().apply {
                docs.forEach { d ->
                    val pages = pageDao.getPagesForDocument(d.id)
                    put(JSONObject().apply {
                        put("id", d.id)
                        put("name", d.name)
                        put("description", d.description)
                        put("documentType", d.documentType)
                        put("isFavorite", d.isFavorite)
                        put("isLocked", d.isLocked)
                        put("pages", JSONArray().apply {
                            pages.forEach { p ->
                                val ocr = ocrDao.getOcrForPage(p.id)
                                put(JSONObject().apply {
                                    put("pageNumber", p.pageNumber)
                                    put("filterType", p.filterType)
                                    put("cropCoordinates", p.cropCoordinates)
                                    put("enhancementParameters", p.enhancementParameters)
                                    put("rotation", p.rotation)
                                    put("checksum", p.checksum)
                                    put("entry", "pages/doc_${d.id}_p_${p.pageNumber}.jpg")
                                    put("ocrText", ocr?.recognizedText ?: "")
                                    put("ocrLang", ocr?.language ?: "en")
                                })
                            }
                        })
                    })
                }
            })
        }

        val zipBytes = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos).use { zos ->
                zos.putNextEntry(ZipEntry("manifest.json"))
                zos.write(manifest.toString(2).toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                docs.forEach { d ->
                    pageDao.getPagesForDocument(d.id).forEach { p ->
                        val f = File(p.processedImagePath)
                        if (f.exists()) {
                            zos.putNextEntry(ZipEntry("pages/doc_${d.id}_p_${p.pageNumber}.jpg"))
                            f.inputStream().use { it.copyTo(zos) }
                            zos.closeEntry()
                        }
                    }
                }
            }
            baos.toByteArray()
        }

        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val isEncrypted = !password.isNullOrBlank()
        val ext = if (isEncrypted) "apxbak" else "zip"
        val outFile = File(storage.backupsDir, "ApexScan_Backup_$stamp.$ext")
        val finalBytes = if (isEncrypted) {
            security.encryptWithPassword(zipBytes, password!!)
        } else {
            zipBytes
        }
        outFile.writeBytes(finalBytes)
        outFile
    }

    suspend fun restoreBackup(backupFile: File, password: String? = null): Int = withContext(Dispatchers.IO) {
        val rawBytes = backupFile.readBytes()
        val zipBytes = if (security.isEncryptedBackup(rawBytes)) {
            require(!password.isNullOrBlank()) { "Password required to decrypt backup" }
            security.decryptWithPassword(rawBytes, password)
        } else {
            rawBytes
        }

        val extractDir = File(storage.tempDir, "restore_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            var totalExtracted = 0L
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val destFile = security.resolveSafeChild(extractDir, entry.name)
                    if (entry.isDirectory) {
                        destFile.mkdirs()
                    } else {
                        destFile.parentFile?.mkdirs()
                        destFile.outputStream().use { out ->
                            val buf = ByteArray(8192)
                            while (true) {
                                val n = zis.read(buf)
                                if (n <= 0) break
                                totalExtracted += n
                                if (totalExtracted > MAX_BACKUP_EXTRACT_BYTES) {
                                    throw SecurityException("Backup exceeds safety extraction limit")
                                }
                                out.write(buf, 0, n)
                            }
                        }
                    }
                    zis.closeEntry()
                }
            }

            val manifestFile = File(extractDir, "manifest.json")
            require(manifestFile.exists()) { "Backup is missing manifest.json" }
            val manifest = JSONObject(manifestFile.readText())
            val version = manifest.optInt("version", 0)
            require(version in 1..BACKUP_VERSION) { "Unsupported backup version: $version" }

            val docsArr = manifest.optJSONArray("documents") ?: JSONArray()
            var restoredCount = 0
            for (i in 0 until docsArr.length()) {
                val dObj = docsArr.getJSONObject(i)
                val docId = createDocument(
                    name = dObj.optString("name", "Restored Document"),
                    category = runCatching {
                        DocumentCategory.valueOf(dObj.optString("documentType", "OTHER"))
                    }.getOrDefault(DocumentCategory.OTHER),
                    description = dObj.optString("description", "")
                )
                if (dObj.optBoolean("isFavorite", false)) setFavorite(docId, true)
                if (dObj.optBoolean("isLocked", false)) setLocked(docId, true)

                val pagesArr = dObj.optJSONArray("pages") ?: JSONArray()
                for (j in 0 until pagesArr.length()) {
                    val pObj = pagesArr.getJSONObject(j)
                    val entryPath = pObj.optString("entry", "")
                    val imgFile = security.resolveSafeChild(extractDir, entryPath)
                    if (!imgFile.exists()) continue
                    val bmp = storage.decodeSampledBitmap(imgFile.absolutePath, 2400) ?: continue
                    val page = addPageToDocument(
                        documentId = docId,
                        originalBitmap = bmp,
                        processedBitmap = bmp,
                        cropQuad = NormalizedQuad.fromJson(pObj.optString("cropCoordinates")),
                        filterType = runCatching {
                            FilterType.valueOf(pObj.optString("filterType", "AUTO_ENHANCE"))
                        }.getOrDefault(FilterType.AUTO_ENHANCE),
                        params = EnhancementParams.fromJson(pObj.optString("enhancementParameters")),
                        rotation = pObj.optInt("rotation", 0)
                    )
                    bmp.recycle()
                    val ocrText = pObj.optString("ocrText", "")
                    if (ocrText.isNotBlank()) {
                        saveOcrResult(page.id, ocrText, pObj.optString("ocrLang", "en"))
                    }
                }
                restoredCount++
            }
            restoredCount
        } finally {
            extractDir.deleteRecursively()
        }
    }

    companion object {
        const val BACKUP_VERSION = 1
        private const val MAX_BACKUP_EXTRACT_BYTES = 250L * 1024L * 1024L
    }
}
