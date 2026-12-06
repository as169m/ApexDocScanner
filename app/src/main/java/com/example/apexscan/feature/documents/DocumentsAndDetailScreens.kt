package com.example.apexscan.feature.documents

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.apexscan.core.database.DocumentEntity
import com.example.apexscan.core.database.FolderEntity
import com.example.apexscan.core.designsystem.ConfirmActionDialog
import com.example.apexscan.core.designsystem.DocumentGridCard
import com.example.apexscan.core.designsystem.DocumentListRow
import com.example.apexscan.core.designsystem.EmptyStateView
import com.example.apexscan.core.storage.StorageManager
import com.example.apexscan.domain.model.DocumentCategory
import com.example.apexscan.domain.model.ExportFormat
import com.example.apexscan.domain.model.NormalizedQuad
import com.example.apexscan.domain.model.PdfExportConfig
import com.example.apexscan.domain.model.ScanMode
import com.example.apexscan.feature.home.ApexScanViewModel
import com.example.apexscan.feature.home.PendingCropDraft
import com.example.ui.theme.ApexBlue
import com.example.ui.theme.ApexCyan
import com.example.ui.theme.ApexError
import com.example.ui.theme.ApexSuccess
import com.example.ui.theme.ApexViolet
import com.example.ui.theme.ApexWarning
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentsListScreen(
    viewModel: ApexScanViewModel,
    onOpenDocument: (Long) -> Unit,
    onOpenFolders: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenSearch: () -> Unit
) {
    val docs by viewModel.activeDocuments.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    var selectedCategory by remember { mutableStateOf<DocumentCategory?>(null) }

    val filtered = remember(docs, selectedCategory) {
        if (selectedCategory == null) docs else docs.filter { it.documentType == selectedCategory!!.name }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("documents_list_screen")
    ) {
        TopAppBar(
            title = { Text("Documents") },
            actions = {
                IconButton(onClick = onOpenSearch) { Icon(Icons.Filled.Search, contentDescription = "Search") }
                IconButton(onClick = onOpenFolders) { Icon(Icons.Filled.Folder, contentDescription = "Folders") }
                IconButton(onClick = onOpenTrash) { Icon(Icons.Filled.DeleteOutline, contentDescription = "Trash") }
            }
        )

        // Collections quick pills
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = false,
                    onClick = onOpenFolders,
                    label = { Text("Folders") },
                    leadingIcon = { Icon(Icons.Filled.Folder, null, Modifier.size(16.dp), tint = ApexBlue) }
                )
            }
            item {
                FilterChip(
                    selected = false,
                    onClick = onOpenFavorites,
                    label = { Text("Favorites") },
                    leadingIcon = { Icon(Icons.Filled.Star, null, Modifier.size(16.dp), tint = ApexWarning) }
                )
            }
            item {
                FilterChip(
                    selected = false,
                    onClick = onOpenVault,
                    label = { Text("Vault") },
                    leadingIcon = { Icon(Icons.Filled.Lock, null, Modifier.size(16.dp), tint = ApexViolet) }
                )
            }
            item {
                FilterChip(
                    selected = false,
                    onClick = onOpenTrash,
                    label = { Text("Trash") },
                    leadingIcon = { Icon(Icons.Filled.DeleteOutline, null, Modifier.size(16.dp), tint = ApexError) }
                )
            }
        }

        // Category Filter Row
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null },
                    label = { Text("All (${docs.size})") }
                )
            }
            items(DocumentCategory.entries) { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                    label = { Text(cat.label) }
                )
            }
        }

        if (filtered.isEmpty()) {
            EmptyStateView(
                icon = Icons.Filled.Folder,
                title = "No documents in this view",
                subtitle = "Scan new pages or import files from your device to build your offline document library."
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (prefs.isGridView) {
                    items(filtered.chunked(2)) { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            pair.forEach { d ->
                                DocumentGridCard(
                                    doc = d,
                                    isSelected = false,
                                    onClick = { onOpenDocument(d.id) },
                                    onLongClick = {},
                                    onToggleFavorite = { viewModel.toggleFavorite(d) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { doc ->
                        DocumentListRow(
                            doc = doc,
                            isSelected = false,
                            onClick = { onOpenDocument(doc.id) },
                            onLongClick = {},
                            onToggleFavorite = { viewModel.toggleFavorite(doc) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentPreviewScreen(
    viewModel: ApexScanViewModel,
    documentId: Long,
    onBack: () -> Unit,
    onAddScanPage: (Long) -> Unit,
    onEditPage: (Long) -> Unit,
    onReCropPage: () -> Unit,
    onOpenOcr: (Long) -> Unit,
    onOpenExport: (Long) -> Unit,
    onOpenDocument: (Long) -> Unit
) {
    val context = LocalContext.current
    val doc by viewModel.observeDocument(documentId).collectAsStateWithLifecycle(initialValue = null)
    val pages by viewModel.observePages(documentId).collectAsStateWithLifecycle(initialValue = emptyList())
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    LaunchedEffect(documentId) { viewModel.markOpened(documentId) }

    val pagerState = rememberPagerState(pageCount = { pages.size.coerceAtLeast(1) })
    val currentPage = pages.getOrNull(pagerState.currentPage)

    var showMenu by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showMoveFolderDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val addImagesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 15)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importImagesFromUris(uris, documentId) {}
        }
    }

    if (showRenameDialog && doc != null) {
        var nameInput by remember(doc) { mutableStateOf(doc!!.name) }
        var descInput by remember(doc) { mutableStateOf(doc!!.description) }
        var cat by remember(doc) {
            mutableStateOf(runCatching { DocumentCategory.valueOf(doc!!.documentType) }.getOrDefault(DocumentCategory.OTHER))
        }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Edit Document Info") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = descInput,
                        onValueChange = { descInput = it },
                        label = { Text("Description / Notes") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(DocumentCategory.entries) { c ->
                            FilterChip(
                                selected = cat == c,
                                onClick = { cat = c },
                                label = { Text(c.label) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.renameDocument(documentId, nameInput, descInput, cat)
                    showRenameDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") } }
        )
    }

    if (showMoveFolderDialog) {
        AlertDialog(
            onDismissRequest = { showMoveFolderDialog = false },
            title = { Text("Move to Folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = {
                            viewModel.moveToFolder(documentId, null)
                            showMoveFolderDialog = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Unfiled (Root)") }
                    folders.forEach { folder ->
                        TextButton(
                            onClick = {
                                viewModel.moveToFolder(documentId, folder.id)
                                showMoveFolderDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(folder.name) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showMoveFolderDialog = false }) { Text("Close") } }
        )
    }

    if (showDeleteConfirm) {
        ConfirmActionDialog(
            title = "Move to Trash?",
            message = "This document will be moved to Trash and can be restored before the retention period expires.",
            confirmLabel = "Move to Trash",
            isDestructive = true,
            onConfirm = {
                viewModel.softDeleteDocument(documentId)
                showDeleteConfirm = false
                onBack()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = doc?.name ?: "Document",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${pages.size} page(s) • ${StorageManager.formatBytes(doc?.fileSize ?: 0L)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    doc?.let { d ->
                        IconButton(onClick = { viewModel.toggleFavorite(d) }) {
                            Icon(
                                if (d.isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                contentDescription = "Favorite",
                                tint = if (d.isFavorite) ApexWarning else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    IconButton(onClick = { onOpenExport(documentId) }, modifier = Modifier.testTag("doc_export_button")) {
                        Icon(Icons.Filled.PictureAsPdf, contentDescription = "Export PDF", tint = ApexError)
                    }
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More options")
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Rename & Notes") },
                                leadingIcon = { Icon(Icons.Filled.Edit, null) },
                                onClick = { showMenu = false; showRenameDialog = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Move to Folder") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, null) },
                                onClick = { showMenu = false; showMoveFolderDialog = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Duplicate Document") },
                                leadingIcon = { Icon(Icons.Filled.ContentCopy, null) },
                                onClick = { showMenu = false; viewModel.copyDocument(documentId) }
                            )
                            DropdownMenuItem(
                                text = { Text(if (doc?.isLocked == true) "Unlock from Vault" else "Lock in Secure Vault") },
                                leadingIcon = { Icon(Icons.Filled.Lock, null) },
                                onClick = {
                                    showMenu = false
                                    viewModel.setLocked(documentId, !(doc?.isLocked ?: false))
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Print PDF") },
                                leadingIcon = { Icon(Icons.Filled.Print, null) },
                                onClick = {
                                    showMenu = false
                                    viewModel.exportDocument(
                                        documentId = documentId,
                                        format = ExportFormat.PDF,
                                        config = PdfExportConfig(fileName = doc?.name ?: "Document")
                                    ) { pdf ->
                                        viewModel.container.storageManager.printPdfFile(context, pdf, doc?.name ?: "ApexScan")
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Quick Share PDF") },
                                leadingIcon = { Icon(Icons.Filled.Share, null) },
                                onClick = {
                                    showMenu = false
                                    viewModel.exportDocument(
                                        documentId = documentId,
                                        format = ExportFormat.PDF,
                                        config = PdfExportConfig(fileName = doc?.name ?: "Document")
                                    ) { pdf ->
                                        viewModel.container.storageManager.shareFile(pdf, "application/pdf")
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Move to Trash", color = ApexError) },
                                leadingIcon = { Icon(Icons.Filled.Delete, null, tint = ApexError) },
                                onClick = { showMenu = false; showDeleteConfirm = true }
                            )
                        }
                    }
                }
            )
        },
        modifier = Modifier.testTag("document_preview_screen")
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (pages.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Filled.AddAPhoto,
                    title = "No pages yet",
                    subtitle = "Scan or import a page to populate this document.",
                    actionLabel = "Scan Page",
                    onAction = { onAddScanPage(documentId) },
                    modifier = Modifier.weight(1f)
                )
            } else {
                // Full-page preview pager
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize()
                    ) { idx ->
                        val page = pages[idx]
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = File(page.processedImagePath),
                                contentDescription = "Page ${idx + 1}",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        }
                    }

                    // Page indicator + Reorder Left/Right arrows
                    Surface(
                        shape = RoundedCornerShape(99.dp),
                        color = Color.Black.copy(alpha = 0.65f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    val idx = pagerState.currentPage
                                    if (idx > 0) {
                                        val ids = pages.map { it.id }.toMutableList()
                                        val moved = ids.removeAt(idx)
                                        ids.add(idx - 1, moved)
                                        viewModel.reorderPages(documentId, ids)
                                        scope.launch { pagerState.animateScrollToPage(idx - 1) }
                                    }
                                },
                                enabled = pagerState.currentPage > 0,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Move Page Left", tint = Color.White)
                            }
                            Text(
                                text = "Page ${pagerState.currentPage + 1} / ${pages.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                            IconButton(
                                onClick = {
                                    val idx = pagerState.currentPage
                                    if (idx < pages.lastIndex) {
                                        val ids = pages.map { it.id }.toMutableList()
                                        val moved = ids.removeAt(idx)
                                        ids.add(idx + 1, moved)
                                        viewModel.reorderPages(documentId, ids)
                                        scope.launch { pagerState.animateScrollToPage(idx + 1) }
                                    }
                                },
                                enabled = pagerState.currentPage < pages.lastIndex,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Move Page Right", tint = Color.White)
                            }
                        }
                    }
                }

                // Multi-page thumbnail strip + Add Page buttons
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    itemsIndexed(pages, key = { _, p -> p.id }) { idx, page ->
                        val active = idx == pagerState.currentPage
                        Box(
                            modifier = Modifier
                                .size(width = 56.dp, height = 74.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(
                                    width = if (active) 2.5.dp else 1.dp,
                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable { scope.launch { pagerState.animateScrollToPage(idx) } }
                        ) {
                            AsyncImage(
                                model = File(page.thumbnailPath),
                                contentDescription = "Thumbnail ${idx + 1}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Text(
                                text = "${idx + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(topStart = 6.dp))
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                    item {
                        Surface(
                            onClick = { onAddScanPage(documentId) },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                            modifier = Modifier.size(width = 56.dp, height = 74.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Filled.AddAPhoto, contentDescription = "Scan additional page", tint = MaterialTheme.colorScheme.primary)
                                Text("Scan", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    item {
                        Surface(
                            onClick = {
                                addImagesLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.size(width = 56.dp, height = 74.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Filled.PhotoLibrary, contentDescription = "Import page from gallery")
                                Text("Add", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            // Bottom Action Bar for active page & document
            Surface(
                tonalElevation = 3.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item {
                        PageActionChip(Icons.Filled.AutoFixHigh, "Enhance", ApexBlue) {
                            currentPage?.let { onEditPage(it.id) }
                        }
                    }
                    item {
                        PageActionChip(Icons.Filled.Crop, "Re-Crop", ApexCyan) {
                            val p = currentPage ?: return@PageActionChip
                            viewModel.setPendingCrop(
                                PendingCropDraft(
                                    sourceImagePath = p.originalImagePath,
                                    initialQuad = NormalizedQuad.fromJson(p.cropCoordinates),
                                    targetDocumentId = p.documentId,
                                    existingPageId = p.id
                                )
                            )
                            onReCropPage()
                        }
                    }
                    item {
                        PageActionChip(Icons.Filled.TextFields, "OCR Text", ApexSuccess) {
                            onOpenOcr(documentId)
                        }
                    }
                    item {
                        PageActionChip(Icons.Filled.PictureAsPdf, "Export PDF", ApexError) {
                            onOpenExport(documentId)
                        }
                    }
                    item {
                        PageActionChip(Icons.Filled.ContentCopy, "Dup Page", ApexViolet) {
                            currentPage?.let { viewModel.duplicatePage(it) }
                        }
                    }
                    if (pages.size > 1 && currentPage != null) {
                        item {
                            PageActionChip(Icons.Filled.CallSplit, "Split Page", ApexWarning) {
                                viewModel.splitPages(
                                    sourceDocId = documentId,
                                    pageIds = setOf(currentPage.id),
                                    newName = "${doc?.name ?: "Doc"}_p${currentPage.pageNumber}"
                                ) { newId -> onOpenDocument(newId) }
                            }
                        }
                    }
                    if (currentPage != null) {
                        item {
                            PageActionChip(Icons.Filled.Delete, "Del Page", ApexError) {
                                viewModel.deletePage(currentPage)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PageActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = tint.copy(alpha = 0.12f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = tint, fontWeight = FontWeight.SemiBold)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderManagementScreen(
    viewModel: ApexScanViewModel,
    onBack: () -> Unit,
    onOpenDocument: (Long) -> Unit
) {
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    var activeFolder by remember { mutableStateOf<FolderEntity?>(null) }
    val folderDocs by (
        activeFolder?.let { viewModel.observeDocumentsInFolder(it.id) }
            ?: viewModel.activeDocuments
        ).collectAsStateWithLifecycle(initialValue = emptyList())

    var showCreateDialog by remember { mutableStateOf(false) }
    var nameInput by remember { mutableStateOf("") }
    var selectedColor by remember { mutableStateOf(0xFF2563EBL) }
    val palette = listOf(0xFF2563EBL, 0xFF7C3AEDL, 0xFF06B6D4L, 0xFF22C55EL, 0xFFF59E0BL, 0xFFEF4444L)

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("New Folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Folder Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        palette.forEach { colorHex ->
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color(colorHex))
                                    .border(
                                        width = if (selectedColor == colorHex) 3.dp else 0.dp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        shape = CircleShape
                                    )
                                    .clickable { selectedColor = colorHex }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.createFolder(nameInput, selectedColor)
                        nameInput = ""
                        showCreateDialog = false
                    },
                    enabled = nameInput.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") } }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = { if (activeFolder != null) activeFolder = null else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text(activeFolder?.name ?: "Folders") },
                actions = {
                    IconButton(onClick = { showCreateDialog = true }) {
                        Icon(Icons.Filled.CreateNewFolder, contentDescription = "New Folder")
                    }
                }
            )
        }
    ) { pad ->
        if (activeFolder == null) {
            if (folders.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Filled.CreateNewFolder,
                    title = "No folders yet",
                    subtitle = "Organize invoices, receipts, IDs, and agreements into color-coded local folders.",
                    actionLabel = "Create Folder",
                    onAction = { showCreateDialog = true },
                    modifier = Modifier.padding(pad)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.padding(pad),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(folders, key = { it.id }) { folder ->
                        Surface(
                            onClick = { activeFolder = folder },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Folder, null, tint = Color(folder.color), modifier = Modifier.size(30.dp))
                                Spacer(Modifier.width(12.dp))
                                Text(folder.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                IconButton(onClick = { viewModel.deleteFolder(folder.id) }) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete Folder", tint = ApexError)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (folderDocs.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Filled.Folder,
                    title = "Folder is empty",
                    subtitle = "Move documents into '${activeFolder!!.name}' from any document's menu.",
                    modifier = Modifier.padding(pad)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.padding(pad),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(folderDocs, key = { it.id }) { d ->
                        DocumentListRow(
                            doc = d,
                            isSelected = false,
                            onClick = { onOpenDocument(d.id) },
                            onLongClick = {},
                            onToggleFavorite = { viewModel.toggleFavorite(d) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalSearchScreen(
    viewModel: ApexScanViewModel,
    onBack: () -> Unit,
    onOpenDocument: (Long) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val results by viewModel.searchDocuments(query).collectAsStateWithLifecycle(initialValue = emptyList())

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Global Search") }
            )
        },
        modifier = Modifier.testTag("global_search_screen")
    ) { pad ->
        Column(modifier = Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search titles, categories, or OCR text…") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("global_search_input")
            )
            Spacer(Modifier.height(12.dp))
            if (query.isBlank()) {
                EmptyStateView(
                    icon = Icons.Filled.Search,
                    title = "Search across all scans & OCR text",
                    subtitle = "Type any keyword, invoice number, date, or word recognized inside your scanned pages."
                )
            } else if (results.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Filled.Search,
                    title = "No matches for '$query'",
                    subtitle = "Run on-device OCR on scanned documents to make their text searchable."
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(results, key = { it.id }) { doc ->
                        DocumentListRow(
                            doc = doc,
                            isSelected = false,
                            onClick = { onOpenDocument(doc.id) },
                            onLongClick = {},
                            onToggleFavorite = { viewModel.toggleFavorite(doc) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesScreen(
    viewModel: ApexScanViewModel,
    onBack: () -> Unit,
    onOpenDocument: (Long) -> Unit
) {
    val favorites by viewModel.favoriteDocuments.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                title = { Text("Favorites") }
            )
        }
    ) { pad ->
        if (favorites.isEmpty()) {
            EmptyStateView(
                icon = Icons.Filled.Star,
                title = "No favorite documents",
                subtitle = "Star important IDs, contracts, or invoices for instant access.",
                modifier = Modifier.padding(pad)
            )
        } else {
            LazyColumn(
                modifier = Modifier.padding(pad),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(favorites, key = { it.id }) { doc ->
                    DocumentListRow(
                        doc = doc,
                        isSelected = false,
                        onClick = { onOpenDocument(doc.id) },
                        onLongClick = {},
                        onToggleFavorite = { viewModel.toggleFavorite(doc) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(
    viewModel: ApexScanViewModel,
    onBack: () -> Unit
) {
    val trashed by viewModel.trashedDocuments.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    var showEmptyConfirm by remember { mutableStateOf(false) }

    if (showEmptyConfirm) {
        ConfirmActionDialog(
            title = "Empty Trash Permanently?",
            message = "All ${trashed.size} document(s) in Trash and their local image files will be permanently erased.",
            confirmLabel = "Empty Trash",
            isDestructive = true,
            onConfirm = { viewModel.emptyTrash(); showEmptyConfirm = false },
            onDismiss = { showEmptyConfirm = false }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                title = { Text("Trash") },
                actions = {
                    if (trashed.isNotEmpty()) {
                        TextButton(onClick = { showEmptyConfirm = true }) {
                            Text("Empty", color = ApexError)
                        }
                    }
                }
            )
        }
    ) { pad ->
        Column(modifier = Modifier.fillMaxSize().padding(pad)) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = "Items in Trash are automatically deleted after ${prefs.trashRetentionDays} days.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp)
                )
            }
            if (trashed.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Filled.DeleteOutline,
                    title = "Trash is empty",
                    subtitle = "Deleted documents stay here briefly so you can restore them if needed."
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(trashed, key = { it.id }) { doc ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(doc.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${doc.pageCount} pages • ${StorageManager.formatBytes(doc.fileSize)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { viewModel.restoreDocument(doc.id) }) {
                                    Icon(Icons.Filled.RestoreFromTrash, contentDescription = "Restore", tint = ApexSuccess)
                                }
                                IconButton(onClick = { viewModel.deletePermanently(doc.id) }) {
                                    Icon(Icons.Filled.DeleteForever, contentDescription = "Delete Permanently", tint = ApexError)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
