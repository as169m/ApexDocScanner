package com.example.apexscan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.apexscan.core.database.ApexDatabase
import com.example.apexscan.core.security.SecurityManager
import com.example.apexscan.core.storage.StorageManager
import com.example.apexscan.data.repository.DocumentRepository
import com.example.apexscan.domain.model.DocumentCategory
import com.example.apexscan.domain.model.FilterType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RepositoryAndDatabaseTest {

    private lateinit var context: Context
    private lateinit var db: ApexDatabase
    private lateinit var storage: StorageManager
    private lateinit var security: SecurityManager
    private lateinit var repository: DocumentRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ApexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        storage = StorageManager(context)
        security = SecurityManager(context)
        repository = DocumentRepository(db, storage, security)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `document lifecycle CRUD reorder trash restore and permanent delete`() = runTest {
        val folderId = repository.createFolder("Taxes 2026")
        val docId = repository.createDocument("Tax Form 16", folderId = folderId, category = DocumentCategory.INVOICES)
        val bmp1 = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val bmp2 = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY) }

        val p1 = repository.addPageToDocument(docId, bmp1, bmp1, filterType = FilterType.DOCUMENT_CLEAN)
        val p2 = repository.addPageToDocument(docId, bmp2, bmp2, filterType = FilterType.MAGIC_COLOR)
        bmp1.recycle(); bmp2.recycle()

        val loaded = repository.getDocumentById(docId)
        assertNotNull(loaded)
        assertEquals(2, loaded!!.pageCount)
        assertEquals(folderId, loaded.folderId)

        // Duplicate checksum check
        assertTrue(repository.isDuplicateImage(p1.checksum))
        assertFalse(repository.isDuplicateImage("nonexistent_hash"))

        // Reorder pages
        repository.reorderPages(docId, listOf(p2.id, p1.id))
        val reordered = repository.getPages(docId)
        assertEquals(p2.id, reordered[0].id)
        assertEquals(1, reordered[0].pageNumber)
        assertEquals(p1.id, reordered[1].id)
        assertEquals(2, reordered[1].pageNumber)

        // Favorites and vault lock (locked docs are hidden from public Favorites list)
        repository.setFavorite(docId, true)
        assertEquals(1, repository.observeFavorites().first().size)
        repository.setLocked(docId, true)
        assertEquals(0, repository.observeFavorites().first().size)
        assertEquals(1, repository.observeLockedDocuments().first().size)

        // Soft delete -> Trash -> Restore -> Unlock -> Permanent delete
        repository.softDeleteDocument(docId)
        assertTrue(repository.observeActiveDocuments().first().none { it.id == docId })
        assertEquals(1, repository.observeTrashedDocuments().first().size)

        repository.restoreDocument(docId)
        assertEquals(1, repository.observeLockedDocuments().first().size)
        repository.setLocked(docId, false)
        assertTrue(repository.observeActiveDocuments().first().any { it.id == docId })

        repository.deleteDocumentPermanently(docId)
        assertNull(repository.getDocumentById(docId))
    }

    @Test
    fun `OCR text indexing enables FTS4 full-text search across documents`() = runTest {
        val docId = repository.createDocument("Lease Agreement")
        val bmp = Bitmap.createBitmap(100, 140, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val page = repository.addPageToDocument(docId, bmp, bmp)
        bmp.recycle()

        repository.saveOcrResult(
            pageId = page.id,
            text = "Residential Rental Lease Agreement signed in Bengaluru for monthly rent INR 35000",
            language = "en"
        )

        val ftsHits = repository.searchDocumentsFts("Bengaluru")
        assertTrue("Expected FTS4 hit for OCR keyword", ftsHits.any { it.id == docId })
    }

    @Test
    fun `encrypted backup and restore preserves documents pages and OCR text`() = runTest {
        val docId = repository.createDocument("Warranty Card", category = DocumentCategory.RECEIPTS)
        val bmp = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(240, 240, 240)) }
        val page = repository.addPageToDocument(docId, bmp, bmp)
        bmp.recycle()
        repository.saveOcrResult(page.id, "Serial Number SN-998877 Warranty 24 Months", "en")

        val backupFile = repository.createBackup(password = "VaultBackup99")
        assertTrue(backupFile.exists())
        assertTrue(security.isEncryptedBackup(backupFile.readBytes()))

        // Delete original and restore
        repository.deleteDocumentPermanently(docId)
        assertTrue(repository.observeActiveDocuments().first().isEmpty())

        val restoredCount = repository.restoreBackup(backupFile, password = "VaultBackup99")
        assertEquals(1, restoredCount)

        val active = repository.observeActiveDocuments().first()
        assertEquals(1, active.size)
        assertEquals("Warranty Card", active.first().name)
        val restoredOcr = repository.getOcrForDocument(active.first().id)
        assertTrue(restoredOcr.any { it.recognizedText.contains("SN-998877") })
    }

    @Test
    fun `restoreBackup rejects malicious Zip-Slip archive`() = runTest {
        val evilZip = File(storage.tempDir, "evil_backup.zip")
        ZipOutputStream(FileOutputStream(evilZip)).use { zos ->
            zos.putNextEntry(ZipEntry("../../evil_escape.txt"))
            zos.write("malicious".toByteArray())
            zos.closeEntry()
        }
        try {
            repository.restoreBackup(evilZip)
            fail("Expected SecurityException on Zip-Slip archive")
        } catch (_: SecurityException) {
            // Safely blocked
        }
    }
}
