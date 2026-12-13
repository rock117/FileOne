package com.example.fileone.ui.browser

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.fileone.R
import com.example.fileone.data.ops.ConflictPolicy
import com.example.fileone.data.storage.AccessLevel
import com.example.fileone.domain.model.FileItem
import com.example.fileone.domain.model.SortField
import com.example.fileone.domain.model.ViewMode
import com.example.fileone.data.open.OpenOutcome
import com.example.fileone.ui.ops.AppChooserDialog
import com.example.fileone.ui.ops.shareFiles
import com.example.fileone.ui.permission.LimitedModeCard
import com.example.fileone.ui.storage.RestrictedPathCard
import com.example.fileone.ui.storage.rememberSafTreeLauncher
import kotlinx.coroutines.launch

private const val INDEX_BAR_THRESHOLD = 50
internal const val PREVIEW_TEXT = "preview_text"
internal const val PREVIEW_IMAGE = "preview_image"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(
    accessLevel: AccessLevel = AccessLevel.FULL,
    onGrantAllFiles: () -> Unit = {},
    onOpenSearch: (String) -> Unit = {},
    onOpenPreview: (String, String) -> Unit = { _, _ -> },
    onOpenAnalysis: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenFavorites: () -> Unit = {},
    onOpenTrash: () -> Unit = {},
    onOpenLan: () -> Unit = {},
    onOpenApps: () -> Unit = {},
    onOpenZip: (String) -> Unit = {},
    openPath: String? = null,
    onOpenConsumed: () -> Unit = {},
    revealPath: String? = null,
    onRevealConsumed: () -> Unit = {},
    viewModel: BrowserViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val snackbarHostState = remember { SnackbarHostState() }

    var sheetItems by remember { mutableStateOf<List<FileItem>?>(null) }

    val rootLabel = stringResource(R.string.browser_root_label)
    val crumbs = remember(state.path, state.rootPath, rootLabel) {
        buildCrumbs(state.path, state.rootPath, rootLabel)
    }

    BackHandler(enabled = state.canGoUp || state.inSelectionMode) {
        viewModel.navigateUp()
    }

    LaunchedEffect(openPath) {
        val target = openPath ?: return@LaunchedEffect
        viewModel.openDirectory(target)
        onOpenConsumed()
    }

    LaunchedEffect(revealPath) {
        val target = revealPath ?: return@LaunchedEffect
        viewModel.revealFile(target)
        onRevealConsumed()
    }

    LaunchedEffect(state.openOutcome) {
        when (val outcome = state.openOutcome) {
            null -> Unit
            is OpenOutcome.BuiltInText -> {
                onOpenPreview(PREVIEW_TEXT, outcome.path)
                viewModel.consumeOpenOutcome()
            }

            is OpenOutcome.BuiltInImage -> {
                onOpenPreview(PREVIEW_IMAGE, outcome.path)
                viewModel.consumeOpenOutcome()
            }

            is OpenOutcome.Launch -> {
                runCatching { context.startActivity(outcome.intent) }
                viewModel.consumeOpenOutcome()
            }

            is OpenOutcome.Message -> {
                snackbarHostState.showSnackbar(outcome.text)
                viewModel.consumeOpenOutcome()
            }

            is OpenOutcome.ZipArchive -> {
                onOpenZip(outcome.path)
                viewModel.consumeOpenOutcome()
            }

            is OpenOutcome.Choose -> Unit
        }
    }

    val systemTrashLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        viewModel.onSystemTrashResult(result.resultCode == android.app.Activity.RESULT_OK)
    }

    LaunchedEffect(state.pendingSystemTrash) {
        val sender = state.pendingSystemTrash ?: return@LaunchedEffect
        systemTrashLauncher.launch(
            androidx.activity.result.IntentSenderRequest.Builder(sender).build(),
        )
    }

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        val result = if (state.undoTrash.isNotEmpty()) {
            snackbarHostState.showSnackbar(
                message = message,
                actionLabel = context.getString(R.string.undo_delete),
                duration = SnackbarDuration.Long,
            )
        } else {
            snackbarHostState.showSnackbar(message)
            null
        }
        if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete()
        viewModel.consumeMessage()
    }

    LaunchedEffect(state.pendingScrollIndex) {
        val index = state.pendingScrollIndex ?: return@LaunchedEffect
        if (state.items.isEmpty()) return@LaunchedEffect
        listState.scrollToItem(index.coerceIn(0, state.items.lastIndex))
        viewModel.onScrollRestored()
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }.collect { viewModel.onScroll(it) }
    }

    val thumbnailsEnabled by remember {
        derivedStateOf { !listState.isScrollInProgress && !gridState.isScrollInProgress }
    }

    val openSheetFor: (FileItem) -> Unit = { item ->
        viewModel.selectOnly(item.path)
        sheetItems = listOf(item)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (state.inSelectionMode) {
                SelectionTopBar(
                    count = state.selection.size,
                    onExit = viewModel::clearSelection,
                    onSelectAll = viewModel::selectAll,
                )
            } else {
                BrowserTopBar(
                    title = if (state.path == state.rootPath) rootLabel else state.title,
                    canGoUp = state.canGoUp,
                    viewMode = state.viewMode,
                    includeHidden = state.includeHidden,
                    sortField = state.sort.field,
                    hasClipboard = state.clipboard != null,
                    onBack = { viewModel.navigateUp() },
                    onSort = viewModel::setSort,
                    onToggleView = {
                        viewModel.setViewMode(
                            if (state.viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST,
                        )
                    },
                    onToggleHidden = viewModel::toggleHiddenFiles,
                    onRefresh = viewModel::refresh,
                    onPaste = viewModel::paste,
                    onSearch = { onOpenSearch(state.path) },
                    onOpenAnalysis = onOpenAnalysis,
                    onOpenSettings = onOpenSettings,
                    onOpenFavorites = onOpenFavorites,
                    onOpenTrash = onOpenTrash,
                    onOpenLan = onOpenLan,
                    onOpenApps = onOpenApps,
                    isFavorite = state.path in state.favoritePaths,
                    onToggleFavorite = { viewModel.toggleFavorite(state.path) },
                )
            }
        },
        bottomBar = {
            if (state.inSelectionMode) {
                SelectionActionBar(
                    selected = state.selectedItems,
                    onCopy = { viewModel.copyToClipboard(state.selectedItems) },
                    onCut = { viewModel.cutToClipboard(state.selectedItems) },
                    onDelete = { viewModel.showDelete(state.selectedItems) },
                    onShare = { shareFiles(context, state.selectedItems) },
                    onMore = { sheetItems = state.selectedItems },
                )
            }
        },
        floatingActionButton = {
            if (!state.inSelectionMode) {
                ExtendedFloatingActionButton(
                    onClick = viewModel::showNewFolder,
                    icon = { Icon(Icons.Outlined.CreateNewFolder, contentDescription = null) },
                    text = { Text(stringResource(R.string.op_new_folder)) },
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (state.isBusy) {
                Column(Modifier.fillMaxWidth()) {
                    if (state.progress != null) {
                        LinearProgressIndicator(
                            progress = { state.progress ?: 0f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(
                        onClick = viewModel::cancelActiveWork,
                        modifier = Modifier.align(Alignment.End),
                    ) {
                        Text(stringResource(R.string.worker_ops_cancel))
                    }
                }
            }
            if (accessLevel == AccessLevel.MEDIA) {
                LimitedBanner(onGrantAllFiles)
            }
            BreadcrumbBar(
                crumbs = crumbs,
                onCrumbClick = { crumb -> viewModel.openDirectory(crumb.path) },
            )

            Box(Modifier.weight(1f)) {
                when {
                    state.isLoading -> SkeletonList()

                    state.restrictedPath != null -> RestrictedGrant(
                        path = state.restrictedPath.orEmpty(),
                        onGranted = { uri -> viewModel.grantSafAccess(state.restrictedPath.orEmpty(), uri) },
                    )

                    state.error != null -> ErrorState(
                        message = state.error.orEmpty(),
                        onRetry = viewModel::refresh,
                    )

                    state.items.isEmpty() -> EmptyState()

                    state.viewMode == ViewMode.GRID -> LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 104.dp),
                        state = gridState,
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(state.items, key = { it.path }) { item ->
                            FileGridCell(
                                modifier = Modifier.animateItem(),
                                item = item,
                                selected = item.path in state.selection,
                                thumbnailsEnabled = thumbnailsEnabled,
                                onClick = {
                                    onItemClick(viewModel, item, state.inSelectionMode)
                                },
                                onLongClick = { openSheetFor(item) },
                            )
                        }
                    }

                    else -> LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 88.dp),
                    ) {
                        items(state.items, key = { it.path }) { item ->
                            FileListRow(
                                modifier = Modifier.animateItem(),
                                item = item,
                                selected = item.path in state.selection,
                                thumbnailsEnabled = thumbnailsEnabled,
                                highlighted = item.path == state.highlightPath,
                                onClick = {
                                    onItemClick(viewModel, item, state.inSelectionMode)
                                },
                                onLongClick = { openSheetFor(item) },
                            )
                        }
                    }
                }

                if (state.viewMode == ViewMode.LIST &&
                    !state.isLoading &&
                    state.error == null &&
                    state.items.size > INDEX_BAR_THRESHOLD
                ) {
                    AlphabetIndexBar(
                        items = state.items,
                        onLetterClick = { letter ->
                            val index = indexOfLetter(state.items, letter)
                            if (index >= 0) {
                                scope.launch { listState.scrollToItem(index) }
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 4.dp),
                    )
                }
            }
        }
    }

    sheetItems?.let { items ->
        QuickActionSheet(
            items = items,
            onDismiss = { sheetItems = null },
            onOpen = { item ->
                if (item.isDirectory) viewModel.openDirectory(item.path)
            },
            onShare = { shareFiles(context, it) },
            onRename = viewModel::showRename,
            onCopy = viewModel::copyToClipboard,
            onCut = viewModel::cutToClipboard,
            onMoveTo = { viewModel.showMoveTo(it, TransferMode.MOVE) },
            onDelete = viewModel::showDelete,
            onProperties = viewModel::showProperties,
            onBatchRename = viewModel::showBatchRename,
            onFavorite = { viewModel.toggleFavorite(it.path) },
            onPackShare = { items ->
                viewModel.packItems(items) { zip -> shareFiles(context, listOf(zip)) }
            },
        )
    }

    (state.openOutcome as? OpenOutcome.Choose)?.let { choose ->
        AppChooserDialog(
            choices = choose.choices,
            onPick = viewModel::chooseApp,
            onDismiss = viewModel::consumeOpenOutcome,
        )
    }

    BrowserDialogs(
        dialog = state.dialog,
        rootPath = state.rootPath,
        onDismiss = viewModel::dismissDialog,
        onCreateFolder = viewModel::createFolder,
        onRename = viewModel::renameTo,
        onDelete = viewModel::confirmDelete,
        onConflict = viewModel::resolveConflict,
        onMoveToPick = { items, mode, target ->
            viewModel.dismissDialog()
            viewModel.performTransfer(items, target, mode, ConflictPolicy.KEEP_BOTH)
        },
        onBatchRename = viewModel::batchRename,
        listDirectories = viewModel::listDirectories,
    )
}

private fun onItemClick(
    viewModel: BrowserViewModel,
    item: FileItem,
    inSelectionMode: Boolean,
) {
    when {
        inSelectionMode -> viewModel.toggleSelection(item.path)
        item.isDirectory -> viewModel.openDirectory(item.path)
        else -> viewModel.openFile(item)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BrowserTopBar(
    title: String,
    canGoUp: Boolean,
    viewMode: ViewMode,
    includeHidden: Boolean,
    sortField: SortField,
    hasClipboard: Boolean,
    onBack: () -> Unit,
    onSort: (SortField) -> Unit,
    onToggleView: () -> Unit,
    onToggleHidden: () -> Unit,
    onRefresh: () -> Unit,
    onPaste: () -> Unit,
    onSearch: () -> Unit,
    onOpenAnalysis: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenLan: () -> Unit,
    onOpenApps: () -> Unit,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
) {
    var sortMenuOpen by remember { mutableStateOf(false) }
    var overflowOpen by remember { mutableStateOf(false) }

    TopAppBar(
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
            )
        },
        navigationIcon = {
            if (canGoUp) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.browser_back),
                    )
                }
            }
        },
        actions = {
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = stringResource(
                        if (isFavorite) R.string.favorites_remove_current else R.string.favorites_add,
                    ),
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onSearch) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = stringResource(R.string.search_hint),
                )
            }
            if (hasClipboard) {
                IconButton(onClick = onPaste) {
                    Icon(
                        imageVector = Icons.Outlined.ContentPaste,
                        contentDescription = stringResource(R.string.op_paste),
                    )
                }
            }
            Box {
                IconButton(onClick = { sortMenuOpen = true }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Sort,
                        contentDescription = stringResource(R.string.browser_sort),
                    )
                }
                DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                    SortMenuItem(R.string.browser_sort_name, SortField.NAME, sortField, onSort) { sortMenuOpen = false }
                    SortMenuItem(R.string.browser_sort_size, SortField.SIZE, sortField, onSort) { sortMenuOpen = false }
                    SortMenuItem(R.string.browser_sort_modified, SortField.MODIFIED, sortField, onSort) { sortMenuOpen = false }
                    SortMenuItem(R.string.browser_sort_type, SortField.TYPE, sortField, onSort) { sortMenuOpen = false }
                }
            }
            IconButton(onClick = onToggleView) {
                Icon(
                    imageVector = if (viewMode == ViewMode.LIST) Icons.Outlined.GridView else Icons.AutoMirrored.Outlined.ViewList,
                    contentDescription = stringResource(
                        if (viewMode == ViewMode.LIST) R.string.browser_view_grid else R.string.browser_view_list,
                    ),
                )
            }
            IconButton(onClick = onToggleHidden) {
                Icon(
                    imageVector = if (includeHidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                    contentDescription = stringResource(
                        if (includeHidden) R.string.browser_hidden_hide else R.string.browser_hidden_show,
                    ),
                )
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.browser_refresh))
            }
            Box {
                IconButton(onClick = { overflowOpen = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more_actions))
                }
                DropdownMenu(
                    expanded = overflowOpen,
                    onDismissRequest = { overflowOpen = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.analysis_title)) },
                        onClick = {
                            overflowOpen = false
                            onOpenAnalysis()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.favorites_title)) },
                        onClick = {
                            overflowOpen = false
                            onOpenFavorites()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.lan_title)) },
                        onClick = {
                            overflowOpen = false
                            onOpenLan()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.apps_title)) },
                        onClick = {
                            overflowOpen = false
                            onOpenApps()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.trash_title)) },
                        onClick = {
                            overflowOpen = false
                            onOpenTrash()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.settings_title)) },
                        onClick = {
                            overflowOpen = false
                            onOpenSettings()
                        },
                    )
                }
            }
        },
    )
}

