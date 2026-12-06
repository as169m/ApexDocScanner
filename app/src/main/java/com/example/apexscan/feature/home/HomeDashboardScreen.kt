package com.example.apexscan.feature.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.apexscan.core.database.DocumentEntity
import com.example.apexscan.core.designsystem.DocumentGridCard
import com.example.apexscan.core.designsystem.DocumentListRow
import com.example.apexscan.core.designsystem.EmptyStateView
import com.example.apexscan.core.designsystem.QuickActionTile
import com.example.apexscan.core.designsystem.SectionHeader
import com.example.apexscan.core.designsystem.formatShortDate
import com.example.apexscan.core.storage.StorageManager
import com.example.apexscan.domain.model.ScanMode
import com.example.apexscan.domain.model.SortOrder
import com.example.ui.theme.ApexBlue
import com.example.ui.theme.ApexCyan
import com.example.ui.theme.ApexError
import com.example.ui.theme.ApexSuccess
import com.example.ui.theme.ApexViolet
import com.example.ui.theme.ApexWarning
import java.io.File

@Composable
fun HomeDashboardScreen(
    viewModel: ApexScanViewModel,
    onOpenScanner: (ScanMode) -> Unit,
    onOpenDocument: (Long) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenFolders: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenPdfTools: () -> Unit,
    onOpenPdfViewer: (String) -> Unit,
    onOpenStorage: () -> Unit,
    onOpenDocumentsTab: () -> Unit
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val recentDocs by viewModel.recentDocuments.collectAsStateWithLifecycle()
    val favorites by viewModel.favoriteDocuments.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val recentPdfs by viewModel.recentPdfExports.collectAsStateWithLifecycle()
    val storageSummary by viewModel.storageSummary.collectAsStateWithLifecycle()

    var selectedIds by remember { mutableStateOf(setOf<Long>()) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }

    // Zero-permission Android Photo Picker for importing images
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importImagesFromUris(uris) { docId -> onOpenDocument(docId) }
        }
    }

    // SAF Document Picker for importing PDFs
    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importPdfFromUri(uri) { docId -> onOpenDocument(docId) }
        }
    }

    val sortedDocs = remember(recentDocs, prefs.sortOrder) {
        when (prefs.sortOrder) {
            SortOrder.DATE_DESC -> recentDocs.sortedByDescending { it.updatedAt }
            SortOrder.DATE_ASC -> recentDocs.sortedBy { it.updatedAt }
            SortOrder.NAME_ASC -> recentDocs.sortedBy { it.name.lowercase() }
            SortOrder.NAME_DESC -> recentDocs.sortedByDescending { it.name.lowercase() }
            SortOrder.SIZE_DESC -> recentDocs.sortedByDescending { it.fileSize }
            SortOrder.PAGES_DESC -> recentDocs.sortedByDescending { it.pageCount }
        }
    }

    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("Create Folder") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Folder Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("new_folder_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.createFolder(newFolderName)
                        newFolderName = ""
                        showNewFolderDialog = false
                    },
                    enabled = newFolderName.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") }
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("home_dashboard"),
        contentPadding = PaddingValues(bottom = 110.dp)
    ) {
        // Brand Header or Multi-Select Contextual Bar
        item {
            if (selectedIds.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { selectedIds = emptySet() }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear selection")
                        }
                        Text(
                            text = "${selectedIds.size} selected",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            selectedIds.forEach { id ->
                                sortedDocs.firstOrNull { it.id == id }?.let { viewModel.toggleFavorite(it) }
                            }
                            selectedIds = emptySet()
                        }) {
                            Icon(Icons.Filled.Star, contentDescription = "Favorite selected")
                        }
                        IconButton(onClick = {
                            selectedIds.forEach { viewModel.setLocked(it, true) }
                            selectedIds = emptySet()
                        }) {
                            Icon(Icons.Filled.Lock, contentDescription = "Lock selected in Vault")
                        }
                        IconButton(onClick = {
                            selectedIds.forEach { viewModel.softDeleteDocument(it) }
                            selectedIds = emptySet()
                        }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Move selected to Trash", tint = ApexError)
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_apexscan_logo),
                        contentDescription = "ApexScan Logo",
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.app_tagline),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = onOpenFavorites,
                        modifier = Modifier.testTag("home_favorites_button")
                    ) {
                        Icon(Icons.Filled.Star, contentDescription = "Favorites", tint = ApexWarning)
                    }
                    IconButton(
                        onClick = onOpenVault,
                        modifier = Modifier.testTag("home_vault_button")
                    ) {
                        Icon(Icons.Filled.Lock, contentDescription = "Secure Vault", tint = ApexViolet)
                    }
                }
            }
        }

        // Global Search Bar Trigger
        item {
            Surface(
                onClick = onOpenSearch,
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .height(52.dp)
                    .testTag("home_search_bar")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = "Search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.search_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Quick Actions Carousel (all 9 quick actions)
        item {
            Spacer(Modifier.height(10.dp))
            SectionHeader(title = "Quick Actions")
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    QuickActionTile(
                        icon = Icons.Filled.DocumentScanner,
                        label = stringResource(R.string.action_scan_document),
                        tint = ApexBlue,
                        testTag = "qa_scan_doc",
                        onClick = { onOpenScanner(ScanMode.STANDARD) }
                    )
                }
                item {
                    QuickActionTile(
                        icon = Icons.Filled.PhotoLibrary,
                        label = stringResource(R.string.action_import_images),
                        tint = ApexCyan,
                        testTag = "qa_import_images",
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    )
                }
                item {
                    QuickActionTile(
                        icon = Icons.Filled.PictureAsPdf,
                        label = stringResource(R.string.action_import_pdf),
                        tint = ApexError,
                        testTag = "qa_import_pdf",
                        onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) }
                    )
                }
                item {
                    QuickActionTile(
                        icon = Icons.Filled.Badge,
                        label = stringResource(R.string.action_id_card),
                        tint = ApexViolet,
                        testTag = "qa_id_card",
                        onClick = { onOpenScanner(ScanMode.ID_CARD) }
                    )
                }
                item {
                    QuickActionTile(
                        icon = Icons.Filled.TextFields,
                        label = stringResource(R.string.action_ocr),
                        tint = ApexSuccess,
                        testTag = "qa_ocr",
                        onClick = {
                            val latest = recentDocs.firstOrNull()
                            if (latest != null) onOpenDocument(latest.id)
                            else onOpenScanner(ScanMode.STANDARD)
                        }
                    )
                }
                item {
                    QuickActionTile(
                        icon = Icons.Filled.MergeType,
                        label = stringResource(R.string.action_merge_pdf),
                        tint = ApexBlue,
                        testTag = "qa_merge_pdf",
                        onClick = onOpenPdfTools
                    )
                }
                item {
                    QuickActionTile(
                        icon = Icons.Filled.Compress,
                        label = stringResource(R.string.action_compress_pdf),
                        tint = ApexWarning,
                        testTag = "qa_compress_pdf",
                        onClick = onOpenPdfTools
                    )
                }
                item {
                    QuickActionTile(
                        icon = Icons.Filled.QrCodeScanner,
                        label = stringResource(R.string.action_qr_scanner),
                        tint = ApexCyan,
                        testTag = "qa_qr_scanner",
                        onClick = { onOpenScanner(ScanMode.QR_BARCODE) }
                    )
                }
                item {
                    QuickActionTile(
                        icon = Icons.Filled.CreateNewFolder,
                        label = stringResource(R.string.action_new_folder),
                        tint = ApexViolet,
                        testTag = "qa_new_folder",
                        onClick = { showNewFolderDialog = true }
                    )
                }
            }
        }

        // Storage & Workspace Telemetry Card
        item {
            Spacer(Modifier.height(14.dp))
            Surface(
                onClick = onOpenStorage,
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("home_storage_card")
            ) {
                Box(
                    modifier = Modifier
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    ApexBlue.copy(alpha = 0.08f),
                                    ApexViolet.copy(alpha = 0.06f)
                                )
                            )
                        )
                        .padding(16.dp)
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Storage, null, tint = ApexBlue, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Offline Local Storage", style = MaterialTheme.typography.titleSmall)
                            }
                            Text(
                                text = StorageManager.formatBytes(storageSummary.totalAppBytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        val usageFraction = if (storageSummary.availableDeviceBytes > 0) {
                            (storageSummary.totalAppBytes.toFloat() /
                                (storageSummary.totalAppBytes + storageSummary.availableDeviceBytes).toFloat())
                                .coerceIn(0.02f, 1f)
                        } else 0.05f
                        LinearProgressIndicator(
                            progress = { usageFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(99.dp))
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${storageSummary.documentCount} docs • ${storageSummary.pageCount} pages • ${favorites.size} favorites",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${StorageManager.formatBytes(storageSummary.availableDeviceBytes)} free",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Folders Strip
        if (folders.isNotEmpty()) {
            item {
                Spacer(Modifier.height(12.dp))
                SectionHeader(title = "Folders", actionLabel = "Manage", onAction = onOpenFolders)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(folders, key = { it.id }) { folder ->
                        Surface(
                            onClick = onOpenFolders,
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Folder,
                                    contentDescription = null,
                                    tint = Color(folder.color),
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(folder.name, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }

        // Recently Created PDFs Strip
        if (recentPdfs.isNotEmpty()) {
            item {
                Spacer(Modifier.height(12.dp))
                SectionHeader(title = "Recent PDFs", actionLabel = "PDF Tools", onAction = onOpenPdfTools)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(recentPdfs, key = { it.id }) { pdf ->
                        val file = File(pdf.filePath)
                        Surface(
                            onClick = { if (file.exists()) onOpenPdfViewer(pdf.filePath) },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.width(195.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PictureAsPdf,
                                    contentDescription = null,
                                    tint = ApexError,
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = file.name,
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${StorageManager.formatBytes(pdf.fileSize)} • ${formatShortDate(pdf.createdAt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Recent Documents Header with Sort + Grid/List Toggle
        item {
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.recent_documents),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                Box {
                    IconButton(onClick = { showSortMenu = true }, modifier = Modifier.testTag("home_sort_button")) {
                        Icon(Icons.Filled.Sort, contentDescription = "Sort documents")
                    }
                    DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                        SortOrder.entries.forEach { order ->
                            DropdownMenuItem(
                                text = { Text(order.label) },
                                onClick = {
                                    viewModel.setSortOrder(order)
                                    showSortMenu = false
                                }
                            )
                        }
                    }
                }
                IconButton(
                    onClick = { viewModel.setGridView(!prefs.isGridView) },
                    modifier = Modifier.testTag("home_view_toggle")
                ) {
                    Icon(
                        imageVector = if (prefs.isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.GridView,
                        contentDescription = if (prefs.isGridView) "Switch to List View" else "Switch to Grid View"
                    )
                }
                TextButton(onClick = onOpenDocumentsTab) { Text("All") }
            }
        }

        if (sortedDocs.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Filled.DocumentScanner,
                    title = "No scanned documents yet",
                    subtitle = "Tap Scan to capture physical pages with automatic edge detection, or import images & PDFs from your device.",
                    actionLabel = "Scan First Document",
                    onAction = { onOpenScanner(ScanMode.STANDARD) }
                )
            }
        } else if (prefs.isGridView) {
            val rows = sortedDocs.chunked(2)
            items(rows, key = { row -> row.joinToString("_") { it.id.toString() } }) { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    pair.forEach { doc ->
                        val isSel = doc.id in selectedIds
                        DocumentGridCard(
                            doc = doc,
                            isSelected = isSel,
                            onClick = {
                                if (selectedIds.isNotEmpty()) {
                                    selectedIds = if (isSel) selectedIds - doc.id else selectedIds + doc.id
                                } else {
                                    onOpenDocument(doc.id)
                                }
                            },
                            onLongClick = {
                                selectedIds = if (isSel) selectedIds - doc.id else selectedIds + doc.id
                            },
                            onToggleFavorite = { viewModel.toggleFavorite(doc) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        } else {
            items(sortedDocs, key = { it.id }) { doc ->
                val isSel = doc.id in selectedIds
                DocumentListRow(
                    doc = doc,
                    isSelected = isSel,
                    onClick = {
                        if (selectedIds.isNotEmpty()) {
                            selectedIds = if (isSel) selectedIds - doc.id else selectedIds + doc.id
                        } else {
                            onOpenDocument(doc.id)
                        }
                    },
                    onLongClick = {
                        selectedIds = if (isSel) selectedIds - doc.id else selectedIds + doc.id
                    },
                    onToggleFavorite = { viewModel.toggleFavorite(doc) },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp)
                )
            }
        }
    }
}
