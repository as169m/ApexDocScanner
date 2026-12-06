package com.example.apexscan

import android.app.Application
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.apexscan.core.database.ApexDatabase
import com.example.apexscan.core.documentdetection.DocumentDetectorEngine
import com.example.apexscan.core.ocr.OcrEngine
import com.example.apexscan.core.pdf.DocumentExportEngine
import com.example.apexscan.core.pdf.PdfEngine
import com.example.apexscan.core.security.SecurityManager
import com.example.apexscan.core.storage.StorageManager
import com.example.apexscan.core.storage.UserPreferencesRepository
import com.example.apexscan.data.repository.DocumentRepository
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val database: ApexDatabase by lazy { ApexDatabase.build(appContext) }
    val storageManager: StorageManager by lazy { StorageManager(appContext) }
    val securityManager: SecurityManager by lazy { SecurityManager(appContext) }
    val preferencesRepository: UserPreferencesRepository by lazy { UserPreferencesRepository(appContext) }
    val documentRepository: DocumentRepository by lazy {
        DocumentRepository(database, storageManager, securityManager)
    }
    val documentDetector: DocumentDetectorEngine by lazy { DocumentDetectorEngine() }
    val ocrEngine: OcrEngine by lazy { OcrEngine() }
    val pdfEngine: PdfEngine by lazy { PdfEngine(storageManager) }
    val exportEngine: DocumentExportEngine by lazy {
        DocumentExportEngine(storageManager, securityManager, pdfEngine)
    }
}

class ApexScanApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        runCatching { PDFBoxResourceLoader.init(applicationContext) }
        container = AppContainer(this)
    }
}

class MaintenanceBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return runCatching {
            val app = applicationContext as? ApexScanApplication ?: return Result.success()
            val prefs = app.container.preferencesRepository.preferencesFlow.first()
            app.container.documentRepository.purgeExpiredTrash(prefs.trashRetentionDays)
            app.container.documentRepository.reconcileStorage()
            if (prefs.scheduledBackupEnabled) {
                app.container.documentRepository.createBackup(password = null)
            }
            Result.success()
        }.getOrElse { Result.retry() }
    }

    companion object {
        private const val WORK_NAME = "apexscan_daily_maintenance"

        fun schedule(context: Context, enabled: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (enabled) {
                val request = PeriodicWorkRequestBuilder<MaintenanceBackupWorker>(24, TimeUnit.HOURS).build()
                wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
            } else {
                wm.cancelUniqueWork(WORK_NAME)
            }
        }
    }
}
