package com.pdfduzenleyici.app

import android.app.Application
import com.pdfduzenleyici.app.data.preferences.AppPreferencesRepository
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class PdfApplication : Application() {

    lateinit var preferencesRepository: AppPreferencesRepository
        private set

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        preferencesRepository = AppPreferencesRepository(applicationContext)
    }
}
