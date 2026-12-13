package com.example.fileone.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.fileone.data.storage.AccessLevel
import com.example.fileone.ui.analysis.AnalysisScreen
import com.example.fileone.ui.apps.AppsScreen
import com.example.fileone.ui.lan.LanTransferScreen
import com.example.fileone.ui.zip.ZipBrowserScreen
import com.example.fileone.ui.browser.BrowserScreen
import com.example.fileone.ui.dashboard.CategoryListScreen
import com.example.fileone.ui.dashboard.DashboardScreen
import com.example.fileone.ui.favorites.FavoritesScreen
import com.example.fileone.ui.permission.PermissionScreen
import com.example.fileone.ui.permission.PermissionViewModel
import com.example.fileone.ui.preview.ImagePreviewScreen
import com.example.fileone.ui.received.ReceivedScreen
import com.example.fileone.ui.preview.TextPreviewScreen
import com.example.fileone.ui.search.SearchScreen
import com.example.fileone.ui.settings.SettingsScreen
import com.example.fileone.ui.trash.TrashScreen
import com.example.fileone.ui.theme.Motion

private const val ROUTE_DASHBOARD = "dashboard"
private const val ROUTE_BROWSER = "browser"
private const val ROUTE_SEARCH = "search"
private const val ROUTE_ANALYSIS = "analysis"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_FAVORITES = "favorites"
private const val ROUTE_CATEGORY = "category"
private const val ROUTE_TRASH = "trash"
private const val ROUTE_RECEIVED = "received"
private const val ROUTE_LAN = "lan"
private const val ROUTE_APPS = "apps"
private const val ROUTE_ZIP = "zip"
private const val ROUTE_PREVIEW_TEXT = "preview_text"
private const val ROUTE_PREVIEW_IMAGE = "preview_image"
private const val ARG_PATH = "path"
private const val ARG_KEY = "key"
private const val KEY_REVEAL = "revealPath"
private const val KEY_OPEN = "openPath"

