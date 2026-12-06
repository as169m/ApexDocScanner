package com.example.apexscan.core.documentdetection

import android.graphics.Bitmap
import com.example.apexscan.domain.model.DetectionOverlayState
import com.example.apexscan.domain.model.DocumentDetectionResult
import com.example.apexscan.domain.model.NormalizedQuad
import com.example.apexscan.domain.model.Point2D
import com.example.apexscan.domain.model.QualityMetrics
import com.example.apexscan.domain.model.ScanMode
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure-Kotlin real-time computer vision engine for document boundary detection and quality scoring.
 *
 * Pipeline:
 * 1. Downsampling & grayscale extraction (Y-plane or Rec.601 luma)
 * 2. 5x5 separable Gaussian smoothing
 * 3. Quality estimation (Laplacian variance sharpness, luminance, glare, RMS contrast, finger heuristic)
 * 4. Sobel gradients + Non-Maximum Suppression + adaptive Hysteresis Canny edge detection
 * 5. 3x3 morphological dilation
 * 6. Connected-component contour extraction
 * 7. Convex hull + Ramer-Douglas-Peucker polygon approximation + 4-corner quadrilateral fitting
 * 8. Multi-factor candidate validation (area, convexity, interior angles, aspect ratio, edge support, contrast)
 * 9. Clockwise corner ordering & confidence scoring
 */
class DocumentDetectorEngine {

    fun detectFromBitmap(
        bitmap: Bitmap,
        scanMode: ScanMode = ScanMode.STANDARD,
        targetAnalysisWidth: Int = 240
    ): DocumentDetectionResult {
        val srcW = bitmap.width
        val srcH = bitmap.height
        if (srcW < 32 || srcH < 32) return DocumentDetectionResult()

        val scale = min(1f, targetAnalysisWidth.toFloat() / max(srcW, srcH))
        val w = (srcW * scale).toInt().coerceAtLeast(32)
        val h = (srcH * scale).toInt().coerceAtLeast(32)
        val small = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, w, h, true) else bitmap
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        if (small !== bitmap) small.recycle()

