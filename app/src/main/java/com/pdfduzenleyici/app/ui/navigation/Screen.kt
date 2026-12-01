package com.pdfduzenleyici.app.ui.navigation

import android.net.Uri
import android.util.Base64

sealed class Screen(val route: String) {
    data object Home : Screen("home")
    data object Merge : Screen("merge")
    data object ImageToPdf : Screen("image_to_pdf")

    data object Reader : Screen("reader?uri={uri}") {
        fun createRoute(uri: Uri): String = "reader?uri=${encodeUri(uri)}"
    }

    data object PageEditor : Screen("page_editor?uri={uri}") {
        fun createRoute(uri: Uri? = null): String {
            val encoded = uri?.let { encodeUri(it) } ?: ""
            return "page_editor?uri=$encoded"
        }
    }

    data object Annotate : Screen("annotate?uri={uri}&page={page}") {
        fun createRoute(uri: Uri, initialPage: Int = 0): String {
            return "annotate?uri=${encodeUri(uri)}&page=$initialPage"
        }
    }

    companion object {
        private const val BASE64_FLAGS =
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING

        fun encodeUri(uri: Uri): String {
            return Base64.encodeToString(
                uri.toString().toByteArray(Charsets.UTF_8),
                BASE64_FLAGS
            )
        }

        fun decodeUriOrNull(encoded: String?): Uri? {
            if (encoded.isNullOrBlank()) return null
            return runCatching {
                val decodedBytes = Base64.decode(encoded, BASE64_FLAGS)
                Uri.parse(String(decodedBytes, Charsets.UTF_8))
            }.getOrNull()
        }
    }
}
