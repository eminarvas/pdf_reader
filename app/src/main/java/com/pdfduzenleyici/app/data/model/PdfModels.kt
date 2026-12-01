package com.pdfduzenleyici.app.data.model

import android.graphics.Bitmap
import android.net.Uri

data class RecentPdfItem(
    val uriString: String,
    val displayName: String,
    val openedAtMillis: Long
)

data class SelectedPdfItem(
    val id: String,
    val uri: Uri,
    val displayName: String,
    val pageCount: Int
)

data class SelectedImageItem(
    val id: String,
    val uri: Uri,
    val displayName: String,
    val previewBitmap: Bitmap?
)

data class EditablePageItem(
    val id: String,
    val originalPageIndex: Int,
    val addedRotation: Int = 0,
    val isSelected: Boolean = false
)

data class NormalizedPoint(
    val x: Float,
    val y: Float
)

data class DrawStroke(
    val id: String,
    val points: List<NormalizedPoint>,
    val colorArgb: Int,
    val strokeWidthPt: Float,
    val isHighlighter: Boolean = false
)

data class TextAnnotationItem(
    val id: String,
    val x: Float,
    val y: Float,
    val text: String,
    val colorArgb: Int,
    val fontSizePt: Float,
    val hasWhiteBackground: Boolean = false
)

data class SavedSignatureData(
    val strokes: List<List<NormalizedPoint>>,
    val aspectRatio: Float
)

data class SignatureOverlayItem(
    val id: String,
    val centerX: Float,
    val centerY: Float,
    val widthNormalized: Float,
    val aspectRatio: Float,
    val colorArgb: Int,
    val strokeWidthPt: Float = 2.2f,
    val strokes: List<List<NormalizedPoint>>
)

data class PageSnapshot(
    val strokes: List<DrawStroke> = emptyList(),
    val texts: List<TextAnnotationItem> = emptyList(),
    val signatures: List<SignatureOverlayItem> = emptyList()
)

data class PageAnnotationState(
    val strokes: List<DrawStroke> = emptyList(),
    val texts: List<TextAnnotationItem> = emptyList(),
    val signatures: List<SignatureOverlayItem> = emptyList(),
    val undoStack: List<PageSnapshot> = emptyList(),
    val redoStack: List<PageSnapshot> = emptyList()
) {
    val hasChanges: Boolean
        get() = strokes.isNotEmpty() || texts.isNotEmpty() || signatures.isNotEmpty()

    fun toSnapshot(): PageSnapshot = PageSnapshot(
        strokes = strokes,
        texts = texts,
        signatures = signatures
    )
}
