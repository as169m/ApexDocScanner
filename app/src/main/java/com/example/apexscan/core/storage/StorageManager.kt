package com.example.apexscan.core.storage

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.StatFs
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.example.apexscan.domain.model.StorageSummary
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

class StorageManager(private val context: Context) {

    val documentsDir: File get() = File(context.filesDir, "documents").apply { mkdirs() }
    val exportsDir: File get() = File(context.filesDir, "exports").apply { mkdirs() }
    val backupsDir: File get() = File(context.filesDir, "backups").apply { mkdirs() }
    val signaturesDir: File get() = File(context.filesDir, "signatures").apply { mkdirs() }
    val tempDir: File get() = File(context.cacheDir, "temp").apply { mkdirs() }
    val shareCacheDir: File get() = File(context.cacheDir, "share").apply { mkdirs() }

    fun documentFolder(documentId: Long): File =
        File(documentsDir, "doc_$documentId").apply { mkdirs() }

    fun saveBitmapJpeg(bitmap: Bitmap, dest: File, quality: Int = 92): Long {
        dest.parentFile?.mkdirs()
        FileOutputStream(dest).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(30, 100), out)
        }
        return dest.length()
    }

    fun saveBitmapPng(bitmap: Bitmap, dest: File): Long {
        dest.parentFile?.mkdirs()
        FileOutputStream(dest).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return dest.length()
    }

    fun createThumbnail(source: Bitmap, dest: File, maxDimension: Int = 420): Long {
        val scale = min(1f, maxDimension.toFloat() / max(source.width, source.height).coerceAtLeast(1))
        val targetW = (source.width * scale).toInt().coerceAtLeast(1)
        val targetH = (source.height * scale).toInt().coerceAtLeast(1)
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(source, targetW, targetH, true)
        } else {
            source
        }
        val size = saveBitmapJpeg(scaled, dest, quality = 80)
        if (scaled !== source) scaled.recycle()
        return size
    }

    fun decodeSampledBitmap(path: String, maxDimension: Int = 2048): Bitmap? {
        val file = File(path)
        if (!file.exists() || file.length() == 0L) return null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null

        var inSampleSize = 1
        while (opts.outWidth / inSampleSize > maxDimension || opts.outHeight / inSampleSize > maxDimension) {
            inSampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = BitmapFactory.decodeFile(path, decodeOpts) ?: return null
        return applyExifOrientation(path, raw)
    }

    fun decodeBitmapFromUri(uri: Uri, maxDimension: Int = 2048): Bitmap? {
        val tempFile = File(tempDir, "import_${System.currentTimeMillis()}.img")
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(16_384)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_IMPORT_IMAGE_BYTES) {
                            throw IllegalArgumentException("Image file exceeds 50 MB safety limit")
                        }
                        output.write(buffer, 0, read)
                    }
                }
            } ?: return null
            decodeSampledBitmap(tempFile.absolutePath, maxDimension)
        } finally {
            tempFile.delete()
        }
    }

    fun copyUriToFile(uri: Uri, dest: File, maxBytes: Long = MAX_IMPORT_PDF_BYTES): Long {
        dest.parentFile?.mkdirs()
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { output ->
                val buffer = ByteArray(16_384)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) {
                        dest.delete()
                        throw IllegalArgumentException("File exceeds safety size limit (${maxBytes / (1024 * 1024)} MB)")
                    }
                    output.write(buffer, 0, read)
                }
                return total
            }
        } ?: throw IllegalArgumentException("Unable to open selected file")
    }

    private fun applyExifOrientation(path: String, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            ExifInterface(path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    fun getFileProviderUri(file: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun shareFile(file: File, mimeType: String, chooserTitle: String = "Share via ApexScan") {
        val uri = getFileProviderUri(file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun shareText(text: String, title: String = "Share Extracted Text") {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(intent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun saveToDownloads(sourceFile: File, displayName: String, mimeType: String): Uri? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/ApexScan")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceFile).use { input -> input.copyTo(out) }
            }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        } else {
            val dest = File(exportsDir, displayName)
            if (sourceFile.canonicalPath != dest.canonicalPath) {
                sourceFile.copyTo(dest, overwrite = true)
            }
            return getFileProviderUri(dest)
        }
    }

    fun printPdfFile(activityContext: Context, pdfFile: File, jobName: String) {
        val printManager = activityContext.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(pdfFile.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                try {
                    FileInputStream(pdfFile).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        printManager.print(jobName, adapter, PrintAttributes.Builder().build())
    }

    fun calculateStorageSummary(documentCount: Int, pageCount: Int): StorageSummary {
        val avail = runCatching {
            val stat = StatFs(context.filesDir.absolutePath)
            stat.availableBytes
        }.getOrDefault(0L)

        return StorageSummary(
            documentsBytes = directorySize(documentsDir),
            exportsBytes = directorySize(exportsDir),
            backupsBytes = directorySize(backupsDir),
            signaturesBytes = directorySize(signaturesDir),
            tempCacheBytes = directorySize(tempDir) + directorySize(shareCacheDir),
            availableDeviceBytes = avail,
            documentCount = documentCount,
            pageCount = pageCount
        )
    }

    fun clearTempFiles(): Long {
        val freed = directorySize(tempDir) + directorySize(shareCacheDir)
        tempDir.listFiles()?.forEach { it.deleteRecursively() }
        shareCacheDir.listFiles()?.forEach { it.deleteRecursively() }
        return freed
    }

    fun deleteDocumentFiles(documentId: Long) {
        File(documentsDir, "doc_$documentId").deleteRecursively()
    }

    fun reconcileOrphanedFiles(validDocumentIds: Set<Long>): Int {
        var removed = 0
        documentsDir.listFiles()?.forEach { child ->
            if (child.isDirectory && child.name.startsWith("doc_")) {
                val id = child.name.removePrefix("doc_").toLongOrNull()
                if (id != null && id !in validDocumentIds) {
                    if (child.deleteRecursively()) removed++
                }
            }
        }
        return removed
    }

    private fun directorySize(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { if (it.isFile) total += it.length() }
        return total
    }

    companion object {
        const val MAX_IMPORT_IMAGE_BYTES = 50L * 1024L * 1024L
        const val MAX_IMPORT_PDF_BYTES = 100L * 1024L * 1024L

        fun formatBytes(bytes: Long): String {
            if (bytes < 1024) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024) return "%.1f KB".format(kb)
            val mb = kb / 1024.0
            if (mb < 1024) return "%.2f MB".format(mb)
            return "%.2f GB".format(mb / 1024.0)
        }
    }
}