@Composable
private fun SortMenuItem(
    labelRes: Int,
    field: SortField,
    current: SortField,
    onSort: (SortField) -> Unit,
    onDismiss: () -> Unit,
) {
    DropdownMenuItem(
        text = {
            Text(
                text = stringResource(labelRes) + if (field == current) " ✓" else "",
            )
        },
        onClick = {
            onSort(field)
            onDismiss()
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionTopBar(
    count: Int,
    onExit: () -> Unit,
    onSelectAll: () -> Unit,
) {
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onExit) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.browser_exit_selection))
            }
        },
        title = { Text(stringResource(R.string.browser_selected_count, count)) },
        actions = {
            IconButton(onClick = onSelectAll) {
                Icon(Icons.Outlined.Checklist, contentDescription = stringResource(R.string.browser_select_all))
            }
        },
    )
}

/** 多选状态的操作栏，放在底部保证单手可达。 */
@Composable
private fun SelectionActionBar(
    selected: List<FileItem>,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onMore: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onCopy, enabled = selected.isNotEmpty()) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = stringResource(R.string.op_copy))
            }
            IconButton(onClick = onCut, enabled = selected.isNotEmpty()) {
                Icon(Icons.AutoMirrored.Outlined.DriveFileMove, contentDescription = stringResource(R.string.op_cut))
            }
            IconButton(onClick = onShare, enabled = selected.isNotEmpty()) {
                Icon(Icons.Outlined.Share, contentDescription = stringResource(R.string.op_share))
            }
            IconButton(onClick = onDelete, enabled = selected.isNotEmpty()) {
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = stringResource(R.string.op_delete),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
            TextButton(onClick = onMore, enabled = selected.isNotEmpty()) {
                Text("更多")
            }
        }
    }
}

@Composable
private fun LimitedBanner(onGrantAllFiles: () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        LimitedModeCard()
        TextButton(onClick = onGrantAllFiles) {
            Text(stringResource(R.string.permission_grant_all_files))
        }
    }
}

@Composable
private fun RestrictedGrant(path: String, onGranted: (android.net.Uri) -> Unit) {
    val launch = rememberSafTreeLauncher(onPicked = onGranted)
    Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.TopCenter) {
        RestrictedPathCard(path = path, onGrant = launch)
    }
}

@Composable
private fun EmptyState() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = stringResource(R.string.browser_empty),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ErrorState(message: String, onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            TextButton(onClick = onRetry) {
                Text(stringResource(R.string.browser_error_retry))
            }
        }
    }
}
