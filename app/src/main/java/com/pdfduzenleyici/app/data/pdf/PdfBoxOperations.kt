package com.pdfduzenleyici.app.data.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.pdfduzenleyici.app.data.model.EditablePageItem
import com.pdfduzenleyici.app.data.model.PageAnnotationState
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException

object PdfBoxOperations {

    suspend fun readPageCount(context: Context, uri: Uri): Int = withContext(Dispatchers.IO) {
        // Önce hızlı yerleşik PdfRenderer ile dene
        runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    return@withContext renderer.pageCount
                }
            }
        }

        // Fallback: geçici dosya üzerinden oku
        val tempFile = UriFileHelper.copyUriToTempFile(context, uri, "cnt_", ".pdf")
        try {
            runCatching {
                ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        return@withContext renderer.pageCount
                    }
                }
            }
            PDDocument.load(tempFile, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                doc.numberOfPages
            }
        } finally {
            tempFile.delete()
        }
    }

    /**
     * Seçilen birden fazla PDF dosyasını belirtilen sırayla birleştirip hedef URI'ye kaydeder.
     */
    suspend fun mergePdfs(
        context: Context,
        sourceUris: List<Uri>,
        outputUri: Uri
    ) = withContext(Dispatchers.IO) {
        if (sourceUris.size < 2) {
            throw IllegalArgumentException("Birleştirmek için en az 2 PDF seçmelisiniz.")
        }

        val tempInputs = ArrayList<File>(sourceUris.size)
        val tempMerged = File.createTempFile("merged_out_", ".pdf", context.cacheDir)

        try {
            val merger = PDFMergerUtility()
            for (uri in sourceUris) {
                val inputTemp = UriFileHelper.copyUriToTempFile(context, uri, "merge_in_", ".pdf")
                tempInputs.add(inputTemp)
                merger.addSource(inputTemp)
            }
            merger.destinationFileName = tempMerged.absolutePath
            merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())

            val outStream = context.contentResolver.openOutputStream(outputUri)
                ?: throw IOException("Hedef dosya yazılamadı.")
            outStream.use { target ->
                FileInputStream(tempMerged).use { source ->
                    source.copyTo(target, bufferSize = 16 * 1024)
                }
            }
        } finally {
            tempInputs.forEach { it.delete() }
            tempMerged.delete()
        }
    }

    /**
     * Sayfa yönetimi işlemlerini (90° döndürme, sayfa silme veya yalnızca seçili sayfaları ayırma)
     * işleyip hedef URI'ye yeni PDF olarak kaydeder.
     */
    suspend fun saveEditedPages(
        context: Context,
        sourceUri: Uri,
        pagesToExport: List<EditablePageItem>,
        outputUri: Uri
    ) = withContext(Dispatchers.IO) {
        if (pagesToExport.isEmpty()) {
            throw IllegalArgumentException("Kaydedilecek en az bir sayfa bulunmalıdır.")
        }

        val tempInput = UriFileHelper.copyUriToTempFile(context, sourceUri, "edit_in_", ".pdf")
        try {
            PDDocument.load(tempInput, MemoryUsageSetting.setupTempFileOnly()).use { sourceDoc ->
                PDDocument().use { targetDoc ->
                    for (item in pagesToExport) {
                        if (item.originalPageIndex !in 0 until sourceDoc.numberOfPages) continue
                        val originalPage = sourceDoc.getPage(item.originalPageIndex)
                        val importedPage = targetDoc.importPage(originalPage)
                        val combinedRotation =
                            ((importedPage.rotation + item.addedRotation) % 360 + 360) % 360
                        importedPage.rotation = combinedRotation
                    }

                    val outStream = context.contentResolver.openOutputStream(outputUri)
                        ?: throw IOException("Hedef dosya yazılamadı.")
                    outStream.use { stream ->
                        targetDoc.save(stream)
                    }
                }
            }
        } finally {
            tempInput.delete()
        }
    }

    /**
     * Seçilen JPG/PNG görselleri A4 sayfa oranına sığdırarak tek bir PDF belgesine dönüştürür.
     */
    suspend fun convertImagesToPdf(
        context: Context,
        imageUris: List<Uri>,
        useMargins: Boolean,
        outputUri: Uri
    ) = withContext(Dispatchers.IO) {
        if (imageUris.isEmpty()) {
            throw IllegalArgumentException("Dönüştürmek için en az bir görsel seçmelisiniz.")
        }

        PDDocument().use { document ->
            val a4Width = PDRectangle.A4.width
            val a4Height = PDRectangle.A4.height
            val margin = if (useMargins) 24f else 0f
            val availableW = (a4Width - margin * 2f).coerceAtLeast(100f)
            val availableH = (a4Height - margin * 2f).coerceAtLeast(100f)

            for (uri in imageUris) {
                val decoded = UriFileHelper.decodeSampledBitmap(
                    context = context,
                    uri = uri,
                    maxDimension = 2200
                ) ?: throw IOException("Görsel okunamadı.")

                // Şeffaf PNG arka planlarını temiz beyaz zemine aktar
                val opaqueBitmap = Bitmap.createBitmap(
                    decoded.width,
                    decoded.height,
                    Bitmap.Config.ARGB_8888
                )
                val canvas = Canvas(opaqueBitmap)
                canvas.drawColor(Color.WHITE)
                canvas.drawBitmap(decoded, 0f, 0f, null)
                if (opaqueBitmap !== decoded) {
                    decoded.recycle()
                }

                try {
                    val page = PDPage(PDRectangle.A4)
                    document.addPage(page)

                    val imgW = opaqueBitmap.width.toFloat()
                    val imgH = opaqueBitmap.height.toFloat()
                    val scale = minOf(availableW / imgW, availableH / imgH)
                    val drawW = imgW * scale
                    val drawH = imgH * scale
                    val drawX = (a4Width - drawW) / 2f
                    val drawY = (a4Height - drawH) / 2f

                    val pdImage = JPEGFactory.createFromBitmap(document, opaqueBitmap, 0.90f)
                    PDPageContentStream(document, page).use { contentStream ->
                        contentStream.drawImage(pdImage, drawX, drawY, drawW, drawH)
                    }
                } finally {
                    opaqueBitmap.recycle()
                }
            }

            val outStream = context.contentResolver.openOutputStream(outputUri)
                ?: throw IOException("Hedef PDF dosyası oluşturulamadı.")
            outStream.use { stream ->
                document.save(stream)
            }
        }
    }

    /**
     * Sayfalar üzerine eklenen serbest çizim/imza vektörlerini ve metinleri,
     * ekranın sol-üst orijinli koordinatlarından PDFBox'ın sol-alt orijinli
     * koordinat sistemine dönüştürerek işler ve yeni PDF olarak kaydeder.
     */
    suspend fun saveAnnotatedPdf(
        context: Context,
        sourceUri: Uri,
        annotationsByPage: Map<Int, PageAnnotationState>,
        outputUri: Uri
    ) = withContext(Dispatchers.IO) {
        val tempInput = UriFileHelper.copyUriToTempFile(context, sourceUri, "annot_in_", ".pdf")
        try {
            PDDocument.load(tempInput, MemoryUsageSetting.setupTempFileOnly()).use { document ->
                val needsFont = annotationsByPage.values.any { it.texts.isNotEmpty() }
                val fontHolder = if (needsFont) loadBestFont(document) else null

                for ((pageIndex, pageState) in annotationsByPage) {
                    if (!pageState.hasChanges) continue
                    if (pageIndex !in 0 until document.numberOfPages) continue

                    val page = document.getPage(pageIndex)
                    val box = page.cropBox ?: page.mediaBox
                    val llx = box.lowerLeftX
                    val lly = box.lowerLeftY
                    val rawW = box.width
                    val rawH = box.height
                    val rotation = ((page.rotation % 360) + 360) % 360

                    // Görsel (ekranda görünen) genişlik/yükseklik ve sol-alt orijin dönüşüm matrisi
                    val visualW: Float
                    val visualH: Float
                    val viewMatrix: Matrix

                    when (rotation) {
                        90 -> {
                            visualW = rawH
                            visualH = rawW
                            viewMatrix = Matrix(0f, 1f, -1f, 0f, llx + rawW, lly)
                        }
                        180 -> {
                            visualW = rawW
                            visualH = rawH
                            viewMatrix = Matrix(-1f, 0f, 0f, -1f, llx + rawW, lly + rawH)
                        }
                        270 -> {
                            visualW = rawH
                            visualH = rawW
                            viewMatrix = Matrix(0f, -1f, 1f, 0f, llx, lly + rawH)
                        }
                        else -> {
                            visualW = rawW
                            visualH = rawH
                            viewMatrix = Matrix(1f, 0f, 0f, 1f, llx, lly)
                        }
                    }

                    PDPageContentStream(
                        document,
                        page,
                        PDPageContentStream.AppendMode.APPEND,
                        true,
                        true
                    ).use { contentStream ->
                        contentStream.saveGraphicsState()
                        contentStream.transform(viewMatrix)

                        // 1. Serbest çizim ve imzaları çiz
                        contentStream.setLineCapStyle(1)  // Yuvarlak uç
                        contentStream.setLineJoinStyle(1) // Yuvarlak köşe birleşimi

                        for (stroke in pageState.strokes) {
                            if (stroke.points.isEmpty()) continue
                            val r = Color.red(stroke.colorArgb) / 255f
                            val g = Color.green(stroke.colorArgb) / 255f
                            val b = Color.blue(stroke.colorArgb) / 255f

                            contentStream.setStrokingColor(r, g, b)
                            contentStream.setLineWidth(stroke.strokeWidthPt.coerceAtLeast(0.5f))

                            val first = stroke.points.first()
                            val startX = first.x * visualW
                            val startY = (1f - first.y) * visualH
                            contentStream.moveTo(startX, startY)

                            if (stroke.points.size == 1) {
                                contentStream.lineTo(startX + 0.15f, startY + 0.15f)
                            } else {
                                for (i in 1 until stroke.points.size) {
                                    val pt = stroke.points[i]
                                    val pdfX = pt.x * visualW
                                    val pdfY = (1f - pt.y) * visualH
                                    contentStream.lineTo(pdfX, pdfY)
                                }
                            }
                            contentStream.stroke()
                        }

                        // 2. Metinleri sol-alt orijinli PDF koordinatlarına yerleştir
                        if (fontHolder != null && pageState.texts.isNotEmpty()) {
                            for (textItem in pageState.texts) {
                                if (textItem.text.isBlank()) continue
                                val r = Color.red(textItem.colorArgb) / 255f
                                val g = Color.green(textItem.colorArgb) / 255f
                                val b = Color.blue(textItem.colorArgb) / 255f
                                val fontSize = textItem.fontSizePt.coerceIn(6f, 96f)
                                val lineHeight = fontSize * 1.25f

                                val basePdfX = textItem.x * visualW
                                val basePdfY = (1f - textItem.y) * visualH

                                val lines = textItem.text.lines()
                                lines.forEachIndexed { lineIdx, rawLine ->
                                    val preparedText = if (fontHolder.supportsUnicode) {
                                        rawLine
                                    } else {
                                        sanitizeAsciiFallback(rawLine)
                                    }
                                    if (preparedText.isNotEmpty()) {
                                        val lineY = basePdfY - (lineIdx * lineHeight)
                                        contentStream.beginText()
                                        contentStream.setFont(fontHolder.font, fontSize)
                                        contentStream.setNonStrokingColor(r, g, b)
                                        contentStream.newLineAtOffset(basePdfX, lineY)
                                        contentStream.showText(preparedText)
                                        contentStream.endText()
                                    }
                                }
                            }
                        }

                        contentStream.restoreGraphicsState()
                    }
                }

                val outStream = context.contentResolver.openOutputStream(outputUri)
                    ?: throw IOException("Hedef PDF dosyası yazılamadı.")
                outStream.use { stream ->
                    document.save(stream)
                }
            }
        } finally {
            tempInput.delete()
        }
    }

    private data class LoadedPdfFont(
        val font: PDFont,
        val supportsUnicode: Boolean
    )

    private fun loadBestFont(document: PDDocument): LoadedPdfFont {
        val candidatePaths = listOf(
            "/system/fonts/Roboto-Regular.ttf",
            "/system/fonts/NotoSans-Regular.ttf",
            "/system/fonts/DroidSans.ttf"
        )
        for (path in candidatePaths) {
            val file = File(path)
            if (file.exists() && file.canRead()) {
                val loaded = runCatching { PDType0Font.load(document, file) }.getOrNull()
                if (loaded != null) {
                    return LoadedPdfFont(loaded, supportsUnicode = true)
                }
            }
        }

        val anyRegularTtf = File("/system/fonts")
            .listFiles { f -> f.isFile && f.name.endsWith(".ttf", ignoreCase = true) }
            ?.firstOrNull()
        if (anyRegularTtf != null) {
            val loaded = runCatching { PDType0Font.load(document, anyRegularTtf) }.getOrNull()
            if (loaded != null) {
                return LoadedPdfFont(loaded, supportsUnicode = true)
            }
        }

        return LoadedPdfFont(PDType1Font.HELVETICA, supportsUnicode = false)
    }

    private fun sanitizeAsciiFallback(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                'ğ' -> sb.append('g')
                'Ğ' -> sb.append('G')
                'ş' -> sb.append('s')
                'Ş' -> sb.append('S')
                'ı' -> sb.append('i')
                'İ' -> sb.append('I')
                in '\u0020'..'\u00FF' -> sb.append(ch)
                else -> sb.append('?')
            }
        }
        return sb.toString()
    }
}
