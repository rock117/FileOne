package com.example.fileone.data.db

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): FileOneDatabase =
        Room.databaseBuilder(context, FileOneDatabase::class.java, "fileone.db")
            .addMigrations(
                FileOneDatabase.MIGRATION_1_2,
                FileOneDatabase.MIGRATION_2_3,
                FileOneDatabase.MIGRATION_3_4,
                FileOneDatabase.MIGRATION_4_5,
                FileOneDatabase.MIGRATION_5_6,
            )
            .build()

    @Provides
    fun provideDirPrefDao(database: FileOneDatabase): DirPrefDao = database.dirPrefDao()

    @Provides
    fun provideTrashDao(database: FileOneDatabase): TrashDao = database.trashDao()

    @Provides
    fun provideSearchHistoryDao(database: FileOneDatabase): SearchHistoryDao =
        database.searchHistoryDao()

    @Provides
    fun provideOpenWithDao(database: FileOneDatabase): OpenWithDao = database.openWithDao()

    @Provides
    fun provideAnalysisDao(database: FileOneDatabase): AnalysisDao = database.analysisDao()

    @Provides
    fun provideFavoriteDao(database: FileOneDatabase): FavoriteDao = database.favoriteDao()
}
