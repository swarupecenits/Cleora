package com.swarupchanda.cleora.data.storage

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Process
import android.os.storage.StorageManager
import com.swarupchanda.cleora.domain.model.VolumeStats
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Device storage numbers from StorageStatsManager. Blocking; call off the main thread. */
@Singleton
class StorageStatsSource @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val stats: StorageStatsManager
        get() = context.getSystemService(StorageStatsManager::class.java)

    /** Internal shared storage. Total is the rounded marketing size, as in system Settings. */
    fun volume(): VolumeStats? = runCatching {
        VolumeStats(
            totalBytes = stats.getTotalBytes(StorageManager.UUID_DEFAULT),
            freeBytes = stats.getFreeBytes(StorageManager.UUID_DEFAULT),
        )
    }.getOrNull()

    /**
     * Space used by installed apps (code, data and caches), or null without Usage access.
     * User-level data bytes include shared storage, which CLEORA measures separately, so it is subtracted.
     */
    fun appsBytes(): Long? = runCatching<Long> {
        val user = Process.myUserHandle()
        val userStats = stats.queryStatsForUser(StorageManager.UUID_DEFAULT, user)
        val external = stats.queryExternalStatsForUser(StorageManager.UUID_DEFAULT, user)
        val internalData = (userStats.dataBytes - external.totalBytes).coerceAtLeast(0)
        userStats.appBytes + internalData + external.appBytes
    }.getOrNull()
}
