package com.example.apexscan.core.pdf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.example.apexscan.core.ocr.OcrTextBox
import com.example.apexscan.core.storage.StorageManager
import com.example.apexscan.domain.model.PaperSize
import com.example.apexscan.domain.model.PdfExportConfig
import com.example.apexscan.domain.model.PdfOrientation
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class PdfPageInput(
    val imagePath: String,
    val ocrBoxes: List<OcrTextBox> = emptyList()
)

data class PdfMetadataInfo(
    val fileName: String,
    val pageCount: Int,
    val fileSizeBytes: Long,
    val title: String,
    val author: String,
    val subject: String,
    val creator: String,
    val isEncrypted: Boolean
)

/**
 * Full-featured local PDF generation and PDF toolkit engine backed by Apache 2.0 PDFBox-Android
 * and Android PdfRenderer. Operates off the main thread and never overwrites source PDFs.
 */
class PdfEngine(private val storage: StorageManager) {

    fun estimatePdfSizeBytes(pageInputs: List<PdfPageInput>, config: PdfExportConfig): Long {
        if (pageInputs.isEmpty()) return 0L
        val qualityFactor = (config.customJpegQuality ?: config.quality.jpegQuality) / 100.0
        val dpiScale = (config.quality.dpi / 200.0).coerceIn(0.6, 2.2)
        val perPageEst = (140_000.0 * qualityFactor * dpiScale).toLong()
        return pageInputs.size * perPageEst + 8_192L
    }

    suspend fun generatePdf(
        pages: List<PdfPageInput>,
        config: PdfExportConfig,
        outputFile: File,
        onProgress: (Float) -> Unit = {}
    ): File = withContext(Dispatchers.IO) {
        require(pages.isNotEmpty()) { "At least one page is required to generate a PDF" }
        outputFile.parentFile?.mkdirs()

        PDDocument().use { document ->
            val info = document.documentInformation
            info.title = config.title.ifBlank { config.fileName }
            info.author = config.author.ifBlank { "ApexScan" }
            info.subject = config.subject
            info.keywords = config.keywords
            info.creator = "ApexScan Smart Document Scanner"
            info.creationDate = Calendar.getInstance()

            val jpegQuality = ((config.customJpegQuality ?: config.quality.jpegQuality).coerceIn(30, 100)) / 100f
            val maxDim = when (config.quality.dpi) {
                150 -> 1240
                200 -> 1654
                300 -> 2480
                else -> 3200
            }

            pages.forEachIndexed { index, input ->
                val bmp = storage.decodeSampledBitmap(input.imagePath, maxDim)
                    ?: throw IllegalStateException("Unable to decode page ${index + 1}")
                try {
                    val pageRect = resolvePageRect(bmp.width, bmp.height, config)
                    val page = PDPage(pageRect)
                    document.addPage(page)

                    val pdImage = JPEGFactory.createFromImage(document, bmp, jpegQuality)
                    val margin = config.marginPts.coerceIn(0f, min(pageRect.width, pageRect.height) * 0.25f)
                    val availW = (pageRect.width - 2 * margin).coerceAtLeast(10f)
                    val availH = (pageRect.height - 2 * margin).coerceAtLeast(10f)

                    val scale = if (config.fillPage) {
                        max(availW / bmp.width, availH / bmp.height)
                    } else {
                        min(availW / bmp.width, availH / bmp.height)
                    }
                    val drawW = bmp.width * scale
                    val drawH = bmp.height * scale
                    val drawX = margin + (availW - drawW) / 2f
                    val drawY = margin + (availH - drawH) / 2f

                    PDPageContentStream(document, page).use { cs ->
                        // 1. Invisible searchable OCR text layer aligned behind image
                        if (config.includeOcrTextLayer && input.ocrBoxes.isNotEmpty()) {
                            cs.beginText()
                            cs.setRenderingMode(RenderingMode.NEITHER)
                            for (box in input.ocrBoxes) {
                                val safeText = sanitizePdfText(box.text)
                                if (safeText.isEmpty()) continue
                                val tx = drawX + box.left * drawW
                                val ty = drawY + (1f - box.bottom) * drawH
                                val boxH = ((box.bottom - box.top) * drawH).coerceIn(6f, 42f)
                                cs.setFont(PDType1Font.HELVETICA, boxH * 0.8f)
                                cs.setTextMatrix(Matrix.getTranslateInstance(tx, ty))
                                runCatching { cs.showText(safeText) }
                            }
                            cs.endText()
                        }

                        // 2. Draw scanned page image
                        cs.drawImage(pdImage, drawX, drawY, drawW, drawH)

                        // 3. Optional Header
                        if (config.headerText.isNotBlank()) {
                            cs.beginText()
                            cs.setRenderingMode(RenderingMode.FILL)
                            cs.setNonStrokingColor(90, 100, 115)
                            cs.setFont(PDType1Font.HELVETICA, 9f)
                            cs.newLineAtOffset(margin.coerceAtLeast(16f), pageRect.height - 14f)
                            cs.showText(sanitizePdfText(config.headerText))
                            cs.endText()
                        }

                        // 4. Optional Footer & Page Number
                        val footerParts = buildList {
                            if (config.footerText.isNotBlank()) add(config.footerText.trim())
                            if (config.addPageNumbers) add("Page ${index + 1} of ${pages.size}")
                        }
                        if (footerParts.isNotEmpty()) {
                            val footerStr = sanitizePdfText(footerParts.joinToString("  •  "))
                            cs.beginText()
                            cs.setRenderingMode(RenderingMode.FILL)
                            cs.setNonStrokingColor(90, 100, 115)
                            cs.setFont(PDType1Font.HELVETICA, 9f)
                            cs.newLineAtOffset(margin.coerceAtLeast(16f), 8f)
                            cs.showText(footerStr)
                            cs.endText()
                        }

                        // 5. Optional Diagonal Watermark
                        if (config.watermarkText.isNotBlank()) {
                            drawWatermark(cs, pageRect, config.watermarkText)
                        }
                    }
                } finally {
                    bmp.recycle()
                }
                onProgress((index + 1).toFloat() / pages.size)
            }

            // 6. Optional Password Encryption
            if (config.password.isNotBlank()) {
                val permissions = AccessPermission().apply {
                    setCanPrint(!config.restrictPrinting)
                    setCanExtractContent(!config.restrictCopying)
                }
                val policy = StandardProtectionPolicy(config.password, config.password, permissions).apply {
                    encryptionKeyLength = 128
                }
                document.protect(policy)
            }

            document.save(outputFile)
        }
        outputFile
    }

