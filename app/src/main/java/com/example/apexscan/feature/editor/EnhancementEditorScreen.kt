package com.example.apexscan.feature.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.HideSource
import androidx.compose.material.icons.filled.Approval
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.apexscan.core.database.SignatureEntity
import com.example.apexscan.core.imageprocessing.ImageEnhancementEngine
import com.example.apexscan.core.imageprocessing.PerspectiveCorrector
import com.example.apexscan.domain.model.EnhancementParams
import com.example.apexscan.domain.model.FilterType
import com.example.apexscan.domain.model.NormalizedQuad
import com.example.apexscan.feature.home.ApexScanViewModel
import com.example.apexscan.feature.home.PendingCropDraft
import com.example.ui.theme.ApexBlue
import com.example.ui.theme.ApexError
import com.example.ui.theme.ApexSuccess
import com.example.ui.theme.ApexWarning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

private enum class OverlayTool(val label: String) {
    NONE("None"),
    PEN("Draw"),
    HIGHLIGHT("Highlight"),
    CLEANUP("Cleanup"),
    BLUR("Blur"),
    REDACT("Redact")
}

private data class DrawStroke(
    val points: List<Pair<Float, Float>>, // normalized 0..1
    val colorInt: Int,
    val widthNorm: Float,
    val isHighlighter: Boolean
)

private data class StampPlacement(
    val text: String,
    val colorInt: Int,
    val normX: Float = 0.5f,
    val normY: Float = 0.78f
)

private data class SignaturePlacement(
    val signature: SignatureEntity,
    val normX: Float = 0.65f,
    val normY: Float = 0.82f
)

private data class EditorSnapshot(
    val filter: FilterType,
    val params: EnhancementParams,
    val rotation: Int
)

