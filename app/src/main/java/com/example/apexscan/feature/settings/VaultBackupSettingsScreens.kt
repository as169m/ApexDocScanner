package com.example.apexscan.feature.settings

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.apexscan.core.designsystem.ConfirmActionDialog
import com.example.apexscan.core.designsystem.DocumentListRow
import com.example.apexscan.core.designsystem.EmptyStateView
import com.example.apexscan.core.designsystem.PinEntryDialog
import com.example.apexscan.core.designsystem.StatusChip
import com.example.apexscan.core.storage.StorageManager
import com.example.apexscan.domain.model.FilterType
import com.example.apexscan.domain.model.FlashPreference
import com.example.apexscan.domain.model.NamingPattern
import com.example.apexscan.domain.model.OcrLanguage
import com.example.apexscan.domain.model.PaperSize
import com.example.apexscan.domain.model.PdfQuality
import com.example.apexscan.domain.model.ScanMode
import com.example.apexscan.domain.model.ThemeMode
import com.example.apexscan.feature.home.ApexScanViewModel
import com.example.ui.theme.ApexBlue
import com.example.ui.theme.ApexCyan
import com.example.ui.theme.ApexError
import com.example.ui.theme.ApexSuccess
import com.example.ui.theme.ApexViolet
import com.example.ui.theme.ApexWarning
import java.io.File

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecureVaultScreen(
    viewModel: ApexScanViewModel,
    onBack: () -> Unit,
    onOpenDocument: (Long) -> Unit
) {
    val context = LocalContext.current
    val lockedDocs by viewModel.lockedDocuments.collectAsStateWithLifecycle()
    val vaultUnlocked by viewModel.vaultUnlocked.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()

    var showSetupPin by remember { mutableStateOf(false) }
    var showVerifyPin by remember { mutableStateOf(false) }
    var pinError by remember { mutableStateOf<String?>(null) }

    val pinConfigured = remember(showSetupPin, vaultUnlocked) { viewModel.isPinConfigured() }

    fun launchBiometricUnlock() {
        val activity = context.findFragmentActivity()
        if (activity == null) {
            showVerifyPin = true
            return
        }
        val bm = BiometricManager.from(context)
        val canAuth = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
            if (pinConfigured) showVerifyPin = true else showSetupPin = true
            return
        }
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(context),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    viewModel.setVaultUnlocked(true)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (pinConfigured) showVerifyPin = true
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock ApexScan Vault")
            .setSubtitle("Authenticate to access private locked documents")
            .setNegativeButtonText("Use PIN")
            .build()
        prompt.authenticate(info)
    }

    if (showSetupPin) {
        PinEntryDialog(
            title = "Set Vault PIN",
            subtitle = "Your PIN is hashed with PBKDF2-HMAC-SHA256 and never stored in plain text.",
            onSubmit = { pin ->
                if (viewModel.configurePin(pin)) {
                    viewModel.setVaultUnlocked(true)
                    showSetupPin = false
                }
            },
            onDismiss = { showSetupPin = false }
        )
    }

    if (showVerifyPin) {
        PinEntryDialog(
            title = "Unlock Secure Vault",
            subtitle = "Enter your ApexScan Vault PIN.",
            errorMessage = pinError,
            onSubmit = { pin ->
                if (viewModel.verifyPin(pin)) {
                    pinError = null
                    showVerifyPin = false
                    viewModel.setVaultUnlocked(true)
                } else {
                    pinError = "Incorrect PIN. Please try again."
                }
            },
            onDismiss = { showVerifyPin = false; pinError = null }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                title = { Text("Secure Vault") },
                actions = {
                    if (vaultUnlocked) {
                        TextButton(onClick = { viewModel.setVaultUnlocked(false) }) {
                            Icon(Icons.Filled.Lock, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Lock")
                        }
                    }
                }
            )
        },
        modifier = Modifier.testTag("secure_vault_screen")
    ) { pad ->
        if (!vaultUnlocked) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(pad)
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(ApexViolet.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Security, null, tint = ApexViolet, modifier = Modifier.size(44.dp))
                }
                Spacer(Modifier.height(18.dp))
                Text("Vault Locked", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Protected by Android Keystore AES-256-GCM encryption, PBKDF2 PIN verification, and optional biometric unlock.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Spacer(Modifier.height(22.dp))
                if (pinConfigured) {
                    Button(
                        onClick = { showVerifyPin = true },
                        modifier = Modifier.fillMaxWidth().testTag("vault_unlock_pin_button")
                    ) {
                        Icon(Icons.Filled.LockOpen, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Unlock with PIN")
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { launchBiometricUnlock() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Fingerprint, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Unlock with Biometrics")
                    }
                } else {
                    Button(
                        onClick = { showSetupPin = true },
                        modifier = Modifier.fillMaxWidth().testTag("vault_setup_pin_button")
                    ) {
                        Icon(Icons.Filled.Lock, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Set Up Vault PIN")
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(pad),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ApexViolet.copy(alpha = 0.12f)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Security, null, tint = ApexViolet, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = if (prefs.preventVaultScreenshots) {
                                    "Vault unlocked • Screenshots blocked (FLAG_SECURE active)"
                                } else {
                                    "Vault unlocked • Auto-locks after ${prefs.autoLockMinutes} min inactivity"
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                if (lockedDocs.isEmpty()) {
                    item {
                        EmptyStateView(
                            icon = Icons.Filled.Lock,
                            title = "No locked documents",
                            subtitle = "Lock sensitive IDs, tax filings, or contracts from any document's menu to hide them inside the Secure Vault."
                        )
                    }
                } else {
                    items(lockedDocs, key = { it.id }) { doc ->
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
fun BackupRestoreScreen(
    viewModel: ApexScanViewModel,
    onBack: () -> Unit
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val storageSummary by viewModel.storageSummary.collectAsStateWithLifecycle()
    var backupPassword by remember { mutableStateOf("") }
    var encryptBackup by remember { mutableStateOf(true) }
    var restoreTargetFile by remember { mutableStateOf<File?>(null) }
    var restorePassword by remember { mutableStateOf("") }

    val backupFiles = remember(storageSummary.backupsBytes) {
        viewModel.container.storageManager.backupsDir.listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }

    val safRestoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val temp = File(viewModel.container.storageManager.tempDir, "import_bak_${System.currentTimeMillis()}.apxbak")
            runCatching {
                viewModel.container.storageManager.copyUriToFile(uri, temp, maxBytes = 250L * 1024L * 1024L)
                val encrypted = viewModel.container.securityManager.isEncryptedBackup(temp.readBytes().take(16).toByteArray())
                if (encrypted) {
                    restorePassword = ""
                    restoreTargetFile = temp
                } else {
                    viewModel.restoreBackupFile(temp, null)
                }
            }.onFailure {
                viewModel.emitMessage("Unable to open backup file: ${it.message}")
            }
        }
    }

    if (restoreTargetFile != null) {
        AlertDialog(
            onDismissRequest = { restoreTargetFile = null },
            title = { Text("Decrypt & Restore Backup") },
            text = {
                OutlinedTextField(
                    value = restorePassword,
                    onValueChange = { restorePassword = it },
                    label = { Text("Backup Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val f = restoreTargetFile!!
                        restoreTargetFile = null
                        viewModel.restoreBackupFile(f, restorePassword)
                    },
                    enabled = restorePassword.length >= 4
                ) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { restoreTargetFile = null }) { Text("Cancel") } }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                title = { Text("Backup & Restore") }
            )
        },
        modifier = Modifier.testTag("backup_restore_screen")
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Create Offline Local Backup", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Packages documents, pages, folders, and OCR text with a versioned manifest. Save locally or export to Google Drive / OneDrive / Dropbox via Android Share / SAF.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Encrypt with Password (AES-256-GCM)", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = encryptBackup, onCheckedChange = { encryptBackup = it })
                        }
                        if (encryptBackup) {
                            OutlinedTextField(
                                value = backupPassword,
                                onValueChange = { backupPassword = it },
                                label = { Text("Backup Password (min 4 chars)") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    viewModel.createLocalBackup(if (encryptBackup) backupPassword else null)
                                },
                                enabled = !encryptBackup || backupPassword.length >= 4,
                                modifier = Modifier.weight(1f).testTag("create_backup_button")
                            ) {
                                Icon(Icons.Filled.Backup, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Create Backup")
                            }
                            OutlinedButton(
                                onClick = { safRestoreLauncher.launch(arrayOf("*/*")) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.Restore, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Import File")
                            }
                        }
                        HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Daily Scheduled Local Backup", style = MaterialTheme.typography.bodyMedium)
                                Text("Uses WorkManager when idle", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = prefs.scheduledBackupEnabled,
                                onCheckedChange = { viewModel.setScheduledBackup(it) }
                            )
                        }
                    }
                }
            }

            item { Text("Local Backups (${backupFiles.size})", style = MaterialTheme.typography.titleMedium) }

            if (backupFiles.isEmpty()) {
                item {
                    EmptyStateView(
                        icon = Icons.Filled.Backup,
                        title = "No local backups yet",
                        subtitle = "Create a ZIP or password-encrypted backup above to protect your document library."
                    )
                }
            } else {
                items(backupFiles, key = { it.absolutePath }) { file ->
                    val isEnc = file.extension.equals("apxbak", ignoreCase = true)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (isEnc) Icons.Filled.Lock else Icons.Filled.Backup,
                                null,
                                tint = if (isEnc) ApexViolet else ApexBlue
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.name, style = MaterialTheme.typography.labelLarge)
                                Text(
                                    "${StorageManager.formatBytes(file.length())} • ${if (isEnc) "Encrypted" else "ZIP"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = {
                                if (isEnc) {
                                    restorePassword = ""
                                    restoreTargetFile = file
                                } else {
                                    viewModel.restoreBackupFile(file, null)
                                }
                            }) {
                                Icon(Icons.Filled.Restore, contentDescription = "Restore backup", tint = ApexSuccess)
                            }
                            IconButton(onClick = {
                                viewModel.container.storageManager.shareFile(file, "application/octet-stream", "Save Backup to Cloud / Drive")
                            }) {
                                Icon(Icons.Filled.Share, contentDescription = "Export backup")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: ApexScanViewModel,
    onOpenSignatures: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenStorage: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    var showResetConfirm by remember { mutableStateOf(false) }

    if (showResetConfirm) {
        ConfirmActionDialog(
            title = "Reset Preferences?",
            message = "Restores scan, PDF, theme, and security preferences to factory defaults. Your documents are untouched.",
            confirmLabel = "Reset",
            isDestructive = true,
            onConfirm = { viewModel.resetPreferences(); showResetConfirm = false },
            onDismiss = { showResetConfirm = false }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("settings_screen"),
        contentPadding = PaddingValues(bottom = 110.dp)
    ) {
        item { TopAppBar(title = { Text("Settings") }) }

        // Tools & Modules Navigation Cards
        item {
            SettingsGroup("Workspace & Privacy") {
                SettingsNavRow(Icons.Filled.Security, "Secure Vault", "PIN & Biometric locked documents", ApexViolet, onOpenVault)
                SettingsNavRow(Icons.Filled.Draw, "Signature Manager", "Draw or import transparent signatures", ApexBlue, onOpenSignatures)
                SettingsNavRow(Icons.Filled.Backup, "Backup & Restore", "Encrypted local ZIP backups & SAF export", ApexSuccess, onOpenBackup)
                SettingsNavRow(Icons.Filled.Storage, "Storage Management", "Usage breakdown & temporary file cleanup", ApexCyan, onOpenStorage)
            }
        }

        // Appearance & Language
        item {
            SettingsGroup("Appearance & Language") {
                Text("Theme Mode", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = prefs.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }
                SettingsToggleRow("Dynamic Material You Colors (Android 12+)", prefs.dynamicColors) {
                    viewModel.setDynamicColors(it)
                }
                Text("Application Language", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = prefs.appLanguage == "en",
                        onClick = { viewModel.setAppLanguage("en") },
                        label = { Text("English") }
                    )
                    FilterChip(
                        selected = prefs.appLanguage == "hi",
                        onClick = { viewModel.setAppLanguage("hi") },
                        label = { Text("हिन्दी (Hindi)") }
                    )
                }
            }
        }

        // Scanning & Camera Defaults
        item {
            SettingsGroup("Scanning & Camera") {
                SettingsToggleRow("Auto-Capture When Document Is Steady", prefs.autoCapture) { viewModel.setAutoCapture(it) }
                SettingsToggleRow("Auto-Crop Detected Edges", prefs.autoCrop) { viewModel.setAutoCrop(it) }
                SettingsToggleRow("Auto-Enhance Captured Scans", prefs.autoEnhancement) { viewModel.setAutoEnhancement(it) }
                SettingsToggleRow("Camera Grid Overlay", prefs.showCameraGrid) { viewModel.setShowCameraGrid(it) }
                SettingsToggleRow("Camera Shutter Sound", prefs.shutterSound) { viewModel.setShutterSound(it) }
                SettingsToggleRow("Haptic Vibration Feedback", prefs.vibration) { viewModel.setVibration(it) }

                Text("Default Scan Mode", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ScanMode.entries) { m ->
                        FilterChip(selected = prefs.defaultScanMode == m, onClick = { viewModel.setDefaultScanMode(m) }, label = { Text(m.shortLabel) })
                    }
                }
                Text("Default Image Filter", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(FilterType.entries) { f ->
                        FilterChip(selected = prefs.defaultFilter == f, onClick = { viewModel.setDefaultFilter(f) }, label = { Text(f.label) })
                    }
                }
                Text("Default Flash Preference", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FlashPreference.entries.forEach { fl ->
                        FilterChip(selected = prefs.flashPreference == fl, onClick = { viewModel.setFlashPreference(fl) }, label = { Text(fl.label) })
                    }
                }
            }
        }

        // PDF, Naming & OCR
        item {
            SettingsGroup("PDF, Naming & OCR") {
                Text("Default Paper Size", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(PaperSize.entries) { ps ->
                        FilterChip(selected = prefs.defaultPaperSize == ps, onClick = { viewModel.setDefaultPaperSize(ps) }, label = { Text(ps.name) })
                    }
                }
                Text("Default PDF Quality", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(PdfQuality.entries) { pq ->
                        FilterChip(selected = prefs.defaultPdfQuality == pq, onClick = { viewModel.setDefaultPdfQuality(pq) }, label = { Text(pq.label) })
                    }
                }
                Text("Smart Document Naming", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(NamingPattern.entries) { np ->
                        FilterChip(selected = prefs.namingPattern == np, onClick = { viewModel.setNamingPattern(np) }, label = { Text(np.label) })
                    }
                }
                Text("On-Device OCR Language", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OcrLanguage.entries.forEach { lang ->
                        FilterChip(selected = prefs.ocrLanguage == lang, onClick = { viewModel.setOcrLanguage(lang) }, label = { Text(lang.label) })
                    }
                }
            }
        }

        // Security & Retention
        item {
            SettingsGroup("Security & Retention") {
                SettingsToggleRow("Biometric Vault Unlock", prefs.biometricLockEnabled) { viewModel.setBiometricLock(it) }
                SettingsToggleRow("Block Screenshots in Secure Vault", prefs.preventVaultScreenshots) { viewModel.setPreventVaultScreenshots(it) }
                Text("Auto-Lock Vault After Inactivity", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 5, 15, 30).forEach { mins ->
                        FilterChip(selected = prefs.autoLockMinutes == mins, onClick = { viewModel.setAutoLockMinutes(mins) }, label = { Text("${mins}m") })
                    }
                }
                Text("Trash Retention Period", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(7, 15, 30, 60).forEach { days ->
                        FilterChip(selected = prefs.trashRetentionDays == days, onClick = { viewModel.setTrashRetentionDays(days) }, label = { Text("${days}d") })
                    }
                }
            }
        }

        // Maintenance & Legal
        item {
            SettingsGroup("Maintenance & Information") {
                SettingsNavRow(Icons.Filled.CleaningServices, "Clear Temporary Files", "Remove transient capture & share caches", ApexWarning) {
                    viewModel.clearTempCache()
                }
                SettingsNavRow(Icons.Filled.RestartAlt, "Reset All Preferences", "Restore default scanning & PDF settings", ApexError) {
                    showResetConfirm = true
                }
                SettingsNavRow(Icons.Filled.Policy, "Privacy Policy", "Offline-first commitment & Play Data Safety", ApexSuccess, onOpenPrivacy)
                SettingsNavRow(Icons.Filled.Info, "About ApexScan", "Version 1.0.0 & Open-Source Licenses", ApexBlue, onOpenAbout)
            }
        }
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 6.dp, start = 4.dp)
        )
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageManagementScreen(
    viewModel: ApexScanViewModel,
    onBack: () -> Unit
) {
    val summary by viewModel.storageSummary.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                title = { Text("Storage Management") }
            )
        },
        modifier = Modifier.testTag("storage_management_screen")
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Total ApexScan Footprint", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = StorageManager.formatBytes(summary.totalAppBytes),
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "${summary.documentCount} documents • ${summary.pageCount} scanned pages • ${StorageManager.formatBytes(summary.availableDeviceBytes)} free on device",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider()
                    StorageRow("Scanned Documents & Pages", summary.documentsBytes, summary.totalAppBytes, ApexBlue)
                    StorageRow("Exported PDFs & Files", summary.exportsBytes, summary.totalAppBytes, ApexError)
                    StorageRow("Local Backups", summary.backupsBytes, summary.totalAppBytes, ApexViolet)
                    StorageRow("Saved Signatures", summary.signaturesBytes, summary.totalAppBytes, ApexSuccess)
                    StorageRow("Temporary Cache", summary.tempCacheBytes, summary.totalAppBytes, ApexWarning)
                }
            }

            Button(
                onClick = { viewModel.clearTempCache() },
                modifier = Modifier.fillMaxWidth().testTag("clear_temp_cache_button")
            ) {
                Icon(Icons.Filled.CleaningServices, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Clear Temporary Cache (${StorageManager.formatBytes(summary.tempCacheBytes)})")
            }

            OutlinedButton(
                onClick = { viewModel.reconcileStorage() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Verify & Reconcile Orphaned Files")
            }
        }
    }
}

