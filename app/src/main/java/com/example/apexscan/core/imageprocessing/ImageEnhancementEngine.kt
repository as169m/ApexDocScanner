package com.example.apexscan.core.imageprocessing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import com.example.apexscan.domain.model.EnhancementParams
import com.example.apexscan.domain.model.FilterType
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Non-destructive pixel-level image enhancement engine for scanned documents.
 * Supports all 12 document filters, 11 manual adjustment sliders, fast thumbnail preview generation,
 * patch-based object cleanup inpainting, signature background removal, and permanent redaction/blur burn-in.
 */
object ImageEnhancementEngine {

    fun applyEnhancements(
        source: Bitmap,
        filterType: FilterType,
        params: EnhancementParams = EnhancementParams()
    ): Bitmap {
        var working = applyGeometricTransforms(source, params)
        val w = working.width
        val h = working.height
        val pixels = IntArray(w * h)
        working.getPixels(pixels, 0, w, 0, 0, w, h)

        // Step 1: Apply selected filter preset
        when (filterType) {
            FilterType.ORIGINAL -> Unit
            FilterType.AUTO_ENHANCE -> applyMagicEnhance(pixels, w, h, preserveColor = true, strength = 0.85f)
            FilterType.MAGIC_COLOR -> applyMagicEnhance(pixels, w, h, preserveColor = true, strength = 1.0f, boostSat = 1.25f)
            FilterType.DOCUMENT_CLEAN -> applyAdaptiveClean(pixels, w, h, binary = false, thresholdOffset = 0.08f)
            FilterType.BLACK_AND_WHITE -> applyAdaptiveClean(pixels, w, h, binary = true, thresholdOffset = (params.threshold - 0.5f) * 0.25f + 0.09f)
            FilterType.GRAYSCALE -> applyGrayscaleAutoLevels(pixels)
            FilterType.HIGH_CONTRAST -> applyHighContrast(pixels)
            FilterType.SOFT_COLOR -> applySoftColor(pixels)
            FilterType.WHITE_PAPER -> applyWhitePaper(pixels, w, h)
            FilterType.RECEIPT_ENHANCE -> applyReceiptEnhance(pixels, w, h)
            FilterType.PHOTO_ENHANCE -> applyPhotoEnhance(pixels)
            FilterType.INK_SAVER -> applyInkSaver(pixels, w, h)
        }

        // Step 2: Apply manual slider adjustments if modified from defaults
        applyManualAdjustments(pixels, w, h, params)

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        if (working !== source) working.recycle()
        return out
    }

    /**
     * Generates lightweight thumbnail previews for all 12 filters without processing full-res images.
     */
    fun generateFilterThumbnails(source: Bitmap, thumbSize: Int = 140): Map<FilterType, Bitmap> {
        val scale = min(1f, thumbSize.toFloat() / max(source.width, source.height).coerceAtLeast(1))
        val tw = (source.width * scale).toInt().coerceAtLeast(24)
        val th = (source.height * scale).toInt().coerceAtLeast(24)
        val small = Bitmap.createScaledBitmap(source, tw, th, true)
        val map = LinkedHashMap<FilterType, Bitmap>(FilterType.entries.size)
        for (filter in FilterType.entries) {
            map[filter] = applyEnhancements(small, filter, EnhancementParams())
        }
        small.recycle()
        return map
    }

    /**
     * Removes light paper background from a handwritten signature photo/drawing, returning crisp transparent PNG.
     */
    fun extractTransparentSignature(source: Bitmap, inkColor: Int = Color.BLACK, threshold: Int = 185): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val inkR = Color.red(inkColor)
        val inkG = Color.green(inkColor)
        val inkB = Color.blue(inkColor)