    suspend fun mergePdfs(inputFiles: List<File>, outputFile: File): File = withContext(Dispatchers.IO) {
        require(inputFiles.size >= 2) { "Select at least 2 PDF files to merge" }
        outputFile.parentFile?.mkdirs()
        val merger = PDFMergerUtility()
        merger.destinationFileName = outputFile.absolutePath
        inputFiles.forEach { file ->
            require(file.exists()) { "Missing input file: ${file.name}" }
            merger.addSource(file)
        }
        merger.mergeDocuments(null)
        outputFile
    }

    suspend fun splitPdf(inputFile: File, splitAfterPageOneBased: Int, outputDir: File): Pair<File, File> =
        withContext(Dispatchers.IO) {
            outputDir.mkdirs()
            PDDocument.load(inputFile).use { src ->
                val total = src.numberOfPages
                require(total >= 2) { "PDF must have at least 2 pages to split" }
                val splitAt = splitAfterPageOneBased.coerceIn(1, total - 1)
                val baseName = inputFile.nameWithoutExtension
                val part1 = File(outputDir, "${baseName}_part1_p1-$splitAt.pdf")
                val part2 = File(outputDir, "${baseName}_part2_p${splitAt + 1}-$total.pdf")

                PDDocument().use { d1 ->
                    for (i in 0 until splitAt) d1.importPage(src.getPage(i))
                    d1.save(part1)
                }
                PDDocument().use { d2 ->
                    for (i in splitAt until total) d2.importPage(src.getPage(i))
                    d2.save(part2)
                }
                part1 to part2
            }
        }

    suspend fun extractPages(inputFile: File, oneBasedPages: List<Int>, outputFile: File): File =
        withContext(Dispatchers.IO) {
            outputFile.parentFile?.mkdirs()
            PDDocument.load(inputFile).use { src ->
                val valid = oneBasedPages.map { it - 1 }.filter { it in 0 until src.numberOfPages }.distinct()
                require(valid.isNotEmpty()) { "No valid pages selected" }
                PDDocument().use { dst ->
                    valid.forEach { idx -> dst.importPage(src.getPage(idx)) }
                    dst.save(outputFile)
                }
            }
            outputFile
        }

