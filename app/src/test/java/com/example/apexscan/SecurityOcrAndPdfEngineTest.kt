package com.example.apexscan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.apexscan.core.database.DocumentPageEntity
import com.example.apexscan.core.database.OcrResultEntity
import com.example.apexscan.core.ocr.OcrEngine
import com.example.apexscan.core.ocr.OcrPageResult
import com.example.apexscan.core.ocr.OcrTextBox
import com.example.apexscan.core.pdf.DocumentExportEngine
import com.example.apexscan.core.pdf.PdfEngine
import com.example.apexscan.core.pdf.PdfPageInput
import com.example.apexscan.core.security.SecurityManager
import com.example.apexscan.core.storage.StorageManager
import com.example.apexscan.domain.model.ExportFormat
import com.example.apexscan.domain.model.PdfExportConfig
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SecurityOcrAndPdfEngineTest {

    private lateinit var context: Context
    private lateinit var security: SecurityManager
    private lateinit var storage: StorageManager
    private lateinit var pdfEngine: PdfEngine
    private lateinit var exportEngine: DocumentExportEngine

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        security = SecurityManager(context)
        security.clearPin()
        storage = StorageManager(context)
        pdfEngine = PdfEngine(storage)
        exportEngine = DocumentExportEngine(storage, security, pdfEngine)
    }

    @Test
    fun `PIN hashing sets verifies rejects invalid PIN and clears`() {
        assertFalse(security.isPinConfigured())
        assertFalse("Short PIN rejected", security.setPin("123"))
        assertFalse("Non-digit PIN rejected", security.setPin("12ab"))
        assertTrue(security.setPin("4829"))
        assertTrue(security.isPinConfigured())
        assertTrue(security.verifyPin("4829"))
        assertFalse(security.verifyPin("0000"))
        security.clearPin()
        assertFalse(security.isPinConfigured())
    }

    @Test
    fun `vault AES-256-GCM and password backup encryption round-trip cleanly`() {
        val secretPayload = "Sensitive Tax Return 2026 - PAN ABCDE1234F".toByteArray(Charsets.UTF_8)
        val vaultCipher = security.encryptWithVaultKey(secretPayload)
        assertFalse(vaultCipher.contentEquals(secretPayload))
        assertArrayEquals(secretPayload, security.decryptWithVaultKey(vaultCipher))

        val backupCipher = security.encryptWithPassword(secretPayload, "StrongPass2026")
        assertTrue(security.isEncryptedBackup(backupCipher))
        assertArrayEquals(secretPayload, security.decryptWithPassword(backupCipher, "StrongPass2026"))

        try {
            security.decryptWithPassword(backupCipher, "WrongPassword")
            fail("Expected decryption failure with wrong password")
        } catch (_: Exception) {
            // Expected AEADBadTagException
        }
    }

    @Test
    fun `resolveSafeChild blocks Zip-Slip path traversal entries`() {
        val base = File(storage.tempDir, "zip_slip_test").apply { mkdirs() }
        val safe = security.resolveSafeChild(base, "pages/doc_1_p_1.jpg")
        assertTrue(safe.canonicalPath.startsWith(base.canonicalPath))

        try {
            security.resolveSafeChild(base, "../../etc/passwd")
            fail("Expected SecurityException for path traversal")
        } catch (se: SecurityException) {
            assertTrue(se.message.orEmpty().contains("traversal", ignoreCase = true))
        }
    }

    @Test
    fun `OCR engine extracts structured invoice fields and suggests title`() {
        val sampleText = """
            Apex Hardware Solutions Pvt Ltd
            Invoice No: INV-2026-0419
            Date: 15/08/2026
            GSTIN: 27ABCDE1234F1Z5
            PAN: ABCDE1234F
            Contact: billing@apexhardware.example | +91 98765 43210
            Grand Total: ₹14,850.50
        """.trimIndent()

        val ocr = OcrEngine()
        val fields = ocr.extractStructuredFields(sampleText)
        assertTrue(fields.dates.contains("15/08/2026"))
        assertTrue(fields.invoiceNumbers.any { it.contains("INV-2026-0419") })
        assertTrue(fields.gstins.contains("27ABCDE1234F1Z5"))
        assertTrue(fields.pans.contains("ABCDE1234F"))
        assertTrue(fields.emails.contains("billing@apexhardware.example"))
        assertTrue(fields.phones.isNotEmpty())
        assertTrue(fields.amounts.any { it.contains("14,850.50") })

        val suggested = ocr.suggestDocumentTitle(sampleText)
        assertEquals("Apex Hardware Solutions Pvt Ltd", suggested)
    }

    @Test
    fun `PDF engine generates searchable encrypted PDF and executes toolkit operations`() = runTest {
        val img1 = createTempScanImage("page1.jpg", Color.WHITE)
        val img2 = createTempScanImage("page2.jpg", Color.LTGRAY)
        val img3 = createTempScanImage("page3.jpg", Color.rgb(240, 248, 255))

        val searchableFile = File(storage.tempDir, "searchable.pdf")
        val config = PdfExportConfig(
            fileName = "Contract",
            title = "Service Agreement",
            author = "ApexScan Tester",
            headerText = "CONFIDENTIAL",
            footerText = "ApexScan",
            addPageNumbers = true,
            watermarkText = "DRAFT",
            includeOcrTextLayer = true
        )
        pdfEngine.generatePdf(
            pages = listOf(
                PdfPageInput(img1.absolutePath, listOf(OcrTextBox("Service Agreement 2026", 0.1f, 0.1f, 0.6f, 0.15f))),
                PdfPageInput(img2.absolutePath, emptyList())
            ),
            config = config,
            outputFile = searchableFile
        )
        assertTrue(searchableFile.exists() && searchableFile.length() > 500)

        val meta = pdfEngine.readPdfMetadata(searchableFile)
        assertEquals(2, meta.pageCount)
        assertEquals("Service Agreement", meta.title)
        assertFalse(meta.isEncrypted)

        // Password protect & unlock
        val lockedPdf = File(storage.tempDir, "locked.pdf")
        pdfEngine.protectPdfWithPassword(searchableFile, "sec1234", restrictPrint = true, restrictCopy = true, outputFile = lockedPdf)
        val lockedMeta = pdfEngine.readPdfMetadata(lockedPdf, "sec1234")
        assertTrue(lockedMeta.isEncrypted)

        val unlockedPdf = File(storage.tempDir, "unlocked.pdf")
        pdfEngine.unlockPdf(lockedPdf, "sec1234", unlockedPdf)
        assertFalse(pdfEngine.readPdfMetadata(unlockedPdf).isEncrypted)

        // Merge with a third single-page PDF
        val singlePdf = File(storage.tempDir, "single.pdf")
        pdfEngine.generatePdf(listOf(PdfPageInput(img3.absolutePath)), PdfExportConfig(), singlePdf)
        val merged = File(storage.tempDir, "merged.pdf")
        pdfEngine.mergePdfs(listOf(searchableFile, singlePdf), merged)
        assertEquals(3, pdfEngine.readPdfMetadata(merged).pageCount)

        // Split 3-page PDF after page 1 -> 1 page + 2 pages
        val (part1, part2) = pdfEngine.splitPdf(merged, 1, storage.tempDir)
        assertEquals(1, pdfEngine.readPdfMetadata(part1).pageCount)
        assertEquals(2, pdfEngine.readPdfMetadata(part2).pageCount)

        // Extract & Delete & Rotate
        val extracted = File(storage.tempDir, "extracted.pdf")
        pdfEngine.extractPages(merged, listOf(1, 3), extracted)
        assertEquals(2, pdfEngine.readPdfMetadata(extracted).pageCount)

        val deleted = File(storage.tempDir, "deleted.pdf")
        pdfEngine.deletePages(merged, setOf(2), deleted)
        assertEquals(2, pdfEngine.readPdfMetadata(deleted).pageCount)

        val rotated = File(storage.tempDir, "rotated.pdf")
        pdfEngine.rotatePdfPages(singlePdf, 90, rotated)
        PDDocument.load(rotated).use { doc ->
            assertEquals(90, doc.getPage(0).rotation)
        }
    }

    @Test
    fun `DocumentExportEngine exports PDF TXT CSV DOCX and ZIP validly`() = runTest {
        val img = createTempScanImage("export_p1.jpg", Color.WHITE)
        val page = DocumentPageEntity(
            id = 10L,
            documentId = 1L,
            pageNumber = 1,
            originalImagePath = img.absolutePath,
            processedImagePath = img.absolutePath,
            thumbnailPath = img.absolutePath
        )
        val ocrBoxes = OcrPageResult(
            fullText = "Item  Qty  Price\nNotebook  2  240",
            languageCode = "en",
            boxes = listOf(OcrTextBox("Notebook 2 240", 0.1f, 0.2f, 0.8f, 0.3f))
        )
        val ocrEntity = OcrResultEntity(
            id = 1L,
            pageId = 10L,
            recognizedText = ocrBoxes.fullText,
            language = "en",
            boundingBoxes = ocrBoxes.boxesToJson()
        )
        val ocrMap = mapOf(10L to ocrEntity)

        val txtFile = exportEngine.exportDocument("Receipt", listOf(page), ocrMap, ExportFormat.TXT)
        assertTrue(txtFile.readText().contains("Notebook"))

        val csvFile = exportEngine.exportDocument("Receipt", listOf(page), ocrMap, ExportFormat.CSV)
        assertTrue(csvFile.readText().contains("Page,Line,Extracted_Content"))
        assertTrue(csvFile.readText().contains("\"Notebook\""))

        val docxFile = exportEngine.exportDocument("Receipt", listOf(page), ocrMap, ExportFormat.DOCX)
        ZipFile(docxFile).use { zip ->
            assertTrue(zip.getEntry("[Content_Types].xml") != null)
            assertTrue(zip.getEntry("word/document.xml") != null)
            val xml = zip.getInputStream(zip.getEntry("word/document.xml")).bufferedReader().readText()
            assertTrue(xml.contains("Notebook"))
        }

        val zipFile = exportEngine.exportDocument("Receipt", listOf(page), ocrMap, ExportFormat.ZIP)
        ZipFile(zipFile).use { zip ->
            assertEquals(1, zip.size())
        }

        val pdfFile = exportEngine.exportDocument("Receipt", listOf(page), ocrMap, ExportFormat.SEARCHABLE_PDF)
        assertTrue(pdfFile.exists() && pdfFile.length() > 400)
    }

    private fun createTempScanImage(name: String, color: Int): File {
        val bmp = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        val file = File(storage.tempDir, name)
        storage.saveBitmapJpeg(bmp, file, 85)
        bmp.recycle()
        return file
    }
}
