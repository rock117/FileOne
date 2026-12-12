package com.example.fileone

import android.content.Context
import android.os.Environment
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.fileone.data.db.FileOneDatabase
import com.example.fileone.data.ops.ConflictPolicy
import com.example.fileone.data.ops.FileOperationRepository
import com.example.fileone.data.trash.TrashRepository
import com.example.fileone.domain.model.FileItem
import com.example.fileone.domain.model.NameError
import com.example.fileone.domain.model.hasDuplicateNames
import com.example.fileone.domain.model.isMoveTargetInvalid
import com.example.fileone.domain.model.validateName
import com.example.fileone.ui.browser.buildBatchRenamePreview
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FileOperationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val io = Dispatchers.IO
    private lateinit var db: FileOneDatabase
    private lateinit var operations: FileOperationRepository
    private lateinit var trash: TrashRepository
    private lateinit var workspace: File

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, FileOneDatabase::class.java).build()
        trash = TrashRepository(context, db.trashDao(), io)
        operations = FileOperationRepository(trash, io)
        workspace = File(context.cacheDir, "ops-test").apply {
            deleteRecursively()
            mkdirs()
        }
    }

    @After
    fun tearDown() {
        db.close()
        workspace.deleteRecursively()
    }

    private fun writeFile(name: String, content: String = "content"): File =
        File(workspace, name).apply { writeText(content) }

    private fun itemOf(file: File) = FileItem(
        name = file.name,
        path = file.absolutePath,
        isDirectory = file.isDirectory,
        size = if (file.isDirectory) 0L else file.length(),
        lastModified = file.lastModified(),
    )

    // ---- 名称校验（4.1） ----

    @Test
    fun validateName_rejectsEmptyInvalidAndDuplicate() {
        val siblings = setOf("exist.txt")
        assertEquals(NameError.EMPTY, validateName("   ", siblings))
        assertEquals(NameError.INVALID_CHAR, validateName("a/b", siblings))
        assertEquals(NameError.INVALID_CHAR, validateName("..", siblings))
        assertEquals(NameError.DUPLICATE, validateName("EXIST.TXT", siblings))
        assertEquals(null, validateName("new.txt", siblings))
    }

    @Test
    fun createFolder_createsDirectory() = runBlocking {
        val result = operations.createFolder(workspace.absolutePath, "新建目录")
        assertTrue(result.isSuccess)
        assertTrue(File(workspace, "新建目录").isDirectory)
    }

    @Test
    fun createFolder_failsOnDuplicate() = runBlocking {
        File(workspace, "dup").mkdirs()
        val result = operations.createFolder(workspace.absolutePath, "dup")
        assertTrue(result.isFailure)
    }

    // ---- 重命名（4.1 / 4.7） ----

    @Test
    fun rename_changesNameAndKeepsContent() = runBlocking {
        val source = writeFile("old.txt", "hello")
        val result = operations.rename(source.absolutePath, "new.txt")
        assertTrue(result.isSuccess)
        val renamed = File(workspace, "new.txt")
        assertTrue(renamed.exists())
        assertEquals("hello", renamed.readText())
        assertFalse(source.exists())
    }

    @Test
    fun rename_failsWhenTargetExists() = runBlocking {
        val source = writeFile("a.txt")
        writeFile("b.txt")
        val result = operations.rename(source.absolutePath, "b.txt")
        assertTrue(result.isFailure)
        assertTrue(source.exists())
    }

    @Test
    fun batchRenamePreview_appliesTemplateAndKeepsExtension() {
        val items = (1..3).map { itemOf(writeFile("IMG_$it.jpg")) }
        val preview = buildBatchRenamePreview(items, "旅行_{n}")
        assertEquals(listOf("旅行_1.jpg", "旅行_2.jpg", "旅行_3.jpg"), preview.map { it.second })

        val byName = buildBatchRenamePreview(items, "{name}_副本")
        assertEquals(listOf("IMG_1_副本.jpg", "IMG_2_副本.jpg", "IMG_3_副本.jpg"), byName.map { it.second })
    }

    @Test
    fun batchRename_conflictDetectionBlocksExecution() {
        assertTrue(hasDuplicateNames(listOf("a.jpg", "a.jpg")))
        assertTrue(hasDuplicateNames(listOf("A.jpg", "a.jpg")))
        assertFalse(hasDuplicateNames(listOf("a.jpg", "b.jpg")))

        val items = listOf(itemOf(writeFile("x.jpg")), itemOf(writeFile("y.jpg")))
        val constant = buildBatchRenamePreview(items, "same")
        assertTrue("常量模板会产生重名，应被拦截", hasDuplicateNames(constant.map { it.second }))
    }

    // ---- 复制与冲突策略（4.2） ----

    @Test
    fun copy_keepBoth_createsSuffixedCopy() = runBlocking {
        val source = writeFile("photo.png", "v1")
        val target = File(workspace, "target").apply { mkdirs() }
        writeFile("target/photo.png", "existing")

        val outcome = operations.copy(
            listOf(itemOf(source)),
            target.absolutePath,
            ConflictPolicy.KEEP_BOTH,
        )

        assertEquals(1, outcome.succeeded)
        assertEquals("v1", File(target, "photo (1).png").readText())
        assertEquals("existing", File(target, "photo.png").readText())
    }

    @Test
    fun copy_overwrite_replacesTarget() = runBlocking {
        val source = writeFile("photo.png", "new")
        val target = File(workspace, "target").apply { mkdirs() }
        writeFile("target/photo.png", "old")

        val outcome = operations.copy(
            listOf(itemOf(source)),
            target.absolutePath,
            ConflictPolicy.OVERWRITE,
        )

        assertEquals(1, outcome.succeeded)
        assertEquals("new", File(target, "photo.png").readText())
    }

    @Test
    fun copy_skip_leavesTargetUntouched() = runBlocking {
        val source = writeFile("photo.png", "new")
        val target = File(workspace, "target").apply { mkdirs() }
        writeFile("target/photo.png", "old")

        val outcome = operations.copy(
            listOf(itemOf(source)),
            target.absolutePath,
            ConflictPolicy.SKIP,
        )

        assertEquals(0, outcome.succeeded)
        assertEquals("old", File(target, "photo.png").readText())
    }

    @Test
    fun copy_directory_copiesRecursively() = runBlocking {
        val sourceDir = File(workspace, "srcdir").apply { mkdirs() }
        File(sourceDir, "inner.txt").writeText("inner")
        val target = File(workspace, "target").apply { mkdirs() }

        val outcome = operations.copy(
            listOf(itemOf(sourceDir)),
            target.absolutePath,
            ConflictPolicy.KEEP_BOTH,
        )

        assertEquals(1, outcome.succeeded)
        assertEquals("inner", File(File(target, "srcdir"), "inner.txt").readText())
    }

    // ---- 移动（4.2 / 4.8） ----

    @Test
    fun move_removesSourceAndCreatesTarget() = runBlocking {
        val source = writeFile("move-me.txt", "payload")
        val target = File(workspace, "target").apply { mkdirs() }

        val outcome = operations.move(
            listOf(itemOf(source)),
            target.absolutePath,
            ConflictPolicy.KEEP_BOTH,
        )

        assertEquals(1, outcome.succeeded)
        assertFalse("源文件应被移除", source.exists())
        assertEquals("payload", File(target, "move-me.txt").readText())
    }

    @Test
    fun move_directory_movesWholeTree() = runBlocking {
        val sourceDir = File(workspace, "movdir").apply { mkdirs() }
        File(sourceDir, "a.txt").writeText("a")
        val target = File(workspace, "target").apply { mkdirs() }

        val outcome = operations.move(
            listOf(itemOf(sourceDir)),
            target.absolutePath,
            ConflictPolicy.KEEP_BOTH,
        )

        assertEquals(1, outcome.succeeded)
        assertFalse(sourceDir.exists())
        assertEquals("a", File(File(target, "movdir"), "a.txt").readText())
    }

    @Test
    fun isMoveTargetInvalid_detectsSelfAndDescendant() {
        val dir = File(workspace, "parent").apply { mkdirs() }
        val items = listOf(itemOf(dir))

        assertTrue(isMoveTargetInvalid(items, dir.absolutePath))
        assertTrue(isMoveTargetInvalid(items, "${dir.absolutePath}/child"))
        assertFalse(isMoveTargetInvalid(items, workspace.absolutePath))
        assertFalse(isMoveTargetInvalid(items, "${workspace.absolutePath}/other"))
    }

    // ---- 删除与回收站（4.3） ----

    @Test
    fun deletePermanently_removesTree() = runBlocking {
        val dir = File(workspace, "gone").apply { mkdirs() }
        File(dir, "x.txt").writeText("x")

        val outcome = operations.deletePermanently(listOf(itemOf(dir)))

        assertEquals(1, outcome.succeeded)
        assertFalse(dir.exists())
    }

    @Test
    fun moveToTrash_thenRestore_roundTrips() {
        runBlocking {
            assumeTrue("需要所有文件访问权限", Environment.isExternalStorageManager())
            val externalDir = File(
                Environment.getExternalStorageDirectory(),
                "FileOneOpsTest",
            ).apply {
                deleteRecursively()
                mkdirs()
            }
            val source = File(externalDir, "trash-me.txt").apply { writeText("keep me") }

            val moved = trash.moveToTrash(listOf(itemOf(source)))
            assertEquals(1, moved)
            assertFalse("原位置应已清空", source.exists())

            val entries = trash.list()
            val entry = entries.firstOrNull { it.originalPath == source.absolutePath }
            assertNotNull("回收站应记录该条目", entry)

            val restored = trash.restore(entry!!)
            assertTrue(restored.isSuccess)
            assertEquals("keep me", source.readText())
            assertTrue(trash.list().none { it.originalPath == source.absolutePath })

            externalDir.deleteRecursively()
        }
    }

    @Test
    fun recursiveSize_sumsDirectoryTree() = runBlocking {
        val dir = File(workspace, "sized").apply { mkdirs() }
        File(dir, "a.txt").writeText("12345")
        File(dir, "b.txt").writeText("123")

        assertEquals(8L, operations.recursiveSize(dir.absolutePath))
    }
}
