# ApexScan Database Schema

ApexScan stores all document metadata, page states, OCR indexes, annotations, signatures, and export logs locally in a normalized SQLite database managed by **Room** (`ApexDatabase`, version 1).

## Entity Relationship Overview

| Table | Purpose | Key Foreign Keys & Indexes |
| --- | --- | --- |
| `folders` | Hierarchical folders with custom accent colors | `parent_id -> folders(id) ON DELETE SET NULL`, indexed `parent_id` |
| `documents` | Scanned document records with stats, vault lock, favorites, soft-delete trash | `folder_id -> folders(id) ON DELETE SET NULL`, indexed `folder_id`, `updated_at`, `deleted_at`, `is_locked`, `is_favorite` |
| `document_pages` | Non-destructive page storage (`original_image_path`, `processed_image_path`, `thumbnail_path`, JSON crop quad & enhancement params, SHA-256 `checksum`) | `document_id -> documents(id) ON DELETE CASCADE`, indexed `document_id`, `page_number`, `checksum` |
| `ocr_results` | Per-page recognized text, language code, and normalized JSON line bounding boxes | `page_id -> document_pages(id) ON DELETE CASCADE`, unique index on `page_id` |
| `ocr_results_fts` | Room `@Fts4(contentEntity = OcrResultEntity::class)` virtual table for instant full-text search across OCR content | Synced automatically with `ocr_results` |
| `tags` | User-defined document labels with custom colors | Unique index on `name` |
| `document_tags` | Many-to-many join table linking `documents` and `tags` | Composite PK `(document_id, tag_id)`, cascade delete on both FKs |
| `signatures` | Reusable transparent PNG handwritten signature assets | `id` PK |
| `annotations` | Per-page overlay annotations (pen, highlighter, text, stamp, signature, redact, blur) stored as normalized JSON geometry | `page_id -> document_pages(id) ON DELETE CASCADE`, indexed `page_id` |
| `export_history` | Audit trail of exported PDFs, images, DOCX, CSV, TXT, and ZIP files | `document_id -> documents(id) ON DELETE SET NULL`, indexed `document_id`, `exported_at` |
| `scan_sessions` | Draft session recovery records for multi-page batch capture resilience | `document_id -> documents(id) ON DELETE SET NULL` |

## Preferences Storage
22 user preferences (theme mode, scan mode, default filter, auto-capture sensitivity, paper size, PDF DPI, vault lock/biometric toggles, trash retention days, auto-backup schedule, language, onboarding state) are persisted in Jetpack **DataStore Preferences** (`apexscan_preferences`).
