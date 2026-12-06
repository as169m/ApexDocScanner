# ApexScan Security & Privacy Architecture

ApexScan is designed as an **offline-first, privacy-respecting** scanner with zero mandatory accounts, zero remote document uploads, and defense-in-depth protections for local files.

## Implemented Safeguards
1. **No Hardcoded Secrets & Zero Cloud Telemetry**: No API keys, credentials, analytics trackers, or external backend servers are bundled or contacted.
2. **Android Keystore Vault Encryption**: `SecurityManager` generates a 256-bit `AES/GCM/NoPadding` key inside `AndroidKeyStore` (`apexscan_vault_aes_key_v1`) for local vault encryption.
3. **Salted PBKDF2 PIN Hashing**: Vault PINs are never stored in plaintext. They are salted with 16 bytes from `SecureRandom`, derived via `PBKDF2WithHmacSHA256` (100,000 iterations, 256-bit output), and compared in constant time using `MessageDigest.isEqual`.
4. **Biometric Authentication & Screen Privacy**: Supports Android `BiometricPrompt` alongside PIN fallback, and sets `WindowManager.LayoutParams.FLAG_SECURE` when viewing the Secure Vault so screenshots and recent-apps previews are blocked.
5. **Password-Encrypted Backups & Zip-Slip Protection**: Backups can be encrypted with `AES-256-GCM` + `PBKDF2WithHmacSHA256` (65,536 iterations) under a custom `APXENC01` header. During restore, every archive entry is canonicalized and confined inside the temporary staging directory via `SecurityManager.resolveSafeChild` (preventing Zip-Slip path traversal) and bounded by a 250 MB decompression cap (preventing zip bombs).
6. **Least-Privilege Permissions & Scoped Storage**: Requests only `CAMERA` (runtime), `VIBRATE`, and `POST_NOTIFICATIONS` (runtime on Android 13+). Gallery import uses the zero-permission Android Photo Picker (`PickMultipleVisualMedia`); file sharing uses scoped `FileProvider` URIs with `FLAG_GRANT_READ_URI_PERMISSION`.
7. **Safe QR/Barcode Scanning**: Scanned URLs and QR payloads are displayed for explicit user inspection and copy—never auto-opened in a browser or WebView.
8. **Clear Disclaimers**: Exported files leave app-private encryption; handwritten signatures are visual ink overlays (not cryptographic X.509 digital certificates); DOCX/CSV exports are OCR-based text reconstructions.
