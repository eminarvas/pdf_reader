package com.pdfduzenleyici.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.compose.rememberNavController
import com.pdfduzenleyici.app.ui.navigation.AppNavHost
import com.pdfduzenleyici.app.ui.theme.PdfDuzenleyiciTheme
import com.pdfduzenleyici.app.viewmodel.MainViewModel

class MainActivity : ComponentActivity() {

    private val mainViewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }

        setContent {
            val isDarkTheme by mainViewModel.isDarkTheme.collectAsState()
            val navController = rememberNavController()

            PdfDuzenleyiciTheme(darkTheme = isDarkTheme) {
                AppNavHost(
                    navController = navController,
                    mainViewModel = mainViewModel
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val dataUri = intent.data
            if (dataUri != null) {
                mainViewModel.setExternalPdfUri(dataUri)
            }
        }
    }
}
