package com.example.apexscan.feature.home

import android.graphics.Bitmap
import android.graphics.RectF
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.apexscan.AppContainer
import com.example.apexscan.MaintenanceBackupWorker
import com.example.apexscan.core.database.DocumentEntity
import com.example.apexscan.core.database.DocumentPageEntity
import com.example.apexscan.core.database.ExportHistoryEntity
import com.example.apexscan.core.database.FolderEntity
import com.example.apexscan.core.database.OcrResultEntity
import com.example.apexscan.core.database.ScanSessionEntity
import com.example.apexscan.core.database.SignatureEntity
import com.example.apexscan.core.imageprocessing.ImageEnhancementEngine
import com.example.apexscan.core.imageprocessing.PerspectiveCorrector
import com.example.apexscan.core.pdf.PdfMetadataInfo
import com.example.apexscan.core.storage.StorageManager
import com.example.apexscan.core.storage.UserPreferences
import com.example.apexscan.domain.model.DocumentCategory
import com.example.apexscan.domain.model.EnhancementParams
import com.example.apexscan.domain.model.ExportFormat
import com.example.apexscan.domain.model.FilterType
import com.example.apexscan.domain.model.FlashPreference
import com.example.apexscan.domain.model.NamingPattern
import com.example.apexscan.domain.model.NormalizedQuad
import com.example.apexscan.domain.model.OcrLanguage
import com.example.apexscan.domain.model.PaperSize
import com.example.apexscan.domain.model.PdfExportConfig
import com.example.apexscan.domain.model.PdfQuality
import com.example.apexscan.domain.model.ScanMode
import com.example.apexscan.domain.model.SortOrder
import com.example.apexscan.domain.model.StorageSummary
import com.example.apexscan.domain.model.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class PendingCropDraft(
    val sourceImagePath: String,
    val initialQuad: NormalizedQuad,
    val targetDocumentId: Long?,
    val existingPageId: Long? = null,
    val scanMode: ScanMode = ScanMode.STANDARD,
    val isBatch: Boolean = false
)

data class BatchCaptureItem(
    val id: Long = System.nanoTime(),
    val originalPath: String,
    val processedPath: String,
    val thumbPath: String,
    val quad: NormalizedQuad
)

class ApexScanViewModel(val container: AppContainer) : ViewModel() {

    private val repo = container.documentRepository
    private val prefsRepo = container.preferencesRepository
    private val storage = container.storageManager
    private val security = container.securityManager

