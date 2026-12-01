package com.pdfduzenleyici.app.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pdfduzenleyici.app.data.model.AnnotationAction
import com.pdfduzenleyici.app.data.model.DrawStroke
import com.pdfduzenleyici.app.data.model.NormalizedPoint
import com.pdfduzenleyici.app.data.model.PageAnnotationState
import com.pdfduzenleyici.app.data.model.TextAnnotationItem
import com.pdfduzenleyici.app.data.pdf.PdfBoxOperations
import com.pdfduzenleyici.app.data.pdf.PdfRenderController
import com.pdfduzenleyici.app.data.pdf.UriFileHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

enum class AnnotateToolMode {
    DRAW,
    TEXT
}

data class AnnotatePdfUiState(
    val sourceUri: Uri? = null,
    val documentName: String = "Belge.pdf",
    val pageCount: Int = 0,
    val currentPageIndex: Int = 0,
    val currentPageBitmap: Bitmap? = null,
    val currentPageWidthPt: Float = 595f,
    val currentPageHeightPt: Float = 842f,
    val toolMode: AnnotateToolMode = AnnotateToolMode.DRAW,
    val selectedColorArgb: Int = Color.rgb(17, 17, 17),
    val selectedStrokeWidthPt: Float = 3.5f,
    val selectedFontSizePt: Float = 16f,
    val annotationsByPage: Map<Int, PageAnnotationState> = emptyMap(),
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val errorMessage: String? = null
) {
    val currentPageAnnotations: PageAnnotationState
        get() = annotationsByPage[currentPageIndex] ?: PageAnnotationState()

    val hasAnyChanges: Boolean
        get() = annotationsByPage.values.any { it.hasChanges }
}

class AnnotatePdfViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val renderController = PdfRenderController(appContext)

    private val _uiState = MutableStateFlow(AnnotatePdfUiState())
    val uiState: StateFlow<AnnotatePdfUiState> = _uiState.asStateFlow()

    fun loadPdf(uri: Uri, initialPage: Int = 0) {
        if (_uiState.value.sourceUri == uri && _uiState.value.pageCount > 0) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(sourceUri = uri, isLoading = true, errorMessage = null)
            }
            try {
                UriFileHelper.tryTakePersistableReadPermission(appContext, uri)
                val name = UriFileHelper.resolveDisplayName(appContext, uri)
                val totalPages = renderController.open(uri)
                if (totalPages <= 0) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = "Bu PDF dosyasında sayfa bulunamadı."
                        )
                    }
                    return@launch
                }

                val targetPage = initialPage.coerceIn(0, totalPages - 1)
                val dims = renderController.getPageDimensionsPt(targetPage)
                val bitmap = renderController.renderPage(targetPage, targetWidthPx = 1400)

                _uiState.update {
                    it.copy(
                        documentName = name,
                        pageCount = totalPages,
                        currentPageIndex = targetPage,
                        currentPageBitmap = bitmap,
                        currentPageWidthPt = dims.first,
                        currentPageHeightPt = dims.second,
                        annotationsByPage = emptyMap(),
                        isLoading = false,
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.localizedMessage ?: "PDF dosyası açılamadı."
                    )
                }
            }
        }
    }

    fun selectPage(newPageIndex: Int) {
        val count = _uiState.value.pageCount
        if (newPageIndex !in 0 until count || newPageIndex == _uiState.value.currentPageIndex) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                val dims = renderController.getPageDimensionsPt(newPageIndex)
                val bmp = renderController.renderPage(newPageIndex, targetWidthPx = 1400)
                _uiState.update {
                    it.copy(
                        currentPageIndex = newPageIndex,
                        currentPageBitmap = bmp,
                        currentPageWidthPt = dims.first,
                        currentPageHeightPt = dims.second,
                        isLoading = false
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.localizedMessage ?: "Sayfa görüntülenemedi."
                    )
                }
            }
        }
    }

    fun setToolMode(mode: AnnotateToolMode) {
        _uiState.update { it.copy(toolMode = mode) }
    }

    fun setColor(colorArgb: Int) {
        _uiState.update { it.copy(selectedColorArgb = colorArgb) }
    }

    fun setStrokeWidth(widthPt: Float) {
        _uiState.update { it.copy(selectedStrokeWidthPt = widthPt) }
    }

    fun setFontSize(sizePt: Float) {
        _uiState.update { it.copy(selectedFontSizePt = sizePt) }
    }

    fun addStroke(points: List<NormalizedPoint>) {
        if (points.isEmpty()) return
        val strokeId = UUID.randomUUID().toString()
        _uiState.update { state ->
            val pageIdx = state.currentPageIndex
            val current = state.annotationsByPage[pageIdx] ?: PageAnnotationState()
            val newStroke = DrawStroke(
                id = strokeId,
                points = points,
                colorArgb = state.selectedColorArgb,
                strokeWidthPt = state.selectedStrokeWidthPt
            )
            val updatedPage = current.copy(
                strokes = current.strokes + newStroke,
                history = current.history + AnnotationAction.StrokeAdded(strokeId)
            )
            state.copy(
                annotationsByPage = state.annotationsByPage + (pageIdx to updatedPage)
            )
        }
    }

    fun addTextAnnotation(normalizedX: Float, normalizedY: Float, text: String, fontSizePt: Float) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val textId = UUID.randomUUID().toString()
        _uiState.update { state ->
            val pageIdx = state.currentPageIndex
            val current = state.annotationsByPage[pageIdx] ?: PageAnnotationState()
            val newText = TextAnnotationItem(
                id = textId,
                x = normalizedX,
                y = normalizedY,
                text = trimmed,
                colorArgb = state.selectedColorArgb,
                fontSizePt = fontSizePt
            )
            val updatedPage = current.copy(
                texts = current.texts + newText,
                history = current.history + AnnotationAction.TextAdded(textId)
            )
            state.copy(
                selectedFontSizePt = fontSizePt,
                annotationsByPage = state.annotationsByPage + (pageIdx to updatedPage)
            )
        }
    }

    fun undoOnCurrentPage() {
        _uiState.update { state ->
            val pageIdx = state.currentPageIndex
            val current = state.annotationsByPage[pageIdx] ?: return@update state
            val lastAction = current.history.lastOrNull() ?: return@update state
            val updatedPage = when (lastAction) {
                is AnnotationAction.StrokeAdded -> current.copy(
                    strokes = current.strokes.filterNot { it.id == lastAction.strokeId },
                    history = current.history.dropLast(1)
                )
                is AnnotationAction.TextAdded -> current.copy(
                    texts = current.texts.filterNot { it.id == lastAction.textId },
                    history = current.history.dropLast(1)
                )
            }
            state.copy(
                annotationsByPage = state.annotationsByPage + (pageIdx to updatedPage)
            )
        }
    }

    fun clearCurrentPage() {
        _uiState.update { state ->
            val pageIdx = state.currentPageIndex
            state.copy(
                annotationsByPage = state.annotationsByPage - pageIdx
            )
        }
    }

    fun saveAnnotatedPdf(
        outputUri: Uri,
        onSuccess: (Uri) -> Unit,
        onError: (String) -> Unit
    ) {
        val snapshot = _uiState.value
        val sourceUri = snapshot.sourceUri ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            try {
                PdfBoxOperations.saveAnnotatedPdf(
                    context = appContext,
                    sourceUri = sourceUri,
                    annotationsByPage = snapshot.annotationsByPage,
                    outputUri = outputUri
                )
                _uiState.update { it.copy(isSaving = false) }
                onSuccess(outputUri)
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false) }
                onError(e.localizedMessage ?: "PDF kaydedilirken hata oluştu.")
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        renderController.closeBlocking()
    }
}
