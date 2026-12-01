package com.pdfduzenleyici.app.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pdfduzenleyici.app.PdfApplication
import com.pdfduzenleyici.app.data.model.DrawStroke
import com.pdfduzenleyici.app.data.model.NormalizedPoint
import com.pdfduzenleyici.app.data.model.PageAnnotationState
import com.pdfduzenleyici.app.data.model.SavedSignatureData
import com.pdfduzenleyici.app.data.model.SignatureOverlayItem
import com.pdfduzenleyici.app.data.model.TextAnnotationItem
import com.pdfduzenleyici.app.data.pdf.PdfBoxOperations
import com.pdfduzenleyici.app.data.pdf.PdfRenderController
import com.pdfduzenleyici.app.data.pdf.UriFileHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

enum class AnnotateToolMode {
    DRAW,
    HIGHLIGHT,
    TEXT,
    SIGNATURE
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
    val selectedColorArgb: Int = DEFAULT_INK_BLACK,
    val drawStrokeWidthPt: Float = 3.5f,
    val highlightStrokeWidthPt: Float = 14.0f,
    val selectedFontSizePt: Float = 16.0f,
    val textWhiteBackground: Boolean = false,
    val signatureWidthNorm: Float = 0.28f,
    val selectedTextId: String? = null,
    val selectedSignatureId: String? = null,
    val annotationsByPage: Map<Int, PageAnnotationState> = emptyMap(),
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val errorMessage: String? = null
) {
    val currentPageAnnotations: PageAnnotationState
        get() = annotationsByPage[currentPageIndex] ?: PageAnnotationState()

    val selectedTextItem: TextAnnotationItem?
        get() = selectedTextId?.let { id ->
            currentPageAnnotations.texts.firstOrNull { it.id == id }
        }

    val selectedSignatureItem: SignatureOverlayItem?
        get() = selectedSignatureId?.let { id ->
            currentPageAnnotations.signatures.firstOrNull { it.id == id }
        }

    val canUndo: Boolean
        get() = currentPageAnnotations.undoStack.isNotEmpty()

    val canRedo: Boolean
        get() = currentPageAnnotations.redoStack.isNotEmpty()

    val hasAnyChanges: Boolean
        get() = annotationsByPage.values.any { it.hasChanges }

    companion object {
        val DEFAULT_INK_BLACK: Int = Color.rgb(20, 20, 20)
        val DEFAULT_HIGHLIGHT_YELLOW: Int = Color.rgb(253, 216, 53)
        val DEFAULT_SIGNATURE_BLUE: Int = Color.rgb(21, 71, 138)
    }
}

class AnnotatePdfViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val preferencesRepo = (application as PdfApplication).preferencesRepository
    private val renderController = PdfRenderController(appContext)

    val savedSignature: StateFlow<SavedSignatureData?> = preferencesRepo.savedSignature.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = null
    )

    private val _uiState = MutableStateFlow(AnnotatePdfUiState())
    val uiState: StateFlow<AnnotatePdfUiState> = _uiState.asStateFlow()

    private var continuousEditSnapshotPushed = false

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
                val bitmap = renderController.renderPage(targetPage, targetWidthPx = 1500)

                _uiState.update {
                    it.copy(
                        documentName = name,
                        pageCount = totalPages,
                        currentPageIndex = targetPage,
                        currentPageBitmap = bitmap,
                        currentPageWidthPt = dims.first,
                        currentPageHeightPt = dims.second,
                        selectedTextId = null,
                        selectedSignatureId = null,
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
            _uiState.update {
                it.copy(
                    isLoading = true,
                    selectedTextId = null,
                    selectedSignatureId = null
                )
            }
            try {
                val dims = renderController.getPageDimensionsPt(newPageIndex)
                val bmp = renderController.renderPage(newPageIndex, targetWidthPx = 1500)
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
        continuousEditSnapshotPushed = false
        _uiState.update { state ->
            val adjustedColor = when {
                mode == AnnotateToolMode.HIGHLIGHT &&
                    state.selectedColorArgb == AnnotatePdfUiState.DEFAULT_INK_BLACK -> {
                    AnnotatePdfUiState.DEFAULT_HIGHLIGHT_YELLOW
                }
                mode != AnnotateToolMode.HIGHLIGHT &&
                    state.toolMode == AnnotateToolMode.HIGHLIGHT &&
                    state.selectedColorArgb == AnnotatePdfUiState.DEFAULT_HIGHLIGHT_YELLOW -> {
                    if (mode == AnnotateToolMode.SIGNATURE) {
                        AnnotatePdfUiState.DEFAULT_SIGNATURE_BLUE
                    } else {
                        AnnotatePdfUiState.DEFAULT_INK_BLACK
                    }
                }
                mode == AnnotateToolMode.SIGNATURE &&
                    state.selectedColorArgb == AnnotatePdfUiState.DEFAULT_INK_BLACK -> {
                    AnnotatePdfUiState.DEFAULT_SIGNATURE_BLUE
                }
                else -> state.selectedColorArgb
            }

            state.copy(
                toolMode = mode,
                selectedColorArgb = adjustedColor,
                selectedTextId = if (mode == AnnotateToolMode.TEXT) state.selectedTextId else null,
                selectedSignatureId = if (mode == AnnotateToolMode.SIGNATURE) state.selectedSignatureId else null
            )
        }
    }

    fun beginContinuousEdit() {
        continuousEditSnapshotPushed = false
    }

    fun endContinuousEdit() {
        continuousEditSnapshotPushed = false
    }

    fun setColor(colorArgb: Int, fromContinuousDrag: Boolean = false) {
        _uiState.update { state ->
            val pageIdx = state.currentPageIndex
            val currentPage = state.annotationsByPage[pageIdx] ?: PageAnnotationState()

            val activeTextId = state.selectedTextId
            val activeSigId = state.selectedSignatureId

            if (activeTextId != null && currentPage.texts.any { it.id == activeTextId }) {
                val basePage = ensureSnapshotForContinuousEdit(currentPage, fromContinuousDrag)
                val updatedTexts = basePage.texts.map { item ->
                    if (item.id == activeTextId) item.copy(colorArgb = colorArgb) else item
                }
                return@update state.copy(
                    selectedColorArgb = colorArgb,
                    annotationsByPage = state.annotationsByPage + (pageIdx to basePage.copy(texts = updatedTexts))
                )
            }

            if (activeSigId != null && currentPage.signatures.any { it.id == activeSigId }) {
                val basePage = ensureSnapshotForContinuousEdit(currentPage, fromContinuousDrag)
                val updatedSigs = basePage.signatures.map { sig ->
                    if (sig.id == activeSigId) sig.copy(colorArgb = colorArgb) else sig
                }
                return@update state.copy(
                    selectedColorArgb = colorArgb,
                    annotationsByPage = state.annotationsByPage + (pageIdx to basePage.copy(signatures = updatedSigs))
                )
            }

            state.copy(selectedColorArgb = colorArgb)
        }
    }

    fun setDrawStrokeWidth(widthPt: Float) {
        _uiState.update { it.copy(drawStrokeWidthPt = widthPt.coerceIn(1f, 20f)) }
    }

    fun setHighlightStrokeWidth(widthPt: Float) {
        _uiState.update { it.copy(highlightStrokeWidthPt = widthPt.coerceIn(6f, 32f)) }
    }

    fun setFontSize(sizePt: Float, fromContinuousDrag: Boolean = false) {
        val clamped = sizePt.coerceIn(8f, 48f)
        _uiState.update { state ->
            val activeTextId = state.selectedTextId
            val pageIdx = state.currentPageIndex
            val currentPage = state.annotationsByPage[pageIdx] ?: PageAnnotationState()

            if (activeTextId != null && currentPage.texts.any { it.id == activeTextId }) {
                val basePage = ensureSnapshotForContinuousEdit(currentPage, fromContinuousDrag)
                val updatedTexts = basePage.texts.map { item ->
                    if (item.id == activeTextId) item.copy(fontSizePt = clamped) else item
                }
                state.copy(
                    selectedFontSizePt = clamped,
                    annotationsByPage = state.annotationsByPage + (pageIdx to basePage.copy(texts = updatedTexts))
                )
            } else {
                state.copy(selectedFontSizePt = clamped)
            }
        }
    }

    fun toggleTextWhiteBackground() {
        _uiState.update { state ->
            val newFlag = !state.textWhiteBackground
            val activeTextId = state.selectedTextId
            val pageIdx = state.currentPageIndex
            val currentPage = state.annotationsByPage[pageIdx] ?: PageAnnotationState()

            if (activeTextId != null && currentPage.texts.any { it.id == activeTextId }) {
                val pushed = pushUndoSnapshot(currentPage)
                val updatedTexts = pushed.texts.map { item ->
                    if (item.id == activeTextId) item.copy(hasWhiteBackground = newFlag) else item
                }
                state.copy(
                    textWhiteBackground = newFlag,
                    annotationsByPage = state.annotationsByPage + (pageIdx to pushed.copy(texts = updatedTexts))
                )
            } else {
                state.copy(textWhiteBackground = newFlag)
            }
        }
    }

    fun setSignatureWidth(widthNorm: Float, fromContinuousDrag: Boolean = false) {
        val clamped = widthNorm.coerceIn(0.08f, 0.75f)
        _uiState.update { state ->
            val activeSigId = state.selectedSignatureId
            val pageIdx = state.currentPageIndex
            val currentPage = state.annotationsByPage[pageIdx] ?: PageAnnotationState()

            if (activeSigId != null && currentPage.signatures.any { it.id == activeSigId }) {
                val basePage = ensureSnapshotForContinuousEdit(currentPage, fromContinuousDrag)
                val updatedSigs = basePage.signatures.map { sig ->
                    if (sig.id == activeSigId) sig.copy(widthNormalized = clamped) else sig
                }
                state.copy(
                    signatureWidthNorm = clamped,
                    annotationsByPage = state.annotationsByPage + (pageIdx to basePage.copy(signatures = updatedSigs))
                )
            } else {
                state.copy(signatureWidthNorm = clamped)
            }
        }
    }

    fun addStroke(points: List<NormalizedPoint>) {
        if (points.isEmpty()) return
        val strokeId = UUID.randomUUID().toString()
        _uiState.update { state ->
            val pageIdx = state.currentPageIndex
            val current = state.annotationsByPage[pageIdx] ?: PageAnnotationState()
            val pushed = pushUndoSnapshot(current)
            val isHighlighter = state.toolMode == AnnotateToolMode.HIGHLIGHT
            val widthPt = if (isHighlighter) {
                state.highlightStrokeWidthPt
            } else {
                state.drawStrokeWidthPt
            }
            val newStroke = DrawStroke(
                id = strokeId,
                points = points,
                colorArgb = state.selectedColorArgb,
                strokeWidthPt = widthPt,
                isHighlighter = isHighlighter
            )
            val updatedPage = pushed.copy(strokes = pushed.strokes + newStroke)
            state.copy(
                annotationsByPage = state.annotationsByPage + (pageIdx to updatedPage)
            )
        }
    }

    fun addTextAnnotation(
        normalizedX: Float,
        normalizedY: Float,
        text: String,
        fontSizePt: Float,
        hasWhiteBackground: Boolean
    ) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val textId = UUID.randomUUID().toString()
        _uiState.update { state ->
            val pageIdx = state.currentPageIndex
            val current = state.annotationsByPage[pageIdx] ?: PageAnnotationState()
            val pushed = pushUndoSnapshot(current)
            val newText = TextAnnotationItem(
                id = textId,
                x = normalizedX.coerceIn(0.01f, 0.96f),
                y = normalizedY.coerceIn(0.03f, 0.98f),
                text = trimmed,
                colorArgb = state.selectedColorArgb,
                fontSizePt = fontSizePt.coerceIn(8f, 48f),
                hasWhiteBackground = hasWhiteBackground
            )
            val updatedPage = pushed.copy(texts = pushed.texts + newText)
            state.copy(
                toolMode = AnnotateToolMode.TEXT,
                selectedFontSizePt = newText.fontSizePt,
                textWhiteBackground = hasWhiteBackground,
                selectedTextId = textId,
                selectedSignatureId = null,
                annotationsByPage = state.annotationsByPage + (pageIdx to updatedPage)
            )
        }
    }

    fun selectText(textId: String?) {
        continuousEditSnapshotPushed = false
        _uiState.update { state ->
            val found = textId?.let { id ->
                state.currentPageAnnotations.texts.firstOrNull { it.id == id }
            }
            if (found != null) {
                state.copy(
                    selectedTextId = found.id,
                    selectedSignatureId = null,
                    selectedColorArgb = found.colorArgb,
                    selectedFontSizePt = found.fontSizePt,
                    textWhiteBackground = found.hasWhiteBackground
                )
            } else {
                state.copy(selectedTextId = null)
            }
        }
    }

    fun beginDragText(textId: String) {
        _uiState.update { state ->
            val pageIdx = state.currentPageIndex
            val current = state.annotationsByPage[pageIdx] ?: return@update state
            val found = current.texts.firstOrNull { it.id == textId } ?: return@update state
            val pushed = pushUndoSnapshot(current)
            state.copy(
                selectedTextId = found.id,
                selectedSignatureId = null,
                selectedColorArgb = found.colorArgb,
                selectedFontSizePt = found.fontSizePt,
                textWhiteBackground = found.hasWhiteBackground,
                annotationsByPage = state.annotationsByPage + (pageIdx to pushed)
            )
        }
    }

    fun dragTextBy(textId: String, deltaNormX: Float, deltaNormY: Float) {
        _uiState.update { state ->
            val pageIdx = state.currentPageIndex
            val current = state.annotationsByPage[pageIdx] ?: return@update state
            val updatedTexts = current.texts.map { item ->
                if (item.id == textId) {
                    item.copy(
                        x = (item.x + deltaNormX).coerceIn(0.01f, 0.96f),
                        y = (item.y + deltaNormY).coerceIn(0.03f, 0.98f)
                    )
                } else {
                    item
                }
            }
            state.copy(
                annotationsByPage = state.annotationsByPage + (pageIdx to current.copy(texts = updatedTexts))
            )
        }
    }

    fun updateSelectedTextContent(newText: String, newWhiteBg: Boolean) {
        val trimmed = newText.trim()
        if (trimmed.isEmpty()) return
        _uiState.update { state ->
            val activeId = state.selectedTextId ?: return@update state
            val pageIdx = state.currentPageIndex
            val current = state.annotationsByPage[pageIdx] ?: return@update state
            val pushed = pushUndoSnapshot(current)
            val updatedTexts = pushed.texts.map { item ->
                if (item.id == activeId) {
                    item.copy(text = trimmed, hasWhiteBackground = newWhiteBg)
                } else {
                    item
                }
            }
            state.copy(
                textWhiteBackground = newWhiteBg,
                annotationsByPage = state.annotationsByPage + (pageIdx to pushed.copy(texts = updatedTexts))
            )
        }
    }

    fun deleteSelectedText() {
        _uiState.update { state ->
            val activeId = state.selectedTextId ?: return@update state
            val pageIdx = state.currentPageIndex
            val current = state.annotationsByPage[pageIdx] ?: return@update state
            val pushed = pushUndoSnapshot(current)
            val updatedPage = pushed.copy(
                texts = pushed.texts.filterNot { it.id == activeId }
            )
            state.copy(
                selectedTextId = null,
                annotationsByPage = state.annotationsByPage + (pageIdx to updatedPage)
            )
        }
    }

    fun saveSignatureAndPlace(signatureData: SavedSignatureData) {
        viewModelScope.launch {
            preferencesRepo.saveSignature(signatureData)
            placeSignatureInternal(
                signatureData = signatureData,
                centerX = 0.5f,
                centerY = 0.75f
            )
        }
    }

    fun placeSavedSignature(centerX: Float = 0.5f, centerY: Float = 0.75f) {
        val saved = savedSignature.value ?: return
        placeSignatureInternal(saved, centerX, centerY)
    }

    private fun placeSignatureInternal(
        signatureData: SavedSignatureData,
        centerX: Float,
        centerY: Float
    ) {
        val sigId = UUID.randomUUID().toString()
        _uiState.update { state ->
            val pageIdx = state.currentPageIndex
            val current = state.annotationsByPage[pageIdx] ?: PageAnnotationState()
            val pushed = pushUndoSnapshot(current)
            val newSig = SignatureOverlayItem(
                id = sigId,
                centerX = centerX.coerceIn(0.1f, 0.9f),
                centerY = centerY.coerceIn(0.1f, 0.9f),
                widthNormalized = state.signatureWidthNorm.coerceIn(0.08f, 0.75f),
                aspectRatio = signatureData.aspectRatio,
                colorArgb = state.selectedColorArgb,
                strokeWidthPt = 2.2f,
                strokes = signatureData.strokes
            )
            val updatedPage = pushed.copy(signatures = pushed.signatures + newSig)
            state.copy(
                toolMode = AnnotateToolMode.SIGNATURE,
                selectedSignatureId = sigId,
                selectedTextId = null,
                annotationsByPage = state.annotationsByPage + (pageIdx to updatedPage)
            )
        }
    }

    fun selectSignature(sigId: String?) {
        continuousEditSnapshotPushed = false
        _uiState.update { state ->
            val found = sigId?.let { id ->
                state.currentPageAnnotations.signatures.firstOrNull { it.id == id }
            }
            if (found != null) {
                state.copy(
                    selectedSignatureId = found.id,
                    selectedTextId = null,
                    selectedColorArgb = found.colorArgb,
                    signatureWidthNorm = found.widthNormalized
                )
            } else {
                state.copy(selectedSignatureId = null)
            }
        }
    }

    fun beginDragSignature(sigId: String) {
        _uiState.update { state ->
            val pageIdx = state.currentPageIndex
            val current = state.annotationsByPage[pageIdx] ?: return@update state
            val found = current.signatures.firstOrNull { it.id == sigId } ?: return@update state
            val pushed = pushUndoSnapshot(current)
            state.copy(
                selectedSignatureId = found.id,
                selectedTextId = null,
                selectedColorArgb = found.colorArgb,
                signatureWidthNorm = found.widthNormalized,
                annotationsByPage = state.annotationsByPage + (pageIdx to pushed)
            )
        }
    }

    fun dragSignatureBy(sigId: String, deltaNormX: Float, deltaNormY: Float) {
        _uiState.update { state ->
            val pageIdx = state.currentPageIndex
            val current = state.annotationsByPage[pageIdx] ?: return@update state
            val updatedSigs = current.signatures.map { sig ->
                if (sig.id == sigId) {
                    sig.copy(
                        centerX = (sig.centerX + deltaNormX).coerceIn(0.05f, 0.95f),
                        centerY = (sig.centerY + deltaNormY).coerceIn(0.05f, 0.95f)
                    )
                } else {
                    sig
                }
            }
            state.copy(
                annotationsByPage = state.annotationsByPage + (pageIdx to current.copy(signatures = updatedSigs))
            )
        }
    }

    fun deleteSelectedSignature() {
        _uiState.update { state ->
            val activeId = state.selectedSignatureId ?: return@update state
            val pageIdx = state.currentPageIndex
            val current = state.annotationsByPage[pageIdx] ?: return@update state
            val pushed = pushUndoSnapshot(current)
            val updatedPage = pushed.copy(
                signatures = pushed.signatures.filterNot { it.id == activeId }
            )
            state.copy(
                selectedSignatureId = null,
                annotationsByPage = state.annotationsByPage + (pageIdx to updatedPage)
            )
        }
    }

    fun undoOnCurrentPage() {
        continuousEditSnapshotPushed = false
        _uiState.update { state ->
            val pageIdx = state.currentPageIndex
            val current = state.annotationsByPage[pageIdx] ?: return@update state
            val previousSnapshot = current.undoStack.lastOrNull() ?: return@update state
            val currentSnapshot = current.toSnapshot()
            val updatedPage = PageAnnotationState(
                strokes = previousSnapshot.strokes,
                texts = previousSnapshot.texts,
                signatures = previousSnapshot.signatures,
                undoStack = current.undoStack.dropLast(1),
                redoStack = (current.redoStack + currentSnapshot).takeLast(MAX_UNDO_STEPS)
            )
            state.copy(
                selectedTextId = null,
                selectedSignatureId = null,
                annotationsByPage = state.annotationsByPage + (pageIdx to updatedPage)
            )
        }
    }

    fun redoOnCurrentPage() {
        continuousEditSnapshotPushed = false
        _uiState.update { state ->
            val pageIdx = state.currentPageIndex
            val current = state.annotationsByPage[pageIdx] ?: return@update state
            val nextSnapshot = current.redoStack.lastOrNull() ?: return@update state
            val currentSnapshot = current.toSnapshot()
            val updatedPage = PageAnnotationState(
                strokes = nextSnapshot.strokes,
                texts = nextSnapshot.texts,
                signatures = nextSnapshot.signatures,
                undoStack = (current.undoStack + currentSnapshot).takeLast(MAX_UNDO_STEPS),
                redoStack = current.redoStack.dropLast(1)
            )
            state.copy(
                selectedTextId = null,
                selectedSignatureId = null,
                annotationsByPage = state.annotationsByPage + (pageIdx to updatedPage)
            )
        }
    }

    fun clearCurrentPage() {
        continuousEditSnapshotPushed = false
        _uiState.update { state ->
            val pageIdx = state.currentPageIndex
            val current = state.annotationsByPage[pageIdx] ?: return@update state
            if (!current.hasChanges) return@update state
            val pushed = pushUndoSnapshot(current)
            val clearedPage = pushed.copy(
                strokes = emptyList(),
                texts = emptyList(),
                signatures = emptyList()
            )
            state.copy(
                selectedTextId = null,
                selectedSignatureId = null,
                annotationsByPage = state.annotationsByPage + (pageIdx to clearedPage)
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

    private fun pushUndoSnapshot(current: PageAnnotationState): PageAnnotationState {
        return current.copy(
            undoStack = (current.undoStack + current.toSnapshot()).takeLast(MAX_UNDO_STEPS),
            redoStack = emptyList()
        )
    }

    private fun ensureSnapshotForContinuousEdit(
        current: PageAnnotationState,
        fromContinuousDrag: Boolean
    ): PageAnnotationState {
        return if (!fromContinuousDrag) {
            pushUndoSnapshot(current)
        } else if (!continuousEditSnapshotPushed) {
            continuousEditSnapshotPushed = true
            pushUndoSnapshot(current)
        } else {
            current
        }
    }

    override fun onCleared() {
        super.onCleared()
        renderController.closeBlocking()
    }

    companion object {
        private const val MAX_UNDO_STEPS = 30
    }
}
