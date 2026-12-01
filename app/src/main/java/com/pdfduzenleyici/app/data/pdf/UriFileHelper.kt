package com.pdfduzenleyici.app.data.pdf

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

object UriFileHelper {

    fun tryTakePersistableReadPermission(context: Context, uri: Uri) {
        if (uri.scheme != "content") return
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    suspend fun resolveDisplayName(
        context: Context,
        uri: Uri,
        fallback: String = "Belge.pdf"
    ): String = withContext(Dispatchers.IO) {
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            val name = cursor.getString(idx)
                            if (!name.isNullOrBlank()) return@withContext name
                        }
                    }
                }
            }
        }
        val segment = uri.lastPathSegment
            ?.substringAfterLast('/')
            ?.substringAfterLast(':')
            ?.takeIf { it.isNotBlank() }
        segment ?: fallback
    }

    suspend fun copyUriToTempFile(
        context: Context,
        uri: Uri,
        prefix: String = "pdf_tmp_",
        suffix: String = ".pdf"
    ): File = withContext(Dispatchers.IO) {
        val tempFile = File.createTempFile(prefix, suffix, context.cacheDir)
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IOException("Dosya akışı açılamadı.")
            input.use { inStream ->
                FileOutputStream(tempFile).use { outStream ->
                    inStream.copyTo(outStream, bufferSize = 16 * 1024)
                }
            }
            tempFile
        } catch (e: Exception) {
            tempFile.delete()
            throw e
        }
    }

    suspend fun createShareChooserIntent(
        context: Context,
        sourceUri: Uri,
        displayName: String
    ): Intent = withContext(Dispatchers.IO) {
        val shareDir = File(context.cacheDir, "shared_pdfs")
        if (!shareDir.exists()) {
            shareDir.mkdirs()
        }
        // Eski geçici paylaşım dosyalarını temizle
        shareDir.listFiles()?.forEach { oldFile ->
            if (System.currentTimeMillis() - oldFile.lastModified() > 3_600_000L) {
                oldFile.delete()
            }
        }

        val sanitizedBase = displayName
            .replace(Regex("[^a-zA-Z0-9ğüşıöçĞÜŞİÖÇ._ -]"), "_")
            .trim()
            .ifBlank { "Belge.pdf" }
        val finalFileName = if (sanitizedBase.lowercase().endsWith(".pdf")) {
            sanitizedBase
        } else {
            "$sanitizedBase.pdf"
        }

        val targetFile = File(shareDir, finalFileName)
        val input = context.contentResolver.openInputStream(sourceUri)
            ?: throw IOException("Paylaşılacak dosya okunamadı.")
        input.use { inStream ->
            FileOutputStream(targetFile).use { outStream ->
                inStream.copyTo(outStream, bufferSize = 16 * 1024)
            }
        }

        val sharedUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            targetFile
        )

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, sharedUri)
            clipData = ClipData.newRawUri(finalFileName, sharedUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        Intent.createChooser(sendIntent, "PDF Paylaş")
    }

    suspend fun decodeSampledBitmap(
        context: Context,
        uri: Uri,
        maxDimension: Int
    ): Bitmap? = withContext(Dispatchers.IO) {
        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOptions)
        }
        val rawW = boundsOptions.outWidth
        val rawH = boundsOptions.outHeight
        if (rawW <= 0 || rawH <= 0) return@withContext null

        var sampleSize = 1
        while (rawW / sampleSize > maxDimension * 2 || rawH / sampleSize > maxDimension * 2) {
            sampleSize *= 2
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: return@withContext null

        val exifRotation = readExifRotationDegrees(context, uri)
        val longestAfterSample = maxOf(decoded.width, decoded.height)
        val scaleFactor = if (longestAfterSample > maxDimension) {
            maxDimension.toFloat() / longestAfterSample.toFloat()
        } else {
            1f
        }

        if (exifRotation == 0 && scaleFactor >= 0.999f) {
            return@withContext decoded
        }

        val matrix = Matrix().apply {
            if (scaleFactor < 0.999f) {
                postScale(scaleFactor, scaleFactor)
            }
            if (exifRotation != 0) {
                postRotate(exifRotation.toFloat())
            }
        }

        val transformed = Bitmap.createBitmap(
            decoded,
            0,
            0,
            decoded.width,
            decoded.height,
            matrix,
            true
        )
        if (transformed !== decoded) {
            decoded.recycle()
        }
        transformed
    }

    private fun readExifRotationDegrees(context: Context, uri: Uri): Int {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (
                    exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                ) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        }.getOrDefault(0)
    }
}