@Composable
fun AppRoot(
    initialOpenPath: String? = null,
    viewModel: PermissionViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    if (state.level == AccessLevel.NONE) {
        PermissionScreen(
            state = state,
            mediaPermissions = viewModel.startupPermissions(),
            allFilesIntent = viewModel::allFilesAccessIntent,
            onRefresh = viewModel::refresh,
        )
        return
    }

    val navController = rememberNavController()
    val context = androidx.compose.ui.platform.LocalContext.current

    NavHost(
        navController = navController,
        startDestination = ROUTE_DASHBOARD,
        enterTransition = { androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(Motion.FAST)) },
        exitTransition = { androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(Motion.FAST)) },
    ) {
        composable(ROUTE_DASHBOARD) {
            DashboardScreen(
                onOpenCategory = { key -> navController.navigate("$ROUTE_CATEGORY/$key") },
                onOpenDirectory = { path ->
                    navController.navigate("$ROUTE_BROWSER?$ARG_PATH=${Uri.encode(path)}")
                },
                onOpenBrowser = { navController.navigate(ROUTE_BROWSER) },
                onOpenAnalysis = { navController.navigate(ROUTE_ANALYSIS) },
                onOpenFavorites = { navController.navigate(ROUTE_FAVORITES) },
                onOpenReceived = { navController.navigate(ROUTE_RECEIVED) },
            )
        }

        composable(
            route = "$ROUTE_BROWSER?$ARG_PATH={$ARG_PATH}",
            arguments = listOf(
                navArgument(ARG_PATH) {
                    type = NavType.StringType
                    defaultValue = ""
                },
            ),
        ) { entry ->
            val argPath = entry.arguments?.getString(ARG_PATH).orEmpty().ifEmpty { null }
            val openPath by entry.savedStateHandle
                .getStateFlow<String?>(KEY_OPEN, null)
                .collectAsStateWithLifecycle()
            val revealPath by entry.savedStateHandle
                .getStateFlow<String?>(KEY_REVEAL, null)
                .collectAsStateWithLifecycle()

            BrowserScreen(
                accessLevel = state.level,
                onGrantAllFiles = { context.startActivity(viewModel.allFilesAccessIntent()) },
                onOpenSearch = { path ->
                    navController.navigate("$ROUTE_SEARCH/${Uri.encode(path)}")
                },
                onOpenPreview = { route, path ->
                    navController.navigate("$route/${Uri.encode(path)}")
                },
                onOpenAnalysis = { navController.navigate(ROUTE_ANALYSIS) },
                onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                onOpenFavorites = { navController.navigate(ROUTE_FAVORITES) },
                onOpenTrash = { navController.navigate(ROUTE_TRASH) },
                onOpenLan = { navController.navigate(ROUTE_LAN) },
                onOpenApps = { navController.navigate(ROUTE_APPS) },
                onOpenZip = { path -> navController.navigate("$ROUTE_ZIP/${Uri.encode(path)}") },
                openPath = openPath ?: argPath ?: initialOpenPath,
                onOpenConsumed = { entry.savedStateHandle[KEY_OPEN] = null },
                revealPath = revealPath,
                onRevealConsumed = { entry.savedStateHandle[KEY_REVEAL] = null },
            )
        }

        composable(
            route = "$ROUTE_CATEGORY/{$ARG_KEY}",
            arguments = listOf(navArgument(ARG_KEY) { type = NavType.StringType }),
        ) {
            CategoryListScreen(onBack = { navController.popBackStack() })
        }

        composable(ROUTE_FAVORITES) {
            FavoritesScreen(
                onBack = { navController.popBackStack() },
                onOpenDirectory = { path ->
                    navController.navigate("$ROUTE_BROWSER?$ARG_PATH=${Uri.encode(path)}")
                },
            )
        }

        composable(ROUTE_SETTINGS) {
            SettingsScreen(onBack = { navController.popBackStack() })
        }

        composable(ROUTE_LAN) {
            LanTransferScreen(onBack = { navController.popBackStack() })
        }

        composable(ROUTE_APPS) {
            AppsScreen(onBack = { navController.popBackStack() })
        }

        composable(
            route = "$ROUTE_ZIP/{$ARG_PATH}",
            arguments = listOf(navArgument(ARG_PATH) { type = NavType.StringType }),
        ) {
            ZipBrowserScreen(onBack = { navController.popBackStack() })
        }

        composable(ROUTE_RECEIVED) {
            ReceivedScreen(onBack = { navController.popBackStack() })
        }

        composable(ROUTE_TRASH) {
            TrashScreen(onBack = { navController.popBackStack() })
        }

        composable(ROUTE_ANALYSIS) {
            AnalysisScreen(onBack = { navController.popBackStack() })
        }

        composable(
            route = "$ROUTE_PREVIEW_TEXT/{$ARG_PATH}",
            arguments = listOf(navArgument(ARG_PATH) { type = NavType.StringType }),
        ) {
            TextPreviewScreen(onBack = { navController.popBackStack() })
        }

        composable(
            route = "$ROUTE_PREVIEW_IMAGE/{$ARG_PATH}",
            arguments = listOf(navArgument(ARG_PATH) { type = NavType.StringType }),
        ) {
            ImagePreviewScreen(onBack = { navController.popBackStack() })
        }

        composable(
            route = "$ROUTE_SEARCH/{$ARG_PATH}",
            arguments = listOf(navArgument(ARG_PATH) { type = NavType.StringType }),
        ) {
            SearchScreen(
                onBack = { navController.popBackStack() },
                onOpenDirectory = { path ->
                    navController.navigate("$ROUTE_BROWSER?$ARG_PATH=${Uri.encode(path)}")
                },
                onRevealFile = { path ->
                    navController.previousBackStackEntry?.savedStateHandle?.set(KEY_REVEAL, path)
                    navController.popBackStack()
                },
            )
        }
    }
}
