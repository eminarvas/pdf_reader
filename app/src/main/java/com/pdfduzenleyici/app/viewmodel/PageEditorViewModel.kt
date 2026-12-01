package com.pdfduzenleyici.app.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pdfduzenleyici.app.data.model.EditablePageItem
import com.pdfduzenleyici.app.data.pdf.PdfBoxOperations
import com.pdfduzenleyici.app.data.pdf.PdfRenderController
import com.pdfduzenleyici.app.data.pdf.UriFileHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class PageEditorUiState(
    val sourceUri: Uri? = null,
    val documentName: String = "Belge.pdf",
    val originalPageCount: Int = 0,
    val pages: List<EditablePageItem> = emptyList(),
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val statusMessage: String = "",
    val errorMessage: String? = null
) {
    val selectedCount: Int
        get() = pages.count { it.isSelected }

    val hasModifications: Boolean
        get() = pages.size != originalPageCount || pages.any { it.addedRotation != 0 }
}

class PageEditorViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val renderController = PdfRenderController(appContext)

    private val _uiState = MutableStateFlow(PageEditorUiState())
    val uiState: StateFlow<PageEditorUiState> = _uiState.asStateFlow()

    fun loadPdf(uri: Uri) {
        if (_uiState.value.sourceUri == uri && _uiState.value.pages.isNotEmpty()) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    sourceUri = uri,
                    isLoading = true,
                    errorMessage = null,
                    statusMessage = "Sayfalar hazırlanıyor..."
                )
            }
            try {
                UriFileHelper.tryTakePersistableReadPermission(appContext, uri)
                val name = UriFileHelper.resolveDisplayName(appContext, uri)
                val count = renderController.open(uri)
                val initialPages = (0 until count).map { index ->
                    EditablePageItem(
                        id = UUID.randomUUID().toString(),
                        originalPageIndex = index,
                        addedRotation = 0,
                        isSelected = false
                    )
                }
                _uiState.update {
                    it.copy(
                        documentName = name,
                        originalPageCount = count,
                        pages = initialPages,
                        isLoading = false,
                        statusMessage = "",
                        errorMessage = if (count == 0) "Belgede sayfa bulunamadı." else null
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        statusMessage = "",
                        errorMessage = e.localizedMessage ?: "PDF dosyası açılamadı."
                    )
                }
            }
        }
    }

    suspend fun renderThumbnail(originalPageIndex: Int): Bitmap? {
        return renderController.renderPage(originalPageIndex, targetWidthPx = 360)
    }

    fun toggleSelection(itemId: String) {
        _uiState.update { state ->
            state.copy(
                pages = state.pages.map { page ->
                    if (page.id == itemId) page.copy(isSelected = !page.isSelected) else page
                }
            )
        }
    }

    fun selectAll() {
        _uiState.update { state ->
            state.copy(pages = state.pages.map { it.copy(isSelected = true) })
        }
    }

    fun clearSelection() {
        _uiState.update { state ->
            state.copy(pages = state.pages.map { it.copy(isSelected = false) })
        }
    }

    fun rotateSelected90() {
        _uiState.update { state ->
            state.copy(
                pages = state.pages.map { page ->
                    if (page.isSelected) {
                        page.copy(addedRotation = (page.addedRotation + 90) % 360)
                    } else {
                        page
                    }
                }
            )
        }
    }

    fun deleteSelected(onWarning: (String) -> Unit) {
        val current = _uiState.value.pages
        val remaining = current.filterNot { it.isSelected }
        if (remaining.size == current.size) {
            onWarning("Silmek için önce sayfa seçin.")
            return
        }
        if (remaining.isEmpty()) {
            onWarning("Belgede en az 1 sayfa kalmalıdır.")
            return
        }
        _uiState.update { it.copy(pages = remaining) }
    }

    fun resetChanges() {
        val count = _uiState.value.originalPageCount
        if (count <= 0) return
        val restored = (0 until count).map { idx ->
            EditablePageItem(
                id = UUID.randomUUID().toString(),
                originalPageIndex = idx,
                addedRotation = 0,
                isSelected = false
            )
        }
        _uiState.update { it.copy(pages = restored) }
    }

    fun saveAllPages(
        outputUri: Uri,
        onSuccess: (Uri) -> Unit,
        onError: (String) -> Unit
    ) {
        val snapshot = _uiState.value
        val src = snapshot.sourceUri ?: return
        exportPagesInternal(
            sourceUri = src,
            pages = snapshot.pages,
            outputUri = outputUri,
            busyText = "Düzenlenen PDF kaydediliyor...",
            onSuccess = onSuccess,
            onError = onError
        )
    }

    fun exportSelectedPages(
        outputUri: Uri,
        onSuccess: (Uri) -> Unit,
        onError: (String) -> Unit
    ) {
        val snapshot = _uiState.value
        val src = snapshot.sourceUri ?: return
        val selected = snapshot.pages.filter { it.isSelected }
        if (selected.isEmpty()) {
            onError("Ayırmak için en az bir sayfa seçin.")
            return
        }
        exportPagesInternal(
            sourceUri = src,
            pages = selected,
            outputUri = outputUri,
            busyText = "Seçili sayfalar yeni PDF olarak kaydediliyor...",
            onSuccess = onSuccess,
            onError = onError
        )
    }

    private fun exportPagesInternal(
        sourceUri: Uri,
        pages: List<EditablePageItem>,
        outputUri: Uri,
        busyText: String,
        onSuccess: (Uri) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(isSaving = true, statusMessage = busyText)
            }
            try {
                PdfBoxOperations.saveEditedPages(
                    context = appContext,
                    sourceUri = sourceUri,
                    pagesToExport = pages,
                    outputUri = outputUri
                )
                _uiState.update { it.copy(isSaving = false, statusMessage = "") }
                onSuccess(outputUri)
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false, statusMessage = "") }
                onError(e.localizedMessage ?: "PDF kaydedilirken hata oluştu.")
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        renderController.closeBlocking()
    }
}