        val gray = IntArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            gray[i] = (r * 77 + g * 150 + b * 29) shr 8
        }
        return analyzeGrayBuffer(gray, w, h, scanMode)
    }

    fun analyzeGrayBuffer(
        gray: IntArray,
        width: Int,
        height: Int,
        scanMode: ScanMode = ScanMode.STANDARD
    ): DocumentDetectionResult {
        if (width < 32 || height < 32 || gray.size < width * height) {
            return DocumentDetectionResult()
        }

        // Step 2: 5x5 separable Gaussian blur
        val blurred = gaussianBlur5x5(gray, width, height)

        // Step 3: Frame quality metrics (sharpness via Laplacian variance, exposure, glare, contrast)
        val baseQuality = computeQualityMetrics(gray, blurred, width, height)

        // Step 4: Sobel + NMS + Adaptive Hysteresis Canny Edge Detection
        val edges = cannyEdges(blurred, width, height)

        // Step 5: 3x3 Morphological Dilation to bridge minor gaps
        val dilated = dilate3x3(edges, width, height)

        // Step 6-8: Connected-component contours -> Convex Hull -> Quad Fitting -> Multi-factor scoring
        val candidate = findBestDocumentCandidate(dilated, edges, blurred, width, height, scanMode)

        if (candidate == null) {
            val (gKey, gText) = when {
                baseQuality.isUnderexposed -> "improve_lighting" to "Improve lighting"
                baseQuality.isOverexposed -> "reduce_glare" to "Reduce glare"
                else -> "align" to "Align document within frame"
            }
            return DocumentDetectionResult(
                quad = null,
                confidence = 0f,
                overlayState = if (baseQuality.isUnderexposed || baseQuality.isOverexposed) {
                    DetectionOverlayState.PROBLEM
                } else {
                    DetectionOverlayState.NONE
                },
                guidanceKey = gKey,
                guidanceText = gText,
                quality = baseQuality
            )
        }

        val skew = estimatePerspectiveSkewDegrees(candidate.quad)
        val fingerSuspected = detectEdgeFingerObstruction(blurred, width, height, candidate.quad)
        val fullQuality = baseQuality.copy(
            areaRatio = candidate.areaRatio.toDouble(),
            perspectiveSkewDegrees = skew,
            fingerObstructionSuspected = fingerSuspected
        )

        val (state, gKey, gText) = evaluateGuidance(candidate.confidence, fullQuality)
        return DocumentDetectionResult(
            quad = candidate.quad,
            confidence = candidate.confidence,
            overlayState = state,
            guidanceKey = gKey,
            guidanceText = gText,
            quality = fullQuality
        )
    }

    private fun gaussianBlur5x5(src: IntArray, w: Int, h: Int): IntArray {
        val temp = IntArray(w * h)
        val dst = IntArray(w * h)
        // Horizontal pass [1, 4, 6, 4, 1] / 16
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val x0 = (x - 2).coerceAtLeast(0)
                val x1 = (x - 1).coerceAtLeast(0)
                val x3 = (x + 1).coerceAtMost(w - 1)
                val x4 = (x + 2).coerceAtMost(w - 1)
                temp[row + x] = (
                    src[row + x0] +
                        4 * src[row + x1] +
                        6 * src[row + x] +
                        4 * src[row + x3] +
                        src[row + x4]
                    ) shr 4
            }
        }
        // Vertical pass
        for (y in 0 until h) {
            val y0 = (y - 2).coerceAtLeast(0) * w
            val y1 = (y - 1).coerceAtLeast(0) * w
            val y2 = y * w
            val y3 = (y + 1).coerceAtMost(h - 1) * w
            val y4 = (y + 2).coerceAtMost(h - 1) * w
            for (x in 0 until w) {
                dst[y2 + x] = (
                    temp[y0 + x] +
                        4 * temp[y1 + x] +
                        6 * temp[y2 + x] +
                        4 * temp[y3 + x] +
                        temp[y4 + x]
                    ) shr 4
            }
        }
        return dst
    }

    private fun computeQualityMetrics(gray: IntArray, blurred: IntArray, w: Int, h: Int): QualityMetrics {
        var sumLuma = 0.0
        var sumSqLuma = 0.0
        var glareCount = 0
        val count = (w * h).coerceAtLeast(1)
        for (i in 0 until count) {
            val v = gray[i]
            sumLuma += v
            sumSqLuma += v * v
            if (v >= 248) glareCount++
        }
        val mean = sumLuma / count
        val varianceLuma = (sumSqLuma / count) - mean * mean
        val stdDev = sqrt(max(0.0, varianceLuma))
        val contrastScore = (stdDev / 128.0).coerceIn(0.0, 1.0)

        // Laplacian variance for blur estimation (computed on inner region)
        var lapSum = 0.0
        var lapSqSum = 0.0
        var lapCount = 0
        for (y in 2 until h - 2 step 2) {
            val row = y * w
            for (x in 2 until w - 2 step 2) {
                val lap = -4 * gray[row + x] +
                    gray[row + x - 1] + gray[row + x + 1] +
                    gray[row - w + x] + gray[row + w + x]
                lapSum += lap
                lapSqSum += lap * lap
                lapCount++
            }
        }
        val lapMean = if (lapCount > 0) lapSum / lapCount else 0.0
        val lapVariance = if (lapCount > 0) max(0.0, (lapSqSum / lapCount) - lapMean * lapMean) else 0.0

        return QualityMetrics(
            sharpnessVariance = lapVariance,
            meanLuminance = mean,
            glareRatio = glareCount.toDouble() / count,
            contrastScore = contrastScore
        )
    }

    private fun cannyEdges(blurred: IntArray, w: Int, h: Int): ByteArray {
        val mag = IntArray(w * h)
        val dir = ByteArray(w * h)
        var magSum = 0L
        var magNonZero = 0

        for (y in 1 until h - 1) {
            val rPrev = (y - 1) * w
            val rCur = y * w
            val rNext = (y + 1) * w
            for (x in 1 until w - 1) {
                val gx = -blurred[rPrev + x - 1] + blurred[rPrev + x + 1] -
                    2 * blurred[rCur + x - 1] + 2 * blurred[rCur + x + 1] -
                    blurred[rNext + x - 1] + blurred[rNext + x + 1]
                val gy = -blurred[rPrev + x - 1] - 2 * blurred[rPrev + x] - blurred[rPrev + x + 1] +
                    blurred[rNext + x - 1] + 2 * blurred[rNext + x] + blurred[rNext + x + 1]
                val m = abs(gx) + abs(gy)
                mag[rCur + x] = m
                if (m > 12) {
                    magSum += m
                    magNonZero++
                }
                val angle = (Math.toDegrees(atan2(gy.toDouble(), gx.toDouble())) + 180.0) % 180.0
                dir[rCur + x] = when {
                    angle < 22.5 || angle >= 157.5 -> 0
                    angle < 67.5 -> 1
                    angle < 112.5 -> 2
                    else -> 3
                }
            }
        }

        val meanMag = if (magNonZero > 0) (magSum / magNonZero).toInt() else 40
        val highThreshold = (meanMag * 1.15f).toInt().coerceIn(38, 180)
        val lowThreshold = (highThreshold * 0.45f).toInt().coerceAtLeast(16)

        val nms = ByteArray(w * h)
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                val m = mag[idx]
                if (m < lowThreshold) continue
                val (n1, n2) = when (dir[idx].toInt()) {
                    0 -> mag[idx - 1] to mag[idx + 1]
                    1 -> mag[idx - w - 1] to mag[idx + w + 1]
                    2 -> mag[idx - w] to mag[idx + w]
                    else -> mag[idx - w + 1] to mag[idx + w - 1]
                }
                if (m >= n1 && m >= n2) {
                    nms[idx] = if (m >= highThreshold) 2 else 1
                }
            }
        }

        // Hysteresis edge tracking via queue
        val out = ByteArray(w * h)
        val queue = IntArray(w * h)
        var head = 0
        var tail = 0
        for (i in nms.indices) {
            if (nms[i].toInt() == 2) {
                out[i] = 1
                queue[tail++] = i
            }
        }
        while (head < tail) {
            val idx = queue[head++]
            val cx = idx % w
            val cy = idx / w
            if (cx <= 0 || cx >= w - 1 || cy <= 0 || cy >= h - 1) continue
            for (dy in -1..1) {
                val nr = (cy + dy) * w
                for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val ni = nr + cx + dx
                    if (out[ni].toInt() == 0 && nms[ni].toInt() == 1) {
                        out[ni] = 1
                        queue[tail++] = ni
                    }
                }
            }
        }
        return out
    }

    private fun dilate3x3(src: ByteArray, w: Int, h: Int): ByteArray {
        val dst = ByteArray(w * h)
        for (y in 1 until h - 1) {
            val rPrev = (y - 1) * w
            val rCur = y * w
            val rNext = (y + 1) * w
            for (x in 1 until w - 1) {
                if (src[rCur + x].toInt() == 1 ||
                    src[rCur + x - 1].toInt() == 1 || src[rCur + x + 1].toInt() == 1 ||
                    src[rPrev + x].toInt() == 1 || src[rNext + x].toInt() == 1 ||
                    src[rPrev + x - 1].toInt() == 1 || src[rPrev + x + 1].toInt() == 1 ||
                    src[rNext + x - 1].toInt() == 1 || src[rNext + x + 1].toInt() == 1
                ) {
                    dst[rCur + x] = 1
                }
            }
        }
        return dst
    }

    private data class ScoredCandidate(
        val quad: NormalizedQuad,
        val confidence: Float,
        val areaRatio: Float
    )

    private fun findBestDocumentCandidate(
        dilated: ByteArray,
        rawEdges: ByteArray,
        blurred: IntArray,
        w: Int,
        h: Int,
        scanMode: ScanMode
    ): ScoredCandidate? {
        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)
        val totalPixels = (w * h).toFloat()
        val candidates = mutableListOf<ScoredCandidate>()

        for (y in 2 until h - 2) {
            val row = y * w
            for (x in 2 until w - 2) {
                val startIdx = row + x
                if (dilated[startIdx].toInt() == 0 || visited[startIdx]) continue

                // BFS connected component
                var head = 0
                var tail = 0
                queue[tail++] = startIdx
                visited[startIdx] = true
                var minX = x; var maxX = x
                var minY = y; var maxY = y
                val boundaryPts = ArrayList<Point2D>(128)

                while (head < tail) {
                    val idx = queue[head++]
                    val cx = idx % w
                    val cy = idx / w
                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy
                    if (tail % 2 == 0 || boundaryPts.size < 400) {
                        boundaryPts.add(Point2D(cx.toFloat(), cy.toFloat()))
                    }

                    val yMin = (cy - 1).coerceAtLeast(1)
                    val yMax = (cy + 1).coerceAtMost(h - 2)
                    val xMin = (cx - 1).coerceAtLeast(1)
                    val xMax = (cx + 1).coerceAtMost(w - 2)
                    for (ny in yMin..yMax) {
                        val nr = ny * w
                        for (nx in xMin..xMax) {
                            val ni = nr + nx
                            if (dilated[ni].toInt() == 1 && !visited[ni]) {
                                visited[ni] = true
                                queue[tail++] = ni
                            }
                        }
                    }
                }

                val bboxArea = ((maxX - minX) * (maxY - minY)).toFloat()
                if (bboxArea < totalPixels * 0.08f || boundaryPts.size < 24) continue

                val hull = convexHull(boundaryPts)
                if (hull.size < 4) continue
                val quadPx = approximateQuadrilateral(hull) ?: continue
                val normalized = NormalizedQuad.orderClockwise(
                    quadPx.map { Point2D((it.x / w).coerceIn(0f, 1f), (it.y / h).coerceIn(0f, 1f)) }
                )
                if (!normalized.isConvexAndValid()) continue

                val score = scoreCandidate(normalized, rawEdges, blurred, w, h, scanMode)
                if (score != null) candidates.add(score)
            }
        }

        // Also try global strong-edge hull candidate for documents with slightly broken edges
        if (candidates.isEmpty()) {
            val allEdgePts = ArrayList<Point2D>(512)
            val step = max(1, min(w, h) / 140)
            for (y in 4 until h - 4 step step) {
                val r = y * w
                for (x in 4 until w - 4 step step) {
                    if (rawEdges[r + x].toInt() == 1) {
                        allEdgePts.add(Point2D(x.toFloat(), y.toFloat()))
                    }
                }
            }
            if (allEdgePts.size >= 30) {
                val hull = convexHull(allEdgePts)
                val quadPx = approximateQuadrilateral(hull)
                if (quadPx != null) {
                    val normalized = NormalizedQuad.orderClockwise(
                        quadPx.map { Point2D((it.x / w).coerceIn(0f, 1f), (it.y / h).coerceIn(0f, 1f)) }
                    )
                    if (normalized.isConvexAndValid()) {
                        scoreCandidate(normalized, rawEdges, blurred, w, h, scanMode)?.let { candidates.add(it) }
                    }
                }
            }
        }

        return candidates.maxByOrNull { it.confidence }
    }

    private fun scoreCandidate(
        quad: NormalizedQuad,
        rawEdges: ByteArray,
        blurred: IntArray,
        w: Int,
        h: Int,
        scanMode: ScanMode
    ): ScoredCandidate? {
        val areaRatio = quad.area()
        if (areaRatio < 0.08f || areaRatio > 0.96f) return null

        val pts = quad.asList()
        // Check interior angles (should be near 90°, reject extreme degenerate triangles/slivers)
        var anglePenalty = 0f
        for (i in 0 until 4) {
            val prev = pts[(i + 3) % 4]
            val cur = pts[i]
            val next = pts[(i + 1) % 4]
            val v1x = (prev.x - cur.x) * w
            val v1y = (prev.y - cur.y) * h
            val v2x = (next.x - cur.x) * w
            val v2y = (next.y - cur.y) * h
            val len1 = hypot(v1x.toDouble(), v1y.toDouble())
            val len2 = hypot(v2x.toDouble(), v2y.toDouble())
            if (len1 < 12.0 || len2 < 12.0) return null
            val cosTheta = ((v1x * v2x + v1y * v2y) / (len1 * len2)).coerceIn(-1.0, 1.0)
            val deg = Math.toDegrees(acos(cosTheta))
            if (deg < 42.0 || deg > 138.0) return null
            anglePenalty += (abs(90.0 - deg) / 90.0).toFloat()
        }
        val angleScore = (1f - anglePenalty / 4f).coerceIn(0f, 1f)

        // Aspect ratio check adapted by ScanMode
        val topW = hypot(((pts[1].x - pts[0].x) * w).toDouble(), ((pts[1].y - pts[0].y) * h).toDouble())
        val botW = hypot(((pts[2].x - pts[3].x) * w).toDouble(), ((pts[2].y - pts[3].y) * h).toDouble())
        val leftH = hypot(((pts[3].x - pts[0].x) * w).toDouble(), ((pts[3].y - pts[0].y) * h).toDouble())
        val rightH = hypot(((pts[2].x - pts[1].x) * w).toDouble(), ((pts[2].y - pts[1].y) * h).toDouble())
        val avgW = (topW + botW) / 2.0
        val avgH = (leftH + rightH) / 2.0
        val aspect = max(avgW, avgH) / max(1.0, min(avgW, avgH))
        val aspectValid = when (scanMode) {
            ScanMode.ID_CARD -> aspect in 1.0..2.2
            ScanMode.RECEIPT -> aspect in 1.0..5.0
            else -> aspect in 1.0..2.8
        }
        if (!aspectValid) return null

        // Edge support score: sample along the 4 edges and check proximity to Canny edges
        var edgeHits = 0
        var edgeSamples = 0
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            val steps = 20
            for (s in 1 until steps) {
                val t = s / steps.toFloat()
                val px = ((a.x + (b.x - a.x) * t) * w).toInt().coerceIn(2, w - 3)
                val py = ((a.y + (b.y - a.y) * t) * h).toInt().coerceIn(2, h - 3)
                edgeSamples++
                var found = false
                for (dy in -2..2) {
                    val rr = (py + dy) * w
                    for (dx in -2..2) {
                        if (rawEdges[rr + px + dx].toInt() == 1) {
                            found = true
                            break
                        }
                    }
                    if (found) break
                }
                if (found) edgeHits++
            }
        }
        val edgeSupport = if (edgeSamples > 0) edgeHits.toFloat() / edgeSamples else 0f
        if (edgeSupport < 0.28f) return null

        // Interior vs border contrast (paper is usually distinct in luminance from desk/background)
        val cx = ((pts[0].x + pts[1].x + pts[2].x + pts[3].x) * 0.25f * w).toInt().coerceIn(2, w - 3)
        val cy = ((pts[0].y + pts[1].y + pts[2].y + pts[3].y) * 0.25f * h).toInt().coerceIn(2, h - 3)
        val centerLuma = blurred[cy * w + cx].toFloat()
        val cornerBorderLuma = (
            blurred[2 * w + 2] + blurred[2 * w + (w - 3)] +
                blurred[(h - 3) * w + 2] + blurred[(h - 3) * w + (w - 3)]
            ) * 0.25f
        val contrastDiff = (abs(centerLuma - cornerBorderLuma) / 100f).coerceIn(0f, 1f)

        // Area sweet-spot score (18%..82% ideal)
        val areaScore = when {
            areaRatio < 0.14f -> areaRatio / 0.14f * 0.6f
            areaRatio > 0.88f -> (1f - areaRatio) / 0.12f * 0.7f
            else -> 1f
        }.coerceIn(0f, 1f)

        val confidence = (
            edgeSupport * 0.42f +
                angleScore * 0.25f +
                areaScore * 0.20f +
                contrastDiff * 0.13f
            ).coerceIn(0f, 1f)

        if (confidence < 0.35f) return null
        return ScoredCandidate(quad, confidence, areaRatio)
    }

    private fun convexHull(points: List<Point2D>): List<Point2D> {
        if (points.size <= 3) return points
        val sorted = points.sortedWith(compareBy<Point2D> { it.x }.thenBy { it.y })
        val lower = ArrayList<Point2D>()
        for (p in sorted) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0f) {
                lower.removeAt(lower.size - 1)
            }
            lower.add(p)
        }
        val upper = ArrayList<Point2D>()
        for (i in sorted.indices.reversed()) {
            val p = sorted[i]
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0f) {
                upper.removeAt(upper.size - 1)
            }
            upper.add(p)
        }
        lower.removeAt(lower.size - 1)
        upper.removeAt(upper.size - 1)
        lower.addAll(upper)
        return lower
    }

    private fun approximateQuadrilateral(hull: List<Point2D>): List<Point2D>? {
        if (hull.size < 4) return null
        if (hull.size == 4) return hull

        // Perimeter for Ramer-Douglas-Peucker epsilon sweep
        var perimeter = 0f
        for (i in hull.indices) {
            val a = hull[i]
            val b = hull[(i + 1) % hull.size]
            perimeter += hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()).toFloat()
        }
        for (factor in listOf(0.02f, 0.03f, 0.045f, 0.06f, 0.08f, 0.11f)) {
            val approx = rdpClosed(hull, perimeter * factor)
            if (approx.size == 4) return approx
        }

        // Fallback: iteratively drop the vertex with smallest triangle area contribution until 4 corners remain
        val reduced = hull.toMutableList()
        while (reduced.size > 4) {
            var minArea = Float.MAX_VALUE
            var dropIdx = 0
            for (i in reduced.indices) {
                val prev = reduced[(i + reduced.size - 1) % reduced.size]
                val cur = reduced[i]
                val next = reduced[(i + 1) % reduced.size]
                val triArea = abs(cross(prev, cur, next))
                if (triArea < minArea) {
                    minArea = triArea
                    dropIdx = i
                }
            }
            reduced.removeAt(dropIdx)
        }
        return if (reduced.size == 4) reduced else null
    }

    private fun rdpClosed(poly: List<Point2D>, epsilon: Float): List<Point2D> {
        if (poly.size <= 4) return poly
        // Split at farthest pair
        var maxDist = -1f
        var idxA = 0
        var idxB = poly.size / 2
        for (i in poly.indices) {
            val opp = (i + poly.size / 2) % poly.size
            val d = hypot((poly[opp].x - poly[i].x).toDouble(), (poly[opp].y - poly[i].y).toDouble()).toFloat()
            if (d > maxDist) {
                maxDist = d
                idxA = i
                idxB = opp
            }
        }
        val firstArc = ArrayList<Point2D>()
        var idx = idxA
        while (true) {
            firstArc.add(poly[idx])
            if (idx == idxB) break
            idx = (idx + 1) % poly.size
        }
        val secondArc = ArrayList<Point2D>()
        idx = idxB
        while (true) {
            secondArc.add(poly[idx])
            if (idx == idxA) break
            idx = (idx + 1) % poly.size
        }
        val r1 = rdpOpen(firstArc, epsilon)
        val r2 = rdpOpen(secondArc, epsilon)
        val combined = ArrayList<Point2D>(r1.size + r2.size)
        combined.addAll(r1.dropLast(1))
        combined.addAll(r2.dropLast(1))
        return combined
    }

    private fun rdpOpen(pts: List<Point2D>, epsilon: Float): List<Point2D> {
        if (pts.size <= 2) return pts
        var maxDist = 0f
        var splitIdx = 0
        val start = pts.first()
        val end = pts.last()
        for (i in 1 until pts.size - 1) {
            val d = pointToSegmentDistance(pts[i], start, end)
            if (d > maxDist) {
                maxDist = d
                splitIdx = i
            }
        }
        return if (maxDist > epsilon) {
            val left = rdpOpen(pts.subList(0, splitIdx + 1), epsilon)
            val right = rdpOpen(pts.subList(splitIdx, pts.size), epsilon)
            left.dropLast(1) + right
        } else {
            listOf(start, end)
        }
    }

    private fun pointToSegmentDistance(p: Point2D, a: Point2D, b: Point2D): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-6f) return hypot((p.x - a.x).toDouble(), (p.y - a.y).toDouble()).toFloat()
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
        val projX = a.x + t * dx
        val projY = a.y + t * dy
        return hypot((p.x - projX).toDouble(), (p.y - projY).toDouble()).toFloat()
    }

    private fun cross(o: Point2D, a: Point2D, b: Point2D): Float =
        (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)

    private fun estimatePerspectiveSkewDegrees(quad: NormalizedQuad): Double {
        val topW = hypot((quad.topRight.x - quad.topLeft.x).toDouble(), (quad.topRight.y - quad.topLeft.y).toDouble())
        val botW = hypot((quad.bottomRight.x - quad.bottomLeft.x).toDouble(), (quad.bottomRight.y - quad.bottomLeft.y).toDouble())
        val leftH = hypot((quad.bottomLeft.x - quad.topLeft.x).toDouble(), (quad.bottomLeft.y - quad.topLeft.y).toDouble())
        val rightH = hypot((quad.bottomRight.x - quad.topRight.x).toDouble(), (quad.bottomRight.y - quad.topRight.y).toDouble())
        val wRatio = abs(topW - botW) / max(0.01, max(topW, botW))
        val hRatio = abs(leftH - rightH) / max(0.01, max(leftH, rightH))
        return max(wRatio, hRatio) * 90.0
    }

    private fun detectEdgeFingerObstruction(blurred: IntArray, w: Int, h: Int, quad: NormalizedQuad): Boolean {
        // Heuristic: check if a dark localized blob intrudes on midpoint of left/right edges while center is bright
        val cx = ((quad.topLeft.x + quad.bottomRight.x) * 0.5f * w).toInt().coerceIn(2, w - 3)
        val cy = ((quad.topLeft.y + quad.bottomRight.y) * 0.5f * h).toInt().coerceIn(2, h - 3)
        val centerLuma = blurred[cy * w + cx]
        if (centerLuma < 120) return false
        val midLeftX = ((quad.topLeft.x + quad.bottomLeft.x) * 0.5f * w).toInt().coerceIn(2, w - 3)
        val midLeftY = ((quad.topLeft.y + quad.bottomLeft.y) * 0.5f * h).toInt().coerceIn(2, h - 3)
        val midRightX = ((quad.topRight.x + quad.bottomRight.x) * 0.5f * w).toInt().coerceIn(2, w - 3)
        val midRightY = ((quad.topRight.y + quad.bottomRight.y) * 0.5f * h).toInt().coerceIn(2, h - 3)
        return (centerLuma - blurred[midLeftY * w + midLeftX] > 95) &&
            (centerLuma - blurred[midRightY * w + midRightX] > 95)
    }

    private fun evaluateGuidance(confidence: Float, q: QualityMetrics): Triple<DetectionOverlayState, String, String> {
        return when {
            q.isUnderexposed -> Triple(DetectionOverlayState.PROBLEM, "improve_lighting", "Improve lighting")
            q.isOverexposed -> Triple(DetectionOverlayState.PROBLEM, "reduce_glare", "Reduce glare")
            q.areaRatio < 0.16 -> Triple(DetectionOverlayState.PROBLEM, "move_closer", "Move closer")
            q.areaRatio > 0.90 -> Triple(DetectionOverlayState.PROBLEM, "move_farther", "Move farther away")
            q.perspectiveSkewDegrees > 38.0 -> Triple(DetectionOverlayState.PROBLEM, "align", "Align document flatter")
            q.isBlurry -> Triple(DetectionOverlayState.UNSTABLE, "avoid_shadows", "Hold steady for sharper focus")
            confidence < 0.55f -> Triple(DetectionOverlayState.UNSTABLE, "hold_steady", "Hold steady")
            else -> Triple(DetectionOverlayState.READY, "ready", "Document ready")
        }
    }
}

