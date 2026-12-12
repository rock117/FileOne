package com.example.fileone

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.fileone.data.db.FileOneDatabase
import com.example.fileone.data.open.OpenWithRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OpenWithTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: FileOneDatabase
    private lateinit var repository: OpenWithRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, FileOneDatabase::class.java).build()
        repository = OpenWithRepository(db.openWithDao(), Dispatchers.IO)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun remember_thenGet_returnsChoice() = runBlocking {
        repository.remember("application/pdf", "com.reader", "com.reader.Main")
        val saved = repository.get("application/pdf")
        assertEquals("com.reader", saved?.packageName)
        assertEquals("com.reader.Main", saved?.className)
    }

    @Test
    fun remember_isScopedByMimeType() = runBlocking {
        repository.remember("application/pdf", "com.reader", "com.reader.Main")
        assertNull(repository.get("video/mp4"))
    }

    @Test
    fun remember_sameMimeOverwritesPreviousChoice() = runBlocking {
        repository.remember("video/mp4", "app.a", "app.a.Player")
        repository.remember("video/mp4", "app.b", "app.b.Player")
        assertEquals("app.b", repository.get("video/mp4")?.packageName)
        assertEquals(1, repository.all().size)
    }

    @Test
    fun forget_removesSingleEntry() = runBlocking {
        repository.remember("video/mp4", "app.a", "app.a.Player")
        repository.remember("application/pdf", "app.b", "app.b.Reader")
        repository.forget("video/mp4")
        assertNull(repository.get("video/mp4"))
        assertTrue(repository.all().any { it.mimeType == "application/pdf" })
    }

    @Test
    fun clear_removesAll() = runBlocking {
        repository.remember("video/mp4", "app.a", "app.a.Player")
        repository.remember("application/pdf", "app.b", "app.b.Reader")
        repository.clear()
        assertTrue(repository.all().isEmpty())
    }
}
