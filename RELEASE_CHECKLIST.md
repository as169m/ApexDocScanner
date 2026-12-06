# ApexScan Release Checklist

## Build & Quality
- [x] Unique `applicationId` configured (`com.aistudio.apexscan.k7m2vx`) with `namespace` preserved
- [x] Custom adaptive launcher icon generated for all mipmap densities + `anydpi-v26`
- [x] Local `.ttf` fonts bundled in `res/font/` (`Plus Jakarta Sans`, `Inter`, `JetBrains Mono`)
- [x] Unused template dependencies commented out to keep APK size lean
- [x] ProGuard / R8 keep rules configured for Room, ML Kit, PDFBox-Android, and CameraX
- [x] Debug APK builds cleanly (`compile_applet`)
- [x] All unit and Robolectric test suites pass (`gradle :app:testDebugUnitTest`)

## Google Play Policy & Privacy
- [x] Zero broad storage permissions (`READ_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`)
- [x] Android Photo Picker (`PickMultipleVisualMedia`) used for gallery imports
- [x] Scoped `FileProvider` used for sharing and printing
- [x] Runtime `CAMERA` and `POST_NOTIFICATIONS` permission rationale + denied fallback states
- [x] `app_name` ("ApexScan") ≤ 30 chars, no promotional buzzwords, synced with `metadata.json`
- [x] In-app Privacy Policy screen accurately describes 100% offline processing
- [x] QR scanner displays URLs safely without auto-opening
- [x] Vault screen enables `FLAG_SECURE` to protect sensitive scans

## Accessibility & Responsiveness
- [x] `enableEdgeToEdge()` and `WindowInsets` applied across scaffolds
- [x] Minimum 48dp touch targets and semantic `contentDescription` on interactive controls
- [x] Color + icon + text guidance indicators (never color-only)
- [x] Adaptive bottom `NavigationBar` (compact) and `NavigationRail` (medium/expanded)
- [x] English and Hindi (`values-hi`) localizations provided
