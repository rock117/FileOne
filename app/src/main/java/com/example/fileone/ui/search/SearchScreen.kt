package com.example.fileone.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.fileone.R
import com.example.fileone.domain.model.FileCategory
import com.example.fileone.domain.model.FileItem
import com.example.fileone.ui.browser.DeleteConfirmDialog
import com.example.fileone.ui.browser.FileListRow
import com.example.fileone.ui.browser.NameInputDialog
import com.example.fileone.ui.browser.QuickActionSheet
import com.example.fileone.ui.browser.SheetAction
import com.example.fileone.ui.ops.shareFiles

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenDirectory: (String) -> Unit,
    onRevealFile: (String) -> Unit,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val snackbarHostState = remember { SnackbarHostState() }
    var sheetItem by remember { mutableStateOf<FileItem?>(null) }

    LaunchedEffect(Unit) { focusRequester.requestFocus() }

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
                            contentDescription = stringResource(R.string.search_back),
                        )
                    }
                },
                title = { Text(stringResource(R.string.search_hint)) },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::onQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .focusRequester(focusRequester),
                placeholder = { Text(stringResource(R.string.search_hint)) },
                singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onQueryChange("") }) {
                            Icon(Icons.Filled.Close, contentDescription = null)
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        viewModel.submit()
                        keyboard?.hide()
                    },
                ),
            )

            Spacer(Modifier.height(8.dp))
            ScopeSelector(
                scope = state.scope,
                onScopeChange = viewModel::setScope,
                modifier = Modifier.padding(horizontal = 16.dp),
            )

            if (state.counts.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                CategoryChips(
                    state = state,
                    onToggle = viewModel::toggleCategory,
                    onClear = viewModel::clearCategories,
                )
            }

            Spacer(Modifier.height(4.dp))
            Box(Modifier.weight(1f)) {
                when {
                    state.isSearching -> CenteredProgress()

                    state.error != null -> CenteredMessage(state.error.orEmpty())

                    state.query.isBlank() -> HistoryList(
                        history = state.history,
                        onUse = viewModel::useHistory,
                        onDelete = viewModel::deleteHistory,
                        onClear = viewModel::clearHistory,
                    )

                    state.results.isEmpty() && state.hasSearched -> CenteredMessage(
                        stringResource(R.string.search_empty),
                    )

                    else -> LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                    ) {
                        items(state.results, key = { it.path }) { item ->
                            FileListRow(
                                item = item,
                                selected = false,
                                thumbnailsEnabled = true,
                                onClick = {
                                    if (item.isDirectory) onOpenDirectory(item.path)
                                    else onRevealFile(item.path)
                                },
                                onLongClick = { sheetItem = item },
                            )
                        }
                    }
                }
            }
        }
    }

    sheetItem?.let { item ->
        QuickActionSheet(
            items = listOf(item),
            onDismiss = { sheetItem = null },
            onOpen = { target ->
                if (target.isDirectory) onOpenDirectory(target.path) else onRevealFile(target.path)
            },
            onShare = { shareFiles(context, it) },
            onRename = { viewModel.showRename(it) },
            onCopy = {},
            onCut = {},
            onMoveTo = {},
            onDelete = { viewModel.showDelete(it) },
            onProperties = {},
            onBatchRename = {},
            onRevealInFolder = {
                onRevealFile(it.path)
                sheetItem = null
            },
            actions = setOf(
                SheetAction.OPEN,
                SheetAction.REVEAL,
                SheetAction.SHARE,
                SheetAction.RENAME,
                SheetAction.DELETE,
            ),
        )
    }

    state.renameTarget?.let { target ->
        NameInputDialog(
            title = stringResource(R.string.dialog_rename_title),
            initialValue = target.name,
            existing = viewModel.siblingNamesOf(target) - target.name,
            confirmLabel = stringResource(R.string.op_confirm),
            onConfirm = viewModel::renameTo,
            onDismiss = viewModel::dismissRename,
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
}

@Composable
private fun ScopeSelector(
    scope: SearchScope,
    onScopeChange: (SearchScope) -> Unit,
    modifier: Modifier = Modifier,
) {
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        SegmentedButton(
            selected = scope == SearchScope.CURRENT_DIR,
            onClick = { onScopeChange(SearchScope.CURRENT_DIR) },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
        ) {
            Text(stringResource(R.string.search_scope_current))
        }
        SegmentedButton(
            selected = scope == SearchScope.WHOLE_VOLUME,
            onClick = { onScopeChange(SearchScope.WHOLE_VOLUME) },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
        ) {
            Text(stringResource(R.string.search_scope_volume))
        }
    }
}

@Composable
private fun CategoryChips(
    state: SearchUiState,
    onToggle: (FileCategory) -> Unit,
    onClear: () -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            FilterChip(
                selected = state.categories.isEmpty(),
                onClick = onClear,
                label = { Text(stringResource(R.string.search_category_all)) },
            )
        }
        items(FileCategory.entries.toList()) { category ->
            val count = state.counts[category] ?: 0
            if (count == 0) return@items
            FilterChip(
                selected = category in state.categories,
                onClick = { onToggle(category) },
                label = { Text("${category.label()} $count") },
            )
        }
    }
}

@Composable
private fun HistoryList(
    history: List<String>,
    onUse: (String) -> Unit,
    onDelete: (String) -> Unit,
    onClear: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.search_history_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (history.isNotEmpty()) {
                TextButton(onClick = onClear) {
                    Text(stringResource(R.string.search_history_clear))
                }
            }
        }

        if (history.isEmpty()) {
            CenteredMessage("输入关键字开始搜索")
        } else {
            LazyColumn {
                items(history, key = { it }) { keyword ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = keyword,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp),
                        )
                        TextButton(onClick = { onUse(keyword) }) {
                            Text(stringResource(R.string.search_hint))
                        }
                        IconButton(onClick = { onDelete(keyword) }) {
                            Icon(Icons.Filled.Close, contentDescription = null)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CenteredProgress() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun CenteredMessage(message: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun FileCategory.label(): String = stringResource(
    when (this) {
        FileCategory.IMAGE -> R.string.category_image
        FileCategory.VIDEO -> R.string.category_video
        FileCategory.AUDIO -> R.string.category_audio
        FileCategory.DOCUMENT -> R.string.category_document
        FileCategory.APK -> R.string.category_apk
        FileCategory.OTHER -> R.string.category_other
    },
)
