package com.example.fileone

import android.content.Context
import android.os.Environment
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.fileone.data.db.FileOneDatabase
import com.example.fileone.data.search.FileSearchRepository
import com.example.fileone.data.storage.FileFileSource
import com.example.fileone.data.storage.FileSourceRouter
import com.example.fileone.data.storage.MediaStoreFileSource
import com.example.fileone.data.storage.SafFileSource
import com.example.fileone.data.storage.SafGrantStore
import com.example.fileone.data.storage.StoragePermissionState
import com.example.fileone.data.storage.StorageVolumesProvider
import com.example.fileone.domain.model.FileCategory
import com.example.fileone.domain.model.categoryOf
import com.example.fileone.domain.repository.StorageRepository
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
class FileSearchTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val io = Dispatchers.IO
    private lateinit var db: FileOneDatabase
    private lateinit var repository: FileSearchRepository
    private lateinit var workspace: File

    @Before
    fun setUp() {
        assumeTrue("搜索需要所有文件访问权限", Environment.isExternalStorageManager())
        db = Room.inMemoryDatabaseBuilder(context, FileOneDatabase::class.java).build()

        val permissions = StoragePermissionState(context)
        val grants = SafGrantStore(context)
        val router = FileSourceRouter(
            permissions = permissions,
            fileSource = FileFileSource(io),
            mediaSource = MediaStoreFileSource(context, io),
            safSource = SafFileSource(context, grants, io),
            grants = grants,
        )
        val storage = StorageRepository(router, StorageVolumesProvider(context), permissions, grants)
        repository = FileSearchRepository(storage, db.searchHistoryDao(), io)

        workspace = File(Environment.getExternalStorageDirectory(), "FileOneSearchTest").apply {
            deleteRecursively()
            mkdirs()
        }
        File(workspace, "工作总结.docx").writeText("summary")
        File(workspace, "photo.jpg").writeText("img")
        File(workspace, "song.mp3").writeText("audio")
        File(workspace, "app.apk").writeText("apk")
        File(workspace, "notes.txt").writeText("text")
        File(workspace, "sub").mkdirs()
        File(File(workspace, "sub"), "工作报告.pdf").writeText("report")
    }

    @After
    fun tearDown() {
        if (this::workspace.isInitialized) workspace.deleteRecursively()
        if (this::db.isInitialized) db.close()
    }

    private suspend fun search(query: String, categories: Set<FileCategory> = emptySet()) =
        repository.search(query, workspace.absolutePath, categories).getOrThrow()

    @Test
    fun search_byNameMatchesRecursively() = runBlocking {
        val results = search("工作")
        assertEquals(listOf("工作总结.docx", "工作报告.pdf"), results.map { it.name }.sorted())
    }

    @Test
    fun search_byInitialsMatchesChineseNames() = runBlocking {
        val results = search("gz")
        assertTrue(results.any { it.name == "工作总结.docx" })
    }

    @Test
    fun search_byFullPinyinMatchesChineseNames() = runBlocking {
        val results = search("gongzuo")
        assertTrue(results.any { it.name == "工作总结.docx" })
    }

    @Test
    fun search_doesNotDuplicateWhenNameAndPinyinBothMatch() = runBlocking {
        val results = search("工作")
        assertEquals(results.size, results.map { it.path }.distinct().size)
    }

    @Test
    fun search_byCategoryFiltersResults() = runBlocking {
        val images = search("o", setOf(FileCategory.IMAGE))
        assertEquals(listOf("photo.jpg"), images.map { it.name })
    }

    @Test
    fun search_byCategoryExcludesDirectories() = runBlocking {
        val results = search("sub", setOf(FileCategory.IMAGE))
        assertTrue("目录不应出现在类型过滤结果里", results.none { it.isDirectory })
    }

    @Test
    fun search_noMatchReturnsEmpty() = runBlocking {
        assertTrue(search("zzzz-not-exist").isEmpty())
    }

    @Test
    fun search_emptyQueryReturnsEmpty() = runBlocking {
        assertTrue(search("   ").isEmpty())
    }

    @Test
    fun categoryOf_mapsCommonTypes() {
        val base = File(workspace, "x")
        fun categoryOf(name: String) = categoryOf(
            com.example.fileone.domain.model.FileItem(
                name = name,
                path = base.absolutePath,
                isDirectory = false,
            ),
        )
        assertEquals(FileCategory.IMAGE, categoryOf("a.jpg"))
        assertEquals(FileCategory.VIDEO, categoryOf("a.mp4"))
        assertEquals(FileCategory.AUDIO, categoryOf("a.mp3"))
        assertEquals(FileCategory.APK, categoryOf("a.apk"))
        assertEquals(FileCategory.DOCUMENT, categoryOf("a.pdf"))
        assertEquals(FileCategory.OTHER, categoryOf("a.bin"))
    }

    @Test
    fun history_recordsTrimsAndClears() = runBlocking {
        (1..12).forEach { repository.recordHistory("keyword-$it") }
        val recent = repository.history()
        assertEquals(10, recent.size)
        assertEquals("keyword-12", recent.first())

        repository.recordHistory("keyword-12")
        assertEquals("keyword-12", repository.history().first())

        repository.deleteHistory("keyword-12")
        assertTrue(repository.history().none { it == "keyword-12" })

        repository.clearHistory()
        assertTrue(repository.history().isEmpty())
    }
}
