package com.example.apexscan.feature.navigation

import android.app.Activity
import android.net.Uri
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.apexscan.domain.model.ScanMode
import com.example.apexscan.feature.crop.CropEditorScreen
import com.example.apexscan.feature.documents.DocumentPreviewScreen
import com.example.apexscan.feature.documents.DocumentsListScreen
import com.example.apexscan.feature.documents.FavoritesScreen
import com.example.apexscan.feature.documents.FolderManagementScreen
import com.example.apexscan.feature.documents.GlobalSearchScreen
import com.example.apexscan.feature.documents.OcrTextViewerScreen
import com.example.apexscan.feature.documents.SignatureManagerScreen
import com.example.apexscan.feature.documents.TrashScreen
import com.example.apexscan.feature.editor.EnhancementEditorScreen
import com.example.apexscan.feature.home.ApexScanViewModel
import com.example.apexscan.feature.home.HomeDashboardScreen
import com.example.apexscan.feature.onboarding.OnboardingScreen
import com.example.apexscan.feature.onboarding.SplashScreen
import com.example.apexscan.feature.pdftools.PdfExportSettingsScreen
import com.example.apexscan.feature.pdftools.PdfToolsDashboardScreen
import com.example.apexscan.feature.pdftools.PdfViewerScreen
import com.example.apexscan.feature.scanner.LiveScannerScreen
import com.example.apexscan.feature.settings.AboutAppScreen
import com.example.apexscan.feature.settings.BackupRestoreScreen
import com.example.apexscan.feature.settings.PrivacyPolicyScreen
import com.example.apexscan.feature.settings.SecureVaultScreen
import com.example.apexscan.feature.settings.SettingsScreen
import com.example.apexscan.feature.settings.StorageManagementScreen
import com.example.ui.theme.MyApplicationTheme

object Routes {
    const val SPLASH = "splash"
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val DOCUMENTS = "documents"
    const val PDF_TOOLS = "pdf_tools"
    const val SETTINGS = "settings"
    const val SCANNER = "scanner/{mode}?docId={docId}"
    const val CROP = "crop"
    const val EDITOR = "editor/{pageId}"
    const val DOC_PREVIEW = "doc_preview/{docId}"
    const val PDF_EXPORT = "pdf_export/{docId}"
    const val PDF_VIEWER = "pdf_viewer?path={path}"
    const val OCR_VIEWER = "ocr/{docId}"
    const val FOLDERS = "folders"
    const val SEARCH = "search"
    const val SIGNATURES = "signatures"
    const val FAVORITES = "favorites"
    const val TRASH = "trash"
    const val VAULT = "vault"
    const val BACKUP = "backup"
    const val STORAGE = "storage"
    const val PRIVACY = "privacy"
    const val ABOUT = "about"

    fun scanner(mode: ScanMode = ScanMode.STANDARD, docId: Long = -1L) = "scanner/${mode.name}?docId=$docId"
    fun editor(pageId: Long) = "editor/$pageId"
    fun docPreview(docId: Long) = "doc_preview/$docId"
    fun pdfExport(docId: Long) = "pdf_export/$docId"
    fun pdfViewer(path: String) = "pdf_viewer?path=${Uri.encode(path)}"
    fun ocr(docId: Long) = "ocr/$docId"
}

private data class NavDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

