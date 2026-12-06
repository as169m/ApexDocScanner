# ApexScan Architecture

ApexScan follows **Clean Architecture + MVVM** with Unidirectional Data Flow (`StateFlow` + `collectAsStateWithLifecycle`) and constructor-based dependency injection via `AppContainer` in `ApexScanApplication`.

## Layered Package Structure (`com.example.apexscan`)

1. **`domain/model/`**
   - `ApexModels.kt`: Pure immutable models (`ScanMode`, `FilterType`, `EnhancementParams`, `NormalizedQuad`, `Point2D`, `QualityMetrics`, `DocumentDetectionResult`, `PdfExportConfig`, `ExportFormat`, `ExtractedDocumentFields`, `UserPreferences`, `StorageSummary`).
2. **`core/`**
   - `database/`: `ApexEntities.kt` (10 normalized tables + `OcrResultFtsEntity`), `ApexDaos.kt`, `ApexDatabase.kt`.
   - `storage/`: `StorageManager.kt` (app-private scoped file storage, EXIF-safe downsampling, orphan reconciliation), `UserPreferencesRepository.kt` (DataStore Preferences with 22 typed settings).
   - `security/`: `SecurityManager.kt` (Android Keystore AES-256-GCM, salted PBKDF2 PIN hashing, password-encrypted backup cipher, SHA-256 checksums, Zip-Slip `resolveSafeChild`).
   - `documentdetection/`: `DocumentDetectorEngine.kt` (5×5 Gaussian, Laplacian variance, Sobel + NMS + adaptive Canny, 3×3 dilation, BFS connected components, convex hull, RDP quad fitting, multi-factor scoring) + `LiveScanStabilityTracker` (EMA smoothing, cooldown, scene-change duplicate guard).
   - `camera/`: `CameraFrameAnalyzer.kt` (CameraX `ImageAnalysis.Analyzer` with frame throttling and QR/Barcode ML Kit dispatch).
   - `imageprocessing/`: `PerspectiveCorrector.kt` (8-DOF DLT homography solver, bilinear warp, ID Card A4 layout, Book 2-page split), `ImageEnhancementEngine.kt` (12 filters, integral-image local illumination normalization, 11 manual sliders, signature background removal, patch inpainting, permanent redaction/blur).
   - `ocr/`: `OcrEngine.kt` (ML Kit Latin & Devanagari on-device OCR + structured field extraction + smart title suggestion).
   - `pdf/`: `PdfEngine.kt` (PDFBox-Android generation, invisible OCR text layer, 128-bit encryption, Merge/Split/Extract/Delete/Rotate/Compress/Protect/Unlock/Watermark/PageNumbers/Metadata, `PdfRenderer` preview), `DocumentExportEngine.kt` (PDF, Searchable PDF, JPEG, PNG, TXT, ZIP, OOXML DOCX, CSV).
   - `designsystem/`: `ApexComponents.kt` + `com.example.ui.theme` (`Color.kt`, `Type.kt`, `Theme.kt`).
3. **`data/repository/`**
   - `DocumentRepository.kt`: Single source of truth coordinating Room DAOs, `StorageManager`, `SecurityManager`, FTS4 search, trash lifecycle, and encrypted ZIP backup/restore.
4. **`feature/`**
   - `home/`: `ApexScanViewModel.kt`, `HomeDashboardScreen.kt`
   - `onboarding/`: `SplashAndOnboardingScreens.kt`
   - `scanner/`: `LiveScannerScreen.kt`
   - `crop/`: `CropEditorScreen.kt`
   - `editor/`: `EnhancementEditorScreen.kt`
   - `documents/`: `DocumentsAndDetailScreens.kt`, `OcrAndSignatureScreens.kt`
   - `pdftools/`: `PdfToolsAndExportScreens.kt`
   - `settings/`: `VaultBackupSettingsScreens.kt`
   - `navigation/`: `ApexScanApp.kt` (Adaptive bottom `NavigationBar` on compact screens, `NavigationRail` on expanded screens, full Navigation Compose routing).
5. **`ApexScanApplication.kt`**
   - Initializes `PDFBoxResourceLoader`, constructs `AppContainer`, and schedules periodic `MaintenanceBackupWorker` via WorkManager.
