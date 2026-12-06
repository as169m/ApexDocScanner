package com.example.apexscan.core.ocr

import android.graphics.Bitmap
import com.example.apexscan.domain.model.ExtractedDocumentFields
import com.example.apexscan.domain.model.OcrLanguage
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class OcrTextBox(
    val text: String,
    val left: Float,   // normalized 0..1
    val top: Float,
    val right: Float,
    val bottom: Float
)

data class OcrPageResult(
    val fullText: String,
    val languageCode: String,
    val boxes: List<OcrTextBox>
) {
    fun boxesToJson(): String = JSONArray().apply {
        boxes.forEach { b ->
            put(JSONObject().apply {
                put("t", b.text)
                put("l", b.left.toDouble())
                put("tp", b.top.toDouble())
                put("r", b.right.toDouble())
                put("b", b.bottom.toDouble())
            })
        }
    }.toString()

    companion object {
        fun parseBoxes(json: String?): List<OcrTextBox> {
            if (json.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(json)
                (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    OcrTextBox(
                        text = o.optString("t", ""),
                        left = o.optDouble("l", 0.0).toFloat(),
                        top = o.optDouble("tp", 0.0).toFloat(),
                        right = o.optDouble("r", 0.0).toFloat(),
                        bottom = o.optDouble("b", 0.0).toFloat()
                    )
                }
            }.getOrDefault(emptyList())
        }
    }
}

/**
 * On-device OCR engine backed by Google ML Kit Text Recognition (Latin + Devanagari/Hindi).
 * Also performs intelligent regex-based entity suggestions (dates, totals, GSTIN, PAN, emails, phones, invoices).
 */
class OcrEngine {

    private val latinRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val devanagariRecognizer by lazy {
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    }

    suspend fun recognizeText(bitmap: Bitmap, language: OcrLanguage = OcrLanguage.LATIN): OcrPageResult =
        withContext(Dispatchers.Default) {
            val recognizer = when (language) {
                OcrLanguage.LATIN -> latinRecognizer
                OcrLanguage.DEVANAGARI -> devanagariRecognizer
            }
            val input = InputImage.fromBitmap(bitmap, 0)
            val result = recognizer.process(input).await()
            val w = bitmap.width.coerceAtLeast(1).toFloat()
            val h = bitmap.height.coerceAtLeast(1).toFloat()

            val boxes = mutableListOf<OcrTextBox>()
            for (block in result.textBlocks) {
                for (line in block.lines) {
                    val rect = line.boundingBox
                    if (rect != null && line.text.isNotBlank()) {
                        boxes.add(
                            OcrTextBox(
                                text = line.text,
                                left = (rect.left / w).coerceIn(0f, 1f),
                                top = (rect.top / h).coerceIn(0f, 1f),
                                right = (rect.right / w).coerceIn(0f, 1f),
                                bottom = (rect.bottom / h).coerceIn(0f, 1f)
                            )
                        )
                    }
                }
            }
            OcrPageResult(
                fullText = result.text.trim(),
                languageCode = language.code,
                boxes = boxes
            )
        }

    fun extractStructuredFields(text: String): ExtractedDocumentFields {
        if (text.isBlank()) return ExtractedDocumentFields()
        val dates = DATE_REGEX.findAll(text).map { it.value.trim() }.distinct().take(6).toList()
        val amounts = AMOUNT_REGEX.findAll(text).map { it.value.trim() }.distinct().take(8).toList()
        val emails = EMAIL_REGEX.findAll(text).map { it.value.trim() }.distinct().take(5).toList()
        val phones = PHONE_REGEX.findAll(text).map { it.value.trim() }.distinct().take(5).toList()
        val invoices = INVOICE_REGEX.findAll(text).mapNotNull { it.groups[1]?.value?.trim() }.distinct().take(4).toList()
        val gstins = GSTIN_REGEX.findAll(text).map { it.value.trim() }.distinct().take(3).toList()
        val pans = PAN_REGEX.findAll(text).map { it.value.trim() }.distinct().take(3).toList()
        return ExtractedDocumentFields(
            dates = dates,
            amounts = amounts,
            emails = emails,
            phones = phones,
            invoiceNumbers = invoices,
            gstins = gstins,
            pans = pans
        )
    }

    fun suggestDocumentTitle(ocrText: String): String? {
        val firstMeaningful = ocrText.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.length in 4..48 && it.any(Char::isLetter) }
            ?: return null
        return firstMeaningful.replace(Regex("[^a-zA-Z0-9\\u0900-\\u097F \\-_]"), "").trim().take(40).ifBlank { null }
    }

    companion object {
        private val DATE_REGEX = Regex(
            """\b(?:\d{1,2}[/\-.]\d{1,2}[/\-.]\d{2,4}|\d{4}[/\-.]\d{1,2}[/\-.]\d{1,2}|(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\s+\d{1,2},?\s+\d{2,4})\b""",
            RegexOption.IGNORE_CASE
        )
        private val AMOUNT_REGEX = Regex(
            """(?:(?:₹|Rs\.?|INR|USD|\$|EUR|€|£)\s*\d[\d,]*(?:\.\d{1,2})?|\b(?:Total|Amount|Grand Total|Balance Due)\s*[:\-]?\s*(?:₹|Rs\.?|\$)?\s*\d[\d,]*(?:\.\d{1,2})?)""",
            RegexOption.IGNORE_CASE
        )
        private val EMAIL_REGEX = Regex("""[a-zA-Z0-9._%+\-]+@[a-zA-Z0-9.\-]+\.[a-zA-Z]{2,}""")
        private val PHONE_REGEX = Regex("""(?:\+?\d{1,3}[\s\-]?)?(?:\(?\d{3}\)?[\s\-]?)?\d{3}[\s\-]?\d{4}""")
        private val INVOICE_REGEX = Regex("""(?:Invoice|Inv|Bill|Receipt)\s*(?:No\.?|#|Number)?\s*[:\-]?\s*([A-Z0-9\-/]{3,20})""", RegexOption.IGNORE_CASE)
        private val GSTIN_REGEX = Regex("""\b\d{2}[A-Z]{5}\d{4}[A-Z][1-9A-Z]Z[0-9A-Z]\b""")
        private val PAN_REGEX = Regex("""\b[A-Z]{5}\d{4}[A-Z]\b""")
    }
}
