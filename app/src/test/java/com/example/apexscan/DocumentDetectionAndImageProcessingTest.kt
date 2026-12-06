package com.example.apexscan

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import com.example.apexscan.core.documentdetection.DocumentDetectorEngine
import com.example.apexscan.core.documentdetection.LiveScanStabilityTracker
import com.example.apexscan.core.imageprocessing.ImageEnhancementEngine
import com.example.apexscan.core.imageprocessing.PerspectiveCorrector
import com.example.apexscan.domain.model.DetectionOverlayState
import com.example.apexscan.domain.model.DocumentDetectionResult
import com.example.apexscan.domain.model.EnhancementParams
import com.example.apexscan.domain.model.FilterType
import com.example.apexscan.domain.model.NormalizedQuad
import com.example.apexscan.domain.model.Point2D
import com.example.apexscan.domain.model.ScanMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DocumentDetectionAndImageProcessingTest {

    private val detector = DocumentDetectorEngine()

    private fun createBitmapWithPixels(w: Int, h: Int, fill: (x: Int, y: Int) -> Int): Bitmap {
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                pixels[row + x] = fill(x, y)
            }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    private fun pointInConvexQuad(px: Float, py: Float, quad: List<Point2D>): Boolean {
        var pos = 0
        var neg = 0
        for (i in 0 until 4) {
            val a = quad[i]
            val b = quad[(i + 1) % 4]
            val cross = (b.x - a.x) * (py - a.y) - (b.y - a.y) * (px - a.x)
            if (cross > 0f) pos++ else if (cross < 0f) neg++
        }
        return pos == 0 || neg == 0
    }

    @Test
    fun `detects clear rectangular document on dark desk background`() {
        val bg = Color.rgb(24, 28, 36)
        val paper = Color.rgb(245, 245, 242)
        val ink = Color.rgb(20, 20, 20)
        val bmp = createBitmapWithPixels(240, 320) { x, y ->
            if (x in 36..204 && y in 44..276) {
                if (x in 56..184 && y in 70..240 && y % 14 in 0..1) ink else paper
            } else {
                bg
            }
        }

        val result = detector.detectFromBitmap(bmp, ScanMode.STANDARD, targetAnalysisWidth = 240)
        assertNotNull("Expected detected quad on high-contrast sheet", result.quad)
        assertTrue("Expected positive confidence", result.confidence >= 0.45f)
        val q = result.quad!!
        assertTrue("Quad must be convex and valid", q.isConvexAndValid())
        assertTrue("Top-left X near 0.15", abs(q.topLeft.x - 0.15f) < 0.08f)
        assertTrue("Bottom-right X near 0.85", abs(q.bottomRight.x - 0.85f) < 0.08f)
        bmp.recycle()
    }

    @Test
    fun `detects perspective-skewed document polygon`() {
        val quadPts = listOf(
            Point2D(52f, 54f),
            Point2D(192f, 62f),
            Point2D(208f, 268f),
            Point2D(34f, 258f)
        )
        val bg = Color.rgb(20, 22, 28)
        val bmp = createBitmapWithPixels(240, 320) { x, y ->
            if (pointInConvexQuad(x.toFloat(), y.toFloat(), quadPts)) Color.WHITE else bg
        }

        val result = detector.detectFromBitmap(bmp, ScanMode.STANDARD, targetAnalysisWidth = 240)
        assertNotNull("Expected tilted quad detection", result.quad)
        assertTrue("Detected quad should be convex", result.quad!!.isConvexAndValid())
        bmp.recycle()
    }

    @Test
    fun `flags underexposed dark frames and overexposed glare frames`() {
        val dark = IntArray(120 * 160) { 14 }
        val darkResult = detector.analyzeGrayBuffer(dark, 120, 160)
        assertTrue(darkResult.quality.isUnderexposed)
        assertEquals(DetectionOverlayState.PROBLEM, darkResult.overlayState)

        val bright = IntArray(120 * 160) { 253 }
        val brightResult = detector.analyzeGrayBuffer(bright, 120, 160)
        assertTrue(brightResult.quality.isOverexposed)
        assertEquals(DetectionOverlayState.PROBLEM, brightResult.overlayState)
    }

    @Test
    fun `sharp checkerboard scores much higher Laplacian variance than uniform frame`() {
        val w = 120
        val h = 120
        val flat = IntArray(w * h) { 140 }
        val sharp = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if (((x / 2) + (y / 2)) % 2 == 0) 240 else 30
        }
        val flatMetrics = detector.analyzeGrayBuffer(flat, w, h).quality
        val sharpMetrics = detector.analyzeGrayBuffer(sharp, w, h).quality
        assertTrue(
            "Expected sharp variance (${sharpMetrics.sharpnessVariance}) > flat (${flatMetrics.sharpnessVariance})",
            sharpMetrics.sharpnessVariance > flatMetrics.sharpnessVariance + 100.0
        )
    }

    @Test
    fun `stability tracker auto-captures after stable frames and prevents immediate duplicate`() {
        val tracker = LiveScanStabilityTracker(requiredStableFrames = 4, cooldownMs = 3_000L)
        val quad = NormalizedQuad(
            topLeft = Point2D(0.12f, 0.12f),
            topRight = Point2D(0.88f, 0.12f),
            bottomRight = Point2D(0.88f, 0.88f),
            bottomLeft = Point2D(0.12f, 0.88f)
        )
        val readyRaw = DocumentDetectionResult(
            quad = quad,
            confidence = 0.88f,
            overlayState = DetectionOverlayState.READY
        )

        var captured = false
        var now = 10_000L
        repeat(6) {
            now += 100L
            val res = tracker.update(readyRaw, autoCaptureEnabled = true, nowMs = now)
            if (res.shouldAutoCapture) captured = true
        }
        assertTrue("Expected auto-capture trigger after stable frames", captured)

        now += 5_000L
        val duplicateAttempt = tracker.update(readyRaw, autoCaptureEnabled = true, nowMs = now)
        assertFalse("Duplicate auto-capture must be blocked until scene changes", duplicateAttempt.shouldAutoCapture)
        assertEquals("next_page", duplicateAttempt.guidanceKey)
    }

    @Test
    fun `perspective corrector solves homography and warps sub-region accurately`() {
        val src = createBitmapWithPixels(200, 200) { x, y ->
            if (x in 40..160 && y in 40..160) Color.RED else Color.BLACK
        }

        val quad = NormalizedQuad(
            topLeft = Point2D(0.20f, 0.20f),
            topRight = Point2D(0.80f, 0.20f),
            bottomRight = Point2D(0.80f, 0.80f),
            bottomLeft = Point2D(0.20f, 0.80f)
        )
        val warped = PerspectiveCorrector.warpPerspective(src, quad, rotationDegrees = 90)
        assertTrue("Warped width should be >= 64", warped.width >= 64)
        assertTrue("Warped height should be >= 64", warped.height >= 64)
        val centerPixel = warped.getPixel(warped.width / 2, warped.height / 2)
        assertTrue("Center pixel should be predominantly red", Color.red(centerPixel) > 200 && Color.green(centerPixel) < 40)
        src.recycle()
        warped.recycle()
    }

    @Test
    fun `id card A4 composer and book spread splitter work accurately`() {
        val front = Bitmap.createBitmap(300, 190, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.CYAN) }
        val back = Bitmap.createBitmap(300, 190, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.YELLOW) }
        val a4 = PerspectiveCorrector.composeIdCardA4(front, back, verticalLayout = true)
        assertEquals(1240, a4.width)
        assertEquals(1754, a4.height)

        val spread = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(180, 180, 180)) }
        val (left, right) = PerspectiveCorrector.splitBookSpread(spread)
        assertEquals(200, left.width)
        assertEquals(200, right.width)
        assertEquals(200, left.height)

        val leftGutterPixel = Color.red(left.getPixel(left.width - 1, 100))
        val rightGutterPixel = Color.red(right.getPixel(0, 100))
        assertTrue("Left page right gutter should be lifted", leftGutterPixel > 200)
        assertTrue("Right page left gutter should be lifted", rightGutterPixel > 200)

        front.recycle(); back.recycle(); a4.recycle(); spread.recycle(); left.recycle(); right.recycle()
    }

    @Test
    fun `all 12 enhancement filters and manual sliders execute cleanly`() {
        val paper = Color.rgb(225, 222, 215)
        val header = Color.rgb(30, 40, 110)
        val ink = Color.rgb(20, 20, 20)
        val src = createBitmapWithPixels(96, 96) { x, y ->
            when {
                x in 18..78 && y in 18..40 -> header
                (x - 48) * (x - 48) + (y - 68) * (y - 68) <= 196 -> ink
                else -> paper
            }
        }

        val customParams = EnhancementParams(
            brightness = 0.1f,
            contrast = 1.15f,
            saturation = 1.05f,
            sharpness = 0.25f,
            exposure = 0.08f,
            highlights = -0.05f,
            shadows = 0.1f,
            temperature = 0.05f,
            noiseReduction = 0.2f,
            backgroundWhitening = 0.3f,
            flipHorizontal = false
        )

        FilterType.entries.forEach { filter ->
            val out = ImageEnhancementEngine.applyEnhancements(src, filter, customParams)
            assertEquals(src.width, out.width)
            assertEquals(src.height, out.height)
            out.recycle()
        }

        val thumbs = ImageEnhancementEngine.generateFilterThumbnails(src, thumbSize = 48)
        assertEquals(FilterType.entries.size, thumbs.size)
        thumbs.values.forEach { it.recycle() }
        src.recycle()
    }

    @Test
    fun `signature transparency extraction inpainting and permanent redaction work`() {
        val sigSrc = createBitmapWithPixels(64, 64) { x, y ->
            if (x in 10..54 && y in 30..34) Color.BLACK else Color.WHITE
        }
        val transparent = ImageEnhancementEngine.extractTransparentSignature(sigSrc, inkColor = Color.BLUE)
        assertEquals(0, Color.alpha(transparent.getPixel(2, 2)))
        assertTrue(Color.alpha(transparent.getPixel(32, 32)) > 180)

        // Inpainting cleans dark blemish on white paper
        val dirty = createBitmapWithPixels(64, 64) { x, y ->
            if (x in 24..36 && y in 24..36) Color.BLACK else Color.WHITE
        }
        val cleaned = ImageEnhancementEngine.inpaintMaskRegions(dirty, listOf(RectF(0.35f, 0.35f, 0.60f, 0.60f)))
        assertTrue("Inpainted center should be bright paper tone", Color.red(cleaned.getPixel(30, 30)) > 200)

        // Permanent blur & redaction execute cleanly
        val redacted = ImageEnhancementEngine.applyPermanentRedactionsAndBlurs(
            source = dirty,
            redactNormRects = listOf(RectF(0.0f, 0.0f, 0.25f, 0.25f)),
            blurNormRects = listOf(RectF(0.6f, 0.6f, 0.95f, 0.95f))
        )
        assertEquals(Color.BLACK, redacted.getPixel(4, 4))
        assertEquals(dirty.width, redacted.width)
        assertEquals(dirty.height, redacted.height)

        sigSrc.recycle(); transparent.recycle(); dirty.recycle(); cleaned.recycle(); redacted.recycle()
    }
}
