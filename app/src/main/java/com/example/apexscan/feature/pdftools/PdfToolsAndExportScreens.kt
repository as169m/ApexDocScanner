package com.example.apexscan.feature.pdftools

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Filter
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.apexscan.core.designsystem.EmptyStateView
import com.example.apexscan.core.designsystem.SectionHeader
import com.example.apexscan.core.designsystem.StatusChip
import com.example.apexscan.core.pdf.PdfMetadataInfo
import com.example.apexscan.core.pdf.PdfPageInput
import com.example.apexscan.core.storage.StorageManager
import com.example.apexscan.domain.model.ExportFormat
import com.example.apexscan.domain.model.PaperSize
import com.example.apexscan.domain.model.PdfExportConfig
import com.example.apexscan.domain.model.PdfOrientation
import com.example.apexscan.domain.model.PdfQuality
import com.example.apexscan.feature.home.ApexScanViewModel
import com.example.ui.theme.ApexBlue
import com.example.ui.theme.ApexCyan
import com.example.ui.theme.ApexError
import com.example.ui.theme.ApexSuccess
import com.example.ui.theme.ApexViolet
import com.example.ui.theme.ApexWarning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfExportSettingsScreen(
    viewModel: ApexScanViewModel,
    documentId: Long,
    onBack: () -> Unit,
    onOpenPdfViewer: (String) -> Unit
) {
    val context = LocalContext.current
    val doc by viewModel.observeDocument(documentId).collectAsStateWithLifecycle(initialValue = null)
    val pages by viewModel.observePages(documentId).collectAsStateWithLifecycle(initialValue = emptyList())
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()

    var format by remember { mutableStateOf(ExportFormat.SEARCHABLE_PDF) }
    var fileName by remember(doc?.name) { mutableStateOf(doc?.name ?: "ApexScan_Document") }
    var paperSize by remember(prefs.defaultPaperSize) { mutableStateOf(prefs.defaultPaperSize) }
    var orientation by remember { mutableStateOf(PdfOrientation.AUTO) }
    var quality by remember(prefs.defaultPdfQuality) { mutableStateOf(prefs.defaultPdfQuality) }
    var customJpeg by remember(quality) { mutableFloatStateOf(quality.jpegQuality.toFloat()) }
    var marginPts by remember { mutableFloatStateOf(18f) }
    var fillPage by remember { mutableStateOf(false) }
    var addPageNumbers by remember { mutableStateOf(true) }
    var includeOcrLayer by remember { mutableStateOf(true) }
    var headerText by remember { mutableStateOf("") }
    var footerText by remember { mutableStateOf("") }
    var watermarkText by remember { mutableStateOf("") }
    var enablePassword by remember { mutableStateOf(false) }
    var pdfPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var restrictPrint by remember { mutableStateOf(false) }
    var restrictCopy by remember { mutableStateOf(false) }

    val config = remember(
        fileName, paperSize, orientation, quality, customJpeg, marginPts, fillPage,
        addPageNumbers, includeOcrLayer, headerText, footerText, watermarkText,
        enablePassword, pdfPassword, restrictPrint, restrictCopy
    ) {
        PdfExportConfig(
            fileName = fileName,
            paperSize = paperSize,
            orientation = orientation,
            quality = quality,
            customJpegQuality = customJpeg.toInt(),
            marginPts = marginPts,
            fillPage = fillPage,
            addPageNumbers = addPageNumbers,
            headerText = headerText,
            footerText = footerText,
            watermarkText = watermarkText,
            includeOcrTextLayer = includeOcrLayer,
            title = fileName,
            password = if (enablePassword) pdfPassword else "",
            restrictPrinting = restrictPrint,
            restrictCopying = restrictCopy
        )
    }

    val estBytes = remember(pages, config) {
        viewModel.container.pdfEngine.estimatePdfSizeBytes(
            pages.map { PdfPageInput(it.processedImagePath) },
            config
        )
    }
    val passwordValid = !enablePassword || (pdfPassword.length >= 4 && pdfPassword == confirmPassword)

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                title = { Text("Export & PDF Settings") }
            )
        },
        modifier = Modifier.testTag("pdf_export_settings_screen")
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Live Preview Summary Card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Export Preview", style = MaterialTheme.typography.titleMedium)
                        StatusChip(
                            text = "${pages.size} pages • ~${StorageManager.formatBytes(estBytes)}",
                            color = ApexBlue
                        )
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(pages, key = { it.id }) { p ->
                            AsyncImage(
                                model = File(p.thumbnailPath),
                                contentDescription = "Page ${p.pageNumber}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 52.dp, height = 70.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                        }
                    }
                    OutlinedTextField(
                        value = fileName,
                        onValueChange = { fileName = it },
                        label = { Text("Output File Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Export Format Selection
            Text("Export Format", style = MaterialTheme.typography.titleSmall)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ExportFormat.entries) { f ->
                    FilterChip(
                        selected = format == f,
                        onClick = { format = f },
                        label = { Text(f.label) }
                    )
                }
            }
            if (format == ExportFormat.DOCX || format == ExportFormat.CSV) {
                Text(
                    text = "Note: ${format.extension.uppercase()} export performs OCR-based text reconstruction rather than exact print layout cloning.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (format == ExportFormat.PDF || format == ExportFormat.SEARCHABLE_PDF) {
                // Paper Size
                Text("Paper Size", style = MaterialTheme.typography.titleSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(PaperSize.entries) { ps ->
                        FilterChip(
                            selected = paperSize == ps,
                            onClick = { paperSize = ps },
                            label = { Text(ps.label) }
                        )
                    }
                }

                // Orientation
                Text("Orientation", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PdfOrientation.entries.forEach { ori ->
                        FilterChip(
                            selected = orientation == ori,
                            onClick = { orientation = ori },
                            label = { Text(ori.label) }
                        )
                    }
                }

                // Quality & Compression
                Text("Resolution & Compression", style = MaterialTheme.typography.titleSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(PdfQuality.entries) { q ->
                        FilterChip(
                            selected = quality == q,
                            onClick = { quality = q; customJpeg = q.jpegQuality.toFloat() },
                            label = { Text(q.label) }
                        )
                    }
                }
                Text(
                    text = "Nominal DPI applies where source scan resolution permits; upscaling does not add captured optical detail.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("JPEG Quality (${customJpeg.toInt()}%)", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(136.dp))
                    Slider(value = customJpeg, onValueChange = { customJpeg = it }, valueRange = 35f..100f)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Margins (${marginPts.toInt()} pt)", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(136.dp))
                    Slider(value = marginPts, onValueChange = { marginPts = it }, valueRange = 0f..56f)
                }

                // Layout & Text Options
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingSwitchRow("Embed Searchable OCR Text Layer", includeOcrLayer) { includeOcrLayer = it }
                        SettingSwitchRow("Add Page Numbers", addPageNumbers) { addPageNumbers = it }
                        SettingSwitchRow("Fill Entire Page (Crop Fit)", fillPage) { fillPage = it }
                        OutlinedTextField(
                            value = headerText,
                            onValueChange = { headerText = it },
                            label = { Text("Optional Header") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = footerText,
                            onValueChange = { footerText = it },
                            label = { Text("Optional Footer") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = watermarkText,
                            onValueChange = { watermarkText = it },
                            label = { Text("Optional Diagonal Watermark") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // PDF Encryption
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingSwitchRow("Password-Protect PDF (128-bit Encryption)", enablePassword) { enablePassword = it }
                        if (enablePassword) {
                            OutlinedTextField(
                                value = pdfPassword,
                                onValueChange = { pdfPassword = it },
                                label = { Text("PDF Password (min 4 chars)") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = confirmPassword,
                                onValueChange = { confirmPassword = it },
                                label = { Text("Confirm Password") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                isError = confirmPassword.isNotEmpty() && confirmPassword != pdfPassword,
                                modifier = Modifier.fillMaxWidth()
                            )
                            SettingSwitchRow("Restrict Printing", restrictPrint) { restrictPrint = it }
                            SettingSwitchRow("Restrict Text Copying", restrictCopy) { restrictCopy = it }
                        }
                    }
                }
            }

            // Security notice for exported files
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.export_security_notice), style = MaterialTheme.typography.bodySmall)
                }
            }

            // Action Buttons: Save to Downloads, Share, Open Viewer / Print
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        viewModel.exportDocument(documentId, format, config, saveToDownloads = true) { out ->
                            if (format == ExportFormat.PDF || format == ExportFormat.SEARCHABLE_PDF) {
                                if (!enablePassword) onOpenPdfViewer(out.absolutePath)
                            }
                        }
                    },
                    enabled = pages.isNotEmpty() && passwordValid,
                    modifier = Modifier.weight(1f).testTag("export_save_downloads_button")
                ) {
                    Icon(Icons.Filled.Download, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save")
                }
                OutlinedButton(
                    onClick = {
                        viewModel.exportDocument(documentId, format, config, saveToDownloads = false) { out ->
                            viewModel.container.storageManager.shareFile(out, format.mimeType)
                        }
                    },
                    enabled = pages.isNotEmpty() && passwordValid,
                    modifier = Modifier.weight(1f).testTag("export_share_button")
                ) {
                    Icon(Icons.Filled.Share, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share")
                }
            }

            if (format == ExportFormat.PDF || format == ExportFormat.SEARCHABLE_PDF) {
                OutlinedButton(
                    onClick = {
                        viewModel.exportDocument(documentId, format, config, saveToDownloads = false) { out ->
                            viewModel.container.storageManager.printPdfFile(context, out, fileName)
                        }
                    },
                    enabled = pages.isNotEmpty() && passwordValid,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Print, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Print Document")
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private enum class ActivePdfTool {
    MERGE, SPLIT, EXTRACT, DELETE_PAGES, ROTATE, COMPRESS, PDF_TO_IMAGES, WATERMARK, PAGE_NUMBERS, PROTECT, UNLOCK, METADATA
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfToolsDashboardScreen(
    viewModel: ApexScanViewModel,
    onOpenPdfViewer: (String) -> Unit,
    onOpenDocument: (Long) -> Unit
) {
    val context = LocalContext.current
    val recentExports by viewModel.recentExports.collectAsStateWithLifecycle()
    val pdfExports = remember(recentExports) {
        recentExports.filter { it.filePath.endsWith(".pdf", ignoreCase = true) && File(it.filePath).exists() }
    }

    var activeTool by remember { mutableStateOf<ActivePdfTool?>(null) }
    var pendingSinglePdfFile by remember { mutableStateOf<File?>(null) }
    var textParam by remember { mutableStateOf("") }
    var metadataResult by remember { mutableStateOf<PdfMetadataInfo?>(null) }

    val multiPdfPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.size >= 2) {
            viewModel.runPdfToolJob("Merging ${uris.size} PDFs…") {
                val storage = viewModel.container.storageManager
                val temps = uris.mapIndexed { i, uri ->
                    File(storage.tempDir, "merge_in_${System.currentTimeMillis()}_$i.pdf").also {
                        storage.copyUriToFile(uri, it)
                    }
                }
                val out = File(storage.exportsDir, "Merged_${System.currentTimeMillis() / 1000}.pdf")
                viewModel.container.pdfEngine.mergePdfs(temps, out)
                temps.forEach { it.delete() }
                viewModel.container.documentRepository.recordExport(null, "MERGED_PDF", out)
                "Merged into ${out.name}"
            }
        } else if (uris.isNotEmpty()) {
            viewModel.emitMessage("Select at least 2 PDF files to merge")
        }
    }

    val singlePdfPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val tool = activeTool ?: return@rememberLauncherForActivityResult
        if (uri == null) {
            activeTool = null
            return@rememberLauncherForActivityResult
        }
        val storage = viewModel.container.storageManager
        val temp = File(storage.tempDir, "tool_in_${System.currentTimeMillis()}.pdf")
        runCatching { storage.copyUriToFile(uri, temp) }.onFailure {
            viewModel.emitMessage("Cannot read PDF: ${it.message}")
            activeTool = null
            return@rememberLauncherForActivityResult
        }

        when (tool) {
            ActivePdfTool.COMPRESS -> {
                activeTool = null
                viewModel.runPdfToolJob("Compressing PDF…") {
                    val out = File(storage.exportsDir, "Compressed_${System.currentTimeMillis() / 1000}.pdf")
                    viewModel.container.pdfEngine.compressPdf(temp, out)
                    temp.delete()
                    viewModel.container.documentRepository.recordExport(null, "COMPRESSED_PDF", out)
                    "Compressed PDF saved (${StorageManager.formatBytes(out.length())})"
                }
            }
            ActivePdfTool.ROTATE -> {
                activeTool = null
                viewModel.runPdfToolJob("Rotating PDF 90°…") {
                    val out = File(storage.exportsDir, "Rotated_${System.currentTimeMillis() / 1000}.pdf")
                    viewModel.container.pdfEngine.rotatePdfPages(temp, 90, out)
                    temp.delete()
                    viewModel.container.documentRepository.recordExport(null, "ROTATED_PDF", out)
                    "Rotated PDF saved: ${out.name}"
                }
            }
            ActivePdfTool.PAGE_NUMBERS -> {
                activeTool = null
                viewModel.runPdfToolJob("Adding page numbers…") {
                    val out = File(storage.exportsDir, "Numbered_${System.currentTimeMillis() / 1000}.pdf")
                    viewModel.container.pdfEngine.addPageNumbersToPdf(temp, out)
                    temp.delete()
                    viewModel.container.documentRepository.recordExport(null, "NUMBERED_PDF", out)
                    "Page numbers added: ${out.name}"
                }
            }
            ActivePdfTool.PDF_TO_IMAGES -> {
                activeTool = null
                viewModel.runPdfToolJob("Converting PDF pages to JPEG…") {
                    val imgs = viewModel.container.pdfEngine.pdfToImageFiles(temp, File(storage.exportsDir, "pdf_images_${System.currentTimeMillis() / 1000}"))
                    temp.delete()
                    "Extracted ${imgs.size} image(s) to Exports"
                }
            }
            ActivePdfTool.METADATA -> {
                activeTool = null
                viewModel.runPdfToolJob("Inspecting PDF metadata…") {
                    val meta = viewModel.container.pdfEngine.readPdfMetadata(temp)
                    temp.delete()
                    metadataResult = meta
                    "Loaded metadata (${meta.pageCount} pages)"
                }
            }
            else -> {
                // Needs text parameter dialog (Split page, Extract list, Delete list, Watermark, Protect password, Unlock password)
                textParam = ""
                pendingSinglePdfFile = temp
            }
        }
    }

    val imagesToPdfPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 25)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importImagesFromUris(uris) { docId -> onOpenDocument(docId) }
        }
    }

    // Parameter Dialog for Split / Extract / Delete / Watermark / Protect / Unlock
    if (pendingSinglePdfFile != null && activeTool != null) {
        val tool = activeTool!!
        val file = pendingSinglePdfFile!!
        val (title, hint, isPwd) = when (tool) {
            ActivePdfTool.SPLIT -> Triple("Split PDF", "Split after page # (e.g., 1)", false)
            ActivePdfTool.EXTRACT -> Triple("Extract Pages", "Page numbers comma-separated (e.g., 1,3)", false)
            ActivePdfTool.DELETE_PAGES -> Triple("Delete Pages", "Page numbers to remove (e.g., 2)", false)
            ActivePdfTool.WATERMARK -> Triple("Add Watermark", "Watermark text (e.g., CONFIDENTIAL)", false)
            ActivePdfTool.PROTECT -> Triple("Protect PDF", "Set Password (min 4 chars)", true)
            ActivePdfTool.UNLOCK -> Triple("Unlock PDF", "Enter current PDF password", true)
            else -> Triple("PDF Tool", "Parameter", false)
        }
        AlertDialog(
            onDismissRequest = {
                file.delete()
                pendingSinglePdfFile = null
                activeTool = null
            },
            title = { Text(title) },
            text = {
                OutlinedTextField(
                    value = textParam,
                    onValueChange = { textParam = it },
                    label = { Text(hint) },
                    visualTransformation = if (isPwd) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val param = textParam.trim()
                        val storage = viewModel.container.storageManager
                        pendingSinglePdfFile = null
                        activeTool = null
                        viewModel.runPdfToolJob("Processing $title…") {
                            val ts = System.currentTimeMillis() / 1000
                            val msg = when (tool) {
                                ActivePdfTool.SPLIT -> {
                                    val splitAt = param.toIntOrNull() ?: 1
                                    val (p1, p2) = viewModel.container.pdfEngine.splitPdf(file, splitAt, storage.exportsDir)
                                    viewModel.container.documentRepository.recordExport(null, "SPLIT_PDF", p1)
                                    viewModel.container.documentRepository.recordExport(null, "SPLIT_PDF", p2)
                                    "Split into ${p1.name} & ${p2.name}"
                                }
                                ActivePdfTool.EXTRACT -> {
                                    val nums = param.split(",").mapNotNull { it.trim().toIntOrNull() }
                                    val out = File(storage.exportsDir, "Extracted_$ts.pdf")
                                    viewModel.container.pdfEngine.extractPages(file, nums, out)
                                    viewModel.container.documentRepository.recordExport(null, "EXTRACTED_PDF", out)
                                    "Extracted ${nums.size} page(s) to ${out.name}"
                                }
                                ActivePdfTool.DELETE_PAGES -> {
                                    val nums = param.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
                                    val out = File(storage.exportsDir, "Trimmed_$ts.pdf")
                                    viewModel.container.pdfEngine.deletePages(file, nums, out)
                                    viewModel.container.documentRepository.recordExport(null, "TRIMMED_PDF", out)
                                    "Saved ${out.name}"
                                }
                                ActivePdfTool.WATERMARK -> {
                                    val out = File(storage.exportsDir, "Watermarked_$ts.pdf")
                                    viewModel.container.pdfEngine.addWatermarkToPdf(file, param, out)
                                    viewModel.container.documentRepository.recordExport(null, "WATERMARKED_PDF", out)
                                    "Watermark applied: ${out.name}"
                                }
                                ActivePdfTool.PROTECT -> {
                                    val out = File(storage.exportsDir, "Protected_$ts.pdf")
                                    viewModel.container.pdfEngine.protectPdfWithPassword(file, param, outputFile = out)
                                    viewModel.container.documentRepository.recordExport(null, "PROTECTED_PDF", out)
                                    "Encrypted PDF saved: ${out.name}"
                                }
                                ActivePdfTool.UNLOCK -> {
                                    val out = File(storage.exportsDir, "Unlocked_$ts.pdf")
                                    viewModel.container.pdfEngine.unlockPdf(file, param, out)
                                    viewModel.container.documentRepository.recordExport(null, "UNLOCKED_PDF", out)
                                    "Unlocked PDF saved: ${out.name}"
                                }
                                else -> "Done"
                            }
                            file.delete()
                            msg
                        }
                    },
                    enabled = textParam.isNotBlank()
                ) { Text("Run") }
            },
            dismissButton = {
                TextButton(onClick = {
                    file.delete()
                    pendingSinglePdfFile = null
                    activeTool = null
                }) { Text("Cancel") }
            }
        )
    }

    metadataResult?.let { meta ->
        AlertDialog(
            onDismissRequest = { metadataResult = null },
            title = { Text("PDF Metadata") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Pages: ${meta.pageCount}")
                    Text("Size: ${StorageManager.formatBytes(meta.fileSizeBytes)}")
                    Text("Title: ${meta.title.ifBlank { "—" }}")
                    Text("Author: ${meta.author.ifBlank { "—" }}")
                    Text("Creator: ${meta.creator.ifBlank { "—" }}")
                    Text("Encrypted: ${if (meta.isEncrypted) "Yes" else "No"}")
                }
            },
            confirmButton = { Button(onClick = { metadataResult = null }) { Text("Close") } }
        )
    }

    data class PdfToolSpec(val title: String, val subtitle: String, val icon: ImageVector, val tint: Color, val onClick: () -> Unit)

    val tools = listOf(
        PdfToolSpec("Merge PDFs", "Combine 2+ PDFs", Icons.Filled.MergeType, ApexBlue) {
            multiPdfPicker.launch(arrayOf("application/pdf"))
        },
        PdfToolSpec("Split PDF", "Divide into 2 files", Icons.Filled.CallSplit, ApexViolet) {
            activeTool = ActivePdfTool.SPLIT; singlePdfPicker.launch(arrayOf("application/pdf"))
        },
        PdfToolSpec("Compress PDF", "Reduce file size", Icons.Filled.Compress, ApexSuccess) {
            activeTool = ActivePdfTool.COMPRESS; singlePdfPicker.launch(arrayOf("application/pdf"))
        },
        PdfToolSpec("Extract Pages", "Save selected pages", Icons.Filled.Filter, ApexCyan) {
            activeTool = ActivePdfTool.EXTRACT; singlePdfPicker.launch(arrayOf("application/pdf"))
        },
        PdfToolSpec("Delete Pages", "Remove pages safely", Icons.Filled.DeleteSweep, ApexError) {
            activeTool = ActivePdfTool.DELETE_PAGES; singlePdfPicker.launch(arrayOf("application/pdf"))
        },
        PdfToolSpec("Rotate PDF", "Rotate all pages 90°", Icons.AutoMirrored.Filled.RotateRight, ApexWarning) {
            activeTool = ActivePdfTool.ROTATE; singlePdfPicker.launch(arrayOf("application/pdf"))
        },
        PdfToolSpec("Images to PDF", "Convert photos to doc", Icons.Filled.Image, ApexBlue) {
            imagesToPdfPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        PdfToolSpec("PDF to Images", "Render pages to JPG", Icons.Filled.PictureAsPdf, ApexCyan) {
            activeTool = ActivePdfTool.PDF_TO_IMAGES; singlePdfPicker.launch(arrayOf("application/pdf"))
        },
        PdfToolSpec("Add Watermark", "Stamp text across pages", Icons.Filled.WaterDrop, ApexViolet) {
            activeTool = ActivePdfTool.WATERMARK; singlePdfPicker.launch(arrayOf("application/pdf"))
        },
        PdfToolSpec("Page Numbers", "Number every page", Icons.Filled.FormatListNumbered, ApexSuccess) {
            activeTool = ActivePdfTool.PAGE_NUMBERS; singlePdfPicker.launch(arrayOf("application/pdf"))
        },
        PdfToolSpec("Protect PDF", "128-bit password lock", Icons.Filled.Lock, ApexError) {
            activeTool = ActivePdfTool.PROTECT; singlePdfPicker.launch(arrayOf("application/pdf"))
        },
        PdfToolSpec("Unlock PDF", "Remove known password", Icons.Filled.LockOpen, ApexWarning) {
            activeTool = ActivePdfTool.UNLOCK; singlePdfPicker.launch(arrayOf("application/pdf"))
        },
        PdfToolSpec("PDF Metadata", "Inspect pages & info", Icons.Filled.Info, ApexBlue) {
            activeTool = ActivePdfTool.METADATA; singlePdfPicker.launch(arrayOf("application/pdf"))
        }
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("pdf_tools_dashboard"),
        contentPadding = PaddingValues(bottom = 110.dp)
    ) {
        item {
            TopAppBar(title = { Text("PDF Toolkit") })
            Text(
                text = "All PDF operations run locally offline and never overwrite your original PDF.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
            )
            Spacer(Modifier.height(10.dp))
        }

        items(tools.chunked(2)) { pair ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { t ->
                    Surface(
                        onClick = t.onClick,
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(t.tint.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(t.icon, contentDescription = t.title, tint = t.tint, modifier = Modifier.size(21.dp))
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(t.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(t.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        item {
            Spacer(Modifier.height(14.dp))
            SectionHeader(title = "Generated & Processed PDFs")
        }

        if (pdfExports.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Filled.PictureAsPdf,
                    title = "No exported PDFs yet",
                    subtitle = "Export any scanned document or run a PDF tool above to view, share, or print it here."
                )
            }
        } else {
            items(pdfExports, key = { it.id }) { exp ->
                val f = File(exp.filePath)
                Surface(
                    onClick = { onOpenPdfViewer(exp.filePath) },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.PictureAsPdf, null, tint = ApexError, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(f.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(StorageManager.formatBytes(f.length()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { viewModel.container.storageManager.shareFile(f, "application/pdf") }) {
                            Icon(Icons.Filled.Share, contentDescription = "Share PDF")
                        }
                        IconButton(onClick = { viewModel.container.storageManager.printPdfFile(context, f, f.name) }) {
                            Icon(Icons.Filled.Print, contentDescription = "Print PDF")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerScreen(
    viewModel: ApexScanViewModel,
    filePath: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val file = remember(filePath) { File(filePath) }
    var meta by remember { mutableStateOf<PdfMetadataInfo?>(null) }
    var pageIndex by remember { mutableIntStateOf(0) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(filePath) {
        meta = viewModel.loadPdfMetadata(file).getOrNull()
    }

    LaunchedEffect(filePath, pageIndex) {
        loading = true
        pageBitmap = withContext(Dispatchers.IO) {
            viewModel.container.pdfEngine.renderPdfPage(file, pageIndex, 1300)
        }
        loading = false
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                title = {
                    Column {
                        Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Page ${pageIndex + 1} / ${(meta?.pageCount ?: 1).coerceAtLeast(1)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.container.storageManager.printPdfFile(context, file, file.name) }) {
                        Icon(Icons.Filled.Print, contentDescription = "Print PDF")
                    }
                    IconButton(onClick = { viewModel.container.storageManager.shareFile(file, "application/pdf") }) {
                        Icon(Icons.Filled.Share, contentDescription = "Share PDF")
                    }
                }
            )
        },
        modifier = Modifier.testTag("pdf_viewer_screen")
    ) { pad ->
        Column(modifier = Modifier.fillMaxSize().padding(pad)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .pointerInput(Unit) {
                        detectTransformGestures { _, _, z, _ ->
                            zoom = (zoom * z).coerceIn(1f, 3.5f)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (loading) {
                    CircularProgressIndicator()
                } else if (pageBitmap != null) {
                    Image(
                        bitmap = pageBitmap!!.asImageBitmap(),
                        contentDescription = "PDF Page ${pageIndex + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp)
                            .graphicsLayer { scaleX = zoom; scaleY = zoom }
                    )
                } else {
                    Text("Unable to render PDF (may be password-protected).")
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { if (pageIndex > 0) pageIndex-- },
                    enabled = pageIndex > 0
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null)
                    Text("Previous")
                }
                Text("Zoom ${(zoom * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                OutlinedButton(
                    onClick = {
                        val maxIdx = ((meta?.pageCount ?: 1) - 1).coerceAtLeast(0)
                        if (pageIndex < maxIdx) pageIndex++
                    },
                    enabled = pageIndex < ((meta?.pageCount ?: 1) - 1)
                ) {
                    Text("Next")
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                }
            }
        }
    }
}
