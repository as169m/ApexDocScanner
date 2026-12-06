package com.example.apexscan.core.imageprocessing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import com.example.apexscan.domain.model.NormalizedQuad
import com.example.apexscan.domain.model.Point2D
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Performs mathematical 8-DOF homography perspective correction (getPerspectiveTransform + warpPerspective),
 * automatic output dimension computation, rotation, ID card dual-side A4 composition, and Book 2-page splitting.
 */
object PerspectiveCorrector {

    /**
     * Computes 3x3 homography matrix mapping [dst] -> [src] via Gaussian elimination on the 8x8 DLT system.
     */
    fun solveHomography(dst: List<Point2D>, src: List<Point2D>): DoubleArray {
        require(dst.size == 4 && src.size == 4) { "Homography requires exactly 4 point pairs" }
        val a = Array(8) { DoubleArray(9) }
        for (i in 0 until 4) {
            val x = dst[i].x.toDouble()
            val y = dst[i].y.toDouble()
            val u = src[i].x.toDouble()
            val v = src[i].y.toDouble()

            val r1 = 2 * i
            a[r1][0] = x; a[r1][1] = y; a[r1][2] = 1.0
            a[r1][6] = -u * x; a[r1][7] = -u * y; a[r1][8] = u

            val r2 = 2 * i + 1
            a[r2][3] = x; a[r2][4] = y; a[r2][5] = 1.0
            a[r2][6] = -v * x; a[r2][7] = -v * y; a[r2][8] = v
        }

        // Gaussian elimination with partial pivoting
        for (col in 0 until 8) {
            var pivot = col
            var maxVal = abs(a[col][col])
            for (row in col + 1 until 8) {
                val v = abs(a[row][col])
                if (v > maxVal) {
                    maxVal = v
                    pivot = row
                }
            }
            if (maxVal < 1e-10) {
                return doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0)
            }
            if (pivot != col) {
                val tmp = a[col]
                a[col] = a[pivot]
                a[pivot] = tmp
            }
            val div = a[col][col]
            for (j in col..8) a[col][j] /= div
            for (row in 0 until 8) {
                if (row == col) continue
                val factor = a[row][col]
                if (abs(factor) < 1e-12) continue
                for (j in col..8) a[row][j] -= factor * a[col][j]
            }
        }

