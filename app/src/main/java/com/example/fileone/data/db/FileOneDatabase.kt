package com.example.fileone.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** 目录级浏览偏好：排序、视图与滚动位置。 */
@Entity(tableName = "dir_prefs")
data class DirPrefEntity(
    @PrimaryKey val path: String,
    val sortField: String,
    val sortDirection: String,
    val viewMode: String,
    val scrollIndex: Int,
    val updatedAt: Long,
)

/** 回收站条目：记录原路径与回收站内实际位置。 */
@Entity(tableName = "trash")
data class TrashEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val originalPath: String,
    val trashPath: String,
    val name: String,
    val size: Long,
    val isDirectory: Boolean,
    val mimeType: String?,
    val deletedAt: Long,
)

@Dao
interface DirPrefDao {
    @Query("SELECT * FROM dir_prefs WHERE path = :path")
    suspend fun get(path: String): DirPrefEntity?

    @Upsert
    suspend fun upsert(entity: DirPrefEntity)

    @Query("SELECT * FROM dir_prefs")
    suspend fun all(): List<DirPrefEntity>

    @Query("DELETE FROM dir_prefs")
    suspend fun clear()
}

@Dao
interface TrashDao {
    @Insert
    suspend fun insert(entity: TrashEntity): Long

    @Query("SELECT * FROM trash ORDER BY deletedAt DESC")
    suspend fun all(): List<TrashEntity>

    @Query("SELECT * FROM trash WHERE deletedAt < :before")
    suspend fun olderThan(before: Long): List<TrashEntity>

    @Query("DELETE FROM trash WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM trash")
    suspend fun clear()

    @Query("SELECT COUNT(*) FROM trash")
    suspend fun count(): Int
}

@Database(
    entities = [DirPrefEntity::class, TrashEntity::class, SearchHistoryEntity::class, OpenWithEntity::class,
        CategoryStatEntity::class, LargeFileEntity::class, DuplicateEntity::class, AnalysisMetaEntity::class,
        FavoriteEntity::class],
    version = 6,
    exportSchema = true,
)
abstract class FileOneDatabase : RoomDatabase() {
    abstract fun dirPrefDao(): DirPrefDao
    abstract fun trashDao(): TrashDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun openWithDao(): OpenWithDao
    abstract fun analysisDao(): AnalysisDao
    abstract fun favoriteDao(): FavoriteDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `trash` (
                        `id` INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
                        `originalPath` TEXT NOT NULL,
                        `trashPath` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `size` INTEGER NOT NULL,
                        `isDirectory` INTEGER NOT NULL,
                        `mimeType` TEXT,
                        `deletedAt` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `search_history` (
                        `keyword` TEXT NOT NULL PRIMARY KEY,
                        `searchedAt` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `open_with` (
                        `mimeType` TEXT NOT NULL PRIMARY KEY,
                        `packageName` TEXT NOT NULL,
                        `className` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `analysis_category` (`category` TEXT NOT NULL PRIMARY KEY, `fileCount` INTEGER NOT NULL, `totalBytes` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `analysis_large` (`path` TEXT NOT NULL PRIMARY KEY, `name` TEXT NOT NULL, `size` INTEGER NOT NULL, `mimeType` TEXT, `lastModified` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `analysis_duplicate` (`id` INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, `groupId` INTEGER NOT NULL, `path` TEXT NOT NULL, `name` TEXT NOT NULL, `size` INTEGER NOT NULL, `hash` TEXT NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `analysis_meta` (`id` INTEGER NOT NULL PRIMARY KEY, `completedAt` INTEGER NOT NULL, `totalBytes` INTEGER NOT NULL, `fileCount` INTEGER NOT NULL)",
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `favorites` (`path` TEXT NOT NULL PRIMARY KEY, `alias` TEXT, `sortIndex` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)",
                )
            }
        }
    }
}