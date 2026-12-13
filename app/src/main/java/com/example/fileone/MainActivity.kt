package com.example.fileone

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.fileone.data.receive.IncomingFileHandler
import com.example.fileone.data.settings.AppSettings
import com.example.fileone.data.settings.SettingsRepository
import com.example.fileone.ui.AppRoot
import com.example.fileone.ui.favorites.EXTRA_FAVORITE_PATH
import com.example.fileone.ui.theme.FileOneTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var incomingFileHandler: IncomingFileHandler

    private var initialPath by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        initialPath = intent?.getStringExtra(EXTRA_FAVORITE_PATH)
        handleIncoming(intent)

        setContent {
            val settings by settingsRepository.settings.collectAsStateWithLifecycle(AppSettings())
            FileOneTheme(settings = settings) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    AppRoot(initialOpenPath = initialPath)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncoming(intent)
    }

    /** 接收「用其他应用打开 / 分享」送来的文件，复制到 Download/FileOne 后跳过去。 */
    private fun handleIncoming(intent: Intent?) {
        val uri = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        } ?: return

        lifecycleScope.launch {
            incomingFileHandler.handle(uri)
                .onSuccess { path ->
                    if (path.endsWith(".apk", ignoreCase = true)) {
                        installApk(path)
                    } else {
                        Toast.makeText(
                            this@MainActivity,
                            getString(R.string.received_saved, path.substringAfterLast('/')),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                    initialPath = path.substringBeforeLast('/')
                }
                .onFailure { error ->
                    Toast.makeText(
                        this@MainActivity,
                        error.message ?: getString(R.string.received_failed),
                        Toast.LENGTH_LONG,
                    ).show()
                }
        }
    }

    /** 用系统安装器安装刚接收的 APK（需要用户允许 FileOne 安装未知应用）。 */
    private fun installApk(path: String) {
        val file = java.io.File(path)
        val uri = androidx.core.content.FileProvider.getUriForFile(
            this,
            "$packageName.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(intent) }.onFailure {
            Toast.makeText(this, getString(R.string.install_failed), Toast.LENGTH_LONG).show()
        }
    }
}