@Composable
fun EnhancementEditorScreen(
    viewModel: ApexScanViewModel,
    pageId: Long,
    onBack: () -> Unit,
    onOpenReCrop: () -> Unit,
    onOpenSignatures: () -> Unit,
    onSaved: (Long) -> Unit
) {
    val page by viewModel.observePage(pageId).collectAsStateWithLifecycle(initialValue = null)
    val savedSignatures by viewModel.signatures.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var baseWarped by remember { mutableStateOf<Bitmap?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var filterThumbs by remember { mutableStateOf<Map<FilterType, Bitmap>>(emptyMap()) }
    var isRendering by remember { mutableStateOf(false) }

    var activeTab by remember { mutableIntStateOf(0) } // 0=Filters, 1=Adjust, 2=Annotate/Clean
    var filter by remember { mutableStateOf(FilterType.AUTO_ENHANCE) }
    var params by remember { mutableStateOf(EnhancementParams()) }
    var rotation by remember { mutableIntStateOf(0) }

    var undoStack by remember { mutableStateOf(listOf<EditorSnapshot>()) }
    var redoStack by remember { mutableStateOf(listOf<EditorSnapshot>()) }

    var activeTool by remember { mutableStateOf(OverlayTool.NONE) }
    var strokes by remember { mutableStateOf(listOf<DrawStroke>()) }
    var activeStrokePoints by remember { mutableStateOf(listOf<Pair<Float, Float>>()) }
    var redactRects by remember { mutableStateOf(listOf<RectF>()) }
    var blurRects by remember { mutableStateOf(listOf<RectF>()) }
    var inpaintRects by remember { mutableStateOf(listOf<RectF>()) }
    var dragStart by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var dragEnd by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var stamps by remember { mutableStateOf(listOf<StampPlacement>()) }
    var placedSignatures by remember { mutableStateOf(listOf<SignaturePlacement>()) }

    fun pushUndo() {
        undoStack = (undoStack + EditorSnapshot(filter, params, rotation)).takeLast(12)
        redoStack = emptyList()
    }

    // Load warped preview source & filter thumbnails
    LaunchedEffect(page?.id, page?.rotation) {
        val p = page ?: return@LaunchedEffect
        filter = runCatching { FilterType.valueOf(p.filterType) }.getOrDefault(FilterType.AUTO_ENHANCE)
        params = EnhancementParams.fromJson(p.enhancementParameters)
        rotation = p.rotation
        isRendering = true
        withContext(Dispatchers.Default) {
            val orig = viewModel.container.storageManager.decodeSampledBitmap(p.originalImagePath, 1100)
            if (orig != null) {
                val quad = NormalizedQuad.fromJson(p.cropCoordinates)
                val warped = PerspectiveCorrector.warpPerspective(orig, quad, p.rotation, maxOutputSide = 1000)
                orig.recycle()
                val thumbs = ImageEnhancementEngine.generateFilterThumbnails(warped, 110)
                baseWarped = warped
                filterThumbs = thumbs
            }
        }
        isRendering = false
    }

    // Re-render live preview whenever filter/params/rotation change
    LaunchedEffect(baseWarped, filter, params, inpaintRects, redactRects, blurRects) {
        val src = baseWarped ?: return@LaunchedEffect
        isRendering = true
        val rendered = withContext(Dispatchers.Default) {
            var bmp = ImageEnhancementEngine.applyEnhancements(src, filter, params)
            if (inpaintRects.isNotEmpty()) {
                val cleaned = ImageEnhancementEngine.inpaintMaskRegions(bmp, inpaintRects)
                bmp.recycle()
                bmp = cleaned
            }
            if (redactRects.isNotEmpty() || blurRects.isNotEmpty()) {
                val redacted = ImageEnhancementEngine.applyPermanentRedactionsAndBlurs(bmp, redactRects, blurRects)
                bmp.recycle()
                bmp = redacted
            }
            bmp
        }
        previewBitmap = rendered
        isRendering = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF090E1A))
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("enhancement_editor_screen")
    ) {
        // Top Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Text(
                text = "Enhance & Edit",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    if (undoStack.isNotEmpty()) {
                        redoStack = redoStack + EditorSnapshot(filter, params, rotation)
                        val prev = undoStack.last()
                        filter = prev.filter; params = prev.params; rotation = prev.rotation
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
                        undoStack = undoStack + EditorSnapshot(filter, params, rotation)
                        val next = redoStack.last()
                        filter = next.filter; params = next.params; rotation = next.rotation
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
            Button(
                onClick = {
                    val currentPage = page ?: return@Button
                    scope.launch {
                        // Render final full-resolution bitmap including strokes, stamps, signatures, cleanup, redactions
                        val finalBmp = withContext(Dispatchers.Default) {
                            val orig = viewModel.container.storageManager.decodeSampledBitmap(currentPage.originalImagePath, 2200)
                                ?: return@withContext null
                            val quad = NormalizedQuad.fromJson(currentPage.cropCoordinates)
                            val warped = PerspectiveCorrector.warpPerspective(orig, quad, rotation, maxOutputSide = 2200)
                            orig.recycle()
                            var bmp = ImageEnhancementEngine.applyEnhancements(warped, filter, params)
                            if (bmp !== warped) warped.recycle()
                            if (inpaintRects.isNotEmpty()) {
                                val c = ImageEnhancementEngine.inpaintMaskRegions(bmp, inpaintRects)
                                bmp.recycle(); bmp = c
                            }
                            if (redactRects.isNotEmpty() || blurRects.isNotEmpty()) {
                                val r = ImageEnhancementEngine.applyPermanentRedactionsAndBlurs(bmp, redactRects, blurRects)
                                bmp.recycle(); bmp = r
                            }
                            val mutable = bmp.copy(Bitmap.Config.ARGB_8888, true)
                            if (mutable !== bmp) bmp.recycle()
                            burnOverlaysOntoBitmap(
                                target = mutable,
                                strokes = strokes,
                                stamps = stamps,
                                placedSignatures = placedSignatures,
                                storage = viewModel.container.storageManager
                            )
                            mutable
                        }
                        viewModel.savePageEnhancement(
                            page = currentPage,
                            filterType = filter,
                            params = params,
                            rotation = rotation,
                            renderedOverlayBitmap = finalBmp
                        ) {
                            onSaved(currentPage.documentId)
                        }
                    }
                },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                modifier = Modifier.testTag("editor_save_button")
            ) {
                Icon(Icons.Filled.Check, null, Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Save")
            }
        }

        // Preview Canvas with Drawing / Redact / Cleanup / Stamp / Signature Interaction
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            val bmp = previewBitmap
            if (bmp != null) {
                val density = LocalDensity.current
                val maxW = with(density) { maxWidth.toPx() }
                val maxH = with(density) { maxHeight.toPx() }
                val scale = min(maxW / bmp.width, maxH / bmp.height)
                val imgW = with(density) { (bmp.width * scale).toDp() }
                val imgH = with(density) { (bmp.height * scale).toDp() }

                Box(modifier = Modifier.size(imgW, imgH)) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Edited Document Page",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )

                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(activeTool) {
                                if (activeTool == OverlayTool.NONE) return@pointerInput
                                detectDragGestures(
                                    onDragStart = { offset ->
                                        val nx = (offset.x / size.width).coerceIn(0f, 1f)
                                        val ny = (offset.y / size.height).coerceIn(0f, 1f)
                                        if (activeTool == OverlayTool.PEN || activeTool == OverlayTool.HIGHLIGHT) {
                                            activeStrokePoints = listOf(nx to ny)
                                        } else {
                                            dragStart = nx to ny
                                            dragEnd = nx to ny
                                        }
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val nx = (change.position.x / size.width).coerceIn(0f, 1f)
                                        val ny = (change.position.y / size.height).coerceIn(0f, 1f)
                                        if (activeTool == OverlayTool.PEN || activeTool == OverlayTool.HIGHLIGHT) {
                                            activeStrokePoints = activeStrokePoints + (nx to ny)
                                        } else {
                                            dragEnd = nx to ny
                                        }
                                    },
                                    onDragEnd = {
                                        if (activeTool == OverlayTool.PEN || activeTool == OverlayTool.HIGHLIGHT) {
                                            if (activeStrokePoints.size >= 2) {
                                                val isHi = activeTool == OverlayTool.HIGHLIGHT
                                                strokes = strokes + DrawStroke(
                                                    points = activeStrokePoints,
                                                    colorInt = if (isHi) AndroidColor.argb(110, 255, 235, 59) else AndroidColor.rgb(37, 99, 235),
                                                    widthNorm = if (isHi) 0.032f else 0.008f,
                                                    isHighlighter = isHi
                                                )
                                            }
                                            activeStrokePoints = emptyList()
                                        } else {
                                            val s = dragStart
                                            val e = dragEnd
                                            if (s != null && e != null) {
                                                val r = RectF(
                                                    min(s.first, e.first),
                                                    min(s.second, e.second),
                                                    max(s.first, e.first),
                                                    max(s.second, e.second)
                                                )
                                                if (r.width() > 0.02f && r.height() > 0.02f) {
                                                    when (activeTool) {
                                                        OverlayTool.CLEANUP -> inpaintRects = inpaintRects + r
                                                        OverlayTool.BLUR -> blurRects = blurRects + r
                                                        OverlayTool.REDACT -> redactRects = redactRects + r
                                                        else -> Unit
                                                    }
                                                }
                                            }
                                            dragStart = null
                                            dragEnd = null
                                        }
                                    }
                                )
                            }
                    ) {
                        // Render committed strokes
                        for (st in strokes) {
                            val p = Path()
                            st.points.forEachIndexed { i, (nx, ny) ->
                                if (i == 0) p.moveTo(nx * size.width, ny * size.height)
                                else p.lineTo(nx * size.width, ny * size.height)
                            }
                            drawPath(
                                path = p,
                                color = Color(st.colorInt),
                                style = Stroke(width = st.widthNorm * size.width, cap = StrokeCap.Round)
                            )
                        }
                        // Render active stroke
                        if (activeStrokePoints.size >= 2) {
                            val p = Path()
                            activeStrokePoints.forEachIndexed { i, (nx, ny) ->
                                if (i == 0) p.moveTo(nx * size.width, ny * size.height)
                                else p.lineTo(nx * size.width, ny * size.height)
                            }
                            val isHi = activeTool == OverlayTool.HIGHLIGHT
                            drawPath(
                                path = p,
                                color = if (isHi) Color(0x70FFEB3B) else ApexBlue,
                                style = Stroke(width = (if (isHi) 0.032f else 0.008f) * size.width, cap = StrokeCap.Round)
                            )
                        }
                        // Render active drag box for Cleanup / Blur / Redact
                        val s = dragStart; val e = dragEnd
                        if (s != null && e != null) {
                            val left = min(s.first, e.first) * size.width
                            val top = min(s.second, e.second) * size.height
                            val w = max(1f, (max(s.first, e.first) - min(s.first, e.first)) * size.width)
                            val h = max(1f, (max(s.second, e.second) - min(s.second, e.second)) * size.height)
                            val boxColor = when (activeTool) {
                                OverlayTool.REDACT -> ApexError
                                OverlayTool.BLUR -> ApexWarning
                                else -> ApexSuccess
                            }
                            drawRect(color = boxColor.copy(alpha = 0.25f), topLeft = Offset(left, top), size = Size(w, h))
                            drawRect(color = boxColor, topLeft = Offset(left, top), size = Size(w, h), style = Stroke(3f))
                        }
                    }

                    // Show Stamp & Signature Preview Badges
                    stamps.forEach { st ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color.Transparent,
                            border = BorderStroke(2.dp, Color(st.colorInt)),
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(14.dp)
                        ) {
                            Text(
                                text = st.text,
                                style = MaterialTheme.typography.labelLarge,
                                color = Color(st.colorInt),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    if (placedSignatures.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = ApexBlue.copy(alpha = 0.85f),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp)
                        ) {
                            Text(
                                text = "${placedSignatures.size} signature(s) placed",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            if (isRendering) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }
        }

        // Bottom Editor Panel
        Surface(
            color = Color(0xFF111827),
            border = BorderStroke(1.dp, Color(0xFF1E293B)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                TabRow(
                    selectedTabIndex = activeTab,
                    containerColor = Color(0xFF111827),
                    contentColor = Color.White
                ) {
                    Tab(
                        selected = activeTab == 0,
                        onClick = { activeTab = 0; activeTool = OverlayTool.NONE },
                        text = { Text("Filters") },
                        icon = { Icon(Icons.Filled.AutoFixHigh, null, Modifier.size(18.dp)) }
                    )
                    Tab(
                        selected = activeTab == 1,
                        onClick = { activeTab = 1; activeTool = OverlayTool.NONE },
                        text = { Text("Adjust") },
                        icon = { Icon(Icons.Filled.Tune, null, Modifier.size(18.dp)) }
                    )
                    Tab(
                        selected = activeTab == 2,
                        onClick = { activeTab = 2 },
                        text = { Text("Annotate") },
                        icon = { Icon(Icons.Filled.Draw, null, Modifier.size(18.dp)) }
                    )
                }

                when (activeTab) {
                    0 -> {
                        // Filters Strip (All 12 Filters with live thumbnails + Magic Enhance + Apply to All)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = filter == FilterType.AUTO_ENHANCE,
                                onClick = {
                                    pushUndo()
                                    filter = FilterType.AUTO_ENHANCE
                                    params = EnhancementParams(sharpness = 0.25f)
                                },
                                label = { Text("One-Tap Magic Enhance") },
                                leadingIcon = { Icon(Icons.Filled.AutoFixHigh, null, Modifier.size(16.dp)) }
                            )
                            TextButton(
                                onClick = {
                                    val docId = page?.documentId ?: return@TextButton
                                    viewModel.applyFilterToAllPages(docId, filter)
                                }
                            ) {
                                Text("Apply to All", color = ApexBlue)
                            }
                        }

                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(FilterType.entries) { f ->
                                val selected = f == filter
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(72.dp)
                                        .clickable {
                                            pushUndo()
                                            filter = f
                                        }
                                        .testTag("filter_${f.name.lowercase()}")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .border(
                                                width = if (selected) 2.5.dp else 1.dp,
                                                color = if (selected) ApexBlue else Color(0xFF334155),
                                                shape = RoundedCornerShape(10.dp)
                                            )
                                            .background(Color(0xFF1E293B)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        val thumb = filterThumbs[f]
                                        if (thumb != null) {
                                            Image(
                                                bitmap = thumb.asImageBitmap(),
                                                contentDescription = f.label,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = f.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) ApexBlue else Color.White.copy(alpha = 0.8f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    1 -> {
                        // All 11 Manual Sliders + Geometry actions (Rotate, Flip H/V, Re-Crop)
                        Column(
                            modifier = Modifier
                                .height(225.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        val p = page ?: return@FilterChip
                                        viewModel.setPendingCrop(
                                            PendingCropDraft(
                                                sourceImagePath = p.originalImagePath,
                                                initialQuad = NormalizedQuad.fromJson(p.cropCoordinates),
                                                targetDocumentId = p.documentId,
                                                existingPageId = p.id
                                            )
                                        )
                                        onOpenReCrop()
                                    },
                                    label = { Text("Re-Crop") },
                                    leadingIcon = { Icon(Icons.Filled.Crop, null, Modifier.size(16.dp)) }
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = { pushUndo(); rotation = (rotation + 90) % 360 },
                                    label = { Text("Rotate") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.RotateRight, null, Modifier.size(16.dp)) }
                                )
                                FilterChip(
                                    selected = params.flipHorizontal,
                                    onClick = { pushUndo(); params = params.copy(flipHorizontal = !params.flipHorizontal) },
                                    label = { Text("Flip H") },
                                    leadingIcon = { Icon(Icons.Filled.Flip, null, Modifier.size(16.dp)) }
                                )
                                FilterChip(
                                    selected = params.flipVertical,
                                    onClick = { pushUndo(); params = params.copy(flipVertical = !params.flipVertical) },
                                    label = { Text("Flip V") }
                                )
                            }

                            EditorSlider("Brightness", params.brightness, -1f..1f) { params = params.copy(brightness = it) }
                            EditorSlider("Contrast", params.contrast, 0.5f..2.0f) { params = params.copy(contrast = it) }
                            EditorSlider("Saturation", params.saturation, 0f..2f) { params = params.copy(saturation = it) }
                            EditorSlider("Exposure", params.exposure, -1f..1f) { params = params.copy(exposure = it) }
                            EditorSlider("Sharpness", params.sharpness, 0f..1f) { params = params.copy(sharpness = it) }
                            EditorSlider("Highlights", params.highlights, -1f..1f) { params = params.copy(highlights = it) }
                            EditorSlider("Shadows", params.shadows, -1f..1f) { params = params.copy(shadows = it) }
                            EditorSlider("Temperature", params.temperature, -1f..1f) { params = params.copy(temperature = it) }
                            EditorSlider("B&W Threshold", params.threshold, 0.1f..0.9f) { params = params.copy(threshold = it) }
                            EditorSlider("Noise Reduction", params.noiseReduction, 0f..1f) { params = params.copy(noiseReduction = it) }
                            EditorSlider("Background Whitening", params.backgroundWhitening, 0f..1f) { params = params.copy(backgroundWhitening = it) }
                            EditorSlider("Deskew Angle", params.deskewAngle, -15f..15f) { params = params.copy(deskewAngle = it) }
                        }
                    }

                    2 -> {
                        // Annotate / Cleanup / Redact / Stamps / Signatures
                        Column(
                            modifier = Modifier
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    FilterChip(
                                        selected = activeTool == OverlayTool.PEN,
                                        onClick = { activeTool = if (activeTool == OverlayTool.PEN) OverlayTool.NONE else OverlayTool.PEN },
                                        label = { Text("Draw") },
                                        leadingIcon = { Icon(Icons.Filled.Brush, null, Modifier.size(16.dp)) }
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = activeTool == OverlayTool.HIGHLIGHT,
                                        onClick = { activeTool = if (activeTool == OverlayTool.HIGHLIGHT) OverlayTool.NONE else OverlayTool.HIGHLIGHT },
                                        label = { Text("Highlight") },
                                        leadingIcon = { Icon(Icons.Filled.FormatColorFill, null, Modifier.size(16.dp)) }
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = activeTool == OverlayTool.CLEANUP,
                                        onClick = { activeTool = if (activeTool == OverlayTool.CLEANUP) OverlayTool.NONE else OverlayTool.CLEANUP },
                                        label = { Text("Cleanup") },
                                        leadingIcon = { Icon(Icons.Filled.CleaningServices, null, Modifier.size(16.dp)) }
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = activeTool == OverlayTool.BLUR,
                                        onClick = { activeTool = if (activeTool == OverlayTool.BLUR) OverlayTool.NONE else OverlayTool.BLUR },
                                        label = { Text("Blur") },
                                        leadingIcon = { Icon(Icons.Filled.BlurOn, null, Modifier.size(16.dp)) }
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = activeTool == OverlayTool.REDACT,
                                        onClick = { activeTool = if (activeTool == OverlayTool.REDACT) OverlayTool.NONE else OverlayTool.REDACT },
                                        label = { Text("Permanent Redact") },
                                        leadingIcon = { Icon(Icons.Filled.HideSource, null, Modifier.size(16.dp)) }
                                    )
                                }
                            }

                            // Quick Stamps + Saved Signatures
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    val today = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date())
                                    FilterChip(
                                        selected = false,
                                        onClick = { stamps = stamps + StampPlacement(today, AndroidColor.rgb(37, 99, 235)) },
                                        label = { Text("+ Date Stamp") },
                                        leadingIcon = { Icon(Icons.Filled.Approval, null, Modifier.size(16.dp)) }
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = false,
                                        onClick = { stamps = stamps + StampPlacement("APPROVED", AndroidColor.rgb(22, 163, 74)) },
                                        label = { Text("+ APPROVED") }
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = false,
                                        onClick = { stamps = stamps + StampPlacement("CONFIDENTIAL", AndroidColor.rgb(220, 38, 38)) },
                                        label = { Text("+ CONFIDENTIAL") }
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = false,
                                        onClick = { stamps = stamps + StampPlacement("PAID", AndroidColor.rgb(124, 58, 237)) },
                                        label = { Text("+ PAID") }
                                    )
                                }
                                items(savedSignatures, key = { it.id }) { sig ->
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            placedSignatures = placedSignatures + SignaturePlacement(sig)
                                            viewModel.emitMessage("Added signature '${sig.name}' (handwritten annotation)")
                                        },
                                        label = { Text("+ Sign: ${sig.name}") }
                                    )
                                }
                                item {
                                    TextButton(onClick = onOpenSignatures) {
                                        Text("Manage Signatures", color = ApexBlue)
                                    }
                                }
                            }

                            if (activeTool != OverlayTool.NONE) {
                                Text(
                                    text = when (activeTool) {
                                        OverlayTool.CLEANUP -> "Drag a box over edge fingers, dust, or small stains to inpaint cleanly."
                                        OverlayTool.REDACT -> "Permanent Redact permanently overwrites sensitive pixels before export."
                                        OverlayTool.BLUR -> "Drag over sensitive fields to pixelate/blur permanently."
                                        else -> "Draw directly on the document preview above."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF94A3B8)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            modifier = Modifier.width(126.dp)
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "%.2f".format(value),
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF94A3B8),
            modifier = Modifier.width(40.dp)
        )
    }
}