/**
 * Tracks temporal EMA corner smoothing, motion stability, capture cooldown, and duplicate prevention.
 */
class LiveScanStabilityTracker(
    private val requiredStableFrames: Int = 8,
    private val maxCornerDelta: Float = 0.028f,
    private val cooldownMs: Long = 3_000L,
    private val emaAlpha: Float = 0.35f
) {
    private var smoothedQuad: NormalizedQuad? = null
    private var lastCapturedQuad: NormalizedQuad? = null
    private var stableFrames: Int = 0
    private var lastCaptureTimeMs: Long = 0L
    private var awaitingSceneChange: Boolean = false

    fun reset() {
        smoothedQuad = null
        stableFrames = 0
        awaitingSceneChange = false
    }

    fun notifyManualCapture() {
        lastCaptureTimeMs = System.currentTimeMillis()
        stableFrames = 0
    }

    fun update(raw: DocumentDetectionResult, autoCaptureEnabled: Boolean, nowMs: Long = System.currentTimeMillis()): DocumentDetectionResult {
        val incoming = raw.quad
        if (incoming == null) {
            smoothedQuad = null
            stableFrames = 0
            awaitingSceneChange = false
            return raw.copy(stableFrameCount = 0, autoCaptureProgress = 0f, shouldAutoCapture = false)
        }

        val prev = smoothedQuad
        val smoothed = if (prev == null) {
            incoming
        } else {
            NormalizedQuad(
                topLeft = lerp(prev.topLeft, incoming.topLeft, emaAlpha),
                topRight = lerp(prev.topRight, incoming.topRight, emaAlpha),
                bottomRight = lerp(prev.bottomRight, incoming.bottomRight, emaAlpha),
                bottomLeft = lerp(prev.bottomLeft, incoming.bottomLeft, emaAlpha)
            )
        }
        smoothedQuad = smoothed

        val delta = if (prev != null) maxCornerDistance(prev, smoothed) else 1f

        if (awaitingSceneChange) {
            val captured = lastCapturedQuad
            if (captured != null && maxCornerDistance(captured, smoothed) > 0.14f) {
                awaitingSceneChange = false
            } else {
                return raw.copy(
                    quad = smoothed,
                    overlayState = DetectionOverlayState.UNSTABLE,
                    guidanceKey = "next_page",
                    guidanceText = "Move to next page to auto-capture",
                    stableFrameCount = 0,
                    autoCaptureProgress = 0f,
                    shouldAutoCapture = false
                )
            }
        }

        val inCooldown = (nowMs - lastCaptureTimeMs) < cooldownMs
        if (raw.overlayState == DetectionOverlayState.READY && delta <= maxCornerDelta && !inCooldown) {
            stableFrames++
        } else {
            stableFrames = (stableFrames - 1).coerceAtLeast(0)
        }

        val progress = (stableFrames.toFloat() / requiredStableFrames).coerceIn(0f, 1f)
        val shouldCapture = autoCaptureEnabled && stableFrames >= requiredStableFrames && !inCooldown

        if (shouldCapture) {
            lastCaptureTimeMs = nowMs
            lastCapturedQuad = smoothed
            stableFrames = 0
            awaitingSceneChange = true
        }

        val finalState = when {
            raw.overlayState == DetectionOverlayState.PROBLEM -> DetectionOverlayState.PROBLEM
            stableFrames >= 2 -> DetectionOverlayState.READY
            else -> DetectionOverlayState.UNSTABLE
        }
        val finalGuidance = when {
            raw.overlayState == DetectionOverlayState.PROBLEM -> raw.guidanceText
            finalState == DetectionOverlayState.READY -> if (autoCaptureEnabled) "Hold steady… capturing" else "Document ready"
            else -> "Hold steady"
        }

        return raw.copy(
            quad = smoothed,
            overlayState = finalState,
            guidanceText = finalGuidance,
            stableFrameCount = stableFrames,
            autoCaptureProgress = progress,
            shouldAutoCapture = shouldCapture
        )
    }

    private fun lerp(a: Point2D, b: Point2D, alpha: Float): Point2D =
        Point2D(a.x + (b.x - a.x) * alpha, a.y + (b.y - a.y) * alpha)

    private fun maxCornerDistance(a: NormalizedQuad, b: NormalizedQuad): Float {
        val listA = a.asList()
        val listB = b.asList()
        var maxD = 0f
        for (i in 0 until 4) {
            val d = hypot((listA[i].x - listB[i].x).toDouble(), (listA[i].y - listB[i].y).toDouble()).toFloat()
            if (d > maxD) maxD = d
        }
        return maxD
    }
}
