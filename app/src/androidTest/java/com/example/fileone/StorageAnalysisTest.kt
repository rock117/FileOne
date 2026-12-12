package com.example.fileone

import android.content.Context
import android.os.Environment
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.fileone.data.analysis.StorageAnalyzer
import com.example.fileone.domain.model.FileCategory
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StorageAnalysisTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var analyzer: StorageAnalyzer
    private lateinit var workspace: File

    @Before
    fun setUp() {
        analyzer = StorageAnalyzer(Dispatchers.IO)
        workspace = File(Environment.getExternalStorageDirectory(), "FileOneAnalysisTest").apply {
            deleteRecursively()
            mkdirs()
        }
    }

    @After
    fun tearDown() {
        if (this::workspace.isInitialized) workspace.deleteRecursively()
    }

    private fun writeFile(relative: String, sizeBytes: Int, fill: Byte = 'a'.code.toByte()): File {
        val file = File(workspace, relative)
        file.parentFile?.mkdirs()
        file.outputStream().use { out ->
            val buffer = ByteArray(8 * 1024) { fill }
            var remaining = sizeBytes
            while (remaining > 0) {
                val chunk = minOf(remaining, buffer.size)
                out.write(buffer, 0, chunk)
                remaining -= chunk
            }
        }
        return file
    }

    @Test
    fun analyze_countsByCategory() = runBlocking {
        writeFile("a.jpg", 1024)
        writeFile("b.jpg", 2048)
        writeFile("c.mp3", 4096)
        writeFile("d.pdf", 8192)

        val result = analyzer.analyze(workspace.absolutePath)

        val byCategory = result.categories.associateBy { it.category }
        assertEquals(2, byCategory[FileCategory.IMAGE]?.fileCount)
        assertEquals(3072L, byCategory[FileCategory.IMAGE]?.totalBytes)
        assertEquals(1, byCategory[FileCategory.AUDIO]?.fileCount)
        assertEquals(1, byCategory[FileCategory.DOCUMENT]?.fileCount)
        assertEquals(4, result.fileCount)
        assertEquals(15360L, result.totalBytes)
    }

    @Test
    fun analyze_detectsIdenticalFilesInDifferentFolders() = runBlocking {
        writeFile("one/dup.bin", 2 * 1024 * 1024, fill = 'x'.code.toByte())
        writeFile("two/dup-copy.bin", 2 * 1024 * 1024, fill = 'x'.code.toByte())

        val result = analyzer.analyze(workspace.absolutePath)

        assertEquals("应检测到一组重复", 1, result.duplicateGroups.size)
        assertEquals(2, result.duplicateGroups.first().files.size)
    }

    @Test
    fun analyze_sameSizeButDifferentContentIsNotDuplicate() = runBlocking {
        writeFile("x.bin", 2 * 1024 * 1024, fill = 'a'.code.toByte())
        writeFile("y.bin", 2 * 1024 * 1024, fill = 'b'.code.toByte())

        val result = analyzer.analyze(workspace.absolutePath)

        assertTrue("同大小不同内容不应算重复", result.duplicateGroups.isEmpty())
    }

    @Test
    fun analyze_smallFilesSkippedForDuplicateCheck() = runBlocking {
        writeFile("small1.txt", 1024, fill = 'z'.code.toByte())
        writeFile("small2.txt", 1024, fill = 'z'.code.toByte())

        val result = analyzer.analyze(workspace.absolutePath)

        assertTrue("小于 1MB 的文件不参与重复检测", result.duplicateGroups.isEmpty())
    }

    @Test
    fun analyze_largeFilesSortedBySize() = runBlocking {
        writeFile("big1.bin", 60 * 1024 * 1024, fill = 'a'.code.toByte())
        writeFile("big2.bin", 80 * 1024 * 1024, fill = 'b'.code.toByte())
        writeFile("small.bin", 1024)

        val result = analyzer.analyze(workspace.absolutePath)

        assertEquals(2, result.largeFiles.size)
        assertEquals("big2.bin", result.largeFiles.first().name)
        assertTrue(result.largeFiles.first().size > result.largeFiles.last().size)
    }

    @Test
    fun analyze_skipsTrashDirectory() = runBlocking {
        writeFile(".fileone_trash/ghost.bin", 2 * 1024 * 1024, fill = 'q'.code.toByte())
        writeFile("real.bin", 2 * 1024 * 1024, fill = 'q'.code.toByte())

        val result = analyzer.analyze(workspace.absolutePath)

        assertEquals(1, result.fileCount)
        assertTrue(result.duplicateGroups.isEmpty())
    }

    @Test
    fun analyze_cancellationStopsEarly() = runBlocking {
        repeat(50) { writeFile("f$it.bin", 1024) }
        var calls = 0
        val result = analyzer.analyze(workspace.absolutePath) {
            calls++
            calls > 5
        }
        assertTrue("取消后应提前结束", result.fileCount < 50)
    }
}
