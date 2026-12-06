package com.example.apexscan.domain.model

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

enum class ScanMode(val label: String, val shortLabel: String) {
    STANDARD("Standard Document", "Document"),
    ID_CARD("ID Card (Front & Back)", "ID Card"),
    RECEIPT("Receipt & Invoice", "Receipt"),
    BOOK("Book (2-Page Split)", "Book"),
    WHITEBOARD("Whiteboard", "Board"),
    PHOTO("Photo Scan", "Photo"),
    QR_BARCODE("QR & Barcode", "QR Code")
}

enum class FilterType(val label: String) {
    ORIGINAL("Original"),
    AUTO_ENHANCE("Magic Enhance"),
    MAGIC_COLOR("Magic Color"),
    DOCUMENT_CLEAN("Doc Clean"),
    BLACK_AND_WHITE("B&W"),
    GRAYSCALE("Grayscale"),
    HIGH_CONTRAST("High Contrast"),
    SOFT_COLOR("Soft Color"),
    WHITE_PAPER("White Paper"),
    RECEIPT_ENHANCE("Receipt"),
    PHOTO_ENHANCE("Photo"),
    INK_SAVER("Ink Saver")
}

data class EnhancementParams(
    val brightness: Float = 0f,           // -1f..1f
    val contrast: Float = 1f,             // 0.5f..2.0f
    val saturation: Float = 1f,           // 0f..2f
    val exposure: Float = 0f,             // -1f..1f
    val sharpness: Float = 0f,            // 0f..1f
    val highlights: Float = 0f,           // -1f..1f
    val shadows: Float = 0f,              // -1f..1f
    val temperature: Float = 0f,          // -1f..1f
    val threshold: Float = 0.5f,          // 0.1f..0.9f
    val noiseReduction: Float = 0f,       // 0f..1f
    val backgroundWhitening: Float = 0f,  // 0f..1f
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val deskewAngle: Float = 0f
) {
    fun toJson(): String = JSONObject().apply {
        put("brightness", brightness.toDouble())
        put("contrast", contrast.toDouble())
        put("saturation", saturation.toDouble())
        put("exposure", exposure.toDouble())
        put("sharpness", sharpness.toDouble())
        put("highlights", highlights.toDouble())
        put("shadows", shadows.toDouble())
        put("temperature", temperature.toDouble())
        put("threshold", threshold.toDouble())
        put("noiseReduction", noiseReduction.toDouble())
        put("backgroundWhitening", backgroundWhitening.toDouble())
        put("flipHorizontal", flipHorizontal)
        put("flipVertical", flipVertical)
        put("deskewAngle", deskewAngle.toDouble())
    }.toString()

    companion object {
        fun fromJson(json: String?): EnhancementParams {
            if (json.isNullOrBlank()) return EnhancementParams()
            return runCatching {
                val obj = JSONObject(json)
                EnhancementParams(
                    brightness = obj.optDouble("brightness", 0.0).toFloat(),
                    contrast = obj.optDouble("contrast", 1.0).toFloat(),
                    saturation = obj.optDouble("saturation", 1.0).toFloat(),
                    exposure = obj.optDouble("exposure", 0.0).toFloat(),
                    sharpness = obj.optDouble("sharpness", 0.0).toFloat(),
                    highlights = obj.optDouble("highlights", 0.0).toFloat(),
                    shadows = obj.optDouble("shadows", 0.0).toFloat(),
                    temperature = obj.optDouble("temperature", 0.0).toFloat(),
                    threshold = obj.optDouble("threshold", 0.5).toFloat(),
                    noiseReduction = obj.optDouble("noiseReduction", 0.0).toFloat(),
                    backgroundWhitening = obj.optDouble("backgroundWhitening", 0.0).toFloat(),
                    flipHorizontal = obj.optBoolean("flipHorizontal", false),
                    flipVertical = obj.optBoolean("flipVertical", false),
                    deskewAngle = obj.optDouble("deskewAngle", 0.0).toFloat()
                )
            }.getOrDefault(EnhancementParams())
        }
    }
}

data class Point2D(val x: Float, val y: Float)

/**
 * Normalized quadrilateral corners in [0f..1f] coordinate space ordered clockwise:
 * topLeft -> topRight -> bottomRight -> bottomLeft.
 */
