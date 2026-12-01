package com.pdfduzenleyici.app.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.pdfduzenleyici.app.ui.screens.AnnotatePdfScreen
import com.pdfduzenleyici.app.ui.screens.HomeScreen
import com.pdfduzenleyici.app.ui.screens.ImageToPdfScreen
import com.pdfduzenleyici.app.ui.screens.MergePdfScreen
import com.pdfduzenleyici.app.ui.screens.PageEditorScreen
import com.pdfduzenleyici.app.ui.screens.PdfReaderScreen
import com.pdfduzenleyici.app.viewmodel.MainViewModel

@Composable
fun AppNavHost(
    navController: NavHostController,
    mainViewModel: MainViewModel
) {
    val isDarkTheme by mainViewModel.isDarkTheme.collectAsState()
    val recentPdfs by mainViewModel.recentPdfs.collectAsState()
    val pendingExternalUri by mainViewModel.pendingExternalPdfUri.collectAsState()

    // WhatsApp veya Dosya Yöneticisi'nden "Birlikte Aç" ile gelen PDF'i doğrudan okuyucuda aç
    LaunchedEffect(pendingExternalUri) {
        val externalUri = pendingExternalUri ?: return@LaunchedEffect
        mainViewModel.consumeExternalPdfUri()
        navController.navigate(Screen.Reader.createRoute(externalUri)) {
            launchSingleTop = true
        }
    }

    NavHost(
        navController = navController,
        startDestination = Screen.Home.route,
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
        popEnterTransition = { EnterTransition.None },
        popExitTransition = { ExitTransition.None }
    ) {
        composable(route = Screen.Home.route) {
            HomeScreen(
                isDarkTheme = isDarkTheme,
                recentPdfs = recentPdfs,
                onToggleTheme = { mainViewModel.toggleTheme() },
                onOpenPdfInReader = { uri ->
                    mainViewModel.recordOpenedPdf(uri)
                    navController.navigate(Screen.Reader.createRoute(uri))
                },
                onNavigateMerge = {
                    navController.navigate(Screen.Merge.route)
                },
                onNavigateImageToPdf = {
                    navController.navigate(Screen.ImageToPdf.route)
                },
                onNavigatePageEditor = { uri ->
                    mainViewModel.recordOpenedPdf(uri)
                    navController.navigate(Screen.PageEditor.createRoute(uri))
                },
                onNavigateAnnotate = { uri ->
                    mainViewModel.recordOpenedPdf(uri)
                    navController.navigate(Screen.Annotate.createRoute(uri, initialPage = 0))
                },
                onRemoveRecent = { uriString ->
                    mainViewModel.removeRecent(uriString)
                },
                onClearAllRecents = {
                    mainViewModel.clearAllRecents()
                }
            )
        }

        composable(
            route = Screen.Reader.route,
            arguments = listOf(
                navArgument("uri") {
                    type = NavType.StringType
                    defaultValue = ""
                }
            )
        ) { backStackEntry ->
            val parsedUri = Screen.decodeUriOrNull(backStackEntry.arguments?.getString("uri"))
            if (parsedUri == null) {
                LaunchedEffect(Unit) { navController.popBackStack() }
            } else {
                PdfReaderScreen(
                    pdfUri = parsedUri,
                    onNavigateBack = { navController.popBackStack() },
                    onNavigatePageEditor = { uri ->
                        navController.navigate(Screen.PageEditor.createRoute(uri))
                    },
                    onNavigateAnnotate = { uri, pageIdx ->
                        navController.navigate(Screen.Annotate.createRoute(uri, pageIdx))
                    }
                )
            }
        }

        composable(route = Screen.Merge.route) {
            MergePdfScreen(
                onNavigateBack = { navController.popBackStack() },
                onOpenCreatedPdf = { savedUri ->
                    mainViewModel.recordOpenedPdf(savedUri)
                    navController.navigate(Screen.Reader.createRoute(savedUri))
                }
            )
        }

        composable(route = Screen.ImageToPdf.route) {
            ImageToPdfScreen(
                onNavigateBack = { navController.popBackStack() },
                onOpenCreatedPdf = { savedUri ->
                    mainViewModel.recordOpenedPdf(savedUri)
                    navController.navigate(Screen.Reader.createRoute(savedUri))
                }
            )
        }

        composable(
            route = Screen.PageEditor.route,
            arguments = listOf(
                navArgument("uri") {
                    type = NavType.StringType
                    defaultValue = ""
                }
            )
        ) { backStackEntry ->
            val initialUri = Screen.decodeUriOrNull(backStackEntry.arguments?.getString("uri"))
            PageEditorScreen(
                initialUri = initialUri,
                onNavigateBack = { navController.popBackStack() },
                onOpenSavedPdf = { savedUri ->
                    mainViewModel.recordOpenedPdf(savedUri)
                    navController.navigate(Screen.Reader.createRoute(savedUri))
                }
            )
        }

        composable(
            route = Screen.Annotate.route,
            arguments = listOf(
                navArgument("uri") {
                    type = NavType.StringType
                    defaultValue = ""
                },
                navArgument("page") {
                    type = NavType.IntType
                    defaultValue = 0
                }
            )
        ) { backStackEntry ->
            val parsedUri = Screen.decodeUriOrNull(backStackEntry.arguments?.getString("uri"))
            val initialPage = backStackEntry.arguments?.getInt("page") ?: 0
            if (parsedUri == null) {
                LaunchedEffect(Unit) { navController.popBackStack() }
            } else {
                AnnotatePdfScreen(
                    pdfUri = parsedUri,
                    initialPage = initialPage,
                    onNavigateBack = { navController.popBackStack() },
                    onOpenSavedPdf = { savedUri ->
                        mainViewModel.recordOpenedPdf(savedUri)
                        navController.navigate(Screen.Reader.createRoute(savedUri))
                    }
                )
            }
        }
    }
}
