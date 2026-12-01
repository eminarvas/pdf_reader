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
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException

object PdfBoxOperations {

    suspend fun readPageCount(context: Context, uri: Uri): Int = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    return@withContext renderer.pageCount
                }
            }
        }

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

                    val pdImage = JPEGFactory.createFromImage(document, opaqueBitmap, 0.90f)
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
     * Çizim, fosforlu kalem (yarı saydam), kayıtlı vektörel imza ve beyaz zeminli/renkli metinleri
     * ekran koordinatlarından PDFBox'ın sol-alt orijinli koordinat sistemine dönüştürerek işler.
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

                    val opaqueState = PDExtendedGraphicsState().apply {
                        setStrokingAlphaConstant(1.0f)
                        setNonStrokingAlphaConstant(1.0f)
                    }
                    val highlighterState = PDExtendedGraphicsState().apply {
                        setStrokingAlphaConstant(0.35f)
                        setNonStrokingAlphaConstant(0.35f)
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
                        contentStream.setLineCapStyle(1)
                        contentStream.setLineJoinStyle(1)

                        var activeHighlightAlpha = false
                        contentStream.setGraphicsStateParameters(opaqueState)

                        // 1. Kalem ve Fosforlu Çizimler
                        for (stroke in pageState.strokes) {
                            if (stroke.points.isEmpty()) continue
                            if (stroke.isHighlighter != activeHighlightAlpha) {
                                activeHighlightAlpha = stroke.isHighlighter
                                contentStream.setGraphicsStateParameters(
                                    if (activeHighlightAlpha) highlighterState else opaqueState
                                )
                            }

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
                                    contentStream.lineTo(
                                        pt.x * visualW,
                                        (1f - pt.y) * visualH
                                    )
                                }
                            }
                            contentStream.stroke()
                        }

                        if (activeHighlightAlpha) {
                            activeHighlightAlpha = false
                            contentStream.setGraphicsStateParameters(opaqueState)
                        }

                        // 2. Yerleştirilen Kayıtlı İmzalar (Vektörel)
                        for (sig in pageState.signatures) {
                            val sigW = sig.widthNormalized.coerceIn(0.05f, 0.95f) * visualW
                            val sigH = sigW / sig.aspectRatio.coerceAtLeast(0.25f)
                            val leftX = (sig.centerX * visualW) - (sigW / 2f)
                            val topY = ((1f - sig.centerY) * visualH) + (sigH / 2f)

                            val r = Color.red(sig.colorArgb) / 255f
                            val g = Color.green(sig.colorArgb) / 255f
                            val b = Color.blue(sig.colorArgb) / 255f

                            contentStream.setStrokingColor(r, g, b)
                            contentStream.setLineWidth(sig.strokeWidthPt.coerceAtLeast(0.8f))

                            for (poly in sig.strokes) {
                                if (poly.isEmpty()) continue
                                val p0 = poly.first()
                                val sx = leftX + p0.x * sigW
                                val sy = topY - p0.y * sigH
                                contentStream.moveTo(sx, sy)
                                if (poly.size == 1) {
                                    contentStream.lineTo(sx + 0.15f, sy + 0.15f)
                                } else {
                                    for (k in 1 until poly.size) {
                                        val pk = poly[k]
                                        contentStream.lineTo(
                                            leftX + pk.x * sigW,
                                            topY - pk.y * sigH
                                        )
                                    }
                                }
                                contentStream.stroke()
                            }
                        }

                        // 3. Metinler (İsteğe Bağlı Beyaz Zemin + Tam Konumlandırma)
                        if (fontHolder != null && pageState.texts.isNotEmpty()) {
                            for (textItem in pageState.texts) {
                                if (textItem.text.isBlank()) continue
                                val r = Color.red(textItem.colorArgb) / 255f
                                val g = Color.green(textItem.colorArgb) / 255f
                                val b = Color.blue(textItem.colorArgb) / 255f
                                val fontSize = textItem.fontSizePt.coerceIn(6f, 96f)
                                val lineHeight = fontSize * 1.30f

                                val basePdfX = textItem.x * visualW
                                val basePdfY = (1f - textItem.y) * visualH

                                val preparedLines = textItem.text.lines().map { rawLine ->
                                    if (fontHolder.supportsUnicode) {
                                        rawLine
                                    } else {
                                        sanitizeAsciiFallback(rawLine)
                                    }
                                }

                                if (textItem.hasWhiteBackground && preparedLines.isNotEmpty()) {
                                    val maxLineWidthPt = preparedLines.maxOf { line ->
                                        measurePdfTextWidth(fontHolder.font, line, fontSize)
                                    }.coerceAtLeast(fontSize * 0.5f)

                                    val padX = fontSize * 0.30f
                                    val padY = fontSize * 0.22f
                                    val topBoxY = basePdfY + (fontSize * 0.85f) + padY
                                    val bottomBoxY =
                                        basePdfY - ((preparedLines.size - 1) * lineHeight) - (fontSize * 0.24f) - padY

                                    contentStream.setNonStrokingColor(1f, 1f, 1f)
                                    contentStream.addRect(
                                        basePdfX - padX,
                                        bottomBoxY,
                                        maxLineWidthPt + padX * 2f,
                                        (topBoxY - bottomBoxY).coerceAtLeast(fontSize)
                                    )
                                    contentStream.fill()
                                }

                                preparedLines.forEachIndexed { lineIdx, lineText ->
                                    if (lineText.isNotEmpty()) {
                                        val lineY = basePdfY - (lineIdx * lineHeight)
                                        contentStream.beginText()
                                        contentStream.setFont(fontHolder.font, fontSize)
                                        contentStream.setNonStrokingColor(r, g, b)
                                        contentStream.newLineAtOffset(basePdfX, lineY)
                                        contentStream.showText(lineText)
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

    private fun measurePdfTextWidth(font: PDFont, text: String, fontSize: Float): Float {
        if (text.isEmpty()) return 0f
        return runCatching {
            (font.getStringWidth(text) / 1000f) * fontSize
        }.getOrDefault(text.length * fontSize * 0.55f)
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
