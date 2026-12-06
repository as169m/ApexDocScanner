package com.example.apexscan.feature.scanner

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaActionSound
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FilterNone
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.apexscan.core.camera.BarcodeScanResult
import com.example.apexscan.core.camera.CameraFrameAnalyzer
import com.example.apexscan.core.documentdetection.LiveScanStabilityTracker
import com.example.apexscan.domain.model.DetectionOverlayState
import com.example.apexscan.domain.model.DocumentDetectionResult
import com.example.apexscan.domain.model.FlashPreference
import com.example.apexscan.domain.model.ScanMode
import com.example.apexscan.feature.home.ApexScanViewModel
import com.example.ui.theme.ApexBlue
import com.example.ui.theme.ApexError
import com.example.ui.theme.ApexSuccess
import com.example.ui.theme.ApexWarning
import java.io.File
import java.util.concurrent.Executors

@Composable
fun LiveScannerScreen(
    viewModel: ApexScanViewModel,
    initialMode: ScanMode = ScanMode.STANDARD,
    targetDocumentId: Long? = null,
    onBack: () -> Unit,
    onNavigateToCrop: () -> Unit,
    onNavigateToDocument: (Long) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val batchItems by viewModel.batchItems.collectAsStateWithLifecycle()
    val idCardFrontPath by viewModel.idCardFrontPath.collectAsStateWithLifecycle()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var scanMode by remember { mutableStateOf(initialMode) }
    var isBatchMode by remember { mutableStateOf(false) }
    var autoCapture by remember(prefs.autoCapture) { mutableStateOf(prefs.autoCapture) }
    var showGrid by remember(prefs.showCameraGrid) { mutableStateOf(prefs.showCameraGrid) }
    var flashPref by remember(prefs.flashPreference) { mutableStateOf(prefs.flashPreference) }
    var detection by remember { mutableStateOf(DocumentDetectionResult()) }
    var detectedBarcode by remember { mutableStateOf<BarcodeScanResult?>(null) }
    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var isCapturing by remember { mutableStateOf(false) }

    val stabilityTracker = remember { LiveScanStabilityTracker() }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    val shutterSound = remember { runCatching { MediaActionSound().apply { load(MediaActionSound.SHUTTER_CLICK) } }.getOrNull() }

    DisposableEffect(Unit) {
        onDispose {
            analysisExecutor.shutdown()
            shutterSound?.release()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasCameraPermission = granted }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 15)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importImagesFromUris(uris, targetDocumentId) { docId -> onNavigateToDocument(docId) }
        }
    }

    fun triggerCapture() {
        val capture = imageCapture ?: return
        if (isCapturing) return
        isCapturing = true
        stabilityTracker.notifyManualCapture()
        if (prefs.vibration) view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        if (prefs.shutterSound) runCatching { shutterSound?.play(MediaActionSound.SHUTTER_CLICK) }

        val outFile = File(viewModel.container.storageManager.tempDir, "cap_${System.currentTimeMillis()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(outFile).build()
        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    isCapturing = false
                    viewModel.handleCapturedPhoto(
                        capturedFile = outFile,
                        detectedQuad = detection.quad,
                        scanMode = scanMode,
                        isBatchMode = isBatchMode,
                        targetDocumentId = targetDocumentId,
                        onNavigateToCrop = onNavigateToCrop,
                        onNavigateToDocument = onNavigateToDocument
                    )
                }

                override fun onError(exception: ImageCaptureException) {
                    isCapturing = false
                    viewModel.emitMessage("Capture error: ${exception.message}")
                }
            }
        )
    }

    // Auto-capture trigger when LiveScanStabilityTracker signals stability
    LaunchedEffect(detection.shouldAutoCapture) {
        if (detection.shouldAutoCapture && scanMode != ScanMode.QR_BARCODE && !isCapturing) {
            triggerCapture()
        }
    }

    // Apply flash/torch dynamically
    LaunchedEffect(flashPref, boundCamera, imageCapture) {
        boundCamera?.cameraControl?.enableTorch(flashPref == FlashPreference.TORCH)
        imageCapture?.flashMode = when (flashPref) {
            FlashPreference.ON -> ImageCapture.FLASH_MODE_ON
            FlashPreference.AUTO -> ImageCapture.FLASH_MODE_AUTO
            else -> ImageCapture.FLASH_MODE_OFF
        }
    }

    // Safe QR / Barcode result modal (never auto-opens external URLs!)
    detectedBarcode?.let { barcode ->
        AlertDialog(
            onDismissRequest = { detectedBarcode = null },
            title = { Text("${barcode.formatLabel} Detected") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = barcode.rawValue,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    if (barcode.isUrl) {
                        Text(
                            text = "Security notice: Links are not opened automatically. Verify the URL before visiting.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ApexWarning
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Scanned Code", barcode.rawValue))
                    viewModel.emitMessage("Copied to clipboard")
                    detectedBarcode = null
                }) {
                    Icon(Icons.Filled.ContentCopy, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        viewModel.container.storageManager.shareText(barcode.rawValue, "Share Scanned Code")
                        detectedBarcode = null
                    }) {
                        Icon(Icons.Filled.Share, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Share")
                    }
                    TextButton(onClick = { detectedBarcode = null }) { Text("Close") }
                }
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("live_scanner_screen")
    ) {
        if (!hasCameraPermission) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp)
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.CameraAlt,
                    contentDescription = null,
                    tint = ApexBlue,
                    modifier = Modifier.size(64.dp)
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.camera_permission_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.camera_permission_rationale),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(22.dp))
                Button(
                    onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    modifier = Modifier.testTag("grant_camera_button")
                ) {
                    Text(stringResource(R.string.grant_camera_permission))
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                ) {
                    Icon(Icons.Filled.PhotoLibrary, null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("Import From Gallery Instead", color = Color.White)
                }
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = onBack) { Text("Go Back", color = Color.White.copy(alpha = 0.7f)) }
            }
            return@Box
        }

        // CameraX Preview + Tap-to-Focus + Pinch-to-Zoom
        AndroidView(
            factory = { ctx ->
                val pv = PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }
                previewViewRef = pv
                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                cameraProviderFuture.addListener({
                    runCatching {
                        val provider = cameraProviderFuture.get()
                        val preview = Preview.Builder().build().also {
                            it.surfaceProvider = pv.surfaceProvider
                        }
                        val capture = ImageCapture.Builder()
                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                            .build()
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                            .also { ia ->
                                ia.setAnalyzer(
                                    analysisExecutor,
                                    CameraFrameAnalyzer(
                                        detector = viewModel.container.documentDetector,
                                        stabilityTracker = stabilityTracker,
                                        getScanMode = { scanMode },
                                        isAutoCaptureEnabled = { autoCapture },
                                        onDetectionUpdate = { res -> detection = res },
                                        onBarcodeDetected = { bc ->
                                            if (detectedBarcode == null) detectedBarcode = bc
                                        }
                                    )
                                )
                            }
                        provider.unbindAll()
                        val cam = provider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            capture,
                            analysis
                        )
                        imageCapture = capture
                        boundCamera = cam
                        cameraError = null
                    }.onFailure { err ->
                        cameraError = err.message ?: "Camera unavailable on this device"
                    }
                }, ContextCompat.getMainExecutor(ctx))
                pv
            },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val pv = previewViewRef ?: return@detectTapGestures
                        val factory = pv.meteringPointFactory
                        val pt = factory.createPoint(offset.x, offset.y)
                        val action = FocusMeteringAction.Builder(pt).build()
                        boundCamera?.cameraControl?.startFocusAndMetering(action)
                    }
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoom, _ ->
                        val maxZoom = boundCamera?.cameraInfo?.zoomState?.value?.maxZoomRatio ?: 4f
                        zoomRatio = (zoomRatio * zoom).coerceIn(1f, maxZoom)
                        boundCamera?.cameraControl?.setZoomRatio(zoomRatio)
                    }
                }
        )

        // Camera Grid + Real-Time Document Edge Overlay Canvas
        val overlayColor by animateColorAsState(
            targetValue = when (detection.overlayState) {
                DetectionOverlayState.READY -> ApexSuccess
                DetectionOverlayState.UNSTABLE -> ApexWarning
                DetectionOverlayState.PROBLEM -> ApexError
                DetectionOverlayState.NONE -> Color.White.copy(alpha = 0.45f)
            },
            label = "overlay_color"
        )

        Canvas(modifier = Modifier.fillMaxSize()) {
            if (showGrid) {
                val thirdW = size.width / 3f
                val thirdH = size.height / 3f
                val gridColor = Color.White.copy(alpha = 0.22f)
                drawLine(gridColor, Offset(thirdW, 0f), Offset(thirdW, size.height), strokeWidth = 1.5f)
                drawLine(gridColor, Offset(thirdW * 2, 0f), Offset(thirdW * 2, size.height), strokeWidth = 1.5f)
                drawLine(gridColor, Offset(0f, thirdH), Offset(size.width, thirdH), strokeWidth = 1.5f)
                drawLine(gridColor, Offset(0f, thirdH * 2), Offset(size.width, thirdH * 2), strokeWidth = 1.5f)
            }

            if (scanMode == ScanMode.QR_BARCODE) {
                val boxSize = size.minDimension * 0.62f
                val left = (size.width - boxSize) / 2f
                val top = (size.height - boxSize) / 2f
                val cornerLen = 46f
                val c = ApexBlue
                // QR reticle brackets
                drawLine(c, Offset(left, top), Offset(left + cornerLen, top), 8f, StrokeCap.Round)
                drawLine(c, Offset(left, top), Offset(left, top + cornerLen), 8f, StrokeCap.Round)
                drawLine(c, Offset(left + boxSize, top), Offset(left + boxSize - cornerLen, top), 8f, StrokeCap.Round)
                drawLine(c, Offset(left + boxSize, top), Offset(left + boxSize, top + cornerLen), 8f, StrokeCap.Round)
                drawLine(c, Offset(left, top + boxSize), Offset(left + cornerLen, top + boxSize), 8f, StrokeCap.Round)
                drawLine(c, Offset(left, top + boxSize), Offset(left, top + boxSize - cornerLen), 8f, StrokeCap.Round)
                drawLine(c, Offset(left + boxSize, top + boxSize), Offset(left + boxSize - cornerLen, top + boxSize), 8f, StrokeCap.Round)
                drawLine(c, Offset(left + boxSize, top + boxSize), Offset(left + boxSize, top + boxSize - cornerLen), 8f, StrokeCap.Round)
            } else {
                detection.quad?.let { q ->
                    val pts = q.asList().map { Offset(it.x * size.width, it.y * size.height) }
                    val path = Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        lineTo(pts[1].x, pts[1].y)
                        lineTo(pts[2].x, pts[2].y)
                        lineTo(pts[3].x, pts[3].y)
                        close()
                    }
                    drawPath(path, color = overlayColor.copy(alpha = 0.18f))
                    drawPath(
                        path = path,
                        color = overlayColor,
                        style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    pts.forEach { corner ->
                        drawCircle(color = overlayColor, radius = 14f, center = corner)
                        drawCircle(color = Color.White, radius = 6f, center = corner)
                    }
                }
            }
        }

        // Top Camera Controls Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.45f))
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("scanner_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(onClick = {
                    flashPref = when (flashPref) {
                        FlashPreference.OFF -> FlashPreference.AUTO
                        FlashPreference.AUTO -> FlashPreference.ON
                        FlashPreference.ON -> FlashPreference.TORCH
                        FlashPreference.TORCH -> FlashPreference.OFF
                    }
                }, modifier = Modifier.testTag("scanner_flash_button")) {
                    val icon = when (flashPref) {
                        FlashPreference.OFF -> Icons.Filled.FlashOff
                        FlashPreference.AUTO -> Icons.Filled.FlashAuto
                        FlashPreference.ON -> Icons.Filled.FlashOn
                        FlashPreference.TORCH -> Icons.Filled.FlashlightOn
                    }
                    Icon(icon, contentDescription = "Flash: ${flashPref.label}", tint = Color.White)
                }
                IconButton(onClick = { showGrid = !showGrid }) {
                    Icon(
                        if (showGrid) Icons.Filled.GridOn else Icons.Filled.GridOff,
                        contentDescription = "Toggle Grid",
                        tint = Color.White
                    )
                }
                Surface(
                    onClick = { autoCapture = !autoCapture },
                    shape = RoundedCornerShape(99.dp),
                    color = if (autoCapture) ApexBlue else Color.White.copy(alpha = 0.16f),
                    modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (autoCapture) "AUTO" else "MANUAL",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }
                Surface(
                    onClick = { isBatchMode = !isBatchMode },
                    shape = RoundedCornerShape(99.dp),
                    color = if (isBatchMode) ApexSuccess else Color.White.copy(alpha = 0.16f),
                    modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.FilterNone, null, tint = Color.White, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isBatchMode) "BATCH" else "SINGLE",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }
            }
        }

        // Guidance Pill (Icon + Color + Text for non-color-only accessibility)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (cameraError != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ApexError.copy(alpha = 0.9f)
                ) {
                    Text(
                        text = "Camera unavailable: $cameraError. Use Gallery import below.",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            } else {
                val (statusIcon, statusText) = when {
                    scanMode == ScanMode.QR_BARCODE -> Icons.Filled.Info to "Point at QR or Barcode"
                    scanMode == ScanMode.ID_CARD && idCardFrontPath == null -> Icons.Filled.Info to "Step 1/2: Scan Front of ID Card"
                    scanMode == ScanMode.ID_CARD && idCardFrontPath != null -> Icons.Filled.CheckCircle to "Step 2/2: Scan Back of ID Card"
                    detection.overlayState == DetectionOverlayState.READY -> Icons.Filled.CheckCircle to detection.guidanceText
                    detection.overlayState == DetectionOverlayState.PROBLEM -> Icons.Filled.ErrorOutline to detection.guidanceText
                    else -> Icons.Filled.WarningAmber to detection.guidanceText
                }
                Surface(
                    shape = RoundedCornerShape(99.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, overlayColor)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(statusIcon, null, tint = overlayColor, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(7.dp))
                        Text(statusText, style = MaterialTheme.typography.labelMedium, color = Color.White)
                    }
                }
            }
        }

        // Bottom Controls Dock: Batch Strip + Mode Selector + Shutter Row
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.76f))
                .navigationBarsPadding()
                .padding(top = 10.dp, bottom = 14.dp)
        ) {
            // Live Batch Thumbnail Strip
            if (batchItems.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 10.dp)
                ) {
                    items(batchItems, key = { it.id }) { item ->
                        Box(
                            modifier = Modifier
                                .size(width = 48.dp, height = 62.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        ) {
                            AsyncImage(
                                model = File(item.thumbPath),
                                contentDescription = "Captured page",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Remove page",
                                tint = Color.White,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(18.dp)
                                    .background(Color.Black.copy(alpha = 0.65f), CircleShape)
                                    .clickable { viewModel.removeBatchItem(item.id) }
                                    .padding(2.dp)
                            )
                        }
                    }
                }
            }

            // Specialized Scan Mode Selector Strip
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(ScanMode.entries) { mode ->
                    val selected = mode == scanMode
                    Surface(
                        onClick = {
                            scanMode = mode
                            if (mode != ScanMode.ID_CARD) viewModel.clearIdCardFront()
                            stabilityTracker.reset()
                        },
                        shape = RoundedCornerShape(99.dp),
                        color = if (selected) ApexBlue else Color.White.copy(alpha = 0.12f),
                        modifier = Modifier.testTag("scan_mode_${mode.name.lowercase()}")
                    ) {
                        Text(
                            text = mode.shortLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Shutter Row: Gallery Import | Main Shutter Button + Countdown Ring | Batch Done
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = {
                        galleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .testTag("scanner_gallery_button")
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = "Import from Gallery", tint = Color.White)
                }

                // Shutter button with auto-capture progress ring
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(82.dp)
                ) {
                    if (detection.autoCaptureProgress > 0f && autoCapture && scanMode != ScanMode.QR_BARCODE) {
                        CircularProgressIndicator(
                            progress = { detection.autoCaptureProgress },
                            color = ApexSuccess,
                            strokeWidth = 4.dp,
                            modifier = Modifier.size(82.dp)
                        )
                    }
                    Surface(
                        onClick = { if (scanMode != ScanMode.QR_BARCODE) triggerCapture() },
                        shape = CircleShape,
                        color = Color.White,
                        border = BorderStroke(4.dp, Color.White.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .size(68.dp)
                            .testTag("scanner_shutter_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isCapturing) {
                                CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 3.dp)
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(CircleShape)
                                        .background(ApexBlue)
                                )
                            }
                        }
                    }
                }

                // Batch Done button or Page Count badge
                if (batchItems.isNotEmpty()) {
                    Button(
                        onClick = {
                            viewModel.finishBatchSession(targetDocumentId) { docId -> onNavigateToDocument(docId) }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("scanner_batch_done_button")
                    ) {
                        Icon(Icons.Filled.Check, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("${batchItems.size}")
                    }
                } else {
                    Spacer(Modifier.size(52.dp))
                }
            }
        }
    }
}
