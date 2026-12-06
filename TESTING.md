# ApexScan Testing Strategy

ApexScan uses **JUnit 4 + Robolectric (`@Config(sdk = [36])`) + Kotlin Coroutines Test** to validate computer vision, image processing, cryptography, OCR parsing, PDF generation/manipulation, Room FTS4 persistence, and encrypted backup/restore locally on the JVM.

## Test Suites
- **`ExampleRobolectricTest.kt`**: Verifies Android resource packaging (`app_name == "ApexScan"`).
- **`DocumentDetectionAndImageProcessingTest.kt`**:
  - High-contrast rectangular & perspective-skewed polygon detection
  - Underexposure, overexposure/glare, and Laplacian variance sharpness scoring
  - `LiveScanStabilityTracker` countdown auto-capture and duplicate scene-change guard
  - `PerspectiveCorrector` DLT homography warp, 90° rotation, ID Card A4 layout, Book 2-page split + gutter lightening
  - All 12 `ImageEnhancementEngine` filters, filter thumbnail generator, 11 manual sliders, transparent signature extraction, patch inpainting, and permanent redaction/blur
- **`SecurityOcrAndPdfEngineTest.kt`**:
  - PBKDF2 PIN validation, verification, rejection, and clearing
  - Vault Android Keystore / AES-256-GCM round-trip and password-encrypted backup wrong-password rejection
  - `SecurityManager.resolveSafeChild` Zip-Slip traversal blocking
  - `OcrEngine.extractStructuredFields` (dates, invoice numbers, GSTIN, PAN, emails, phones, amounts) & title suggestion
  - `PdfEngine` multi-page searchable PDF creation, metadata, watermark, page numbers, 128-bit password encryption/unlock, merge, split, extract, delete, and rotate
  - `DocumentExportEngine` PDF, Searchable PDF, TXT, CSV, OOXML DOCX, and ZIP validation
- **`RepositoryAndDatabaseTest.kt`**:
  - In-memory Room CRUD, folder assignment, page reordering, duplicate SHA-256 checksum detection, favorites, vault lock, trash soft-delete/restore/permanent delete
  - Room FTS4 full-text search over OCR text
  - End-to-end password-encrypted `.apxbak` backup creation and restore (including OCR text)
  - Malicious Zip-Slip backup rejection

## Running Tests
```bash
gradle :app:testDebugUnitTest
```
