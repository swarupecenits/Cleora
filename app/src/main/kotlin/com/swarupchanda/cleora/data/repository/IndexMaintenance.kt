package com.swarupchanda.cleora.data.repository

import androidx.room.withTransaction
import com.swarupchanda.cleora.data.local.CleoraDatabase
import com.swarupchanda.cleora.data.prefs.SettingsRepository
import com.swarupchanda.cleora.data.scan.ScanEngine
import com.swarupchanda.cleora.domain.model.FileOrigin
import javax.inject.Inject
import javax.inject.Singleton

/** Housekeeping actions offered in Settings. They never touch the user's files, only CLEORA's own index. */
@Singleton
class IndexMaintenance @Inject constructor(
    private val db: CleoraDatabase,
    private val settings: SettingsRepository,
    private val scanEngine: ScanEngine,
) {
    /** Drops the scan index and cached hashes; the next scan rebuilds everything. Swipe sessions and history stay. */
    suspend fun clearIndex() {
        scanEngine.cancel()
        db.withTransaction {
            db.mediaDao().clear()
            FileOrigin.entries.forEach { origin ->
                db.fileDao().deleteOrigin(origin.ordinal)
                db.categoryTotalDao().deleteOrigin(origin.ordinal)
            }
            db.swipeDao().clearDecisions()
        }
        settings.clearScanState()
    }
}
