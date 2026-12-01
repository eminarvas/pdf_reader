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
    val strokeWidthPt: Float
)

data class TextAnnotationItem(
    val id: String,
    val x: Float,
    val y: Float,
    val text: String,
    val colorArgb: Int,
    val fontSizePt: Float
)

sealed interface AnnotationAction {
    data class StrokeAdded(val strokeId: String) : AnnotationAction
    data class TextAdded(val textId: String) : AnnotationAction
}

data class PageAnnotationState(
    val strokes: List<DrawStroke> = emptyList(),
    val texts: List<TextAnnotationItem> = emptyList(),
    val history: List<AnnotationAction> = emptyList()
) {
    val hasChanges: Boolean
        get() = strokes.isNotEmpty() || texts.isNotEmpty()
}