        for (i in pixels.indices) {
            val c = pixels[i]
            val a = (c ushr 24) and 0xFF
            if (a < 25) {
                pixels[i] = Color.TRANSPARENT
                continue
            }
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val luma = (r * 77 + g * 150 + b * 29) shr 8
            if (luma >= threshold) {
                pixels[i] = Color.TRANSPARENT
            } else {
                val strength = ((threshold - luma).toFloat() / threshold.coerceAtLeast(1)).coerceIn(0f, 1f)
                val outAlpha = (strength.pow(0.7f) * 255f).toInt().coerceIn(0, 255)
                pixels[i] = (outAlpha shl 24) or (inkR shl 16) or (inkG shl 8) or inkB
            }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Manual object cleanup (finger edges, dust, small marks) using iterative border-propagated patch inpainting.
     * Takes normalized rectangular regions in [0..1] coordinates.
     */
    fun inpaintMaskRegions(source: Bitmap, normalizedMasks: List<RectF>): Bitmap {
        if (normalizedMasks.isEmpty()) return source.copy(Bitmap.Config.ARGB_8888, true)
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        for (rect in normalizedMasks) {
            val x0 = (rect.left * w).toInt().coerceIn(1, w - 2)
            val y0 = (rect.top * h).toInt().coerceIn(1, h - 2)
            val x1 = (rect.right * w).toInt().coerceIn(x0 + 1, w - 1)
            val y1 = (rect.bottom * h).toInt().coerceIn(y0 + 1, h - 1)

            // Sample clean border ring around the masked region to estimate local paper tone
            var sumR = 0L; var sumG = 0L; var sumB = 0L; var count = 0L
            for (x in max(0, x0 - 3)..min(w - 1, x1 + 3)) {
                for (y in listOf(max(0, y0 - 2), min(h - 1, y1 + 2))) {
                    val c = pixels[y * w + x]
                    sumR += (c shr 16) and 0xFF
                    sumG += (c shr 8) and 0xFF
                    sumB += c and 0xFF
                    count++
                }
            }
            for (y in max(0, y0 - 2)..min(h - 1, y1 + 2)) {
                for (x in listOf(max(0, x0 - 2), min(w - 1, x1 + 2))) {
                    val c = pixels[y * w + x]
                    sumR += (c shr 16) and 0xFF
                    sumG += (c shr 8) and 0xFF
                    sumB += c and 0xFF
                    count++
                }
            }
            val fillColor = if (count > 0) {
                (0xFF shl 24) or
                    (((sumR / count).toInt().coerceIn(0, 255)) shl 16) or
                    (((sumG / count).toInt().coerceIn(0, 255)) shl 8) or
                    ((sumB / count).toInt().coerceIn(0, 255))
            } else {
                Color.WHITE
            }

            // Fill with smooth feathering at edges
            for (y in y0 until y1) {
                for (x in x0 until x1) {
                    pixels[y * w + x] = fillColor
                }
            }
            // Smooth 3 passes across mask boundary
            repeat(3) {
                for (y in max(1, y0 - 1) until min(h - 1, y1 + 1)) {
                    val row = y * w
                    for (x in max(1, x0 - 1) until min(w - 1, x1 + 1)) {
                        val c1 = pixels[row + x - 1]
                        val c2 = pixels[row + x + 1]
                        val c3 = pixels[row - w + x]
                        val c4 = pixels[row + w + x]
                        val r = (((c1 shr 16) and 0xFF) + ((c2 shr 16) and 0xFF) + ((c3 shr 16) and 0xFF) + ((c4 shr 16) and 0xFF)) shr 2
                        val g = (((c1 shr 8) and 0xFF) + ((c2 shr 8) and 0xFF) + ((c3 shr 8) and 0xFF) + ((c4 shr 8) and 0xFF)) shr 2
                        val b = ((c1 and 0xFF) + (c2 and 0xFF) + (c3 and 0xFF) + (c4 and 0xFF)) shr 2
                        pixels[row + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }
        }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Permanently burns solid black redaction boxes or irreversible heavy pixelation blur into pixels.
     */
    fun applyPermanentRedactionsAndBlurs(
        source: Bitmap,
        redactNormRects: List<RectF>,
        blurNormRects: List<RectF>
    ): Bitmap {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val w = out.width
        val h = out.height

        if (blurNormRects.isNotEmpty()) {
            val pixels = IntArray(w * h)
            out.getPixels(pixels, 0, w, 0, 0, w, h)
            val block = max(12, min(w, h) / 36)
            for (rect in blurNormRects) {
                val x0 = (rect.left * w).toInt().coerceIn(0, w - 1)
                val y0 = (rect.top * h).toInt().coerceIn(0, h - 1)
                val x1 = (rect.right * w).toInt().coerceIn(x0 + 1, w)
                val y1 = (rect.bottom * h).toInt().coerceIn(y0 + 1, h)
                var by = y0
                while (by < y1) {
                    var bx = x0
                    while (bx < x1) {
                        val ex = min(bx + block, x1)
                        val ey = min(by + block, y1)
                        var sr = 0L; var sg = 0L; var sb = 0L; var cnt = 0L
                        for (yy in by until ey) {
                            val r = yy * w
                            for (xx in bx until ex) {
                                val c = pixels[r + xx]
                                sr += (c shr 16) and 0xFF
                                sg += (c shr 8) and 0xFF
                                sb += c and 0xFF
                                cnt++
                            }
                        }
                        val avg = (0xFF shl 24) or
                            (((sr / max(1, cnt)).toInt()) shl 16) or
                            (((sg / max(1, cnt)).toInt()) shl 8) or
                            ((sb / max(1, cnt)).toInt())
                        for (yy in by until ey) {
                            val r = yy * w
                            for (xx in bx until ex) pixels[r + xx] = avg
                        }
                        bx += block
                    }
                    by += block
                }
            }
            out.setPixels(pixels, 0, w, 0, 0, w, h)
        }

        if (redactNormRects.isNotEmpty()) {
            val pixels = IntArray(w * h)
            out.getPixels(pixels, 0, w, 0, 0, w, h)
            for (rect in redactNormRects) {
                val x0 = (rect.left * w).toInt().coerceIn(0, w - 1)
                val y0 = (rect.top * h).toInt().coerceIn(0, h - 1)
                val x1 = (rect.right * w).toInt().coerceIn(x0 + 1, w)
                val y1 = (rect.bottom * h).toInt().coerceIn(y0 + 1, h)
                for (yy in y0 until y1) {
                    val row = yy * w
                    for (xx in x0 until x1) pixels[row + xx] = Color.BLACK
                }
            }
            out.setPixels(pixels, 0, w, 0, 0, w, h)
        }
        return out
    }

    private fun applyGeometricTransforms(source: Bitmap, params: EnhancementParams): Bitmap {
        if (!params.flipHorizontal && !params.flipVertical && abs(params.deskewAngle) < 0.25f) {
            return source
        }
        val m = Matrix()
        val sx = if (params.flipHorizontal) -1f else 1f
        val sy = if (params.flipVertical) -1f else 1f
        m.postScale(sx, sy, source.width / 2f, source.height / 2f)
        if (abs(params.deskewAngle) >= 0.25f) {
            m.postRotate(params.deskewAngle, source.width / 2f, source.height / 2f)
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, m, true)
    }

    /**
     * Integral-image local illumination normalization: removes shadows & uneven lighting,
     * whitens paper backgrounds, and boosts text readability.
     */
    private fun applyMagicEnhance(
        pixels: IntArray,
        w: Int,
        h: Int,
        preserveColor: Boolean,
        strength: Float = 0.85f,
        boostSat: Float = 1.08f
    ) {
        val integral = computeLumaIntegral(pixels, w, h)
        val radius = max(12, min(w, h) / 14)

        for (y in 0 until h) {
            val y1 = max(0, y - radius)
            val y2 = min(h - 1, y + radius)
            val row = y * w
            for (x in 0 until w) {
                val x1 = max(0, x - radius)
                val x2 = min(w - 1, x + radius)
                val localMean = boxMean(integral, w, x1, y1, x2, y2).coerceAtLeast(35f)
                val bgEst = (localMean * 1.12f).coerceIn(90f, 255f)

                val c = pixels[row + x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF

                val gain = (250f / bgEst).coerceIn(0.9f, 2.3f)
                var nr = (r * (1f - strength) + (r * gain) * strength)
                var ng = (g * (1f - strength) + (g * gain) * strength)
                var nb = (b * (1f - strength) + (b * gain) * strength)

                // Contrast S-stretch around 135 to make ink crisper and paper whiter
                nr = ((nr - 128f) * 1.18f + 134f).coerceIn(0f, 255f)
                ng = ((ng - 128f) * 1.18f + 134f).coerceIn(0f, 255f)
                nb = ((nb - 128f) * 1.18f + 134f).coerceIn(0f, 255f)

                if (preserveColor && abs(boostSat - 1f) > 0.01f) {
                    val l = nr * 0.299f + ng * 0.587f + nb * 0.114f
                    nr = (l + (nr - l) * boostSat).coerceIn(0f, 255f)
                    ng = (l + (ng - l) * boostSat).coerceIn(0f, 255f)
                    nb = (l + (nb - l) * boostSat).coerceIn(0f, 255f)
                }
                pixels[row + x] = (0xFF shl 24) or (nr.toInt() shl 16) or (ng.toInt() shl 8) or nb.toInt()
            }
        }
    }

    private fun applyAdaptiveClean(pixels: IntArray, w: Int, h: Int, binary: Boolean, thresholdOffset: Float) {
        val integral = computeLumaIntegral(pixels, w, h)
        val radius = max(10, min(w, h) / 22)
        for (y in 0 until h) {
            val y1 = max(0, y - radius)
            val y2 = min(h - 1, y + radius)
            val row = y * w
            for (x in 0 until w) {
                val x1 = max(0, x - radius)
                val x2 = min(w - 1, x + radius)
                val mean = boxMean(integral, w, x1, y1, x2, y2)
                val c = pixels[row + x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val luma = (r * 77 + g * 150 + b * 29) shr 8
                val thresh = mean * (1f - thresholdOffset)

                if (binary) {
                    val v = if (luma < thresh) 12 else 255
                    pixels[row + x] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
                } else {
                    if (luma >= thresh) {
                        pixels[row + x] = Color.WHITE
                    } else {
                        val ratio = (luma / thresh.coerceAtLeast(1f)).pow(1.4f)
                        val nr = (r * ratio).toInt().coerceIn(0, 255)
                        val ng = (g * ratio).toInt().coerceIn(0, 255)
                        val nb = (b * ratio).toInt().coerceIn(0, 255)
                        pixels[row + x] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
                    }
                }
            }
        }
    }

    private fun applyGrayscaleAutoLevels(pixels: IntArray) {
        var minL = 255
        var maxL = 0
        for (c in pixels) {
            val l = (((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
            if (l < minL) minL = l
            if (l > maxL) maxL = l
        }
        val span = max(1, maxL - minL)
        for (i in pixels.indices) {
            val c = pixels[i]
            val l = (((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
            val stretched = (((l - minL) * 255) / span).coerceIn(0, 255)
            pixels[i] = (0xFF shl 24) or (stretched shl 16) or (stretched shl 8) or stretched
        }
    }

    private fun applyHighContrast(pixels: IntArray) {
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = ((((c shr 16) and 0xFF) - 128) * 1.55f + 132f).toInt().coerceIn(0, 255)
            val g = ((((c shr 8) and 0xFF) - 128) * 1.55f + 132f).toInt().coerceIn(0, 255)
            val b = (((c and 0xFF) - 128) * 1.55f + 132f).toInt().coerceIn(0, 255)
            pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    private fun applySoftColor(pixels: IntArray) {
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (((c shr 16) and 0xFF) * 1.06f + 8f).toInt().coerceIn(0, 255)
            val g = (((c shr 8) and 0xFF) * 1.05f + 7f).toInt().coerceIn(0, 255)
            val b = ((c and 0xFF) * 1.03f + 4f).toInt().coerceIn(0, 255)
            pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    private fun applyWhitePaper(pixels: IntArray, w: Int, h: Int) {
        applyMagicEnhance(pixels, w, h, preserveColor = true, strength = 1.0f, boostSat = 1.0f)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val l = (r * 77 + g * 150 + b * 29) shr 8
            if (l > 205 && abs(r - g) < 28 && abs(g - b) < 28) {
                pixels[i] = Color.WHITE
            }
        }
    }

    private fun applyReceiptEnhance(pixels: IntArray, w: Int, h: Int) {
        // Recover faded thermal receipt ink using local adaptive thresholding + dark ink boost
        applyAdaptiveClean(pixels, w, h, binary = false, thresholdOffset = 0.055f)
        applyGrayscaleAutoLevels(pixels)
        for (i in pixels.indices) {
            val v = pixels[i] and 0xFF
            val boosted = if (v < 210) (v * 0.65f).toInt().coerceIn(0, 255) else 255
            pixels[i] = (0xFF shl 24) or (boosted shl 16) or (boosted shl 8) or boosted
        }
    }

    private fun applyPhotoEnhance(pixels: IntArray) {
        for (i in pixels.indices) {
            val c = pixels[i]
            var r = ((c shr 16) and 0xFF).toFloat()
            var g = ((c shr 8) and 0xFF).toFloat()
            var b = (c and 0xFF).toFloat()
            // Gentle shadow lift + micro contrast + vibrancy
            r = ((r - 128f) * 1.08f + 131f).coerceIn(0f, 255f)
            g = ((g - 128f) * 1.08f + 131f).coerceIn(0f, 255f)
            b = ((b - 128f) * 1.08f + 131f).coerceIn(0f, 255f)
            val l = r * 0.299f + g * 0.587f + b * 0.114f
            r = (l + (r - l) * 1.15f).coerceIn(0f, 255f)
            g = (l + (g - l) * 1.15f).coerceIn(0f, 255f)
            b = (l + (b - l) * 1.15f).coerceIn(0f, 255f)
            pixels[i] = (0xFF shl 24) or (r.toInt() shl 16) or (g.toInt() shl 8) or b.toInt()
        }
    }

    private fun applyInkSaver(pixels: IntArray, w: Int, h: Int) {
        applyAdaptiveClean(pixels, w, h, binary = false, thresholdOffset = 0.08f)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val l = (r * 77 + g * 150 + b * 29) shr 8
            if (l > 190) {
                pixels[i] = Color.WHITE
            } else {
                // Lighten dark solid fills by 22% to conserve printer ink while keeping crisp text
                val nr = (r + 52).coerceAtMost(235)
                val ng = (g + 52).coerceAtMost(235)
                val nb = (b + 52).coerceAtMost(235)
                pixels[i] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
        }
    }

    private fun applyManualAdjustments(pixels: IntArray, w: Int, h: Int, p: EnhancementParams) {
        val hasTone = abs(p.brightness) > 0.01f || abs(p.contrast - 1f) > 0.01f ||
            abs(p.saturation - 1f) > 0.01f || abs(p.exposure) > 0.01f ||
            abs(p.highlights) > 0.01f || abs(p.shadows) > 0.01f ||
            abs(p.temperature) > 0.01f || p.backgroundWhitening > 0.01f

        if (hasTone) {
            val expMul = 2.0.pow(p.exposure.toDouble()).toFloat()
            val brightAdd = p.brightness * 85f
            val tempShift = p.temperature * 34f
            for (i in pixels.indices) {
                val c = pixels[i]
                var r = ((c shr 16) and 0xFF).toFloat()
                var g = ((c shr 8) and 0xFF).toFloat()
                var b = (c and 0xFF).toFloat()

                // Exposure & brightness
                r = r * expMul + brightAdd
                g = g * expMul + brightAdd
                b = b * expMul + brightAdd

                // Shadows & highlights
                val luma = (r * 0.299f + g * 0.587f + b * 0.114f).coerceIn(0f, 255f)
                if (abs(p.shadows) > 0.01f && luma < 128f) {
                    val weight = (128f - luma) / 128f
                    val delta = p.shadows * 60f * weight
                    r += delta; g += delta; b += delta
                }
                if (abs(p.highlights) > 0.01f && luma > 128f) {
                    val weight = (luma - 128f) / 127f
                    val delta = p.highlights * 60f * weight
                    r += delta; g += delta; b += delta
                }

                // Temperature
                r += tempShift
                b -= tempShift

                // Contrast
                r = (r - 128f) * p.contrast + 128f
                g = (g - 128f) * p.contrast + 128f
                b = (b - 128f) * p.contrast + 128f

                // Saturation
                if (abs(p.saturation - 1f) > 0.01f) {
                    val nl = r * 0.299f + g * 0.587f + b * 0.114f
                    r = nl + (r - nl) * p.saturation
                    g = nl + (g - nl) * p.saturation
                    b = nl + (b - nl) * p.saturation
                }

                // Background whitening
                if (p.backgroundWhitening > 0.01f) {
                    val nl = r * 0.299f + g * 0.587f + b * 0.114f
                    val cutoff = 230f - p.backgroundWhitening * 70f
                    if (nl > cutoff) {
                        val blend = ((nl - cutoff) / (255f - cutoff).coerceAtLeast(1f) * p.backgroundWhitening).coerceIn(0f, 1f)
                        r += (255f - r) * blend
                        g += (255f - g) * blend
                        b += (255f - b) * blend
                    }
                }

                pixels[i] = (0xFF shl 24) or
                    (r.toInt().coerceIn(0, 255) shl 16) or
                    (g.toInt().coerceIn(0, 255) shl 8) or
                    b.toInt().coerceIn(0, 255)
            }
        }

        // Noise reduction (3x3 edge-preserving blend)
        if (p.noiseReduction > 0.05f) {
            val copy = pixels.copyOf()
            val alpha = p.noiseReduction.coerceIn(0f, 0.75f)
            for (y in 1 until h - 1) {
                val row = y * w
                for (x in 1 until w - 1) {
                    val c = copy[row + x]
                    val cr = (c shr 16) and 0xFF
                    val cg = (c shr 8) and 0xFF
                    val cb = c and 0xFF
                    var sr = 0; var sg = 0; var sb = 0; var cnt = 0
                    for (dy in -1..1) {
                        val nr = (y + dy) * w
                        for (dx in -1..1) {
                            val nc = copy[nr + x + dx]
                            val nrV = (nc shr 16) and 0xFF
                            val ngV = (nc shr 8) and 0xFF
                            val nbV = nc and 0xFF
                            if (abs(nrV - cr) + abs(ngV - cg) + abs(nbV - cb) < 70) {
                                sr += nrV; sg += ngV; sb += nbV; cnt++
                            }
                        }
                    }
                    if (cnt > 0) {
                        val outR = (cr * (1f - alpha) + (sr / cnt) * alpha).toInt().coerceIn(0, 255)
                        val outG = (cg * (1f - alpha) + (sg / cnt) * alpha).toInt().coerceIn(0, 255)
                        val outB = (cb * (1f - alpha) + (sb / cnt) * alpha).toInt().coerceIn(0, 255)
                        pixels[row + x] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
                    }
                }
            }
        }

        // Sharpness (3x3 unsharp mask)
        if (p.sharpness > 0.05f) {
            val copy = pixels.copyOf()
            val amount = p.sharpness * 1.4f
            for (y in 1 until h - 1) {
                val row = y * w
                for (x in 1 until w - 1) {
                    val c = copy[row + x]
                    val cr = (c shr 16) and 0xFF
                    val cg = (c shr 8) and 0xFF
                    val cb = c and 0xFF
                    val n1 = copy[row + x - 1]
                    val n2 = copy[row + x + 1]
                    val n3 = copy[row - w + x]
                    val n4 = copy[row + w + x]
                    val avgR = (((n1 shr 16) and 0xFF) + ((n2 shr 16) and 0xFF) + ((n3 shr 16) and 0xFF) + ((n4 shr 16) and 0xFF)) shr 2
                    val avgG = (((n1 shr 8) and 0xFF) + ((n2 shr 8) and 0xFF) + ((n3 shr 8) and 0xFF) + ((n4 shr 8) and 0xFF)) shr 2
                    val avgB = ((n1 and 0xFF) + (n2 and 0xFF) + (n3 and 0xFF) + (n4 and 0xFF)) shr 2
                    val outR = (cr + (cr - avgR) * amount).toInt().coerceIn(0, 255)
                    val outG = (cg + (cg - avgG) * amount).toInt().coerceIn(0, 255)
                    val outB = (cb + (cb - avgB) * amount).toInt().coerceIn(0, 255)
                    pixels[row + x] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
                }
            }
        }
    }

    private fun computeLumaIntegral(pixels: IntArray, w: Int, h: Int): LongArray {
        val integral = LongArray((w + 1) * (h + 1))
        val stride = w + 1
        for (y in 1..h) {
            var rowSum = 0L
            val pRow = (y - 1) * w
            val iRow = y * stride
            val prevRow = (y - 1) * stride
            for (x in 1..w) {
                val c = pixels[pRow + x - 1]
                val luma = (((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
                rowSum += luma
                integral[iRow + x] = integral[prevRow + x] + rowSum
            }
        }
        return integral
    }

    private fun boxMean(integral: LongArray, w: Int, x1: Int, y1: Int, x2: Int, y2: Int): Float {
        val stride = w + 1
        val area = ((x2 - x1 + 1) * (y2 - y1 + 1)).coerceAtLeast(1)
        val sum = integral[(y2 + 1) * stride + (x2 + 1)] -
            integral[y1 * stride + (x2 + 1)] -
            integral[(y2 + 1) * stride + x1] +
            integral[y1 * stride + x1]
        return sum.toFloat() / area
    }
}
