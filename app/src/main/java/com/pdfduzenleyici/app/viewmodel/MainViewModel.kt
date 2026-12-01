package com.pdfduzenleyici.app.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pdfduzenleyici.app.PdfApplication
import com.pdfduzenleyici.app.data.model.RecentPdfItem
import com.pdfduzenleyici.app.data.pdf.UriFileHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = (application as PdfApplication).preferencesRepository

    val isDarkTheme: StateFlow<Boolean> = repo.isDarkTheme.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = false
    )

    val recentPdfs: StateFlow<List<RecentPdfItem>> = repo.recentPdfs.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    private val _pendingExternalPdfUri = MutableStateFlow<Uri?>(null)
    val pendingExternalPdfUri: StateFlow<Uri?> = _pendingExternalPdfUri.asStateFlow()

    fun toggleTheme() {
        viewModelScope.launch {
            repo.setDarkTheme(!isDarkTheme.value)
        }
    }

    fun recordOpenedPdf(uri: Uri) {
        val appContext = getApplication<Application>().applicationContext
        viewModelScope.launch {
            UriFileHelper.tryTakePersistableReadPermission(appContext, uri)
            val name = UriFileHelper.resolveDisplayName(appContext, uri)
            repo.addOrUpdateRecentPdf(
                RecentPdfItem(
                    uriString = uri.toString(),
                    displayName = name,
                    openedAtMillis = System.currentTimeMillis()
                )
            )
        }
    }

    fun removeRecent(uriString: String) {
        viewModelScope.launch {
            repo.removeRecentPdf(uriString)
        }
    }

    fun clearAllRecents() {
        viewModelScope.launch {
            repo.clearAllRecentPdfs()
        }
    }

    fun setExternalPdfUri(uri: Uri?) {
        if (uri != null) {
            recordOpenedPdf(uri)
        }
        _pendingExternalPdfUri.value = uri
    }

    fun consumeExternalPdfUri() {
        _pendingExternalPdfUri.value = null
    }
}
