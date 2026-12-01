package com.pdfduzenleyici.app.viewmodel

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pdfduzenleyici.app.data.pdf.PdfRenderController
import com.pdfduzenleyici.app.data.pdf.UriFileHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PdfReaderUiState(
    val isLoading: Boolean = true,
    val isSharing: Boolean = false,
    val errorMessage: String? = null,
    val documentName: String = "Belge.pdf",
    val pageCount: Int = 0,
    val isNightMode: Boolean = false,
    val isControlsVisible: Boolean = true
)

class PdfReaderViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val renderController = PdfRenderController(appContext)

    private val _uiState = MutableStateFlow(PdfReaderUiState())
    val uiState: StateFlow<PdfReaderUiState> = _uiState.asStateFlow()

    private var loadedUriString: String? = null

    fun loadPdf(uri: Uri) {
        if (loadedUriString == uri.toString() && _uiState.value.pageCount > 0) return
        loadedUriString = uri.toString()

        viewModelScope.launch {
            _uiState.update {
                it.copy(isLoading = true, errorMessage = null)
            }
            try {
                val name = UriFileHelper.resolveDisplayName(appContext, uri)
                val count = renderController.open(uri)
                if (count <= 0) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            documentName = name,
                            errorMessage = "Bu PDF dosyasında görüntülenecek sayfa bulunamadı."
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            documentName = name,
                            pageCount = count,
                            errorMessage = null
                        )
                    }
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

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap? {
        return renderController.renderPage(pageIndex, targetWidthPx)
    }

    suspend fun getPageAspectRatio(pageIndex: Int): Float {
        return renderController.getPageAspectRatio(pageIndex)
    }

    fun toggleNightMode() {
        _uiState.update { it.copy(isNightMode = !it.isNightMode) }
    }

    fun toggleControls() {
        _uiState.update { it.copy(isControlsVisible = !it.isControlsVisible) }
    }

    fun sharePdf(
        uri: Uri,
        onShareReady: (Intent) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSharing = true) }
            try {
                val chooser = UriFileHelper.createShareChooserIntent(
                    context = appContext,
                    sourceUri = uri,
                    displayName = _uiState.value.documentName
                )
                _uiState.update { it.copy(isSharing = false) }
                onShareReady(chooser)
            } catch (e: Exception) {
                _uiState.update { it.copy(isSharing = false) }
                onError(e.localizedMessage ?: "Paylaşım hazırlanırken hata oluştu.")
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        renderController.closeBlocking()
    }
}