    suspend fun deletePages(inputFile: File, oneBasedPagesToDelete: Set<Int>, outputFile: File): File =
        withContext(Dispatchers.IO) {
            outputFile.parentFile?.mkdirs()
            PDDocument.load(inputFile).use { src ->
                val keep = (1..src.numberOfPages).filter { it !in oneBasedPagesToDelete }
                require(keep.isNotEmpty()) { "Cannot delete all pages from a PDF" }
                PDDocument().use { dst ->
                    keep.forEach { p -> dst.importPage(src.getPage(p - 1)) }
                    dst.save(outputFile)
                }
            }
            outputFile
        }

    suspend fun rotatePdfPages(inputFile: File, rotationDegrees: Int, outputFile: File): File =
        withContext(Dispatchers.IO) {
            outputFile.parentFile?.mkdirs()
            PDDocument.load(inputFile).use { doc ->
                for (i in 0 until doc.numberOfPages) {
                    val page = doc.getPage(i)
                    page.rotation = (page.rotation + rotationDegrees) % 360
                }
                doc.save(outputFile)
            }
            outputFile
        }

    suspend fun addWatermarkToPdf(inputFile: File, watermarkText: String, outputFile: File): File =
        withContext(Dispatchers.IO) {
            require(watermarkText.isNotBlank()) { "Watermark text cannot be empty" }
            outputFile.parentFile?.mkdirs()
            PDDocument.load(inputFile).use { doc ->
                for (i in 0 until doc.numberOfPages) {
                    val page = doc.getPage(i)
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        drawWatermark(cs, page.mediaBox, watermarkText)
                    }
                }
                doc.save(outputFile)
            }
            outputFile
        }

    suspend fun addPageNumbersToPdf(inputFile: File, outputFile: File): File = withContext(Dispatchers.IO) {
        outputFile.parentFile?.mkdirs()
        PDDocument.load(inputFile).use { doc ->
            val total = doc.numberOfPages
            for (i in 0 until total) {
                val page = doc.getPage(i)
                val box = page.mediaBox
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.beginText()
                    cs.setNonStrokingColor(80, 90, 105)
                    cs.setFont(PDType1Font.HELVETICA, 10f)
                    cs.newLineAtOffset(box.width / 2f - 28f, 14f)
                    cs.showText("Page ${i + 1} / $total")
                    cs.endText()
                }
            }
            doc.save(outputFile)
        }
        outputFile
    }

    suspend fun protectPdfWithPassword(
        inputFile: File,
        password: String,
        restrictPrint: Boolean = false,
        restrictCopy: Boolean = false,
        outputFile: File
    ): File = withContext(Dispatchers.IO) {
        require(password.length >= 4) { "Password must be at least 4 characters" }
        outputFile.parentFile?.mkdirs()
        PDDocument.load(inputFile).use { doc ->
            val ap = AccessPermission().apply {
                setCanPrint(!restrictPrint)
                setCanExtractContent(!restrictCopy)
            }
            val spp = StandardProtectionPolicy(password, password, ap).apply {
                encryptionKeyLength = 128
            }
            doc.protect(spp)
            doc.save(outputFile)
        }
        outputFile
    }

    suspend fun unlockPdf(inputFile: File, password: String, outputFile: File): File = withContext(Dispatchers.IO) {
        outputFile.parentFile?.mkdirs()
        PDDocument.load(inputFile, password).use { doc ->
            doc.isAllSecurityToBeRemoved = true
            doc.save(outputFile)
        }
        outputFile
    }

    suspend fun compressPdf(inputFile: File, outputFile: File, jpegQuality: Int = 55, maxRenderWidth: Int = 1100): File =
        withContext(Dispatchers.IO) {
            outputFile.parentFile?.mkdirs()
            val images = pdfToBitmaps(inputFile, maxRenderWidth)
            if (images.isEmpty()) {
                // Fallback: save stripped PDFBox copy
                PDDocument.load(inputFile).use { doc -> doc.save(outputFile) }
                return@withContext outputFile
            }
            try {
                PDDocument().use { dst ->
                    val q = (jpegQuality.coerceIn(25, 92)) / 100f
                    images.forEach { bmp ->
                        val rect = PDRectangle(bmp.width.toFloat(), bmp.height.toFloat())
                        val page = PDPage(rect)
                        dst.addPage(page)
                        val pdImg = JPEGFactory.createFromImage(dst, bmp, q)
                        PDPageContentStream(dst, page).use { cs ->
                            cs.drawImage(pdImg, 0f, 0f, rect.width, rect.height)
                        }
                    }
                    dst.save(outputFile)
                }
            } finally {
                images.forEach { it.recycle() }
            }
            outputFile
        }

    suspend fun pdfToImageFiles(inputFile: File, outputDir: File, maxRenderWidth: Int = 1600): List<File> =
        withContext(Dispatchers.IO) {
            outputDir.mkdirs()
            val bitmaps = pdfToBitmaps(inputFile, maxRenderWidth)
            val files = mutableListOf<File>()
            try {
                bitmaps.forEachIndexed { idx, bmp ->
                    val out = File(outputDir, "${inputFile.nameWithoutExtension}_page_${idx + 1}.jpg")
                    FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                    files.add(out)
                }
            } finally {
                bitmaps.forEach { it.recycle() }
            }
            files
        }

    suspend fun readPdfMetadata(inputFile: File, password: String = ""): PdfMetadataInfo = withContext(Dispatchers.IO) {
        PDDocument.load(inputFile, password).use { doc ->
            val info = doc.documentInformation
            PdfMetadataInfo(
                fileName = inputFile.name,
                pageCount = doc.numberOfPages,
                fileSizeBytes = inputFile.length(),
                title = info?.title.orEmpty(),
                author = info?.author.orEmpty(),
                subject = info?.subject.orEmpty(),
                creator = info?.creator.orEmpty(),
                isEncrypted = doc.isEncrypted
            )
        }
    }

    suspend fun renderPdfPage(inputFile: File, pageIndex: Int, targetWidth: Int = 1200): Bitmap? =
        withContext(Dispatchers.IO) {
            runCatching {
                ParcelFileDescriptor.open(inputFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (pageIndex !in 0 until renderer.pageCount) return@use null
                        renderer.openPage(pageIndex).use { page ->
                            val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                            val w = targetWidth.coerceAtLeast(100)
                            val h = (page.height * scale).roundToInt().coerceAtLeast(100)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bmp
                        }
                    }
                }
            }.getOrNull()
        }

    private fun pdfToBitmaps(inputFile: File, targetWidth: Int): List<Bitmap> {
        val result = mutableListOf<Bitmap>()
        runCatching {
            ParcelFileDescriptor.open(inputFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val maxPages = min(renderer.pageCount, 60)
                    for (i in 0 until maxPages) {
                        renderer.openPage(i).use { page ->
                            val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                            val w = targetWidth.coerceAtLeast(100)
                            val h = (page.height * scale).roundToInt().coerceAtLeast(100)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            result.add(bmp)
                        }
                    }
                }
            }
        }
        return result
    }

    private fun resolvePageRect(bmpW: Int, bmpH: Int, config: PdfExportConfig): PDRectangle {
        if (config.paperSize == PaperSize.ORIGINAL) {
            val scale = 72f / config.quality.dpi.coerceAtLeast(72)
            return PDRectangle((bmpW * scale).coerceAtLeast(144f), (bmpH * scale).coerceAtLeast(144f))
        }
        val (baseW, baseH) = if (config.paperSize == PaperSize.CUSTOM) {
            (config.customWidthMm * 2.83465f).coerceAtLeast(144f) to (config.customHeightMm * 2.83465f).coerceAtLeast(144f)
        } else {
            config.paperSize.widthPts to config.paperSize.heightPts
        }
        val isLandscape = when (config.orientation) {
            PdfOrientation.LANDSCAPE -> true
            PdfOrientation.PORTRAIT -> false
            PdfOrientation.AUTO -> bmpW > bmpH
        }
        return if (isLandscape) PDRectangle(max(baseW, baseH), min(baseW, baseH))
        else PDRectangle(min(baseW, baseH), max(baseW, baseH))
    }

    private fun drawWatermark(cs: PDPageContentStream, pageRect: PDRectangle, watermark: String) {
        val text = sanitizePdfText(watermark)
        if (text.isEmpty()) return
        cs.saveGraphicsState()
        cs.beginText()
        cs.setRenderingMode(RenderingMode.FILL)
        cs.setNonStrokingColor(190, 198, 212)
        cs.setFont(PDType1Font.HELVETICA_BOLD, 44f)
        val cx = pageRect.width * 0.25f
        val cy = pageRect.height * 0.42f
        val matrix = Matrix.getRotateInstance(Math.toRadians(35.0), cx, cy)
        cs.setTextMatrix(matrix)
        runCatching { cs.showText(text) }
        cs.endText()
        cs.restoreGraphicsState()
    }

    private fun sanitizePdfText(raw: String): String {
        // PDType1Font.HELVETICA supports WinAnsi (ASCII printable 32..126); strip unsupported glyphs safely
        return raw.replace('\n', ' ').replace('\r', ' ')
            .filter { it.code in 32..126 }
            .trim()
    }
}
