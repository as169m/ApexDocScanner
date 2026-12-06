package com.example.apexscan.core.camera

import android.annotation.SuppressLint
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.example.apexscan.core.documentdetection.DocumentDetectorEngine
import com.example.apexscan.core.documentdetection.LiveScanStabilityTracker
import com.example.apexscan.domain.model.DocumentDetectionResult
import com.example.apexscan.domain.model.ScanMode
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.atomic.AtomicBoolean

data class BarcodeScanResult(
    val rawValue: String,
    val formatLabel: String,
    val isUrl: Boolean
)

/**
 * CameraX ImageAnalysis.Analyzer executing off the main thread.
 * - Uses direct Y-plane downsampling with rotation mapping (zero full-res Bitmap allocations per frame).
 * - Always closes ImageProxy in finally/onComplete.
 * - Supports both live document edge detection and ML Kit barcode/QR scanning.
 */
class CameraFrameAnalyzer(
    private val detector: DocumentDetectorEngine,
    private val stabilityTracker: LiveScanStabilityTracker,
    private val getScanMode: () -> ScanMode,
    private val isAutoCaptureEnabled: () -> Boolean,
    private val onDetectionUpdate: (DocumentDetectionResult) -> Unit,
    private val onBarcodeDetected: (BarcodeScanResult) -> Unit
) : ImageAnalysis.Analyzer {

    private val barcodeScanner by lazy { BarcodeScanning.getClient() }
    private val isProcessingBarcode = AtomicBoolean(false)
    private var reusableGrayBuffer = IntArray(0)
    private var lastAnalyzedTimeMs = 0L

    @SuppressLint("UnsafeOptInUsageError")
    override fun analyze(imageProxy: ImageProxy) {
        val mode = getScanMode()
        if (mode == ScanMode.QR_BARCODE) {
            analyzeBarcode(imageProxy)
            return
        }

        try {
            val now = System.currentTimeMillis()
            // Cap analysis rate to ~12 fps for cool battery & low-end device smoothness
            if (now - lastAnalyzedTimeMs < 80L) return
            lastAnalyzedTimeMs = now

            val yPlane = imageProxy.planes.firstOrNull() ?: return
            val srcW = imageProxy.width
            val srcH = imageProxy.height
            val rowStride = yPlane.rowStride
            val pixelStride = yPlane.pixelStride
            val buffer = yPlane.buffer

            val rotation = imageProxy.imageInfo.rotationDegrees
            val targetLong = 220
            val scaleStep = (maxOf(srcW, srcH) / targetLong).coerceAtLeast(1)
            val sampledW = (srcW / scaleStep).coerceAtLeast(32)
            val sampledH = (srcH / scaleStep).coerceAtLeast(32)

            val outW = if (rotation == 90 || rotation == 270) sampledH else sampledW
            val outH = if (rotation == 90 || rotation == 270) sampledW else sampledH
            val requiredSize = outW * outH
            if (reusableGrayBuffer.size < requiredSize) {
                reusableGrayBuffer = IntArray(requiredSize)
            }

            val limit = buffer.limit()
            for (sy in 0 until sampledH) {
                val srcY = (sy * scaleStep).coerceAtMost(srcH - 1)
                val rowBase = srcY * rowStride
                for (sx in 0 until sampledW) {
                    val srcX = (sx * scaleStep).coerceAtMost(srcW - 1)
                    val idx = rowBase + srcX * pixelStride
                    val luma = if (idx in 0 until limit) (buffer.get(idx).toInt() and 0xFF) else 0
                    val (dx, dy) = when (rotation) {
                        90 -> (sampledH - 1 - sy) to sx
                        180 -> (sampledW - 1 - sx) to (sampledH - 1 - sy)
                        270 -> sy to (sampledW - 1 - sx)
                        else -> sx to sy
                    }
                    reusableGrayBuffer[dy * outW + dx] = luma
                }
            }

            val raw = detector.analyzeGrayBuffer(reusableGrayBuffer, outW, outH, mode)
            val tracked = stabilityTracker.update(raw, isAutoCaptureEnabled(), now)
            onDetectionUpdate(tracked)
        } finally {
            imageProxy.close()
        }
    }

    @SuppressLint("UnsafeOptInUsageError")
    private fun analyzeBarcode(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage == null || !isProcessingBarcode.compareAndSet(false, true)) {
            imageProxy.close()
            return
        }
        val input = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
        barcodeScanner.process(input)
            .addOnSuccessListener { barcodes ->
                val first = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }
                if (first != null) {
                    val value = first.rawValue.orEmpty()
                    val isUrl = value.startsWith("http://", ignoreCase = true) ||
                        value.startsWith("https://", ignoreCase = true)
                    onBarcodeDetected(
                        BarcodeScanResult(
                            rawValue = value,
                            formatLabel = barcodeFormatName(first.format),
                            isUrl = isUrl
                        )
                    )
                }
            }
            .addOnCompleteListener {
                isProcessingBarcode.set(false)
                imageProxy.close()
            }
    }

    private fun barcodeFormatName(format: Int): String = when (format) {
        com.google.mlkit.vision.barcode.common.Barcode.FORMAT_QR_CODE -> "QR Code"
        com.google.mlkit.vision.barcode.common.Barcode.FORMAT_EAN_13 -> "EAN-13"
        com.google.mlkit.vision.barcode.common.Barcode.FORMAT_EAN_8 -> "EAN-8"
        com.google.mlkit.vision.barcode.common.Barcode.FORMAT_UPC_A -> "UPC-A"
        com.google.mlkit.vision.barcode.common.Barcode.FORMAT_UPC_E -> "UPC-E"
        com.google.mlkit.vision.barcode.common.Barcode.FORMAT_CODE_128 -> "Code 128"
        com.google.mlkit.vision.barcode.common.Barcode.FORMAT_CODE_39 -> "Code 39"
        com.google.mlkit.vision.barcode.common.Barcode.FORMAT_PDF417 -> "PDF417"
        com.google.mlkit.vision.barcode.common.Barcode.FORMAT_DATA_MATRIX -> "Data Matrix"
        else -> "Barcode"
    }
}
