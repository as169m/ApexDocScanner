package com.example.apexscan.core.pdf

import android.graphics.Bitmap
import com.example.apexscan.core.database.DocumentPageEntity
import com.example.apexscan.core.database.OcrResultEntity
import com.example.apexscan.core.ocr.OcrPageResult
import com.example.apexscan.core.security.SecurityManager
import com.example.apexscan.core.storage.StorageManager
import com.example.apexscan.domain.model.ExportFormat
import com.example.apexscan.domain.model.PdfExportConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Multi-format document exporter supporting PDF, Searchable PDF, JPEG, PNG, TXT, ZIP,
 * OCR-reconstructed DOCX (valid OOXML package), and CSV.
 */
class DocumentExportEngine(
    private val storage: StorageManager,
    private val security: SecurityManager,
    private val pdfEngine: PdfEngine
) {

    suspend fun exportDocument(
        documentName: String,
        pages: List<DocumentPageEntity>,
        ocrResults: Map<Long, OcrResultEntity>,
        format: ExportFormat,
        pdfConfig: PdfExportConfig = PdfExportConfig(fileName = documentName),
        onProgress: (Float) -> Unit = {}
    ): File = withContext(Dispatchers.IO) {
        require(pages.isNotEmpty()) { "Document has no pages to export" }
        val safeBase = security.sanitizeFileName(pdfConfig.fileName.ifBlank { documentName })
        val stamp = System.currentTimeMillis() / 1000L

        when (format) {
            ExportFormat.PDF, ExportFormat.SEARCHABLE_PDF -> {
                val inputs = pages.map { page ->
                    val ocr = ocrResults[page.id]
                    val boxes = if (format == ExportFormat.SEARCHABLE_PDF || pdfConfig.includeOcrTextLayer) {
                        OcrPageResult.parseBoxes(ocr?.boundingBoxes)
                    } else {
                        emptyList()
                    }
                    PdfPageInput(page.processedImagePath, boxes)
                }
                val outFile = File(storage.exportsDir, "${safeBase}_$stamp.pdf")
                pdfEngine.generatePdf(
                    pages = inputs,
                    config = pdfConfig.copy(includeOcrTextLayer = format == ExportFormat.SEARCHABLE_PDF || pdfConfig.includeOcrTextLayer),
                    outputFile = outFile,
                    onProgress = onProgress
                )
            }

            ExportFormat.JPEG -> {
                if (pages.size == 1) {
                    val out = File(storage.exportsDir, "${safeBase}_$stamp.jpg")
                    File(pages.first().processedImagePath).copyTo(out, overwrite = true)
                    onProgress(1f)
                    out
                } else {
                    exportPagesZip(safeBase, stamp, pages, Bitmap.CompressFormat.JPEG, "jpg", onProgress)
                }
            }

            ExportFormat.PNG -> {
                if (pages.size == 1) {
                    val out = File(storage.exportsDir, "${safeBase}_$stamp.png")
                    val bmp = storage.decodeSampledBitmap(pages.first().processedImagePath, 2600)
                        ?: throw IllegalStateException("Unable to decode page image")
                    try {
                        storage.saveBitmapPng(bmp, out)
                    } finally {
                        bmp.recycle()
                    }
                    onProgress(1f)
                    out
                } else {
                    exportPagesZip(safeBase, stamp, pages, Bitmap.CompressFormat.PNG, "png", onProgress)
                }
            }

            ExportFormat.ZIP -> {
                exportPagesZip(safeBase, stamp, pages, Bitmap.CompressFormat.JPEG, "jpg", onProgress)
            }

            ExportFormat.TXT -> {
                val out = File(storage.exportsDir, "${safeBase}_$stamp.txt")
                val combined = buildCombinedOcrText(pages, ocrResults)
                out.writeText(combined.ifBlank { "No OCR text recognized yet. Run OCR first." })
                onProgress(1f)
                out
            }

            ExportFormat.CSV -> {
                val out = File(storage.exportsDir, "${safeBase}_$stamp.csv")
                val lines = buildCombinedOcrText(pages, ocrResults).lines().filter { it.isNotBlank() }
                val csv = buildString {
                    appendLine("Page,Line,Extracted_Content")
                    pages.forEachIndexed { pIdx, p ->
                        val text = ocrResults[p.id]?.recognizedText.orEmpty()
                        text.lines().filter { it.isNotBlank() }.forEachIndexed { lIdx, line ->
                            val cells = line.split(Regex("\\s{2,}|\\t")).joinToString(",") { escapeCsv(it) }
                            appendLine("${pIdx + 1},${lIdx + 1},$cells")
                        }
                    }
                    if (lines.isEmpty()) appendLine("1,1,\"No OCR text extracted\"")
                }
                out.writeText(csv)
                onProgress(1f)
                out
            }

            ExportFormat.DOCX -> {
                val out = File(storage.exportsDir, "${safeBase}_$stamp.docx")
                val text = buildCombinedOcrText(pages, ocrResults)
                    .ifBlank { "No OCR text recognized. Run on-device OCR before DOCX reconstruction." }
                writeMinimalDocx(out, documentName, text)
                onProgress(1f)
                out
            }
        }
    }

    private fun exportPagesZip(
        safeBase: String,
        stamp: Long,
        pages: List<DocumentPageEntity>,
        format: Bitmap.CompressFormat,
        ext: String,
        onProgress: (Float) -> Unit
    ): File {
        val out = File(storage.exportsDir, "${safeBase}_$stamp.zip")
        ZipOutputStream(FileOutputStream(out)).use { zos ->
            pages.forEachIndexed { idx, page ->
                val entryName = "${safeBase}_page_${idx + 1}.$ext"
                zos.putNextEntry(ZipEntry(entryName))
                if (format == Bitmap.CompressFormat.JPEG) {
                    File(page.processedImagePath).inputStream().use { it.copyTo(zos) }
                } else {
                    val bmp = storage.decodeSampledBitmap(page.processedImagePath, 2400)
                    if (bmp != null) {
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, zos)
                        bmp.recycle()
                    }
                }
                zos.closeEntry()
                onProgress((idx + 1).toFloat() / pages.size)
            }
        }
        return out
    }

    private fun buildCombinedOcrText(
        pages: List<DocumentPageEntity>,
        ocrResults: Map<Long, OcrResultEntity>
    ): String {
        return pages.mapIndexedNotNull { idx, page ->
            val txt = ocrResults[page.id]?.recognizedText?.trim().orEmpty()
            if (txt.isEmpty()) null else "--- Page ${idx + 1} ---\n$txt"
        }.joinToString("\n\n")
    }

    private fun escapeCsv(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        return "\"$escaped\""
    }

    private fun escapeXml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    /**
     * Generates a standards-compliant OOXML .docx archive containing OCR-reconstructed paragraphs.
     */
    private fun writeMinimalDocx(outputFile: File, title: String, text: String) {
        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>"""

        val rels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        val paragraphs = buildString {
            append("<w:p><w:r><w:rPr><w:b/></w:rPr><w:t>${escapeXml(title)}</w:t></w:r></w:p>")
            append("<w:p><w:r><w:rPr><w:i/></w:rPr><w:t>OCR-based text reconstruction generated by ApexScan</w:t></w:r></w:p>")
            text.lines().forEach { line ->
                append("<w:p><w:r><w:t xml:space=\"preserve\">${escapeXml(line)}</w:t></w:r></w:p>")
            }
        }
        val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>$paragraphs</w:body>
</w:document>"""

        ZipOutputStream(FileOutputStream(outputFile)).use { zos ->
            fun putXml(name: String, content: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            putXml("[Content_Types].xml", contentTypes)
            putXml("_rels/.rels", rels)
            putXml("word/document.xml", documentXml)
        }
    }
}