@Composable
fun ApexScanApp(viewModel: ApexScanViewModel) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val busyLabel by viewModel.busyLabel.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    // Apply FLAG_SECURE automatically when viewing Secure Vault if enabled
    DisposableEffect(currentRoute, prefs.preventVaultScreenshots) {
        val window = (context as? Activity)?.window
        if (currentRoute == Routes.VAULT && prefs.preventVaultScreenshots) {
            window?.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    val topLevelRoutes = setOf(Routes.HOME, Routes.DOCUMENTS, Routes.PDF_TOOLS, Routes.SETTINGS)
    val showBottomChrome = currentRoute in topLevelRoutes

    val navItems = listOf(
        NavDestination(Routes.HOME, R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
        NavDestination(Routes.DOCUMENTS, R.string.nav_documents, Icons.Filled.FolderCopy, Icons.Outlined.FolderCopy, "nav_documents"),
        NavDestination("scan_action", R.string.nav_scan, Icons.Filled.DocumentScanner, Icons.Filled.DocumentScanner, "nav_scan"),
        NavDestination(Routes.PDF_TOOLS, R.string.nav_pdf_tools, Icons.Filled.Build, Icons.Outlined.Build, "nav_pdf_tools"),
        NavDestination(Routes.SETTINGS, R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
    )

    fun navigateTopLevel(route: String) {
        viewModel.recordUserActivity()
        if (route == "scan_action") {
            navController.navigate(Routes.scanner(prefs.defaultScanMode))
            return
        }
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    MyApplicationTheme(
        themeMode = prefs.themeMode,
        dynamicColor = prefs.dynamicColors
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 700.dp

            Row(modifier = Modifier.fillMaxSize()) {
                // Adaptive NavigationRail for Tablets / Foldables / Landscape
                if (showBottomChrome && useNavRail) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        header = {
                            FloatingActionButton(
                                onClick = { navController.navigate(Routes.scanner(prefs.defaultScanMode)) },
                                containerColor = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(vertical = 8.dp).testTag("rail_scan_fab")
                            ) {
                                Icon(Icons.Filled.DocumentScanner, contentDescription = "Scan Document")
                            }
                        }
                    ) {
                        navItems.filter { it.route != "scan_action" }.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                icon = {
                                    Icon(
                                        if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = stringResource(item.labelRes)
                                    )
                                },
                                label = { Text(stringResource(item.labelRes)) },
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                }

                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (showBottomChrome && !useNavRail) {
                            NavigationBar(windowInsets = WindowInsets.navigationBars) {
                                navItems.forEach { item ->
                                    val selected = currentRoute == item.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateTopLevel(item.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = stringResource(item.labelRes),
                                                tint = if (item.route == "scan_action") MaterialTheme.colorScheme.primary
                                                else if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                                                else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        },
                                        label = { Text(stringResource(item.labelRes), maxLines = 1) },
                                        modifier = Modifier.testTag(item.testTag)
                                    )
                                }
                            }
                        }
                    },
                    floatingActionButton = {
                        if (currentRoute == Routes.HOME || currentRoute == Routes.DOCUMENTS) {
                            ExtendedFloatingActionButton(
                                onClick = { navController.navigate(Routes.scanner(prefs.defaultScanMode)) },
                                icon = { Icon(Icons.Filled.DocumentScanner, contentDescription = null) },
                                text = { Text("Scan") },
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.testTag("home_scan_fab")
                            )
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { innerPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = Routes.SPLASH,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(if (showBottomChrome) innerPadding else androidx.compose.foundation.layout.PaddingValues(0.dp))
                    ) {
                        composable(Routes.SPLASH) {
                            SplashScreen(
                                onboardingCompleted = prefs.onboardingCompleted,
                                onFinished = { done ->
                                    val dest = if (done) Routes.HOME else Routes.ONBOARDING
                                    navController.navigate(dest) {
                                        popUpTo(Routes.SPLASH) { inclusive = true }
                                    }
                                }
                            )
                        }

                        composable(Routes.ONBOARDING) {
                            OnboardingScreen(
                                viewModel = viewModel,
                                currentTheme = prefs.themeMode,
                                onDone = {
                                    navController.navigate(Routes.HOME) {
                                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                                    }
                                }
                            )
                        }

                        composable(Routes.HOME) {
                            HomeDashboardScreen(
                                viewModel = viewModel,
                                onOpenScanner = { mode -> navController.navigate(Routes.scanner(mode)) },
                                onOpenDocument = { id -> navController.navigate(Routes.docPreview(id)) },
                                onOpenSearch = { navController.navigate(Routes.SEARCH) },
                                onOpenFolders = { navController.navigate(Routes.FOLDERS) },
                                onOpenFavorites = { navController.navigate(Routes.FAVORITES) },
                                onOpenVault = { navController.navigate(Routes.VAULT) },
                                onOpenPdfTools = { navigateTopLevel(Routes.PDF_TOOLS) },
                                onOpenPdfViewer = { path -> navController.navigate(Routes.pdfViewer(path)) },
                                onOpenStorage = { navController.navigate(Routes.STORAGE) },
                                onOpenDocumentsTab = { navigateTopLevel(Routes.DOCUMENTS) }
                            )
                        }

                        composable(Routes.DOCUMENTS) {
                            DocumentsListScreen(
                                viewModel = viewModel,
                                onOpenDocument = { id -> navController.navigate(Routes.docPreview(id)) },
                                onOpenFolders = { navController.navigate(Routes.FOLDERS) },
                                onOpenFavorites = { navController.navigate(Routes.FAVORITES) },
                                onOpenTrash = { navController.navigate(Routes.TRASH) },
                                onOpenVault = { navController.navigate(Routes.VAULT) },
                                onOpenSearch = { navController.navigate(Routes.SEARCH) }
                            )
                        }

                        composable(Routes.PDF_TOOLS) {
                            PdfToolsDashboardScreen(
                                viewModel = viewModel,
                                onOpenPdfViewer = { path -> navController.navigate(Routes.pdfViewer(path)) },
                                onOpenDocument = { id -> navController.navigate(Routes.docPreview(id)) }
                            )
                        }

                        composable(Routes.SETTINGS) {
                            SettingsScreen(
                                viewModel = viewModel,
                                onOpenSignatures = { navController.navigate(Routes.SIGNATURES) },
                                onOpenVault = { navController.navigate(Routes.VAULT) },
                                onOpenBackup = { navController.navigate(Routes.BACKUP) },
                                onOpenStorage = { navController.navigate(Routes.STORAGE) },
                                onOpenPrivacy = { navController.navigate(Routes.PRIVACY) },
                                onOpenAbout = { navController.navigate(Routes.ABOUT) }
                            )
                        }

                        composable(
                            route = Routes.SCANNER,
                            arguments = listOf(
                                navArgument("mode") { type = NavType.StringType; defaultValue = ScanMode.STANDARD.name },
                                navArgument("docId") { type = NavType.LongType; defaultValue = -1L }
                            )
                        ) { entry ->
                            val modeArg = entry.arguments?.getString("mode")
                            val mode = runCatching { ScanMode.valueOf(modeArg ?: "") }.getOrDefault(ScanMode.STANDARD)
                            val docIdArg = entry.arguments?.getLong("docId") ?: -1L
                            LiveScannerScreen(
                                viewModel = viewModel,
                                initialMode = mode,
                                targetDocumentId = docIdArg.takeIf { it > 0L },
                                onBack = { navController.popBackStack() },
                                onNavigateToCrop = { navController.navigate(Routes.CROP) },
                                onNavigateToDocument = { docId ->
                                    navController.navigate(Routes.docPreview(docId)) {
                                        popUpTo(Routes.HOME) { inclusive = false }
                                    }
                                }
                            )
                        }

                        composable(Routes.CROP) {
                            CropEditorScreen(
                                viewModel = viewModel,
                                onRetake = { navController.popBackStack() },
                                onConfirmed = { _, pageId ->
                                    navController.navigate(Routes.editor(pageId)) {
                                        popUpTo(Routes.CROP) { inclusive = true }
                                    }
                                }
                            )
                        }

                        composable(
                            route = Routes.EDITOR,
                            arguments = listOf(navArgument("pageId") { type = NavType.LongType })
                        ) { entry ->
                            val pageId = entry.arguments?.getLong("pageId") ?: return@composable
                            EnhancementEditorScreen(
                                viewModel = viewModel,
                                pageId = pageId,
                                onBack = { navController.popBackStack() },
                                onOpenReCrop = { navController.navigate(Routes.CROP) },
                                onOpenSignatures = { navController.navigate(Routes.SIGNATURES) },
                                onSaved = { docId ->
                                    navController.navigate(Routes.docPreview(docId)) {
                                        popUpTo(Routes.HOME) { inclusive = false }
                                    }
                                }
                            )
                        }

                        composable(
                            route = Routes.DOC_PREVIEW,
                            arguments = listOf(navArgument("docId") { type = NavType.LongType })
                        ) { entry ->
                            val docId = entry.arguments?.getLong("docId") ?: return@composable
                            DocumentPreviewScreen(
                                viewModel = viewModel,
                                documentId = docId,
                                onBack = { navController.popBackStack() },
                                onAddScanPage = { id -> navController.navigate(Routes.scanner(ScanMode.STANDARD, id)) },
                                onEditPage = { pageId -> navController.navigate(Routes.editor(pageId)) },
                                onReCropPage = { navController.navigate(Routes.CROP) },
                                onOpenOcr = { id -> navController.navigate(Routes.ocr(id)) },
                                onOpenExport = { id -> navController.navigate(Routes.pdfExport(id)) },
                                onOpenDocument = { newId -> navController.navigate(Routes.docPreview(newId)) }
                            )
                        }

                        composable(
                            route = Routes.PDF_EXPORT,
                            arguments = listOf(navArgument("docId") { type = NavType.LongType })
                        ) { entry ->
                            val docId = entry.arguments?.getLong("docId") ?: return@composable
                            PdfExportSettingsScreen(
                                viewModel = viewModel,
                                documentId = docId,
                                onBack = { navController.popBackStack() },
                                onOpenPdfViewer = { path -> navController.navigate(Routes.pdfViewer(path)) }
                            )
                        }

                        composable(
                            route = Routes.PDF_VIEWER,
                            arguments = listOf(navArgument("path") { type = NavType.StringType; defaultValue = "" })
                        ) { entry ->
                            val path = Uri.decode(entry.arguments?.getString("path").orEmpty())
                            PdfViewerScreen(
                                viewModel = viewModel,
                                filePath = path,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(
                            route = Routes.OCR_VIEWER,
                            arguments = listOf(navArgument("docId") { type = NavType.LongType })
                        ) { entry ->
                            val docId = entry.arguments?.getLong("docId") ?: return@composable
                            OcrTextViewerScreen(
                                viewModel = viewModel,
                                documentId = docId,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(Routes.FOLDERS) {
                            FolderManagementScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                                onOpenDocument = { id -> navController.navigate(Routes.docPreview(id)) }
                            )
                        }

                        composable(Routes.SEARCH) {
                            GlobalSearchScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                                onOpenDocument = { id -> navController.navigate(Routes.docPreview(id)) }
                            )
                        }

                        composable(Routes.SIGNATURES) {
                            SignatureManagerScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(Routes.FAVORITES) {
                            FavoritesScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                                onOpenDocument = { id -> navController.navigate(Routes.docPreview(id)) }
                            )
                        }

                        composable(Routes.TRASH) {
                            TrashScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(Routes.VAULT) {
                            SecureVaultScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                                onOpenDocument = { id -> navController.navigate(Routes.docPreview(id)) }
                            )
                        }

                        composable(Routes.BACKUP) {
                            BackupRestoreScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(Routes.STORAGE) {
                            StorageManagementScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(Routes.PRIVACY) {
                            PrivacyPolicyScreen(onBack = { navController.popBackStack() })
                        }

                        composable(Routes.ABOUT) {
                            AboutAppScreen(onBack = { navController.popBackStack() })
                        }
                    }
                }
            }

            // Global Non-Blocking Processing Overlay
            if (isBusy) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 6.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(38.dp))
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = busyLabel.ifBlank { "Processing…" },
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                    }
                }
            }
        }
    }
}
