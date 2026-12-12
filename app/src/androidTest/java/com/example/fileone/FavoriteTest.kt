package com.example.fileone

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.fileone.data.db.FileOneDatabase
import com.example.fileone.data.favorites.FavoriteRepository
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FavoriteTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: FileOneDatabase
    private lateinit var repository: FavoriteRepository
    private lateinit var workspace: File

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, FileOneDatabase::class.java).build()
        repository = FavoriteRepository(db.favoriteDao(), Dispatchers.IO)
        workspace = File(context.cacheDir, "fav-test").apply {
            deleteRecursively()
            mkdirs()
        }
    }

    @After
    fun tearDown() {
        db.close()
        workspace.deleteRecursively()
    }

    private fun makeDir(name: String) = File(workspace, name).apply { mkdirs() }

    @Test
    fun add_thenList_keepsInsertionOrder() = runBlocking {
        val a = makeDir("a")
        val b = makeDir("b")
        repository.add(a.absolutePath)
        repository.add(b.absolutePath)

        val items = repository.list()
        assertEquals(listOf(a.absolutePath, b.absolutePath), items.map { it.path })
        assertTrue(items.all { it.exists })
    }

    @Test
    fun add_duplicateIsIgnored() = runBlocking {
        val dir = makeDir("dup")
        assertTrue(repository.add(dir.absolutePath))
        assertFalse("重复收藏应被拒绝", repository.add(dir.absolutePath))
        assertEquals(1, repository.list().size)
    }

    @Test
    fun isFavorite_reflectsState() = runBlocking {
        val dir = makeDir("check")
        assertFalse(repository.isFavorite(dir.absolutePath))
        repository.add(dir.absolutePath)
        assertTrue(repository.isFavorite(dir.absolutePath))
        repository.remove(dir.absolutePath)
        assertFalse(repository.isFavorite(dir.absolutePath))
    }

    @Test
    fun rename_setsAliasAndDisplayName() = runBlocking {
        val dir = makeDir("work")
        repository.add(dir.absolutePath)
        repository.rename(dir.absolutePath, "工作资料")

        val item = repository.list().single()
        assertEquals("工作资料", item.alias)
        assertEquals("工作资料", item.displayName)

        repository.rename(dir.absolutePath, "   ")
        assertEquals("work", repository.list().single().displayName)
    }

    @Test
    fun move_reordersAndPersists() = runBlocking {
        val a = makeDir("a")
        val b = makeDir("b")
        val c = makeDir("c")
        listOf(a, b, c).forEach { repository.add(it.absolutePath) }

        val reordered = repository.move(0, 2)
        assertEquals(
            listOf(b.absolutePath, c.absolutePath, a.absolutePath),
            reordered.map { it.path },
        )
        assertEquals(
            listOf(b.absolutePath, c.absolutePath, a.absolutePath),
            repository.list().map { it.path },
        )
    }

    @Test
    fun deletedDirectoryMarkedAsInvalid() = runBlocking {
        val dir = makeDir("gone")
        repository.add(dir.absolutePath)
        dir.deleteRecursively()

        val item = repository.list().single()
        assertFalse("目录已删除应标记失效", item.exists)
    }
}