    val preferences: StateFlow<UserPreferences> = prefsRepo.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())

    val activeDocuments: StateFlow<List<DocumentEntity>> = repo.observeActiveDocuments()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recentDocuments: StateFlow<List<DocumentEntity>> = repo.observeRecentDocuments()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favoriteDocuments: StateFlow<List<DocumentEntity>> = repo.observeFavorites()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val lockedDocuments: StateFlow<List<DocumentEntity>> = repo.observeLockedDocuments()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val trashedDocuments: StateFlow<List<DocumentEntity>> = repo.observeTrashedDocuments()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val folders: StateFlow<List<FolderEntity>> = repo.observeFolders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val signatures: StateFlow<List<SignatureEntity>> = repo.observeSignatures()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recentPdfExports: StateFlow<List<ExportHistoryEntity>> = repo.observeRecentPdfExports()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recentExports: StateFlow<List<ExportHistoryEntity>> = repo.observeRecentExports()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val latestDraft: StateFlow<ScanSessionEntity?> = repo.observeLatestDraft()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _storageSummary = MutableStateFlow(StorageSummary())
    val storageSummary: StateFlow<StorageSummary> = _storageSummary.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _busyLabel = MutableStateFlow("")
    val busyLabel: StateFlow<String> = _busyLabel.asStateFlow()

    private val _pendingCrop = MutableStateFlow<PendingCropDraft?>(null)
    val pendingCrop: StateFlow<PendingCropDraft?> = _pendingCrop.asStateFlow()

    private val _batchItems = MutableStateFlow<List<BatchCaptureItem>>(emptyList())
    val batchItems: StateFlow<List<BatchCaptureItem>> = _batchItems.asStateFlow()

    private val _idCardFrontPath = MutableStateFlow<String?>(null)
    val idCardFrontPath: StateFlow<String?> = _idCardFrontPath.asStateFlow()

    private val _vaultUnlocked = MutableStateFlow(false)
    val vaultUnlocked: StateFlow<Boolean> = _vaultUnlocked.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    private var lastActivityMs: Long = System.currentTimeMillis()

    init {
        refreshStorageSummary()
        viewModelScope.launch {
            runCatching {
                repo.purgeExpiredTrash(preferences.value.trashRetentionDays)
                repo.reconcileStorage()
            }
        }
    }

    fun emitMessage(msg: String) {
        _snackbarMessages.tryEmit(msg)
    }

    fun recordUserActivity() {
        lastActivityMs = System.currentTimeMillis()
    }

    fun checkInactivityAutoLock() {
        val mins = preferences.value.autoLockMinutes
        if (mins > 0 && _vaultUnlocked.value) {
            val elapsedMs = System.currentTimeMillis() - lastActivityMs
            if (elapsedMs > mins * 60_000L) {
                _vaultUnlocked.value = false
            }
        }
    }

    fun setVaultUnlocked(unlocked: Boolean) {
        _vaultUnlocked.value = unlocked
        if (unlocked) recordUserActivity()
    }

    fun refreshStorageSummary() {
        viewModelScope.launch {
            _storageSummary.value = repo.getStorageSummary()
        }
    }

    fun observeDocument(docId: Long): Flow<DocumentEntity?> = repo.observeDocumentById(docId)
    fun observePages(docId: Long): Flow<List<DocumentPageEntity>> = repo.observePages(docId)
    fun observePage(pageId: Long): Flow<DocumentPageEntity?> = repo.observePage(pageId)
    fun observeOcrForDocument(docId: Long): Flow<List<OcrResultEntity>> = repo.observeOcrForDocument(docId)
    fun observeDocumentsInFolder(folderId: Long): Flow<List<DocumentEntity>> = repo.observeDocumentsInFolder(folderId)
    fun searchDocuments(query: String): Flow<List<DocumentEntity>> = repo.searchDocuments(query)

    fun setPendingCrop(draft: PendingCropDraft?) {
        _pendingCrop.value = draft
    }

    fun clearIdCardFront() {
        _idCardFrontPath.value = null
    }

    fun clearBatchItems() {
        _batchItems.value = emptyList()
    }

    fun removeBatchItem(itemId: Long) {
        _batchItems.value = _batchItems.value.filterNot { it.id == itemId }
    }

    /**
     * Handles a newly captured camera file according to active ScanMode & batch setting.
     */
    fun handleCapturedPhoto(
        capturedFile: File,
        detectedQuad: NormalizedQuad?,
        scanMode: ScanMode,
        isBatchMode: Boolean,
        targetDocumentId: Long?,
        onNavigateToCrop: () -> Unit,
        onNavigateToDocument: (Long) -> Unit
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            _busyLabel.value = "Analyzing capture…"
            try {
                val bmp = withContext(Dispatchers.IO) {
                    storage.decodeSampledBitmap(capturedFile.absolutePath, 2200)
                } ?: throw IllegalStateException("Captured image could not be decoded")

                val quad = detectedQuad ?: withContext(Dispatchers.Default) {
                    container.documentDetector.detectFromBitmap(bmp, scanMode).quad
                } ?: NormalizedQuad.DEFAULT_INSET

                val prefs = preferences.value

                when {
                    scanMode == ScanMode.ID_CARD -> {
                        val rectified = withContext(Dispatchers.Default) {
                            PerspectiveCorrector.warpPerspective(bmp, quad)
                        }
                        val front = _idCardFrontPath.value
                        if (front == null) {
                            val frontFile = File(storage.tempDir, "id_front_${System.currentTimeMillis()}.jpg")
                            withContext(Dispatchers.IO) { storage.saveBitmapJpeg(rectified, frontFile, 92) }
                            _idCardFrontPath.value = frontFile.absolutePath
                            rectified.recycle()
                            bmp.recycle()
                            emitMessage("Front side captured! Now scan the back of the ID card.")
                        } else {
                            val frontBmp = withContext(Dispatchers.IO) { storage.decodeSampledBitmap(front, 1600) }
                            if (frontBmp != null) {
                                val combined = withContext(Dispatchers.Default) {
                                    val a4 = PerspectiveCorrector.composeIdCardA4(frontBmp, rectified, verticalLayout = true)
                                    val enhanced = ImageEnhancementEngine.applyEnhancements(a4, prefs.defaultFilter)
                                    a4.recycle()
                                    enhanced
                                }
                                val docId = targetDocumentId ?: repo.createDocument(
                                    name = repo.generateSmartName(prefs.namingPattern, DocumentCategory.IDENTITY),
                                    category = DocumentCategory.IDENTITY
                                )
                                repo.addPageToDocument(docId, combined, combined, NormalizedQuad.FULL, prefs.defaultFilter)
                                frontBmp.recycle()
                                combined.recycle()
                                File(front).delete()
                                _idCardFrontPath.value = null
                                rectified.recycle()
                                bmp.recycle()
                                refreshStorageSummary()
                                emitMessage("ID Card front & back combined onto A4!")
                                onNavigateToDocument(docId)
                            }
                        }
                    }

                    scanMode == ScanMode.BOOK -> {
                        val rectified = withContext(Dispatchers.Default) {
                            PerspectiveCorrector.warpPerspective(bmp, quad)
                        }
                        val (left, right) = withContext(Dispatchers.Default) {
                            PerspectiveCorrector.splitBookSpread(rectified)
                        }
                        val leftEnh = withContext(Dispatchers.Default) {
                            ImageEnhancementEngine.applyEnhancements(left, prefs.defaultFilter)
                        }
                        val rightEnh = withContext(Dispatchers.Default) {
                            ImageEnhancementEngine.applyEnhancements(right, prefs.defaultFilter)
                        }
                        val docId = targetDocumentId ?: repo.createDocument(
                            name = repo.generateSmartName(prefs.namingPattern, DocumentCategory.EDUCATION),
                            category = DocumentCategory.EDUCATION
                        )
                        repo.addPageToDocument(docId, left, leftEnh, NormalizedQuad.FULL, prefs.defaultFilter)
                        repo.addPageToDocument(docId, right, rightEnh, NormalizedQuad.FULL, prefs.defaultFilter)
                        left.recycle(); right.recycle(); leftEnh.recycle(); rightEnh.recycle(); rectified.recycle(); bmp.recycle()
                        refreshStorageSummary()
                        emitMessage("Book spread split into 2 pages with gutter cleanup")
                        onNavigateToDocument(docId)
                    }

                    isBatchMode -> {
                        val processed = withContext(Dispatchers.Default) {
                            val warped = PerspectiveCorrector.warpPerspective(bmp, quad)
                            val enh = if (prefs.autoEnhancement) {
                                ImageEnhancementEngine.applyEnhancements(warped, prefs.defaultFilter)
                            } else warped
                            if (enh !== warped) warped.recycle()
                            enh
                        }
                        val stamp = System.currentTimeMillis()
                        val procFile = File(storage.tempDir, "batch_proc_$stamp.jpg")
                        val thumbFile = File(storage.tempDir, "batch_thumb_$stamp.jpg")
                        withContext(Dispatchers.IO) {
                            storage.saveBitmapJpeg(processed, procFile, 90)
                            storage.createThumbnail(processed, thumbFile, 300)
                        }
                        processed.recycle()
                        bmp.recycle()
                        _batchItems.value = _batchItems.value + BatchCaptureItem(
                            originalPath = capturedFile.absolutePath,
                            processedPath = procFile.absolutePath,
                            thumbPath = thumbFile.absolutePath,
                            quad = quad
                        )
                        emitMessage("Page ${_batchItems.value.size} added to batch")
                    }

                    else -> {
                        bmp.recycle()
                        _pendingCrop.value = PendingCropDraft(
                            sourceImagePath = capturedFile.absolutePath,
                            initialQuad = quad,
                            targetDocumentId = targetDocumentId,
                            scanMode = scanMode,
                            isBatch = false
                        )
                        onNavigateToCrop()
                    }
                }
            } catch (e: Exception) {
                emitMessage("Capture failed: ${e.message ?: "Unknown error"}")
            } finally {
                _isBusy.value = false
                _busyLabel.value = ""
            }
        }
    }

    fun finishBatchSession(targetDocumentId: Long?, onDocumentReady: (Long) -> Unit) {
        val items = _batchItems.value
        if (items.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            _busyLabel.value = "Saving ${items.size} scanned pages…"
            try {
                val prefs = preferences.value
                val docId = targetDocumentId ?: repo.createDocument(
                    name = repo.generateSmartName(prefs.namingPattern),
                    category = DocumentCategory.OTHER
                )
                for (item in items) {
                    val orig = withContext(Dispatchers.IO) { storage.decodeSampledBitmap(item.originalPath, 2200) }
                    val proc = withContext(Dispatchers.IO) { storage.decodeSampledBitmap(item.processedPath, 2200) }
                    if (orig != null && proc != null) {
                        repo.addPageToDocument(docId, orig, proc, item.quad, prefs.defaultFilter)
                        orig.recycle()
                        proc.recycle()
                    }
                }
                _batchItems.value = emptyList()
                refreshStorageSummary()
                emitMessage("Saved ${items.size} pages")
                onDocumentReady(docId)
            } catch (e: Exception) {
                emitMessage("Failed to save batch: ${e.message}")
            } finally {
                _isBusy.value = false
                _busyLabel.value = ""
            }
        }
    }

    /**
     * Confirms crop coordinates from the Manual Crop Editor, applies perspective warp & default enhancement,
     * persists to Room, and routes to the Enhancement Editor.
     */
    fun confirmCropAndProcess(
        quad: NormalizedQuad,
        rotationDegrees: Int,
        onPageReady: (documentId: Long, pageId: Long) -> Unit
    ) {
        val draft = _pendingCrop.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            _busyLabel.value = "Applying perspective correction…"
            try {
                val orig = withContext(Dispatchers.IO) {
                    storage.decodeSampledBitmap(draft.sourceImagePath, 2200)
                } ?: throw IllegalStateException("Original image unavailable")

                val prefs = preferences.value
                val defaultFilter = when (draft.scanMode) {
                    ScanMode.RECEIPT -> FilterType.RECEIPT_ENHANCE
                    ScanMode.WHITEBOARD -> FilterType.WHITE_PAPER
                    ScanMode.PHOTO -> FilterType.PHOTO_ENHANCE
                    else -> if (prefs.autoEnhancement) prefs.defaultFilter else FilterType.ORIGINAL
                }
                val warped = withContext(Dispatchers.Default) {
                    PerspectiveCorrector.warpPerspective(orig, quad, rotationDegrees)
                }
                val enhanced = withContext(Dispatchers.Default) {
                    ImageEnhancementEngine.applyEnhancements(warped, defaultFilter)
                }
                if (enhanced !== warped) warped.recycle()

                val existingPageId = draft.existingPageId
                if (existingPageId != null) {
                    val existing = repo.getPageById(existingPageId)
                    if (existing != null) {
                        val updated = repo.updatePageProcessedImage(
                            existing,
                            enhanced,
                            quad,
                            defaultFilter,
                            EnhancementParams.fromJson(existing.enhancementParameters),
                            rotationDegrees
                        )
                        orig.recycle(); enhanced.recycle()
                        _pendingCrop.value = null
                        refreshStorageSummary()
                        onPageReady(updated.documentId, updated.id)
                        return@launch
                    }
                }

                val category = when (draft.scanMode) {
                    ScanMode.RECEIPT -> DocumentCategory.RECEIPTS
                    ScanMode.ID_CARD -> DocumentCategory.IDENTITY
                    else -> DocumentCategory.OTHER
                }
                val docId = draft.targetDocumentId ?: repo.createDocument(
                    name = repo.generateSmartName(prefs.namingPattern, category),
                    category = category
                )
                val page = repo.addPageToDocument(
                    documentId = docId,
                    originalBitmap = orig,
                    processedBitmap = enhanced,
                    cropQuad = quad,
                    filterType = defaultFilter,
                    rotation = rotationDegrees
                )
                orig.recycle()
                enhanced.recycle()
                _pendingCrop.value = null
                refreshStorageSummary()
                onPageReady(docId, page.id)
            } catch (e: Exception) {
                emitMessage("Crop failed: ${e.message}")
            } finally {
                _isBusy.value = false
                _busyLabel.value = ""
            }
        }
    }

    /**
     * Imports 1 or more images selected via Android Photo Picker (zero storage permission required).
     */
    fun importImagesFromUris(uris: List<Uri>, targetDocumentId: Long? = null, onDone: (Long) -> Unit) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            _busyLabel.value = "Importing ${uris.size} image(s)…"
            try {
                val prefs = preferences.value
                val docId = targetDocumentId ?: repo.createDocument(
                    name = repo.generateSmartName(prefs.namingPattern),
                    category = DocumentCategory.OTHER
                )
                var imported = 0
                for (uri in uris) {
                    val bmp = withContext(Dispatchers.IO) { storage.decodeBitmapFromUri(uri, 2200) } ?: continue
                    val quad = if (prefs.autoCrop) {
                        withContext(Dispatchers.Default) {
                            container.documentDetector.detectFromBitmap(bmp).quad
                        } ?: NormalizedQuad.FULL
                    } else NormalizedQuad.FULL
                    val processed = withContext(Dispatchers.Default) {
                        val warped = if (quad != NormalizedQuad.FULL) PerspectiveCorrector.warpPerspective(bmp, quad) else bmp
                        val enh = if (prefs.autoEnhancement) ImageEnhancementEngine.applyEnhancements(warped, prefs.defaultFilter) else warped
                        if (warped !== bmp && warped !== enh) warped.recycle()
                        enh
                    }
                    repo.addPageToDocument(docId, bmp, processed, quad, prefs.defaultFilter)
                    if (processed !== bmp) processed.recycle()
                    bmp.recycle()
                    imported++
                }
                refreshStorageSummary()
                if (imported > 0) {
                    emitMessage("Imported $imported page(s)")
                    onDone(docId)
                } else {
                    emitMessage("Could not decode selected image(s)")
                }
            } catch (e: Exception) {
                emitMessage("Import failed: ${e.message}")
            } finally {
                _isBusy.value = false
                _busyLabel.value = ""
            }
        }
    }

    /**
     * Imports a PDF selected via Storage Access Framework (SAF) into an editable ApexScan document.
     */
    fun importPdfFromUri(uri: Uri, onDone: (Long) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            _busyLabel.value = "Importing PDF pages…"
            try {
                val tempPdf = File(storage.tempDir, "import_${System.currentTimeMillis()}.pdf")
                withContext(Dispatchers.IO) { storage.copyUriToFile(uri, tempPdf) }
                val meta = runCatching { container.pdfEngine.readPdfMetadata(tempPdf) }.getOrNull()
                val imgFiles = container.pdfEngine.pdfToImageFiles(tempPdf, File(storage.tempDir, "pdf_pages_${System.currentTimeMillis()}"))
                if (imgFiles.isEmpty()) {
                    tempPdf.delete()
                    throw IllegalStateException("PDF is encrypted, empty, or corrupted")
                }
                val docId = repo.createDocument(
                    name = meta?.title?.ifBlank { null } ?: "Imported_PDF_${System.currentTimeMillis() / 1000}",
                    category = DocumentCategory.OTHER
                )
                for (f in imgFiles) {
                    val bmp = withContext(Dispatchers.IO) { storage.decodeSampledBitmap(f.absolutePath, 2000) } ?: continue
                    repo.addPageToDocument(docId, bmp, bmp, NormalizedQuad.FULL, FilterType.ORIGINAL)
                    bmp.recycle()
                    f.delete()
                }
                tempPdf.delete()
                refreshStorageSummary()
                emitMessage("Imported PDF (${imgFiles.size} pages)")
                onDone(docId)
            } catch (e: Exception) {
                emitMessage("PDF import failed: ${e.message}")
            } finally {
                _isBusy.value = false
                _busyLabel.value = ""
            }
        }
    }

    /**
     * Saves edited page bitmap & non-destructive parameters from the Enhancement Editor.
     */
    fun savePageEnhancement(
        page: DocumentPageEntity,
        filterType: FilterType,
        params: EnhancementParams,
        rotation: Int,
        renderedOverlayBitmap: Bitmap? = null,
        redactRects: List<RectF> = emptyList(),
        blurRects: List<RectF> = emptyList(),
        inpaintRects: List<RectF> = emptyList(),
        onSaved: () -> Unit
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            _busyLabel.value = "Applying enhancements…"
            try {
                val resultBmp = renderedOverlayBitmap ?: withContext(Dispatchers.Default) {
                    val orig = storage.decodeSampledBitmap(page.originalImagePath, 2200)
                        ?: throw IllegalStateException("Source image not found")
                    val quad = NormalizedQuad.fromJson(page.cropCoordinates)
                    val warped = PerspectiveCorrector.warpPerspective(orig, quad, rotation)
                    orig.recycle()
                    var current = ImageEnhancementEngine.applyEnhancements(warped, filterType, params)
                    if (current !== warped) warped.recycle()
                    if (inpaintRects.isNotEmpty()) {
                        val cleaned = ImageEnhancementEngine.inpaintMaskRegions(current, inpaintRects)
                        current.recycle()
                        current = cleaned
                    }
                    if (redactRects.isNotEmpty() || blurRects.isNotEmpty()) {
                        val redacted = ImageEnhancementEngine.applyPermanentRedactionsAndBlurs(current, redactRects, blurRects)
                        current.recycle()
                        current = redacted
                    }
                    current
                }
                repo.updatePageProcessedImage(
                    page = page,
                    processedBitmap = resultBmp,
                    cropQuad = NormalizedQuad.fromJson(page.cropCoordinates),
                    filterType = filterType,
                    params = params,
                    rotation = rotation
                )
                resultBmp.recycle()
                refreshStorageSummary()
                emitMessage("Page saved")
                onSaved()
            } catch (e: Exception) {
                emitMessage("Save failed: ${e.message}")
            } finally {
                _isBusy.value = false
                _busyLabel.value = ""
            }
        }
    }

    fun applyFilterToAllPages(documentId: Long, filterType: FilterType) {
        viewModelScope.launch {
            _isBusy.value = true
            _busyLabel.value = "Applying ${filterType.label} to all pages…"
            try {
                val pages = repo.getPages(documentId)
                for (page in pages) {
                    val orig = withContext(Dispatchers.IO) { storage.decodeSampledBitmap(page.originalImagePath, 2000) } ?: continue
                    val quad = NormalizedQuad.fromJson(page.cropCoordinates)
                    val params = EnhancementParams.fromJson(page.enhancementParameters)
                    val processed = withContext(Dispatchers.Default) {
                        val warped = PerspectiveCorrector.warpPerspective(orig, quad, page.rotation)
                        orig.recycle()
                        val enh = ImageEnhancementEngine.applyEnhancements(warped, filterType, params)
                        if (enh !== warped) warped.recycle()
                        enh
                    }
                    repo.updatePageProcessedImage(page, processed, quad, filterType, params, page.rotation)
                    processed.recycle()
                }
                refreshStorageSummary()
                emitMessage("Applied ${filterType.label} to ${pages.size} page(s)")
            } catch (e: Exception) {
                emitMessage("Batch filter failed: ${e.message}")
            } finally {
                _isBusy.value = false
                _busyLabel.value = ""
            }
        }
    }

    fun runOcrForDocument(documentId: Long, language: OcrLanguage, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            _busyLabel.value = "Running on-device OCR (${language.label})…"
            try {
                val pages = repo.getPages(documentId)
                var recognizedPages = 0
                for ((idx, page) in pages.withIndex()) {
                    _busyLabel.value = "Recognizing text on page ${idx + 1}/${pages.size}…"
                    val bmp = withContext(Dispatchers.IO) { storage.decodeSampledBitmap(page.processedImagePath, 2000) } ?: continue
                    val result = container.ocrEngine.recognizeText(bmp, language)
                    bmp.recycle()
                    repo.saveOcrResult(page.id, result.fullText, result.languageCode, result.boxesToJson())
                    if (result.fullText.isNotBlank()) recognizedPages++
                }
                emitMessage(
                    if (recognizedPages > 0) "OCR completed on $recognizedPages/${pages.size} page(s)"
                    else "No readable text detected on these pages"
                )
                onComplete()
            } catch (e: Exception) {
                emitMessage("OCR error: ${e.message ?: "Model unavailable"}")
            } finally {
                _isBusy.value = false
                _busyLabel.value = ""
            }
        }
    }

    fun updateOcrText(pageId: Long, newText: String, language: String) {
        viewModelScope.launch {
            repo.saveOcrResult(pageId, newText, language)
            emitMessage("OCR text updated")
        }
    }

    fun exportDocument(
        documentId: Long,
        format: ExportFormat,
        config: PdfExportConfig,
        selectedPageIds: Set<Long>? = null,
        saveToDownloads: Boolean = false,
        onExported: (File) -> Unit
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            _busyLabel.value = "Generating ${format.label}…"
            try {
                val doc = repo.getDocumentById(documentId) ?: throw IllegalStateException("Document not found")
                val allPages = repo.getPages(documentId)
                val pages = if (!selectedPageIds.isNullOrEmpty()) allPages.filter { it.id in selectedPageIds } else allPages
                val ocrMap = repo.getOcrForDocument(documentId).associateBy { it.pageId }
                val file = container.exportEngine.exportDocument(
                    documentName = doc.name,
                    pages = pages,
                    ocrResults = ocrMap,
                    format = format,
                    pdfConfig = config
                )
                repo.recordExport(documentId, format.name, file)
                if (saveToDownloads) {
                    withContext(Dispatchers.IO) {
                        storage.saveToDownloads(file, file.name, format.mimeType)
                    }
                    emitMessage("Saved to Downloads/ApexScan/${file.name}")
                } else {
                    emitMessage("Exported ${file.name}")
                }
                refreshStorageSummary()
                onExported(file)
            } catch (e: Exception) {
                emitMessage("Export failed: ${e.message}")
            } finally {
                _isBusy.value = false
                _busyLabel.value = ""
            }
        }
    }

    // Document & folder management shortcuts
    fun toggleFavorite(doc: DocumentEntity) = viewModelScope.launch { repo.setFavorite(doc.id, !doc.isFavorite) }
    fun setLocked(docId: Long, locked: Boolean) = viewModelScope.launch {
        repo.setLocked(docId, locked)
        emitMessage(if (locked) "Moved to Secure Vault" else "Removed from Secure Vault")
    }
    fun moveToFolder(docId: Long, folderId: Long?) = viewModelScope.launch {
        repo.moveToFolder(docId, folderId)
        emitMessage("Document moved")
    }
    fun renameDocument(docId: Long, name: String, description: String, category: DocumentCategory) = viewModelScope.launch {
        repo.renameDocument(docId, name, description, category)
        emitMessage("Document updated")
    }
    fun softDeleteDocument(docId: Long) = viewModelScope.launch {
        repo.softDeleteDocument(docId)
        emitMessage("Moved to Trash")
    }
    fun restoreDocument(docId: Long) = viewModelScope.launch {
        repo.restoreDocument(docId)
        emitMessage("Document restored")
    }
    fun deletePermanently(docId: Long) = viewModelScope.launch {
        repo.deleteDocumentPermanently(docId)
        refreshStorageSummary()
        emitMessage("Permanently deleted")
    }
    fun emptyTrash() = viewModelScope.launch {
        repo.emptyTrash()
        refreshStorageSummary()
        emitMessage("Trash emptied")
    }
    fun copyDocument(docId: Long) = viewModelScope.launch {
        repo.copyDocument(docId)
        refreshStorageSummary()
        emitMessage("Document duplicated")
    }
    fun markOpened(docId: Long) = viewModelScope.launch { repo.markOpened(docId) }
    fun deletePage(page: DocumentPageEntity) = viewModelScope.launch {
        repo.deletePage(page)
        refreshStorageSummary()
        emitMessage("Page deleted")
    }
    fun duplicatePage(page: DocumentPageEntity) = viewModelScope.launch {
        repo.duplicatePage(page)
        refreshStorageSummary()
        emitMessage("Page duplicated")
    }
    fun reorderPages(documentId: Long, orderedIds: List<Long>) = viewModelScope.launch {
        repo.reorderPages(documentId, orderedIds)
    }
    fun splitPages(sourceDocId: Long, pageIds: Set<Long>, newName: String, onCreated: (Long) -> Unit) = viewModelScope.launch {
        val created = repo.splitPagesToNewDocument(sourceDocId, pageIds, newName)
        if (created != null) {
            refreshStorageSummary()
            emitMessage("Split ${pageIds.size} page(s) into $newName")
            onCreated(created)
        }
    }

    fun createFolder(name: String, color: Long = 0xFF2563EBL) = viewModelScope.launch {
        if (name.isBlank()) return@launch
        repo.createFolder(name, color)
        emitMessage("Folder '$name' created")
    }
    fun renameFolder(folder: FolderEntity, newName: String) = viewModelScope.launch {
        repo.renameFolder(folder, newName)
    }
    fun deleteFolder(folderId: Long) = viewModelScope.launch {
        repo.deleteFolder(folderId)
        emitMessage("Folder deleted (documents preserved)")
    }

    // Signatures
    fun saveDrawnSignature(name: String, bitmap: Bitmap) = viewModelScope.launch {
        repo.saveSignature(name, bitmap)
        refreshStorageSummary()
        emitMessage("Signature saved")
    }
    fun importSignatureFromUri(name: String, uri: Uri, inkColor: Int) = viewModelScope.launch {
        val bmp = withContext(Dispatchers.IO) { storage.decodeBitmapFromUri(uri, 1024) }
        if (bmp == null) {
            emitMessage("Unable to load signature image")
            return@launch
        }
        val transparent = withContext(Dispatchers.Default) {
            ImageEnhancementEngine.extractTransparentSignature(bmp, inkColor)
        }
        bmp.recycle()
        repo.saveSignature(name, transparent)
        transparent.recycle()
        refreshStorageSummary()
        emitMessage("Signature background removed & saved")
    }
    fun renameSignature(sig: SignatureEntity, name: String) = viewModelScope.launch { repo.renameSignature(sig, name) }
    fun deleteSignature(sig: SignatureEntity) = viewModelScope.launch {
        repo.deleteSignature(sig)
        refreshStorageSummary()
        emitMessage("Signature deleted")
    }

    // Backup & Restore
    fun createLocalBackup(password: String?, onCreated: (File) -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            _busyLabel.value = if (password.isNullOrBlank()) "Creating ZIP backup…" else "Encrypting backup (AES-256-GCM)…"
            try {
                val file = repo.createBackup(password?.ifBlank { null })
                refreshStorageSummary()
                emitMessage("Backup created: ${file.name}")
                onCreated(file)
            } catch (e: Exception) {
                emitMessage("Backup failed: ${e.message}")
            } finally {
                _isBusy.value = false
                _busyLabel.value = ""
            }
        }
    }

    fun restoreBackupFile(file: File, password: String?) {
        viewModelScope.launch {
            _isBusy.value = true
            _busyLabel.value = "Validating & restoring backup…"
            try {
                val count = repo.restoreBackup(file, password?.ifBlank { null })
                refreshStorageSummary()
                emitMessage("Restored $count document(s)")
            } catch (e: Exception) {
                emitMessage("Restore failed: ${e.message ?: "Incorrect password or corrupted archive"}")
            } finally {
                _isBusy.value = false
                _busyLabel.value = ""
            }
        }
    }

    fun clearTempCache() = viewModelScope.launch {
        val freed = withContext(Dispatchers.IO) { storage.clearTempFiles() }
        refreshStorageSummary()
        emitMessage("Cleared ${StorageManager.formatBytes(freed)} of temporary files")
    }

    fun reconcileStorage() = viewModelScope.launch {
        val removed = repo.reconcileStorage()
        refreshStorageSummary()
        emitMessage("Storage verified ($removed orphaned folders cleaned)")
    }

    // Preferences setters
    fun completeOnboarding() = viewModelScope.launch { prefsRepo.setOnboardingCompleted(true) }
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    fun setDynamicColors(enabled: Boolean) = viewModelScope.launch { prefsRepo.setDynamicColors(enabled) }
    fun setGridView(isGrid: Boolean) = viewModelScope.launch { prefsRepo.setGridView(isGrid) }
    fun setSortOrder(order: SortOrder) = viewModelScope.launch { prefsRepo.setSortOrder(order) }
    fun setDefaultScanMode(mode: ScanMode) = viewModelScope.launch { prefsRepo.setDefaultScanMode(mode) }
    fun setAutoCapture(v: Boolean) = viewModelScope.launch { prefsRepo.setAutoCapture(v) }
    fun setAutoCrop(v: Boolean) = viewModelScope.launch { prefsRepo.setAutoCrop(v) }
    fun setAutoEnhancement(v: Boolean) = viewModelScope.launch { prefsRepo.setAutoEnhancement(v) }
    fun setDefaultFilter(f: FilterType) = viewModelScope.launch { prefsRepo.setDefaultFilter(f) }
    fun setDefaultPaperSize(s: PaperSize) = viewModelScope.launch { prefsRepo.setDefaultPaperSize(s) }
    fun setDefaultPdfQuality(q: PdfQuality) = viewModelScope.launch { prefsRepo.setDefaultPdfQuality(q) }
    fun setNamingPattern(n: NamingPattern) = viewModelScope.launch { prefsRepo.setNamingPattern(n) }
    fun setOcrLanguage(l: OcrLanguage) = viewModelScope.launch { prefsRepo.setOcrLanguage(l) }
    fun setShutterSound(v: Boolean) = viewModelScope.launch { prefsRepo.setShutterSound(v) }
    fun setVibration(v: Boolean) = viewModelScope.launch { prefsRepo.setVibration(v) }
    fun setFlashPreference(f: FlashPreference) = viewModelScope.launch { prefsRepo.setFlashPreference(f) }
    fun setShowCameraGrid(v: Boolean) = viewModelScope.launch { prefsRepo.setShowCameraGrid(v) }
    fun setAppLanguage(code: String) = viewModelScope.launch { prefsRepo.setAppLanguage(code) }
    fun setBiometricLock(v: Boolean) = viewModelScope.launch { prefsRepo.setBiometricLock(v) }
    fun setAutoLockMinutes(m: Int) = viewModelScope.launch { prefsRepo.setAutoLockMinutes(m) }
    fun setPreventVaultScreenshots(v: Boolean) = viewModelScope.launch { prefsRepo.setPreventVaultScreenshots(v) }
    fun setTrashRetentionDays(d: Int) = viewModelScope.launch { prefsRepo.setTrashRetentionDays(d) }
    fun setScheduledBackup(v: Boolean) = viewModelScope.launch {
        prefsRepo.setScheduledBackup(v)
        MaintenanceBackupWorker.schedule(container.appContext, v)
    }
    fun resetPreferences() = viewModelScope.launch {
        prefsRepo.resetAllPreferences()
        emitMessage("Preferences reset to defaults")
    }

    fun configurePin(pin: String): Boolean {
        val ok = security.setPin(pin)
        if (ok) {
            viewModelScope.launch { prefsRepo.setPinLockEnabled(true) }
            emitMessage("Vault PIN saved securely")
        }
        return ok
    }

    fun verifyPin(pin: String): Boolean = security.verifyPin(pin)
    fun isPinConfigured(): Boolean = security.isPinConfigured()

    // PDF Toolkit execution helper
    fun runPdfToolJob(label: String, action: suspend () -> String) {
        viewModelScope.launch {
            _isBusy.value = true
            _busyLabel.value = label
            try {
                val msg = action()
                refreshStorageSummary()
                emitMessage(msg)
            } catch (e: Exception) {
                emitMessage("PDF tool failed: ${e.message ?: "Invalid or encrypted PDF"}")
            } finally {
                _isBusy.value = false
                _busyLabel.value = ""
            }
        }
    }

    suspend fun loadPdfMetadata(file: File, password: String = ""): Result<PdfMetadataInfo> =
        runCatching { container.pdfEngine.readPdfMetadata(file, password) }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = ApexScanViewModel(container) as T
    }
}
