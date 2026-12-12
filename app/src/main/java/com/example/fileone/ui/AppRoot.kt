package com.example.fileone.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.fileone.data.storage.AccessLevel
import com.example.fileone.ui.browser.BrowserScreen
import com.example.fileone.ui.permission.PermissionScreen
import com.example.fileone.ui.permission.PermissionViewModel

@Composable
fun AppRoot(viewModel: PermissionViewModel = hiltViewModel()) {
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
    } else {
        val context = androidx.compose.ui.platform.LocalContext.current
        BrowserScreen(
            accessLevel = state.level,
            onGrantAllFiles = { context.startActivity(viewModel.allFilesAccessIntent()) },
        )
    }
}
