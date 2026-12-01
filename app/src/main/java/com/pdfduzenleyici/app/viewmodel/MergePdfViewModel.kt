package com.pdfduzenleyici.app.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pdfduzenleyici.app.data.model.SelectedPdfItem
import com.pdfduzenleyici.app.data.pdf.PdfBoxOperations
import com.pdfduzenleyici.app.data.pdf.UriFileHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class MergePdfUiState(
    val items: List<SelectedPdfItem> = emptyList(),
    val isBusy: Boolean = false,
    val busyMessage: String = ""
)

class MergePdfViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val _uiState = MutableStateFlow(MergePdfUiState())
    val uiState: StateFlow<MergePdfUiState> = _uiState.asStateFlow()

    fun addPdfs(uris: List<Uri>, onError: (String) -> Unit) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(isBusy = true, busyMessage = "PDF dosyaları okunuyor...")
            }
            val addedItems = ArrayList<SelectedPdfItem>()
            var failedCount = 0

            for (uri in uris) {
                try {
                    UriFileHelper.tryTakePersistableReadPermission(appContext, uri)
                    val name = UriFileHelper.resolveDisplayName(appContext, uri)
                    val pages = PdfBoxOperations.readPageCount(appContext, uri)
                    if (pages > 0) {
                        addedItems.add(
                            SelectedPdfItem(
                                id = UUID.randomUUID().toString(),
                                uri = uri,
                                displayName = name,
                                pageCount = pages
                            )
                        )
                    } else {
                        failedCount++
                    }
                } catch (_: Exception) {
                    failedCount++
                }
            }

            _uiState.update { state ->
                state.copy(
                    items = state.items + addedItems,
                    isBusy = false,
                    busyMessage = ""
                )
            }

            if (failedCount > 0) {
                onError("$failedCount dosya okunamadığı için eklenemedi.")
            }
        }
    }

    fun moveUp(index: Int) {
        _uiState.update { state ->
            if (index !in 1 until state.items.size) return@update state
            val mutable = state.items.toMutableList()
            val moved = mutable.removeAt(index)
            mutable.add(index - 1, moved)
            state.copy(items = mutable)
        }
    }

    fun moveDown(index: Int) {
        _uiState.update { state ->
            if (index !in 0 until state.items.size - 1) return@update state
            val mutable = state.items.toMutableList()
            val moved = mutable.removeAt(index)
            mutable.add(index + 1, moved)
            state.copy(items = mutable)
        }
    }

    fun removeItem(id: String) {
        _uiState.update { state ->
            state.copy(items = state.items.filterNot { it.id == id })
        }
    }

    fun clearAll() {
        _uiState.update { state -> state.copy(items = emptyList()) }
    }

    fun mergeToOutput(
        outputUri: Uri,
        onSuccess: (Uri) -> Unit,
        onError: (String) -> Unit
    ) {
        val currentItems = _uiState.value.items
        if (currentItems.size < 2) {
            onError("Birleştirmek için en az 2 PDF dosyası seçmelisiniz.")
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(isBusy = true, busyMessage = "PDF dosyaları birleştiriliyor...")
            }
            try {
                PdfBoxOperations.mergePdfs(
                    context = appContext,
                    sourceUris = currentItems.map { it.uri },
                    outputUri = outputUri
                )
                _uiState.update { it.copy(isBusy = false, busyMessage = "") }
                onSuccess(outputUri)
            } catch (e: Exception) {
                _uiState.update { it.copy(isBusy = false, busyMessage = "") }
                onError(e.localizedMessage ?: "PDF birleştirme sırasında hata oluştu.")
            }
        }
    }
}
