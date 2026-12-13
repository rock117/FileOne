package com.example.fileone.data.lan

import android.content.Context
import com.example.fileone.data.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.URLDecoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LanState(
    val running: Boolean = false,
    val url: String? = null,
    val rootPath: String = "",
    val lastActivity: String? = null,
    val transferred: Int = 0,
)

/**
 * 极简 HTTP 服务：电脑浏览器打开即可浏览、下载、上传。
 * 只用标准库，不引第三方 HTTP 框架。
 */
@Singleton
class LanServer @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    private val _state = MutableStateFlow(LanState())
    val state: StateFlow<LanState> = _state.asStateFlow()

    fun start(rootPath: String): Boolean {
        if (serverSocket != null) return true
        val socket = runCatching { ServerSocket(PORT) }.getOrNull() ?: return false
        serverSocket = socket
        _state.update {
            it.copy(running = true, url = "http://${localIpAddress()}:$PORT", rootPath = rootPath)
        }
        acceptJob = scope.launch {
            while (isActive) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                launch { runCatching { handle(client, File(rootPath)) } }
            }
        }
        return true
    }

    fun stop() {
        runCatching { acceptJob?.cancel() }
        runCatching { serverSocket?.close() }
        acceptJob = null
        serverSocket = null
        _state.update { it.copy(running = false, url = null) }
    }

    private suspend fun handle(client: java.net.Socket, root: File) = withContext(io) {
        client.use { socket ->
            val input = BufferedInputStream(socket.getInputStream())
            val output = socket.getOutputStream()

            val requestLine = readLine(input) ?: return@use
            val parts = requestLine.split(' ')
            if (parts.size < 2) return@use
            val method = parts[0]
            val target = parts[1]

            var contentLength = 0
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                if (line.lowercase().startsWith("content-length:")) {
                    contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
                }
            }

            val path = target.substringBefore('?')
            val query = target.substringAfter('?', "")
            val relative = queryParam(query, "path")?.let { decode(it) }.orEmpty()

            when {
                method == "GET" && path == "/" -> respondHtml(output, renderList(root, relative))
                method == "GET" && path == "/download" -> serveFile(output, resolve(root, relative))
                method == "POST" && path == "/upload" -> {
                    val name = queryParam(query, "name")?.let { decode(it) } ?: "upload_${System.currentTimeMillis()}"
                    val dir = resolve(root, relative).let { if (it.isDirectory) it else root }
                    val target2 = uniqueTarget(dir, name)
                    target2.outputStream().use { out ->
                        copyLimited(input, out, contentLength.toLong())
                    }
                    _state.update {
                        it.copy(
                            lastActivity = "上传 ${target2.name}",
                            transferred = it.transferred + 1,
                        )
                    }
                    respondHtml(output, renderList(root, relative))
                }

                else -> respondText(output, 404, "Not Found")
            }
        }
    }

    private fun renderList(root: File, relative: String): String {
        val dir = resolve(root, relative)
        val entries = dir.listFiles()?.sortedWith(
            compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() },
        ).orEmpty()

        val parent = relative.trimEnd('/').substringBeforeLast('/', "")
        val rows = buildString {
            if (relative.isNotEmpty()) {
                append("<tr><td colspan=2><a href=\"/?path=${encode(parent)}\">../</a></td></tr>")
            }
            entries.forEach { file ->
                val child = if (relative.isEmpty()) file.name else "$relative/${file.name}"
                if (file.isDirectory) {
                    append("<tr><td>📁</td><td><a href=\"/?path=${encode(child)}\">${escape(file.name)}/</a></td></tr>")
                } else {
                    val size = humanSize(file.length())
                    append(
                        "<tr><td>📄</td><td><a href=\"/download?path=${encode(child)}\">${escape(file.name)}</a></td><td>$size</td></tr>",
                    )
                }
            }
        }

        return """
            <!doctype html><html><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <title>FileOne 局域网传输</title>
            <style>
            body{font-family:system-ui,-apple-system,sans-serif;margin:0;padding:24px;background:#faf8ff;color:#1c1b1f}
            h1{font-size:20px;margin:0 0 4px}
            p.sub{color:#625b71;margin:0 0 20px;font-size:13px}
            table{border-collapse:collapse;width:100%;max-width:820px}
            td{padding:8px 6px;border-bottom:1px solid #e7e0ec;font-size:14px}
            a{color:#6750a4;text-decoration:none}
            a:hover{text-decoration:underline}
            form{margin-top:24px;padding:16px;background:#fff;border:1px solid #e7e0ec;border-radius:12px;max-width:820px}
            input[type=file]{margin-right:8px}
            button{background:#6750a4;color:#fff;border:0;border-radius:8px;padding:8px 16px;font-size:14px}
            </style></head><body>
            <h1>FileOne 局域网传输</h1>
            <p class="sub">当前目录：/${escape(relative)}</p>
            <table>$rows</table>
            <form method="post" enctype="multipart/form-data"
                  action="/upload?path=${encode(relative)}"
                  onsubmit="return uploadFile(event)">
              <input type="file" id="f" multiple>
              <button type="submit">上传到当前目录</button>
            </form>
            <script>
            async function uploadFile(e){
              e.preventDefault();
              const files = document.getElementById('f').files;
              for (const file of files) {
                await fetch('/upload?path=${encode(relative)}&name=' + encodeURIComponent(file.name),
                  {method:'POST', body:file});
              }
              location.reload();
              return false;
            }
            </script>
            </body></html>
        """.trimIndent()
    }

    private fun serveFile(output: OutputStream, file: File) {
        if (!file.isFile) {
            respondText(output, 404, "Not Found")
            return
        }
        val header = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: application/octet-stream\r\n")
            append("Content-Length: ${file.length()}\r\n")
            append("Content-Disposition: attachment; filename=\"${file.name}\"\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray())
        file.inputStream().use { input -> input.copyTo(output, 64 * 1024) }
        output.flush()
        _state.update { it.copy(lastActivity = "下载 ${file.name}", transferred = it.transferred + 1) }
    }

    private fun respondHtml(output: OutputStream, body: String) =
        respondText(output, 200, body, "text/html; charset=utf-8")

    private fun respondText(output: OutputStream, code: Int, body: String, type: String = "text/plain; charset=utf-8") {
        val bytes = body.toByteArray()
        val header = "HTTP/1.1 $code OK\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        output.write(header.toByteArray())
        output.write(bytes)
        output.flush()
    }

    private fun resolve(root: File, relative: String): File {
        val clean = relative.trim('/').replace("..", "")
        return if (clean.isEmpty()) root else File(root, clean)
    }

    private fun uniqueTarget(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var index = 1
        while (candidate.exists()) {
            candidate = File(dir, if (ext.isEmpty()) "$base ($index)" else "$base ($index).$ext")
            index++
        }
        return candidate
    }

    private fun copyLimited(input: InputStream, output: OutputStream, length: Long) {
        val buffer = ByteArray(64 * 1024)
        var remaining = length
        while (remaining > 0) {
            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (read <= 0) break
            output.write(buffer, 0, read)
            remaining -= read
        }
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(b.toChar())
            if (sb.length > 8192) return sb.toString()
        }
    }

    private fun queryParam(query: String, key: String): String? =
        query.split('&').firstOrNull { it.startsWith("$key=") }?.substringAfter('=')

    private fun decode(value: String): String = runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

    private fun encode(value: String): String = java.net.URLEncoder.encode(value, "UTF-8")

    private fun escape(value: String): String =
        value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun humanSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        bytes < 1024L * 1024 * 1024 -> "${bytes / (1024 * 1024)} MB"
        else -> "${bytes / (1024L * 1024 * 1024)} GB"
    }

    private fun localIpAddress(): String {
        val candidates = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .map { it.hostAddress.orEmpty() }
        }.getOrDefault(emptyList())
        return candidates.firstOrNull { it.startsWith("192.168.") }
            ?: candidates.firstOrNull { it.startsWith("10.") }
            ?: candidates.firstOrNull { it.startsWith("172.") }
            ?: candidates.firstOrNull()
            ?: "127.0.0.1"
    }

    private companion object {
        const val PORT = 8181
    }
}
