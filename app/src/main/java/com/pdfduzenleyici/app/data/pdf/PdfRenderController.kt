package com.pdfduzenleyici.app.data.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Android yerleşik PdfRenderer etrafında thread-safe (Mutex korumalı) ve
 * LruCache önbellekli güvenli yönetici sınıfı.
 */
class PdfRenderController(private val context: Context) {

    private val renderMutex = Mutex()
    private var fileDescriptor: ParcelFileDescriptor? = null
    private var pdfRenderer: PdfRenderer? = null
    private var fallbackTempFile: File? = null
    private var activeUriString: String = ""

    private val pageDimensionsPt = HashMap<Int, Pair<Float, Float>>()

    private val maxCacheKb: Int =
        ((Runtime.getRuntime().maxMemory() / 1024L) / 6L)
            .toInt()
            .coerceAtLeast(8 * 1024)

    private val bitmapCache = object : LruCache<String, Bitmap>(maxCacheKb) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    var pageCount: Int = 0
        private set

    suspend fun open(uri: Uri): Int = withContext(Dispatchers.IO) {
        renderMutex.withLock {
            closeInternal()
            activeUriString = uri.toString()

            var openedRenderer: PdfRenderer? = null
            var openedPfd: ParcelFileDescriptor? = null

            // Önce doğrudan dosya tanıtıcısı ile açmayı dene
            runCatching {
                val directPfd = context.contentResolver.openFileDescriptor(uri, "r")
                if (directPfd != null) {
                    try {
                        openedRenderer = PdfRenderer(directPfd)
                        openedPfd = directPfd
                    } catch (e: Exception) {
                        runCatching { directPfd.close() }
                        throw e
                    }
                }
            }

            // Doğrudan açılamazsa (örn. seek desteklemeyen akış) önbelleğe kopyalayarak aç
            if (openedRenderer == null) {
                val temp = UriFileHelper.copyUriToTempFile(
                    context = context,
                    uri = uri,
                    prefix = "renderer_src_",
                    suffix = ".pdf"
                )
                try {
                    val tempPfd = ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY)
                    openedRenderer = PdfRenderer(tempPfd)
                    openedPfd = tempPfd
                    fallbackTempFile = temp
                } catch (e: Exception) {
                    temp.delete()
                    throw IOException("PDF dosyası okunamadı veya şifreli: ${e.localizedMessage}", e)
                }
            }

            val renderer = openedRenderer
                ?: throw IOException("PDF görüntüleyici başlatılamadı.")

            fileDescriptor = openedPfd
            pdfRenderer = renderer
            pageCount = renderer.pageCount
            pageDimensionsPt.clear()
            synchronized(bitmapCache) {
                bitmapCache.evictAll()
            }
            pageCount
        }
    }

    suspend fun getPageAspectRatio(pageIndex: Int): Float = withContext(Dispatchers.IO) {
        val dims = getPageDimensionsPt(pageIndex)
        (dims.first / dims.second.coerceAtLeast(1f)).coerceIn(0.2f, 5f)
    }

    suspend fun getPageDimensionsPt(pageIndex: Int): Pair<Float, Float> = withContext(Dispatchers.IO) {
        renderMutex.withLock {
            pageDimensionsPt[pageIndex]?.let { return@withLock it }
            val renderer = pdfRenderer ?: return@withLock Pair(595f, 842f)
            if (pageIndex !in 0 until renderer.pageCount) {
                return@withLock Pair(595f, 842f)
            }
            val page = renderer.openPage(pageIndex)
            try {
                val dims = Pair(
                    page.width.toFloat().coerceAtLeast(1f),
                    page.height.toFloat().coerceAtLeast(1f)
                )
                pageDimensionsPt[pageIndex] = dims
                dims
            } finally {
                page.close()
            }
        }
    }

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        val quantizedWidth = ((targetWidthPx.coerceIn(160, 2200) + 31) / 64 * 64).coerceAtLeast(160)
        val cacheKey = "$activeUriString#$pageIndex#$quantizedWidth"

        synchronized(bitmapCache) {
            bitmapCache.get(cacheKey)?.let { cached ->
                if (!cached.isRecycled) return@withContext cached
            }
        }

        renderMutex.withLock {
            synchronized(bitmapCache) {
                bitmapCache.get(cacheKey)?.let { cached ->
                    if (!cached.isRecycled) return@withLock cached
                }
            }

            val renderer = pdfRenderer ?: return@withLock null
            if (pageIndex !in 0 until renderer.pageCount) return@withLock null

            val page = renderer.openPage(pageIndex)
            try {
                val pageW = page.width.toFloat().coerceAtLeast(1f)
                val pageH = page.height.toFloat().coerceAtLeast(1f)
                pageDimensionsPt[pageIndex] = Pair(pageW, pageH)

                val aspect = pageW / pageH
                var bmpW = quantizedWidth
                var bmpH = (bmpW / aspect).roundToInt().coerceAtLeast(1)

                // Aşırı uzun/büyük sayfalarda OutOfMemoryError önlemi (maks ~3.8 MP)
                val maxPixels = 3_800_000L
                val currentPixels = bmpW.toLong() * bmpH.toLong()
                if (currentPixels > maxPixels) {
                    val downscale = sqrt(maxPixels.toDouble() / currentPixels.toDouble())
                    bmpW = (bmpW * downscale).roundToInt().coerceAtLeast(1)
                    bmpH = (bmpH * downscale).roundToInt().coerceAtLeast(1)
                }

                val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                synchronized(bitmapCache) {
                    bitmapCache.put(cacheKey, bitmap)
                }
                bitmap
            } finally {
                page.close()
            }
        }
    }

    suspend fun close() = withContext(Dispatchers.IO) {
        renderMutex.withLock {
            closeInternal()
        }
    }

    fun closeBlocking() {
        runCatching { pdfRenderer?.close() }
        pdfRenderer = null
        runCatching { fileDescriptor?.close() }
        fileDescriptor = null
        fallbackTempFile?.delete()
        fallbackTempFile = null
        pageCount = 0
        pageDimensionsPt.clear()
        synchronized(bitmapCache) {
            bitmapCache.evictAll()
        }
    }

    private fun closeInternal() {
        closeBlocking()
    }
}
