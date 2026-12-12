package com.example.fileone.ui.preview

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fileone.data.IoDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TextPreviewState(
    val fileName: String = "",
    val content: String = "",
    val isTruncated: Boolean = false,
    val isLoading: Boolean = true,
    val error: String? = null,
)

@HiltViewModel
class TextPreviewViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {

    private val path: String = savedStateHandle.get<String>("path").orEmpty()

    private val _state = MutableStateFlow(TextPreviewState(fileName = path.substringAfterLast('/')))
    val state: StateFlow<TextPreviewState> = _state.asStateFlow()

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch {
            val result = withContext(io) {
                runCatching {
                    val file = File(path)
                    if (!file.exists()) error("文件不存在或已被删除")
                    if (file.isDirectory) error("这不是一个文件")
                    val truncated = file.length() > MAX_BYTES
                    val bytes = if (truncated) {
                        file.inputStream().use { input ->
                            val buffer = ByteArray(MAX_BYTES.toInt())
                            var read = 0
                            while (read < buffer.size) {
                                val count = input.read(buffer, read, buffer.size - read)
                                if (count <= 0) break
                                read += count
                            }
                            buffer.copyOf(read)
                        }
                    } else {
                        file.readBytes()
                    }
                    decode(bytes) to truncated
                }
            }

            result.fold(
                onSuccess = { (text, truncated) ->
                    _state.update {
                        it.copy(content = text, isTruncated = truncated, isLoading = false)
                    }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(isLoading = false, error = error.message ?: "读取失败")
                    }
                },
            )
        }
    }

    /** 依次尝试 UTF-8（严格）、GBK，最后退回 ISO-8859-1，避免中文乱码。 */
    private fun decode(bytes: ByteArray): String =
        decodeStrict(bytes, Charsets.UTF_8)
            ?: decodeStrict(bytes, Charset.forName("GBK"))
            ?: String(bytes, Charsets.ISO_8859_1)

    private fun decodeStrict(bytes: ByteArray, charset: Charset): String? = try {
        charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (_: CharacterCodingException) {
        null
    }

    private companion object {
        const val MAX_BYTES = 1L * 1024 * 1024
    }
}
