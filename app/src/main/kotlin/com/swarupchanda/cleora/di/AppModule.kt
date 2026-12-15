package com.swarupchanda.cleora.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.swarupchanda.cleora.data.local.CategoryTotalDao
import com.swarupchanda.cleora.data.local.CleoraDatabase
import com.swarupchanda.cleora.data.local.FileDao
import com.swarupchanda.cleora.data.local.FolderGrantDao
import com.swarupchanda.cleora.data.local.HistoryDao
import com.swarupchanda.cleora.data.local.MediaDao
import com.swarupchanda.cleora.data.local.SwipeDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Singleton

/** Scope that outlives screens, used for scans and shared analysis flows. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

/** Wall clock, injectable so time-based logic can be tested. */
fun interface Clock {
    fun now(): Long
}

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): CleoraDatabase =
        Room.databaseBuilder(context, CleoraDatabase::class.java, CleoraDatabase.NAME)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides fun mediaDao(db: CleoraDatabase): MediaDao = db.mediaDao()
    @Provides fun fileDao(db: CleoraDatabase): FileDao = db.fileDao()
    @Provides fun categoryTotalDao(db: CleoraDatabase): CategoryTotalDao = db.categoryTotalDao()
    @Provides fun historyDao(db: CleoraDatabase): HistoryDao = db.historyDao()
    @Provides fun swipeDao(db: CleoraDatabase): SwipeDao = db.swipeDao()
    @Provides fun folderGrantDao(db: CleoraDatabase): FolderGrantDao = db.folderGrantDao()

    @Provides
    @Singleton
    fun preferences(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(produceFile = { context.preferencesDataStoreFile("cleora_settings") })

    @Provides
    @Singleton
    @ApplicationScope
    fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    @Singleton
    fun clock(): Clock = Clock { System.currentTimeMillis() }
}
