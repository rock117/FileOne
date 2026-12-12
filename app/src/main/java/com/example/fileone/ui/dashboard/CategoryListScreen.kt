package com.example.fileone.ui.dashboard

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.fileone.R
import com.example.fileone.domain.model.FileCategory
import com.example.fileone.domain.model.FileItem
import com.example.fileone.ui.browser.DeleteConfirmDialog
import com.example.fileone.ui.browser.FileListRow
import com.example.fileone.ui.browser.QuickActionSheet
import com.example.fileone.ui.browser.SheetAction
import com.example.fileone.ui.ops.AppChooserDialog
import com.example.fileone.ui.ops.shareFiles

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryListScreen(
    onBack: () -> Unit,
    viewModel: CategoryListViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var sheetItem by remember { mutableStateOf<FileItem?>(null) }

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeMessage()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.preview_back),
                        )
                    }
                },
                title = { Text(titleFor(state.key)) },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                state.isLoading -> CircularProgressIndicator(Modifier.align(Alignment.Center))

                state.error != null -> Text(
                    text = state.error.orEmpty(),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(32.dp),
                    color = MaterialTheme.colorScheme.error,
                )

                state.items.isEmpty() -> Text(
                    text = stringResource(R.string.dashboard_category_empty),
                    modifier = Modifier.align(Alignment.Center),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    items(state.items, key = { it.path }) { item ->
                        FileListRow(
                            item = item,
                            selected = false,
                            thumbnailsEnabled = true,
                            onClick = { viewModel.open(item) },
                            onLongClick = { sheetItem = item },
                        )
                    }
                }
            }
        }
    }

    sheetItem?.let { item ->
        QuickActionSheet(
            items = listOf(item),
            onDismiss = { sheetItem = null },
            onOpen = { viewModel.open(it) },
            onShare = { shareFiles(context, it) },
            onRename = {},
            onCopy = {},
            onCut = {},
            onMoveTo = {},
            onDelete = { viewModel.showDelete(it) },
            onProperties = {},
            onBatchRename = {},
            actions = setOf(SheetAction.OPEN, SheetAction.SHARE, SheetAction.DELETE),
        )
    }

    state.deleteTargets?.let { targets ->
        DeleteConfirmDialog(
            items = targets,
            onDeleteToTrash = { viewModel.confirmDelete(targets, false) },
            onDeletePermanent = { viewModel.confirmDelete(targets, true) },
            onDismiss = viewModel::dismissDelete,
        )
    }

    state.chooser?.let { chooser ->
        AppChooserDialog(
            choices = chooser.choices,
            onPick = viewModel::chooseApp,
            onDismiss = viewModel::dismissChooser,
        )
    }
}

@Composable
private fun titleFor(key: String): String = when (key) {
    CATEGORY_RECENT -> stringResource(R.string.dashboard_recent)
    FileCategory.IMAGE.name.lowercase() -> stringResource(R.string.category_image)
    FileCategory.VIDEO.name.lowercase() -> stringResource(R.string.category_video)
    FileCategory.AUDIO.name.lowercase() -> stringResource(R.string.category_audio)
    FileCategory.DOCUMENT.name.lowercase() -> stringResource(R.string.category_document)
    FileCategory.APK.name.lowercase() -> stringResource(R.string.category_apk)
    else -> stringResource(R.string.dashboard_categories)
}
