# ApexScan – Smart Document Scanner

**Scan. Enhance. Organize.**

ApexScan is a privacy-first, 100% offline-capable native Android document scanner built with Kotlin, Jetpack Compose, Material 3, CameraX, Room + FTS4, ML Kit On-Device OCR & Barcode Scanning, and Apache PDFBox-Android.

## Key Features
- **Live CameraX Document Scanner**: Real-time edge detection, animated polygon overlay (Green/Yellow/Red + icon + guidance text), Laplacian-variance blur/glare/exposure checks, stability countdown auto-capture with haptics and duplicate prevention, flash/torch, grid, zoom, tap-to-focus, and batch scanning.
- **Specialized Scan Modes**: Standard Document, ID Card (Front & Back onto A4), Receipt, Book (2-page spread split + gutter shadow lift), Whiteboard, Photo, and QR/Barcode Scanner (safe URL inspection, never auto-opened).
- **Manual Crop & 8-DOF Perspective Correction**: Draggable 4-corner polygon editor with magnifying loupe, convex/self-intersection guard, aspect ratio presets, auto-detect, rotate, and undo/redo backed by DLT homography warp (`PerspectiveCorrector`).
- **Non-Destructive Enhancement Editor**: 12 document filters with live thumbnail previews, 11 manual sliders, geometric transforms, undo/redo, annotations/stamps/handwritten signatures, patch-based object cleanup inpainting, and permanent blur/redaction burn-in.
- **On-Device OCR & Full-Text Search**: Google ML Kit Latin + Devanagari (Hindi) offline OCR, structured field extraction (dates, totals, GSTIN, PAN, emails, phones, invoice numbers), searchable PDF text layers, and Room FTS4 instant search.
- **PDF Toolkit & Multi-Format Export**: Generate configurable PDFs (paper size, DPI, margins, headers/footers, page numbers, diagonal watermark, 128-bit password encryption + permissions), Merge, Split, Extract, Delete, Rotate, Compress, Images-to-PDF, PDF-to-Images, Protect, Unlock, Metadata Inspector, In-App PDF Viewer, Android PrintManager integration, and export to PDF, Searchable PDF, JPEG, PNG, TXT, ZIP, OCR-reconstructed DOCX, and CSV.
- **Secure Vault & Encrypted Backup**: Android Keystore AES-256-GCM encryption, PBKDF2-HMAC-SHA256 PIN lock, `BiometricPrompt`, `FLAG_SECURE` screenshot blocking, password-encrypted `.apxbak` backup/restore with Zip-Slip path confinement, and WorkManager scheduled maintenance.
- **Bilingual Localization**: Full English and Hindi (`values-hi`) UI strings.

## Tech Stack
- **Language / UI**: Kotlin, Jetpack Compose, Material 3, Navigation Compose, Window Size Classes
- **Camera & Vision**: CameraX (`camera-core`, `camera2`, `lifecycle`, `view`), Pure-Kotlin CV Edge/Homography/Enhancement Pipeline
- **On-Device ML**: ML Kit Text Recognition (Latin & Devanagari), ML Kit Barcode Scanning
- **PDF & Docs**: PDFBox-Android (`2.0.27.0`), Android `PdfRenderer`, Android `PrintManager`
- **Persistence & Background**: Room (10 normalized entities + FTS4), DataStore Preferences, WorkManager
- **Security**: Android Keystore, `BiometricPrompt`, PBKDF2WithHmacSHA256, AES-256-GCM, Scoped `FileProvider`

## Building & Testing
```bash
gradle :app:assembleDebug
gradle :app:testDebugUnitTest
```