data class NormalizedQuad(
    val topLeft: Point2D,
    val topRight: Point2D,
    val bottomRight: Point2D,
    val bottomLeft: Point2D
) {
    fun asList(): List<Point2D> = listOf(topLeft, topRight, bottomRight, bottomLeft)

    fun area(): Float {
        val pts = asList()
        var sum = 0f
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            sum += pts[i].x * pts[j].y - pts[j].x * pts[i].y
        }
        return abs(sum) * 0.5f
    }

    fun isConvexAndValid(): Boolean {
        val pts = asList()
        if (pts.any { it.x.isNaN() || it.y.isNaN() || it.x < -0.01f || it.x > 1.01f || it.y < -0.01f || it.y > 1.01f }) {
            return false
        }
        if (area() < 0.02f) return false
        var sign = 0
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            val c = pts[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (abs(cross) < 1e-6f) return false
            val curSign = if (cross > 0f) 1 else -1
            if (sign == 0) sign = curSign else if (sign != curSign) return false
        }
        return true
    }

    fun clamped(): NormalizedQuad = NormalizedQuad(
        topLeft = Point2D(topLeft.x.coerceIn(0f, 1f), topLeft.y.coerceIn(0f, 1f)),
        topRight = Point2D(topRight.x.coerceIn(0f, 1f), topRight.y.coerceIn(0f, 1f)),
        bottomRight = Point2D(bottomRight.x.coerceIn(0f, 1f), bottomRight.y.coerceIn(0f, 1f)),
        bottomLeft = Point2D(bottomLeft.x.coerceIn(0f, 1f), bottomLeft.y.coerceIn(0f, 1f))
    )

    fun toJson(): String = JSONArray().apply {
        asList().forEach { pt ->
            put(JSONObject().apply {
                put("x", pt.x.toDouble())
                put("y", pt.y.toDouble())
            })
        }
    }.toString()

    companion object {
        val FULL = NormalizedQuad(
            topLeft = Point2D(0.02f, 0.02f),
            topRight = Point2D(0.98f, 0.02f),
            bottomRight = Point2D(0.98f, 0.98f),
            bottomLeft = Point2D(0.02f, 0.98f)
        )

        val DEFAULT_INSET = NormalizedQuad(
            topLeft = Point2D(0.10f, 0.12f),
            topRight = Point2D(0.90f, 0.12f),
            bottomRight = Point2D(0.90f, 0.88f),
            bottomLeft = Point2D(0.10f, 0.88f)
        )

        fun fromJson(json: String?): NormalizedQuad {
            if (json.isNullOrBlank()) return FULL
            return runCatching {
                val arr = JSONArray(json)
                if (arr.length() != 4) return FULL
                fun pt(i: Int): Point2D {
                    val o = arr.getJSONObject(i)
                    return Point2D(o.getDouble("x").toFloat(), o.getDouble("y").toFloat())
                }
                NormalizedQuad(pt(0), pt(1), pt(2), pt(3)).clamped()
            }.getOrDefault(FULL)
        }

        fun orderClockwise(points: List<Point2D>): NormalizedQuad {
            require(points.size == 4) { "Expected exactly 4 corner points" }
            val sumSorted = points.sortedBy { it.x + it.y }
            val tl = sumSorted.first()
            val br = sumSorted.last()
            val remaining = points.filter { it !== tl && it !== br }
            val diffSorted = if (remaining.size == 2) {
                remaining.sortedBy { it.y - it.x }
            } else {
                points.sortedBy { it.y - it.x }
            }
            val tr = diffSorted.first()
            val bl = diffSorted.last()
            return NormalizedQuad(tl, tr, br, bl)
        }
    }
}

enum class PaperSize(val label: String, val widthPts: Float, val heightPts: Float) {
    A3("A3 (297 × 420 mm)", 841.89f, 1190.55f),
    A4("A4 (210 × 297 mm)", 595.28f, 841.89f),
    A5("A5 (148 × 210 mm)", 419.53f, 595.28f),
    A6("A6 (105 × 148 mm)", 297.64f, 419.53f),
    LETTER("US Letter (8.5 × 11 in)", 612f, 792f),
    LEGAL("US Legal (8.5 × 14 in)", 612f, 1008f),
    ORIGINAL("Original Image Size", 0f, 0f),
    CUSTOM("Custom Size", 595.28f, 841.89f)
}

enum class PdfQuality(val label: String, val dpi: Int, val jpegQuality: Int) {
    SMALL("Small File (150 DPI)", 150, 62),
    STANDARD("Standard (200 DPI)", 200, 78),
    HIGH("High Quality (300 DPI)", 300, 90),
    ORIGINAL("Original / Archival (600 DPI max)", 600, 95)
}

enum class PdfOrientation(val label: String) {
    AUTO("Automatic"),
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape")
}

enum class ExportFormat(val label: String, val extension: String, val mimeType: String) {
    PDF("PDF Document", "pdf", "application/pdf"),
    SEARCHABLE_PDF("Searchable PDF (OCR Layer)", "pdf", "application/pdf"),
    JPEG("JPEG Image(s)", "jpg", "image/jpeg"),
    PNG("PNG Image(s)", "png", "image/png"),
    TXT("Plain Text (OCR)", "txt", "text/plain"),
    ZIP("ZIP Archive (Pages)", "zip", "application/zip"),
    DOCX("Word Document (OCR Reconstruction)", "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    CSV("CSV Table (OCR Extraction)", "csv", "text/csv")
}

enum class DocumentCategory(val label: String) {
    PERSONAL("Personal"),
    BUSINESS("Business"),
    INVOICES("Invoices"),
    RECEIPTS("Receipts"),
    IDENTITY("Identity Documents"),
    CERTIFICATES("Certificates"),
    AGREEMENTS("Agreements"),
    EDUCATION("Education"),
    MEDICAL("Medical"),
    OTHER("Other")
}

enum class SortOrder(val label: String) {
    DATE_DESC("Newest First"),
    DATE_ASC("Oldest First"),
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)"),
    SIZE_DESC("Largest Size"),
    PAGES_DESC("Most Pages")
}

