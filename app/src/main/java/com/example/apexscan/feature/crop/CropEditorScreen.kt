package com.example.apexscan.feature.crop

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.apexscan.domain.model.NormalizedQuad
import com.example.apexscan.domain.model.Point2D
import com.example.apexscan.feature.home.ApexScanViewModel
import com.example.ui.theme.ApexBlue
import com.example.ui.theme.ApexError
import com.example.ui.theme.ApexSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.min

@Composable
fun CropEditorScreen(
    viewModel: ApexScanViewModel,
    onRetake: () -> Unit,
    onConfirmed: (documentId: Long, pageId: Long) -> Unit
) {
    val draft by viewModel.pendingCrop.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var quad by remember(draft) { mutableStateOf(draft?.initialQuad ?: NormalizedQuad.DEFAULT_INSET) }
    var rotation by remember { mutableIntStateOf(0) }
    var undoStack by remember { mutableStateOf(listOf<NormalizedQuad>()) }
    var redoStack by remember { mutableStateOf(listOf<NormalizedQuad>()) }
    var activeHandleIndex by remember { mutableIntStateOf(-1) }

    LaunchedEffect(draft?.sourceImagePath) {
        val path = draft?.sourceImagePath ?: return@LaunchedEffect
        bitmap = withContext(Dispatchers.IO) {
            viewModel.container.storageManager.decodeSampledBitmap(path, 1600)
        }
    }

    fun pushQuad(newQuad: NormalizedQuad) {
        undoStack = (undoStack + quad).takeLast(15)
        redoStack = emptyList()
        quad = newQuad
    }

    val isValidQuad = remember(quad) { quad.isConvexAndValid() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF090E1A))
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("crop_editor_screen")
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onRetake) {
                Icon(Icons.Filled.Close, contentDescription = "Cancel Crop", tint = Color.White)
            }
            Text(
                text = "Adjust Corners",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    if (undoStack.isNotEmpty()) {
                        redoStack = redoStack + quad
                        quad = undoStack.last()
                        undoStack = undoStack.dropLast(1)
                    }
                },
                enabled = undoStack.isNotEmpty()
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Undo,
                    contentDescription = "Undo",
                    tint = if (undoStack.isNotEmpty()) Color.White else Color.Gray
                )
            }
            IconButton(
                onClick = {
                    if (redoStack.isNotEmpty()) {
                        undoStack = undoStack + quad
                        quad = redoStack.last()
                        redoStack = redoStack.dropLast(1)
                    }
                },
                enabled = redoStack.isNotEmpty()
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Redo,
                    contentDescription = "Redo",
                    tint = if (redoStack.isNotEmpty()) Color.White else Color.Gray
                )
            }
        }

        // Interactive Crop Canvas with Magnifying Loupe
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            val bmp = bitmap
            if (bmp != null) {
                val density = LocalDensity.current
                val maxW = with(density) { maxWidth.toPx() }
                val maxH = with(density) { maxHeight.toPx() }
                val scale = min(maxW / bmp.width, maxH / bmp.height)
                val imgW = bmp.width * scale
                val imgH = bmp.height * scale
                val imgWidthDp = with(density) { imgW.toDp() }
                val imgHeightDp = with(density) { imgH.toDp() }

                Box(
                    modifier = Modifier
                        .size(imgWidthDp, imgHeightDp)
                        .graphicsLayer { rotationZ = rotation.toFloat() }
                ) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Captured Document",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )

                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(quad) {
                                detectDragGestures(
                                    onDragStart = { offset ->
                                        val pts = quad.asList().map { Offset(it.x * size.width, it.y * size.height) }
                                        var nearest = -1
                                        var bestDist = 110f
                                        pts.forEachIndexed { idx, p ->
                                            val d = hypot((offset.x - p.x).toDouble(), (offset.y - p.y).toDouble()).toFloat()
                                            if (d < bestDist) {
                                                bestDist = d
                                                nearest = idx
                                            }
                                        }
                                        activeHandleIndex = nearest
                                        if (nearest != -1) {
                                            undoStack = (undoStack + quad).takeLast(15)
                                            redoStack = emptyList()
                                        }
                                    },
                                    onDragEnd = { activeHandleIndex = -1 },
                                    onDragCancel = { activeHandleIndex = -1 },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        if (activeHandleIndex !in 0..3) return@detectDragGestures
                                        val dx = dragAmount.x / size.width
                                        val dy = dragAmount.y / size.height
                                        val pts = quad.asList().toMutableList()
                                        val cur = pts[activeHandleIndex]
                                        pts[activeHandleIndex] = Point2D(
                                            (cur.x + dx).coerceIn(0f, 1f),
                                            (cur.y + dy).coerceIn(0f, 1f)
                                        )
                                        val candidate = NormalizedQuad(pts[0], pts[1], pts[2], pts[3])
                                        if (candidate.isConvexAndValid()) {
                                            quad = candidate
                                        }
                                    }
                                )
                            }
                    ) {
                        val pts = quad.asList().map { Offset(it.x * size.width, it.y * size.height) }
                        val strokeColor = if (isValidQuad) ApexSuccess else ApexError
                        val path = Path().apply {
                            moveTo(pts[0].x, pts[0].y)
                            lineTo(pts[1].x, pts[1].y)
                            lineTo(pts[2].x, pts[2].y)
                            lineTo(pts[3].x, pts[3].y)
                            close()
                        }
                        drawPath(path, color = strokeColor.copy(alpha = 0.14f))
                        drawPath(path, color = strokeColor, style = Stroke(width = 5f))

                        pts.forEachIndexed { idx, c ->
                            val isActive = idx == activeHandleIndex
                            drawCircle(
                                color = if (isActive) ApexBlue else strokeColor,
                                radius = if (isActive) 28f else 22f,
                                center = c
                            )
                            drawCircle(color = Color.White, radius = 10f, center = c)
                        }
                    }
                }

                // Live Magnifying Loupe while dragging any corner handle!
                if (activeHandleIndex in 0..3) {
                    val activePt = quad.asList()[activeHandleIndex]
                    val imgBitmap = remember(bmp) { bmp.asImageBitmap() }
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .size(104.dp)
                            .clip(CircleShape)
                            .border(3.dp, ApexBlue, CircleShape)
                            .background(Color.Black)
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cropRadius = (min(bmp.width, bmp.height) * 0.08f).toInt().coerceAtLeast(24)
                            val cx = (activePt.x * bmp.width).toInt()
                            val cy = (activePt.y * bmp.height).toInt()
                            val sx = (cx - cropRadius).coerceIn(0, (bmp.width - cropRadius * 2).coerceAtLeast(0))
                            val sy = (cy - cropRadius).coerceIn(0, (bmp.height - cropRadius * 2).coerceAtLeast(0))
                            val sw = (cropRadius * 2).coerceAtMost(bmp.width - sx).coerceAtLeast(1)
                            val sh = (cropRadius * 2).coerceAtMost(bmp.height - sy).coerceAtLeast(1)
                            drawImage(
                                image = imgBitmap,
                                srcOffset = IntOffset(sx, sy),
                                srcSize = IntSize(sw, sh),
                                dstOffset = IntOffset.Zero,
                                dstSize = IntSize(size.width.toInt(), size.height.toInt())
                            )
                            // Crosshair reticle
                            val mid = Offset(size.width / 2f, size.height / 2f)
                            drawLine(ApexBlue, Offset(mid.x - 16f, mid.y), Offset(mid.x + 16f, mid.y), 2.5f)
                            drawLine(ApexBlue, Offset(mid.x, mid.y - 16f), Offset(mid.x, mid.y + 16f), 2.5f)
                        }
                    }
                }
            }
        }

        // Aspect Ratio Presets & Utility Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = false,
                onClick = {
                    val bmp = bitmap ?: return@FilterChip
                    scope.launch {
                        val detected = withContext(Dispatchers.Default) {
                            viewModel.container.documentDetector.detectFromBitmap(bmp).quad
                        }
                        if (detected != null) pushQuad(detected)
                        else viewModel.emitMessage("Could not refine corners automatically")
                    }
                },
                label = { Text("Auto") },
                leadingIcon = { Icon(Icons.Filled.AutoFixHigh, null, Modifier.size(16.dp)) }
            )
            FilterChip(
                selected = false,
                onClick = { pushQuad(NormalizedQuad.FULL) },
                label = { Text("Full") },
                leadingIcon = { Icon(Icons.Filled.CropFree, null, Modifier.size(16.dp)) }
            )
            FilterChip(
                selected = false,
                onClick = {
                    // A4 portrait aspect ratio inset
                    pushQuad(
                        NormalizedQuad(
                            Point2D(0.12f, 0.08f),
                            Point2D(0.88f, 0.08f),
                            Point2D(0.88f, 0.92f),
                            Point2D(0.12f, 0.92f)
                        )
                    )
                },
                label = { Text("A4") }
            )
            FilterChip(
                selected = false,
                onClick = {
                    pushQuad(draft?.initialQuad ?: NormalizedQuad.DEFAULT_INSET)
                    rotation = 0
                },
                label = { Text("Reset") },
                leadingIcon = { Icon(Icons.Filled.RestartAlt, null, Modifier.size(16.dp)) }
            )
        }

        // Bottom Controls Bar: Rotate L/R, Retake, Confirm
        Surface(
            color = Color(0xFF111827),
            border = BorderStroke(1.dp, Color(0xFF1E293B))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row {
                    IconButton(onClick = { rotation = (rotation - 90 + 360) % 360 }) {
                        Icon(Icons.AutoMirrored.Filled.RotateLeft, contentDescription = "Rotate Left", tint = Color.White)
                    }
                    IconButton(onClick = { rotation = (rotation + 90) % 360 }) {
                        Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate Right", tint = Color.White)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onRetake) {
                        Text("Retake", color = Color.White)
                    }
                    Button(
                        onClick = {
                            viewModel.confirmCropAndProcess(quad, rotation, onConfirmed)
                        },
                        enabled = isValidQuad,
                        modifier = Modifier.testTag("crop_confirm_button")
                    ) {
                        Icon(Icons.Filled.Check, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Confirm")
                    }
                }
            }
        }
    }
}
