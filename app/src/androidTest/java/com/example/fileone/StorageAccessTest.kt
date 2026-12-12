package com.example.fileone

import android.content.Context
import android.os.Environment
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.fileone.data.storage.FileFileSource
import com.example.fileone.data.storage.FileSourceRouter
import com.example.fileone.data.storage.MediaStoreFileSource
import com.example.fileone.data.storage.SafFileSource
import com.example.fileone.data.storage.SafGrantStore
import com.example.fileone.data.storage.StoragePermissionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 存储访问层的设备级验证：三路 FileSource 与受限路径路由。
 * 需要设备已授予"所有文件访问"（见 tasks.md 2.3 的验证命令）。
 */
@RunWith(AndroidJUnit4::class)
class StorageAccessTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val io = Dispatchers.IO
    private val root = Environment.getExternalStorageDirectory().absolutePath

    private fun router(): FileSourceRouter {
        val grants = SafGrantStore(context)
        return FileSourceRouter(
            permissions = StoragePermissionState(context),
            fileSource = FileFileSource(io),
            mediaSource = MediaStoreFileSource(context, io),
            safSource = SafFileSource(context, grants, io),
            grants = grants,
        )
    }

    @Test
    fun fileSource_listsRoot_whenAllFilesAccessGranted() = runBlocking {
        assumeTrue(Environment.isExternalStorageManager())
        val items = FileFileSource(io).list(root, includeHidden = false)
        assertTrue("根目录应至少列出若干项", items.isNotEmpty())
        assertTrue("根目录应包含子目录", items.any { it.isDirectory })
        assertTrue("默认应过滤隐藏项", items.none { it.name.startsWith(".") })
    }

    @Test
    fun fileSource_reportsMissingDirectory() = runBlocking {
        assumeTrue(Environment.isExternalStorageManager())
        val error = runCatching {
            FileFileSource(io).list("$root/__fileone_missing__", includeHidden = false)
        }.exceptionOrNull()
        assertTrue("不存在的目录应抛出 StorageAccessException", error is com.example.fileone.data.storage.StorageAccessException)
    }

    @Test
    fun mediaStore_listingDegradesWithoutThrowing() = runBlocking {
        val items = MediaStoreFileSource(context, io).list("$root/DCIM/Camera", includeHidden = false)
        assertTrue("MediaStore 不返回目录项", items.none { it.isDirectory })
    }

    @Test
    fun router_flagsSystemRestrictedPaths() {
        val router = router()
        assertTrue(router.isRestrictedPath("$root/Android/data/com.example.app"))
        assertTrue(router.isRestrictedPath("$root/Android/obb/com.example.app"))
        assertFalse(router.isRestrictedPath("$root/DCIM"))
        assertFalse(router.isRestrictedPath("$root/Android/media"))
    }

    @Test
    fun router_throwsRestrictedPathWithoutSafGrant() = runBlocking {
        assumeTrue(Environment.isExternalStorageManager())
        val error = runCatching {
            router().list("$root/Android/data", includeHidden = false)
        }.exceptionOrNull()
        assertTrue(
            "未授权时受限目录应返回 RESTRICTED_PATH",
            error is com.example.fileone.data.storage.StorageAccessException &&
                error.reason == com.example.fileone.data.storage.StorageAccessException.Reason.RESTRICTED_PATH,
        )
    }
}
