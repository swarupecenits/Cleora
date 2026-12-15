package com.swarupchanda.cleora.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        MediaEntity::class,
        FileEntity::class,
        CategoryTotalEntity::class,
        ScanRecordEntity::class,
        SnapshotEntity::class,
        CleanupLogEntity::class,
        SwipeSessionEntity::class,
        SwipeDecisionEntity::class,
        FolderGrantEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class CleoraDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun fileDao(): FileDao
    abstract fun categoryTotalDao(): CategoryTotalDao
    abstract fun historyDao(): HistoryDao
    abstract fun swipeDao(): SwipeDao
    abstract fun folderGrantDao(): FolderGrantDao

    companion object {
        const val NAME = "cleora.db"
    }
}