@Composable
private fun StorageRow(label: String, bytes: Long, total: Long, color: Color) {
    val frac = if (total > 0L) (bytes.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(StorageManager.formatBytes(bytes), style = MaterialTheme.typography.labelSmall, color = color)
        }
        LinearProgressIndicator(
            progress = { frac },
            color = color,
            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(99.dp))
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyPolicyScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                title = { Text("Privacy Policy") }
            )
        }
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StatusChip("100% OFFLINE-FIRST • ZERO TELEMETRY", ApexSuccess)
            Text("ApexScan Privacy Commitment", style = MaterialTheme.typography.headlineSmall)
            Text(
                text = "1. Local-Only Storage: Every scan, PDF, signature, and OCR result is stored strictly in app-private internal storage on your device. ApexScan requires no account creation and performs no automatic cloud uploads.",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = "2. On-Device Computer Vision & OCR: Edge detection, perspective correction, enhancement filters, ML Kit text recognition, and barcode scanning run entirely on your device without sending images to external servers.",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = "3. Least-Privilege Permissions: Camera access is requested solely for scanning. Media imports use the zero-permission Android Photo Picker and Storage Access Framework (SAF).",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = "4. Encryption & Export Boundary: Vault PINs use salted PBKDF2-HMAC-SHA256 hashing and encrypted backups use AES-256-GCM. Note that files you manually export or share outside ApexScan leave app-level encryption protection.",
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutAppScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                title = { Text("About ApexScan") }
            )
        }
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(id = R.drawable.ic_apexscan_logo),
                    contentDescription = "ApexScan Icon",
                    modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp))
                )
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("ApexScan", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Smart Document Scanner • v1.0.0", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Scan. Enhance. Organize.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
            HorizontalDivider()
            Text("Core Architecture", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Built natively in Kotlin & Jetpack Compose with Material 3, CameraX, a custom pure-Kotlin computer vision edge detection & homography perspective engine, Room + FTS4 database, Google ML Kit on-device OCR & Barcode scanning, and Apache 2.0 PDFBox-Android.",
                style = MaterialTheme.typography.bodyMedium
            )
            HorizontalDivider()
            Text("Open-Source Third-Party Licenses", style = MaterialTheme.typography.titleMedium)
            val libs = listOf(
                "Android Jetpack (Compose, CameraX, Room, WorkManager, Biometric, DataStore) — Apache License 2.0",
                "PDFBox-Android (com.tom-roush:pdfbox-android) — Apache License 2.0",
                "Coil Compose — Apache License 2.0",
                "Kotlin Coroutines — Apache License 2.0",
                "Google ML Kit (Text Recognition & Barcode Scanning) — Google ML Kit Terms"
            )
            libs.forEach { line ->
                Text("• $line", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
