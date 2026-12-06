package com.example.apexscan.core.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.apexscan.domain.model.FilterType
import com.example.apexscan.domain.model.FlashPreference
import com.example.apexscan.domain.model.NamingPattern
import com.example.apexscan.domain.model.OcrLanguage
import com.example.apexscan.domain.model.PaperSize
import com.example.apexscan.domain.model.PdfQuality
import com.example.apexscan.domain.model.ScanMode
import com.example.apexscan.domain.model.SortOrder
import com.example.apexscan.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.apexPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "apexscan_preferences"
)

data class UserPreferences(
    val onboardingCompleted: Boolean = false,
    val defaultScanMode: ScanMode = ScanMode.STANDARD,
    val autoCapture: Boolean = true,
    val autoCrop: Boolean = true,
    val autoEnhancement: Boolean = true,
    val defaultFilter: FilterType = FilterType.AUTO_ENHANCE,
    val defaultPaperSize: PaperSize = PaperSize.A4,
    val defaultPdfQuality: PdfQuality = PdfQuality.STANDARD,
    val namingPattern: NamingPattern = NamingPattern.SCAN_TIMESTAMP,
    val ocrLanguage: OcrLanguage = OcrLanguage.LATIN,
    val shutterSound: Boolean = true,
    val vibration: Boolean = true,
    val flashPreference: FlashPreference = FlashPreference.AUTO,
    val showCameraGrid: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColors: Boolean = false,
    val appLanguage: String = "en",
    val biometricLockEnabled: Boolean = false,
    val pinLockEnabled: Boolean = false,
    val autoLockMinutes: Int = 5,
    val preventVaultScreenshots: Boolean = true,
    val trashRetentionDays: Int = 30,
    val isGridView: Boolean = true,
    val sortOrder: SortOrder = SortOrder.DATE_DESC,
    val scheduledBackupEnabled: Boolean = false
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val DEFAULT_SCAN_MODE = stringPreferencesKey("default_scan_mode")
        val AUTO_CAPTURE = booleanPreferencesKey("auto_capture")
        val AUTO_CROP = booleanPreferencesKey("auto_crop")
        val AUTO_ENHANCEMENT = booleanPreferencesKey("auto_enhancement")
        val DEFAULT_FILTER = stringPreferencesKey("default_filter")
        val DEFAULT_PAPER_SIZE = stringPreferencesKey("default_paper_size")
        val DEFAULT_PDF_QUALITY = stringPreferencesKey("default_pdf_quality")
        val NAMING_PATTERN = stringPreferencesKey("naming_pattern")
        val OCR_LANGUAGE = stringPreferencesKey("ocr_language")
        val SHUTTER_SOUND = booleanPreferencesKey("shutter_sound")
        val VIBRATION = booleanPreferencesKey("vibration")
        val FLASH_PREFERENCE = stringPreferencesKey("flash_preference")
        val SHOW_CAMERA_GRID = booleanPreferencesKey("show_camera_grid")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLORS = booleanPreferencesKey("dynamic_colors")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock")
        val PIN_LOCK = booleanPreferencesKey("pin_lock")
        val AUTO_LOCK_MINUTES = intPreferencesKey("auto_lock_minutes")
        val PREVENT_VAULT_SCREENSHOTS = booleanPreferencesKey("prevent_vault_screenshots")
        val TRASH_RETENTION_DAYS = intPreferencesKey("trash_retention_days")
        val IS_GRID_VIEW = booleanPreferencesKey("is_grid_view")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val SCHEDULED_BACKUP = booleanPreferencesKey("scheduled_backup")
    }

    val preferencesFlow: Flow<UserPreferences> = context.apexPrefsDataStore.data.map { p ->
        UserPreferences(
            onboardingCompleted = p[Keys.ONBOARDING_COMPLETED] ?: false,
            defaultScanMode = enumOrDefault(p[Keys.DEFAULT_SCAN_MODE], ScanMode.STANDARD),
            autoCapture = p[Keys.AUTO_CAPTURE] ?: true,
            autoCrop = p[Keys.AUTO_CROP] ?: true,
            autoEnhancement = p[Keys.AUTO_ENHANCEMENT] ?: true,
            defaultFilter = enumOrDefault(p[Keys.DEFAULT_FILTER], FilterType.AUTO_ENHANCE),
            defaultPaperSize = enumOrDefault(p[Keys.DEFAULT_PAPER_SIZE], PaperSize.A4),
            defaultPdfQuality = enumOrDefault(p[Keys.DEFAULT_PDF_QUALITY], PdfQuality.STANDARD),
            namingPattern = enumOrDefault(p[Keys.NAMING_PATTERN], NamingPattern.SCAN_TIMESTAMP),
            ocrLanguage = enumOrDefault(p[Keys.OCR_LANGUAGE], OcrLanguage.LATIN),
            shutterSound = p[Keys.SHUTTER_SOUND] ?: true,
            vibration = p[Keys.VIBRATION] ?: true,
            flashPreference = enumOrDefault(p[Keys.FLASH_PREFERENCE], FlashPreference.AUTO),
            showCameraGrid = p[Keys.SHOW_CAMERA_GRID] ?: true,
            themeMode = enumOrDefault(p[Keys.THEME_MODE], ThemeMode.SYSTEM),
            dynamicColors = p[Keys.DYNAMIC_COLORS] ?: false,
            appLanguage = p[Keys.APP_LANGUAGE] ?: "en",
            biometricLockEnabled = p[Keys.BIOMETRIC_LOCK] ?: false,
            pinLockEnabled = p[Keys.PIN_LOCK] ?: false,
            autoLockMinutes = p[Keys.AUTO_LOCK_MINUTES] ?: 5,
            preventVaultScreenshots = p[Keys.PREVENT_VAULT_SCREENSHOTS] ?: true,
            trashRetentionDays = p[Keys.TRASH_RETENTION_DAYS] ?: 30,
            isGridView = p[Keys.IS_GRID_VIEW] ?: true,
            sortOrder = enumOrDefault(p[Keys.SORT_ORDER], SortOrder.DATE_DESC),
            scheduledBackupEnabled = p[Keys.SCHEDULED_BACKUP] ?: false
        )
    }

    suspend fun setOnboardingCompleted(completed: Boolean) = edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    suspend fun setDefaultScanMode(mode: ScanMode) = edit { it[Keys.DEFAULT_SCAN_MODE] = mode.name }
    suspend fun setAutoCapture(enabled: Boolean) = edit { it[Keys.AUTO_CAPTURE] = enabled }
    suspend fun setAutoCrop(enabled: Boolean) = edit { it[Keys.AUTO_CROP] = enabled }
    suspend fun setAutoEnhancement(enabled: Boolean) = edit { it[Keys.AUTO_ENHANCEMENT] = enabled }
    suspend fun setDefaultFilter(filter: FilterType) = edit { it[Keys.DEFAULT_FILTER] = filter.name }
    suspend fun setDefaultPaperSize(size: PaperSize) = edit { it[Keys.DEFAULT_PAPER_SIZE] = size.name }
    suspend fun setDefaultPdfQuality(quality: PdfQuality) = edit { it[Keys.DEFAULT_PDF_QUALITY] = quality.name }
    suspend fun setNamingPattern(pattern: NamingPattern) = edit { it[Keys.NAMING_PATTERN] = pattern.name }
    suspend fun setOcrLanguage(lang: OcrLanguage) = edit { it[Keys.OCR_LANGUAGE] = lang.name }
    suspend fun setShutterSound(enabled: Boolean) = edit { it[Keys.SHUTTER_SOUND] = enabled }
    suspend fun setVibration(enabled: Boolean) = edit { it[Keys.VIBRATION] = enabled }
    suspend fun setFlashPreference(pref: FlashPreference) = edit { it[Keys.FLASH_PREFERENCE] = pref.name }
    suspend fun setShowCameraGrid(show: Boolean) = edit { it[Keys.SHOW_CAMERA_GRID] = show }
    suspend fun setThemeMode(mode: ThemeMode) = edit { it[Keys.THEME_MODE] = mode.name }
    suspend fun setDynamicColors(enabled: Boolean) = edit { it[Keys.DYNAMIC_COLORS] = enabled }
    suspend fun setAppLanguage(lang: String) = edit { it[Keys.APP_LANGUAGE] = lang }
    suspend fun setBiometricLock(enabled: Boolean) = edit { it[Keys.BIOMETRIC_LOCK] = enabled }
    suspend fun setPinLockEnabled(enabled: Boolean) = edit { it[Keys.PIN_LOCK] = enabled }
    suspend fun setAutoLockMinutes(minutes: Int) = edit { it[Keys.AUTO_LOCK_MINUTES] = minutes }
    suspend fun setPreventVaultScreenshots(enabled: Boolean) = edit { it[Keys.PREVENT_VAULT_SCREENSHOTS] = enabled }
    suspend fun setTrashRetentionDays(days: Int) = edit { it[Keys.TRASH_RETENTION_DAYS] = days }
    suspend fun setGridView(isGrid: Boolean) = edit { it[Keys.IS_GRID_VIEW] = isGrid }
    suspend fun setSortOrder(order: SortOrder) = edit { it[Keys.SORT_ORDER] = order.name }
    suspend fun setScheduledBackup(enabled: Boolean) = edit { it[Keys.SCHEDULED_BACKUP] = enabled }

    suspend fun resetAllPreferences() {
        context.apexPrefsDataStore.edit { prefs ->
            val onboarded = prefs[Keys.ONBOARDING_COMPLETED] ?: true
            prefs.clear()
            prefs[Keys.ONBOARDING_COMPLETED] = onboarded
        }
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.apexPrefsDataStore.edit(block)
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T {
        if (raw == null) return default
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(default)
    }
}