        return doubleArrayOf(
            a[0][8], a[1][8], a[2][8],
            a[3][8], a[4][8], a[5][8],
            a[6][8], a[7][8], 1.0
        )
    }

    /**
     * Automatically calculates flat rectified document width & height from the four corner points.
     */
    fun computeOutputDimensions(srcWidth: Int, srcHeight: Int, quad: NormalizedQuad, maxSide: Int = 2200): Pair<Int, Int> {
        val tl = Point2D(quad.topLeft.x * srcWidth, quad.topLeft.y * srcHeight)
        val tr = Point2D(quad.topRight.x * srcWidth, quad.topRight.y * srcHeight)
        val br = Point2D(quad.bottomRight.x * srcWidth, quad.bottomRight.y * srcHeight)
        val bl = Point2D(quad.bottomLeft.x * srcWidth, quad.bottomLeft.y * srcHeight)

        val topW = hypot((tr.x - tl.x).toDouble(), (tr.y - tl.y).toDouble())
        val botW = hypot((br.x - bl.x).toDouble(), (br.y - bl.y).toDouble())
        val leftH = hypot((bl.x - tl.x).toDouble(), (bl.y - tl.y).toDouble())
        val rightH = hypot((br.x - tr.x).toDouble(), (br.y - tr.y).toDouble())

        var outW = max(topW, botW).roundToInt().coerceAtLeast(64)
        var outH = max(leftH, rightH).roundToInt().coerceAtLeast(64)

        val longest = max(outW, outH)
        if (longest > maxSide) {
            val scale = maxSide.toFloat() / longest
            outW = (outW * scale).roundToInt().coerceAtLeast(64)
            outH = (outH * scale).roundToInt().coerceAtLeast(64)
        }
        return outW to outH
    }

    /**
     * Applies full perspective warp using bilinear interpolation and homography mapping,
     * followed by optional 90-degree step rotation.
     */
    fun warpPerspective(
        source: Bitmap,
        quad: NormalizedQuad,
        rotationDegrees: Int = 0,
        maxOutputSide: Int = 2200
    ): Bitmap {
        val safeQuad = if (quad.isConvexAndValid()) quad.clamped() else NormalizedQuad.FULL
        val (outW, outH) = computeOutputDimensions(source.width, source.height, safeQuad, maxOutputSide)

        val srcPts = listOf(
            Point2D(safeQuad.topLeft.x * (source.width - 1), safeQuad.topLeft.y * (source.height - 1)),
            Point2D(safeQuad.topRight.x * (source.width - 1), safeQuad.topRight.y * (source.height - 1)),
            Point2D(safeQuad.bottomRight.x * (source.width - 1), safeQuad.bottomRight.y * (source.height - 1)),
            Point2D(safeQuad.bottomLeft.x * (source.width - 1), safeQuad.bottomLeft.y * (source.height - 1))
        )
        val dstPts = listOf(
            Point2D(0f, 0f),
            Point2D((outW - 1).toFloat(), 0f),
            Point2D((outW - 1).toFloat(), (outH - 1).toFloat()),
            Point2D(0f, (outH - 1).toFloat())
        )

        val h = solveHomography(dstPts, srcPts)
        val srcPixels = IntArray(source.width * source.height)
        source.getPixels(srcPixels, 0, source.width, 0, 0, source.width, source.height)
        val dstPixels = IntArray(outW * outH)

        val sw = source.width
        val sh = source.height
        val maxX = sw - 2
        val maxY = sh - 2

        for (y in 0 until outH) {
            val rowOffset = y * outW
            val h1y = h[1] * y + h[2]
            val h4y = h[4] * y + h[5]
            val h7y = h[7] * y + h[8]
            for (x in 0 until outW) {
                val denom = h[6] * x + h7y
                if (abs(denom) < 1e-8) {
                    dstPixels[rowOffset + x] = Color.WHITE
                    continue
                }
                val sx = ((h[0] * x + h1y) / denom).toFloat()
                val sy = ((h[3] * x + h4y) / denom).toFloat()

                val ix = sx.toInt().coerceIn(0, maxX.coerceAtLeast(0))
                val iy = sy.toInt().coerceIn(0, maxY.coerceAtLeast(0))
                val fx = (sx - ix).coerceIn(0f, 1f)
                val fy = (sy - iy).coerceIn(0f, 1f)

                val p00 = srcPixels[iy * sw + ix]
                val p10 = srcPixels[iy * sw + min(ix + 1, sw - 1)]
                val p01 = srcPixels[min(iy + 1, sh - 1) * sw + ix]
                val p11 = srcPixels[min(iy + 1, sh - 1) * sw + min(ix + 1, sw - 1)]

                dstPixels[rowOffset + x] = bilerpColor(p00, p10, p01, p11, fx, fy)
            }
        }

        val warped = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        warped.setPixels(dstPixels, 0, outW, 0, 0, outW, outH)

        val normRot = ((rotationDegrees % 360) + 360) % 360
        return when (normRot) {
            90, 180, 270 -> {
                val rotated = rotateRightAnglePixels(dstPixels, outW, outH, normRot)
                warped.recycle()
                rotated
            }
            0 -> warped
            else -> {
                val matrix = Matrix().apply { postRotate(normRot.toFloat()) }
                val rotated = Bitmap.createBitmap(warped, 0, 0, warped.width, warped.height, matrix, true)
                if (rotated !== warped) warped.recycle()
                rotated
            }
        }
    }

    private fun rotateRightAnglePixels(src: IntArray, w: Int, h: Int, deg: Int): Bitmap {
        val dstW = if (deg == 180) w else h
        val dstH = if (deg == 180) h else w
        val dst = IntArray(dstW * dstH)
        when (deg) {
            90 -> {
                for (y in 0 until h) {
                    val row = y * w
                    val nx = h - 1 - y
                    for (x in 0 until w) {
                        dst[x * dstW + nx] = src[row + x]
                    }
                }
            }
            180 -> {
                val total = w * h
                for (i in 0 until total) {
                    dst[total - 1 - i] = src[i]
                }
            }
            270 -> {
                for (y in 0 until h) {
                    val row = y * w
                    for (x in 0 until w) {
                        val ny = w - 1 - x
                        dst[ny * dstW + y] = src[row + x]
                    }
                }
            }
        }
        return Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888).apply {
            setPixels(dst, 0, dstW, 0, 0, dstW, dstH)
        }
    }

    /**
     * Combines Front and Back ID card scans onto a crisp A4 page layout (vertical or horizontal).
     */
    fun composeIdCardA4(
        front: Bitmap,
        back: Bitmap,
        verticalLayout: Boolean = true,
        marginFraction: Float = 0.08f
    ): Bitmap {
        val a4W = 1240
        val a4H = 1754
        val result = Bitmap.createBitmap(a4W, a4H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val marginX = (a4W * marginFraction).coerceIn(32f, 200f)
        val marginY = (a4H * marginFraction).coerceIn(48f, 240f)
        val gap = 64f

        if (verticalLayout) {
            val slotW = a4W - 2 * marginX
            val slotH = (a4H - 2 * marginY - gap) / 2f
            drawBitmapFitCenter(canvas, front, RectF(marginX, marginY, marginX + slotW, marginY + slotH), paint)
            drawBitmapFitCenter(canvas, back, RectF(marginX, marginY + slotH + gap, marginX + slotW, a4H - marginY), paint)
        } else {
            val slotW = (a4W - 2 * marginX - gap) / 2f
            val slotH = a4H * 0.45f
            val top = (a4H - slotH) / 2f
            drawBitmapFitCenter(canvas, front, RectF(marginX, top, marginX + slotW, top + slotH), paint)
            drawBitmapFitCenter(canvas, back, RectF(marginX + slotW + gap, top, a4W - marginX, top + slotH), paint)
        }
        return result
    }

    /**
     * Splits a two-page open book capture into Left and Right pages with center gutter shadow lightening.
     */
    fun splitBookSpread(spread: Bitmap): Pair<Bitmap, Bitmap> {
        val midX = spread.width / 2
        val left = Bitmap.createBitmap(spread, 0, 0, midX.coerceAtLeast(1), spread.height)
        val right = Bitmap.createBitmap(spread, midX, 0, (spread.width - midX).coerceAtLeast(1), spread.height)
        lightenGutterEdge(left, isRightEdge = true)
        lightenGutterEdge(right, isRightEdge = false)
        return left to right
    }

    private fun lightenGutterEdge(page: Bitmap, isRightEdge: Boolean) {
        val w = page.width
        val h = page.height
        val gutterBand = (w * 0.12f).toInt().coerceAtLeast(4)
        val pixels = IntArray(w * h)
        page.getPixels(pixels, 0, w, 0, 0, w, h)
        for (y in 0 until h) {
            val row = y * w
            for (offset in 0 until gutterBand) {
                val x = if (isRightEdge) (w - 1 - offset) else offset
                val weight = 1f - (offset.toFloat() / gutterBand)
                val lift = (weight * 48f).toInt()
                val c = pixels[row + x]
                val r = (((c shr 16) and 0xFF) + lift).coerceAtMost(255)
                val g = (((c shr 8) and 0xFF) + lift).coerceAtMost(255)
                val b = ((c and 0xFF) + lift).coerceAtMost(255)
                pixels[row + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        page.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun drawBitmapFitCenter(canvas: Canvas, bmp: Bitmap, slot: RectF, paint: Paint) {
        val scale = min(slot.width() / bmp.width, slot.height() / bmp.height)
        val drawW = bmp.width * scale
        val drawH = bmp.height * scale
        val left = slot.left + (slot.width() - drawW) / 2f
        val top = slot.top + (slot.height() - drawH) / 2f
        val dst = RectF(left, top, left + drawW, top + drawH)
        canvas.drawBitmap(bmp, null, dst, paint)
        val borderPaint = Paint().apply {
            color = Color.LTGRAY
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        canvas.drawRect(dst, borderPaint)
    }

    private fun bilerpColor(p00: Int, p10: Int, p01: Int, p11: Int, fx: Float, fy: Float): Int {
        val invX = 1f - fx
        val invY = 1f - fy
        val w00 = invX * invY
        val w10 = fx * invY
        val w01 = invX * fy
        val w11 = fx * fy

        val r = (((p00 shr 16) and 0xFF) * w00 + ((p10 shr 16) and 0xFF) * w10 +
            ((p01 shr 16) and 0xFF) * w01 + ((p11 shr 16) and 0xFF) * w11).toInt().coerceIn(0, 255)
        val g = (((p00 shr 8) and 0xFF) * w00 + ((p10 shr 8) and 0xFF) * w10 +
            ((p01 shr 8) and 0xFF) * w01 + ((p11 shr 8) and 0xFF) * w11).toInt().coerceIn(0, 255)
        val b = ((p00 and 0xFF) * w00 + (p10 and 0xFF) * w10 +
            (p01 and 0xFF) * w01 + (p11 and 0xFF) * w11).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
