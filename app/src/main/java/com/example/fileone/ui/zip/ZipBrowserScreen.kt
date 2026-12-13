package com.example.fileone.ui.zip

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.fileone.R
import com.example.fileone.data.open.FileOpener
import com.example.fileone.data.open.OpenOutcome
import com.example.fileone.data.zip.ZipTools
import com.example.fileone.domain.model.FileItem
import com.example.fileone.ui.browser.FileListRow
import com.example.fileone.ui.common.EmptyState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ZipUiState(
    val zipPath: String = "",
    val innerDir: String = "",
    val items: List<FileItem> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null,
    val message: String? = null,
)

@HiltViewModel
class ZipBrowserViewModel @Inject constructor(
    private val zipTools: ZipTools,
    private val opener: FileOpener,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val zipPath: String = savedStateHandle.get<String>("path").orEmpty()

    private val _state = MutableStateFlow(ZipUiState(zipPath = zipPath))
    val state: StateFlow<ZipUiState> = _state.asStateFlow()

    init {
        load("")
    }

    fun openDirectory(item: FileItem) = load(item.path.substringAfter("!/", "").trim('/'))

    fun navigateUp(): Boolean {
        val current = _state.value.innerDir
        if (current.isEmpty()) return false
        load(current.substringBeforeLast('/', ""))
        return true
    }

    fun openFile(item: FileItem) {
        viewModelScope.launch {
            zipTools.extract(zipPath, item.path, File(cacheDir))
                .onSuccess { extracted ->
                    val outcome = opener.open(
                        FileItem(
                            name = extracted.name,
                            path = extracted.absolutePath,
                            isDirectory = false,
                            size = extracted.length(),
                            lastModified = extracted.lastModified(),
                            mimeType = item.mimeType,
                        ),
                    )
                    when (outcome) {
                        is OpenOutcome.Launch -> opener.launch(outcome.intent)
                        is OpenOutcome.Message -> _state.update { it.copy(message = outcome.text) }
                        else -> _state.update { it.copy(message = "无法预览该条目") }
                    }
                }
                .onFailure { _state.update { s -> s.copy(message = it.message ?: "解压失败") } }
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    private lateinit var cacheDir: String

    fun bindCacheDir(dir: File) {
        cacheDir = File(dir, "zip").absolutePath
    }

    private fun load(innerDir: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null, innerDir = innerDir) }
            zipTools.list(zipPath, innerDir).fold(
                onSuccess = { items ->
                    _state.update { it.copy(items = items, isLoading = false) }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(isLoading = false, error = error.message ?: "无法读取压缩包")
                    }
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZipBrowserScreen(
    onBack: () -> Unit,
    viewModel: ZipBrowserViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) { viewModel.bindCacheDir(context.cacheDir) }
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
                    IconButton(
                        onClick = { if (!viewModel.navigateUp()) onBack() },
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.preview_back),
                        )
                    }
                },
                title = {
                    Text(
                        text = if (state.innerDir.isEmpty()) {
                            state.zipPath.substringAfterLast('/')
                        } else {
                            state.innerDir.substringAfterLast('/')
                        },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                    )
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                state.isLoading -> CircularProgressIndicator(Modifier.align(Alignment.Center))

                state.error != null -> EmptyState(
                    message = state.error.orEmpty(),
                    modifier = Modifier.align(Alignment.Center),
                )

                state.items.isEmpty() -> EmptyState(
                    message = stringResource(R.string.zip_empty),
                    modifier = Modifier.align(Alignment.Center),
                )

                else -> LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(state.items, key = { it.path }) { item ->
                        FileListRow(
                            item = item,
                            selected = false,
                            thumbnailsEnabled = false,
                            onClick = {
                                if (item.isDirectory) viewModel.openDirectory(item) else viewModel.openFile(item)
                            },
                            onLongClick = {},
                        )
                    }
                }
            }
        }
    }
}
