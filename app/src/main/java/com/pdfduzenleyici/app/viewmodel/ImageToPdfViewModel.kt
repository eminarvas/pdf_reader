package com.pdfduzenleyici.app.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pdfduzenleyici.app.data.model.SelectedImageItem
import com.pdfduzenleyici.app.data.pdf.PdfBoxOperations
import com.pdfduzenleyici.app.data.pdf.UriFileHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class ImageToPdfUiState(
    val images: List<SelectedImageItem> = emptyList(),
    val useMargins: Boolean = true,
    val isBusy: Boolean = false,
    val busyMessage: String = ""
)

class ImageToPdfViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val _uiState = MutableStateFlow(ImageToPdfUiState())
    val uiState: StateFlow<ImageToPdfUiState> = _uiState.asStateFlow()

    fun addImages(uris: List<Uri>, onError: (String) -> Unit) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(isBusy = true, busyMessage = "Görseller yükleniyor...")
            }
            val loaded = ArrayList<SelectedImageItem>()
            var skipped = 0

            for (uri in uris) {
                try {
                    val name = UriFileHelper.resolveDisplayName(appContext, uri, "Gorsel.jpg")
                    val thumb = UriFileHelper.decodeSampledBitmap(appContext, uri, maxDimension = 260)
                    if (thumb != null) {
                        loaded.add(
                            SelectedImageItem(
                                id = UUID.randomUUID().toString(),
                                uri = uri,
                                displayName = name,
                                previewBitmap = thumb
                            )
                        )
                    } else {
                        skipped++
                    }
                } catch (_: Exception) {
                    skipped++
                }
            }

            _uiState.update { state ->
                state.copy(
                    images = state.images + loaded,
                    isBusy = false,
                    busyMessage = ""
                )
            }
            if (skipped > 0) {
                onError("$skipped görsel okunamadığı için atlandı.")
            }
        }
    }

    fun toggleMargins() {
        _uiState.update { it.copy(useMargins = !it.useMargins) }
    }

    fun moveUp(index: Int) {
        _uiState.update { state ->
            if (index !in 1 until state.images.size) return@update state
            val list = state.images.toMutableList()
            val item = list.removeAt(index)
            list.add(index - 1, item)
            state.copy(images = list)
        }
    }

    fun moveDown(index: Int) {
        _uiState.update { state ->
            if (index !in 0 until state.images.size - 1) return@update state
            val list = state.images.toMutableList()
            val item = list.removeAt(index)
            list.add(index + 1, item)
            state.copy(images = list)
        }
    }

    fun removeImage(id: String) {
        _uiState.update { state ->
            state.copy(images = state.images.filterNot { it.id == id })
        }
    }

    fun clearAll() {
        _uiState.update { it.copy(images = emptyList()) }
    }

    fun createPdfFromImages(
        outputUri: Uri,
        onSuccess: (Uri) -> Unit,
        onError: (String) -> Unit
    ) {
        val snapshot = _uiState.value
        if (snapshot.images.isEmpty()) {
            onError("Dönüştürmek için en az bir görsel seçmelisiniz.")
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(isBusy = true, busyMessage = "Görseller A4 PDF'e dönüştürülüyor...")
            }
            try {
                PdfBoxOperations.convertImagesToPdf(
                    context = appContext,
                    imageUris = snapshot.images.map { it.uri },
                    useMargins = snapshot.useMargins,
                    outputUri = outputUri
                )
                _uiState.update { it.copy(isBusy = false, busyMessage = "") }
                onSuccess(outputUri)
            } catch (e: Exception) {
                _uiState.update { it.copy(isBusy = false, busyMessage = "") }
                onError(e.localizedMessage ?: "PDF oluşturulurken hata meydana geldi.")
            }
        }
    }
}