private fun burnOverlaysOntoBitmap(
    target: Bitmap,
    strokes: List<DrawStroke>,
    stamps: List<StampPlacement>,
    placedSignatures: List<SignaturePlacement>,
    storage: com.example.apexscan.core.storage.StorageManager
) {
    if (strokes.isEmpty() && stamps.isEmpty() && placedSignatures.isEmpty()) return
    val canvas = Canvas(target)
    val w = target.width.toFloat()
    val h = target.height.toFloat()

    // Draw freehand strokes
    for (st in strokes) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = st.colorInt
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = max(3f, st.widthNorm * w)
        }
        val path = AndroidPath()
        st.points.forEachIndexed { idx, (nx, ny) ->
            if (idx == 0) path.moveTo(nx * w, ny * h) else path.lineTo(nx * w, ny * h)
        }
        canvas.drawPath(path, paint)
    }

    // Draw stamps
    stamps.forEachIndexed { idx, st ->
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = st.colorInt
            textSize = (w * 0.045f).coerceIn(24f, 68f)
            isFakeBoldText = true
        }
        val tw = textPaint.measureText(st.text)
        val x = w * 0.08f
        val y = (h * (0.82f - idx * 0.08f)).coerceIn(80f, h - 40f)
        val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = st.colorInt
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
        canvas.drawRoundRect(RectF(x - 14f, y - textPaint.textSize, x + tw + 14f, y + 14f), 10f, 10f, boxPaint)
        canvas.drawText(st.text, x, y, textPaint)
    }

    // Draw handwritten signature PNG overlays
    placedSignatures.forEachIndexed { idx, placement ->
        val sigBmp = storage.decodeSampledBitmap(placement.signature.imagePath, 600) ?: return@forEachIndexed
        val sigW = w * 0.30f
        val sigH = sigW * (sigBmp.height.toFloat() / sigBmp.width.coerceAtLeast(1))
        val left = (w - sigW - w * 0.06f).coerceAtLeast(16f)
        val top = (h - sigH - h * (0.06f + idx * 0.12f)).coerceAtLeast(16f)
        canvas.drawBitmap(sigBmp, null, RectF(left, top, left + sigW, top + sigH), Paint(Paint.FILTER_BITMAP_FLAG))
        sigBmp.recycle()
    }
}