enum class ThemeMode(val label: String) {
    SYSTEM("System Default"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class OcrLanguage(val label: String, val code: String) {
    LATIN("English & Latin Scripts", "en"),
    DEVANAGARI("Hindi & Devanagari Scripts", "hi")
}

enum class FlashPreference(val label: String) {
    OFF("Off"),
    AUTO("Auto"),
    ON("On"),
    TORCH("Torch")
}

enum class NamingPattern(val label: String, val preview: String) {
    SCAN_TIMESTAMP("Scan_YYYYMMDD_HHMMSS", "Scan_20261206_143022"),
    INVOICE_DATE("Invoice_YYYYMMDD", "Invoice_20261206"),
    RECEIPT_DATE("Receipt_YYYYMMDD", "Receipt_20261206"),
    SEQUENTIAL("Document_001", "Document_001")
}

enum class AnnotationType(val label: String) {
    PEN("Pen"),
    HIGHLIGHTER("Highlighter"),
    TEXT("Text"),
    ARROW("Arrow"),
    RECTANGLE("Rectangle"),
    CIRCLE("Circle"),
    CHECKMARK("Check"),
    DATE_STAMP("Date Stamp"),
    CONFIDENTIAL_STAMP("CONFIDENTIAL"),
    APPROVED_STAMP("APPROVED"),
    PAID_STAMP("PAID"),
    SIGNATURE("Signature"),
    BLUR("Blur"),
    REDACT("Permanent Redact")
}

data class PdfExportConfig(
    val fileName: String = "ApexScan_Document",
    val paperSize: PaperSize = PaperSize.A4,
    val customWidthMm: Float = 210f,
    val customHeightMm: Float = 297f,
    val orientation: PdfOrientation = PdfOrientation.AUTO,
    val quality: PdfQuality = PdfQuality.STANDARD,
    val customJpegQuality: Int? = null,
    val marginPts: Float = 18f,
    val fillPage: Boolean = false,
    val addPageNumbers: Boolean = false,
    val headerText: String = "",
    val footerText: String = "",
    val watermarkText: String = "",
    val includeOcrTextLayer: Boolean = true,
    val title: String = "",
    val author: String = "ApexScan",
    val subject: String = "",
    val keywords: String = "",
    val password: String = "",
    val restrictPrinting: Boolean = false,
    val restrictCopying: Boolean = false
)

data class ExtractedDocumentFields(
    val dates: List<String> = emptyList(),
    val amounts: List<String> = emptyList(),
    val emails: List<String> = emptyList(),
    val phones: List<String> = emptyList(),
    val invoiceNumbers: List<String> = emptyList(),
    val gstins: List<String> = emptyList(),
    val pans: List<String> = emptyList()
) {
    fun isEmpty(): Boolean =
        dates.isEmpty() && amounts.isEmpty() && emails.isEmpty() && phones.isEmpty() &&
            invoiceNumbers.isEmpty() && gstins.isEmpty() && pans.isEmpty()
}

data class StorageSummary(
    val documentsBytes: Long = 0L,
    val exportsBytes: Long = 0L,
    val backupsBytes: Long = 0L,
    val signaturesBytes: Long = 0L,
    val tempCacheBytes: Long = 0L,
    val availableDeviceBytes: Long = 0L,
    val documentCount: Int = 0,
    val pageCount: Int = 0
) {
    val totalAppBytes: Long get() = documentsBytes + exportsBytes + backupsBytes + signaturesBytes + tempCacheBytes
}

enum class DetectionOverlayState {
    NONE,
    PROBLEM,
    UNSTABLE,
    READY
}

data class QualityMetrics(
    val sharpnessVariance: Double = 0.0,
    val meanLuminance: Double = 128.0,
    val glareRatio: Double = 0.0,
    val contrastScore: Double = 0.5,
    val areaRatio: Double = 0.0,
    val perspectiveSkewDegrees: Double = 0.0,
    val fingerObstructionSuspected: Boolean = false
) {
    val isBlurry: Boolean get() = sharpnessVariance < 35.0
    val isUnderexposed: Boolean get() = meanLuminance < 48.0
    val isOverexposed: Boolean get() = meanLuminance > 228.0 || glareRatio > 0.18
    val isLowContrast: Boolean get() = contrastScore < 0.14
}

data class DocumentDetectionResult(
    val quad: NormalizedQuad? = null,
    val confidence: Float = 0f,
    val overlayState: DetectionOverlayState = DetectionOverlayState.NONE,
    val guidanceKey: String = "align",
    val guidanceText: String = "Align document within frame",
    val quality: QualityMetrics = QualityMetrics(),
    val stableFrameCount: Int = 0,
    val autoCaptureProgress: Float = 0f,
    val shouldAutoCapture: Boolean = false
)
