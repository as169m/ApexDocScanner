package com.example.apexscan.feature.documents

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.apexscan.core.designsystem.EmptyStateView
import com.example.apexscan.core.designsystem.StatusChip
import com.example.apexscan.domain.model.DocumentCategory
import com.example.apexscan.domain.model.ExportFormat
import com.example.apexscan.domain.model.OcrLanguage
import com.example.apexscan.domain.model.PdfExportConfig
import com.example.apexscan.feature.home.ApexScanViewModel
import com.example.ui.theme.ApexBlue
import com.example.ui.theme.ApexError
import com.example.ui.theme.ApexSuccess
import com.example.ui.theme.ApexViolet
import com.example.ui.theme.ApexWarning
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OcrTextViewerScreen(
    viewModel: ApexScanViewModel,
    documentId: Long,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val doc by viewModel.observeDocument(documentId).collectAsStateWithLifecycle(initialValue = null)
    val ocrList by viewModel.observeOcrForDocument(documentId).collectAsStateWithLifecycle(initialValue = emptyList())
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()

    var selectedLang by remember(prefs.ocrLanguage) { mutableStateOf(prefs.ocrLanguage) }
    var searchHighlight by remember { mutableStateOf("") }
    var editingText by remember { mutableStateOf("") }
    var isEditing by remember { mutableStateOf(false) }

    val combinedText = remember(ocrList) {
        ocrList.joinToString("\n\n") { it.recognizedText.trim() }.trim()
    }
    LaunchedEffect(combinedText) {
        if (!isEditing) editingText = combinedText
    }

    val extractedFields = remember(combinedText) {
        viewModel.container.ocrEngine.extractStructuredFields(combinedText)
    }
    val suggestedTitle = remember(combinedText) {
        viewModel.container.ocrEngine.suggestDocumentTitle(combinedText)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                title = { Text("OCR Text Recognition") },
                actions = {
                    if (combinedText.isNotBlank()) {
                        IconButton(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("OCR Text", combinedText))
                            viewModel.emitMessage("Copied recognized text")
                        }) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copy text")
                        }
                        IconButton(onClick = {
                            viewModel.container.storageManager.shareText(combinedText, "Share Recognized Text")
                        }) {
                            Icon(Icons.Filled.Share, contentDescription = "Share text")
                        }
                    }
                }
            )
        },
        modifier = Modifier.testTag("ocr_text_viewer_screen")
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Language selector + Run On-Device OCR
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("On-Device ML Kit OCR Engine (Offline)", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OcrLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = selectedLang == lang,
                                onClick = { selectedLang = lang },
                                label = { Text(lang.label) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { viewModel.runOcrForDocument(documentId, selectedLang) },
                            modifier = Modifier.weight(1f).testTag("run_ocr_button")
                        ) {
                            Icon(Icons.Filled.TextFields, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (combinedText.isBlank()) "Extract Text" else "Re-Run OCR")
                        }
                        if (combinedText.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.exportDocument(
                                        documentId = documentId,
                                        format = ExportFormat.TXT,
                                        config = PdfExportConfig(fileName = doc?.name ?: "Document"),
                                        saveToDownloads = true
                                    ) {}
                                }
                            ) {
                                Icon(Icons.Filled.Download, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("TXT")
                            }
                        }
                    }
                }
            }

            // Smart Extracted Fields Suggestions
            if (!extractedFields.isEmpty() || suggestedTitle != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, ApexBlue.copy(alpha = 0.35f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.AutoAwesome, null, tint = ApexBlue, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Detected Suggestions (Confirm Before Use)", style = MaterialTheme.typography.titleSmall)
                        }
                        if (suggestedTitle != null && doc != null) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.renameDocument(
                                        documentId,
                                        suggestedTitle,
                                        doc!!.description,
                                        runCatching { DocumentCategory.valueOf(doc!!.documentType) }.getOrDefault(DocumentCategory.OTHER)
                                    )
                                }
                            ) {
                                Text("Rename doc to: \"$suggestedTitle\"")
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            extractedFields.dates.forEach { StatusChip("Date: $it", ApexBlue) }
                            extractedFields.amounts.forEach { StatusChip("Amount: $it", ApexSuccess) }
                            extractedFields.invoiceNumbers.forEach { StatusChip("Inv: $it", ApexViolet) }
                            extractedFields.gstins.forEach { StatusChip("GSTIN: $it", ApexWarning) }
                            extractedFields.pans.forEach { StatusChip("PAN: $it", ApexError) }
                            extractedFields.emails.forEach { StatusChip(it, ApexBlue) }
                            extractedFields.phones.forEach { StatusChip(it, ApexSuccess) }
                        }
                    }
                }
            }

            // Search within recognized text
            if (combinedText.isNotBlank()) {
                OutlinedTextField(
                    value = searchHighlight,
                    onValueChange = { searchHighlight = it },
                    label = { Text("Search & highlight within text") },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Recognized Text", style = MaterialTheme.typography.titleSmall)
                    OutlinedButton(onClick = {
                        if (isEditing) {
                            val firstPage = ocrList.firstOrNull()
                            if (firstPage != null) {
                                viewModel.updateOcrText(firstPage.pageId, editingText, selectedLang.code)
                            }
                        }
                        isEditing = !isEditing
                    }) {
                        Icon(if (isEditing) Icons.Filled.Save else Icons.Filled.TextFields, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isEditing) "Save Edits" else "Edit Text")
                    }
                }

                if (isEditing) {
                    OutlinedTextField(
                        value = editingText,
                        onValueChange = { editingText = it },
                        minLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val highlighted = remember(combinedText, searchHighlight) {
                            buildAnnotatedString {
                                if (searchHighlight.isBlank()) {
                                    append(combinedText)
                                } else {
                                    val lower = combinedText.lowercase()
                                    val target = searchHighlight.lowercase()
                                    var cursor = 0
                                    while (true) {
                                        val idx = lower.indexOf(target, cursor)
                                        if (idx < 0) {
                                            append(combinedText.substring(cursor))
                                            break
                                        }
                                        append(combinedText.substring(cursor, idx))
                                        withStyle(SpanStyle(background = ApexWarning.copy(alpha = 0.45f), fontWeight = FontWeight.Bold)) {
                                            append(combinedText.substring(idx, idx + target.length))
                                        }
                                        cursor = idx + target.length
                                    }
                                }
                            }
                        }
                        Text(
                            text = highlighted,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            } else {
                EmptyStateView(
                    icon = Icons.Filled.TextFields,
                    title = "No text extracted yet",
                    subtitle = "Tap Extract Text above to run on-device ML Kit OCR in English or Hindi. Extracted text also powers searchable PDFs."
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignatureManagerScreen(
    viewModel: ApexScanViewModel,
    onBack: () -> Unit
) {
    val signatures by viewModel.signatures.collectAsStateWithLifecycle()
    var sigName by remember { mutableStateOf("My Signature") }
    var inkColor by remember { mutableStateOf(Color.Black) }
    var strokes by remember { mutableStateOf(listOf<List<Pair<Float, Float>>>()) }
    var currentStroke by remember { mutableStateOf(listOf<Pair<Float, Float>>()) }

    val inkPalette = listOf(Color.Black, Color(0xFF1D4ED8), Color(0xFF0F172A), Color(0xFFDC2626))

    val importSigLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.importSignatureFromUri(sigName.ifBlank { "Imported Signature" }, uri, inkColor.toArgb())
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                title = { Text("Signature Manager") }
            )
        },
        modifier = Modifier.testTag("signature_manager_screen")
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Signatures saved here are handwritten visual annotations, not cryptographic X.509 digital certificates.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Draw New Signature", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = sigName,
                            onValueChange = { sigName = it },
                            label = { Text("Signature Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Drawing Canvas
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White)
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(Unit) {
                                        detectDragGestures(
                                            onDragStart = { off ->
                                                currentStroke = listOf((off.x / size.width) to (off.y / size.height))
                                            },
                                            onDrag = { change, _ ->
                                                change.consume()
                                                currentStroke = currentStroke + ((change.position.x / size.width) to (change.position.y / size.height))
                                            },
                                            onDragEnd = {
                                                if (currentStroke.size >= 2) strokes = strokes + listOf(currentStroke)
                                                currentStroke = emptyList()
                                            }
                                        )
                                    }
                            ) {
                                val all = strokes + if (currentStroke.size >= 2) listOf(currentStroke) else emptyList()
                                all.forEach { pts ->
                                    val path = Path()
                                    pts.forEachIndexed { idx, (nx, ny) ->
                                        if (idx == 0) path.moveTo(nx * size.width, ny * size.height)
                                        else path.lineTo(nx * size.width, ny * size.height)
                                    }
                                    drawPath(path, color = inkColor, style = Stroke(width = 7f, cap = StrokeCap.Round))
                                }
                            }
                            if (strokes.isEmpty() && currentStroke.isEmpty()) {
                                Text(
                                    text = "Sign here with your finger",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.Gray,
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            }
                        }

                        // Ink color selector + Actions
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                inkPalette.forEach { c ->
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(c)
                                            .border(
                                                width = if (inkColor == c) 3.dp else 1.dp,
                                                color = if (inkColor == c) ApexBlue else Color.Gray,
                                                shape = CircleShape
                                            )
                                            .clickable { inkColor = c }
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { strokes = emptyList(); currentStroke = emptyList() }) {
                                    Icon(Icons.Filled.Clear, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Clear")
                                }
                                Button(
                                    onClick = {
                                        val bmp = renderSignatureBitmap(strokes, inkColor.toArgb())
                                        viewModel.saveDrawnSignature(sigName, bmp)
                                        bmp.recycle()
                                        strokes = emptyList()
                                    },
                                    enabled = strokes.isNotEmpty(),
                                    modifier = Modifier.testTag("save_signature_button")
                                ) {
                                    Icon(Icons.Filled.Save, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Save")
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                importSigLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Import Signature Photo (Auto Remove Background)")
                        }
                    }
                }
            }

            item {
                Text("Saved Signatures (${signatures.size})", style = MaterialTheme.typography.titleMedium)
            }

            if (signatures.isEmpty()) {
                item {
                    EmptyStateView(
                        icon = Icons.Filled.Draw,
                        title = "No saved signatures",
                        subtitle = "Draw or import your handwritten signature above to place it onto any scanned page."
                    )
                }
            } else {
                items(signatures, key = { it.id }) { sig ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 96.dp, height = 48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.White)
                                    .padding(4.dp)
                            ) {
                                AsyncImage(
                                    model = File(sig.imagePath),
                                    contentDescription = sig.name,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(sig.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            IconButton(onClick = { viewModel.deleteSignature(sig) }) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete Signature", tint = ApexError)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun renderSignatureBitmap(strokes: List<List<Pair<Float, Float>>>, inkColor: Int): Bitmap {
    val w = 720
    val h = 280
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(AndroidColor.TRANSPARENT)
    val canvas = AndroidCanvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = inkColor
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 9f
    }
    strokes.forEach { pts ->
        val path = AndroidPath()
        pts.forEachIndexed { i, (nx, ny) ->
            if (i == 0) path.moveTo(nx * w, ny * h) else path.lineTo(nx * w, ny * h)
        }
        canvas.drawPath(path, paint)
    }
    return bmp
}
