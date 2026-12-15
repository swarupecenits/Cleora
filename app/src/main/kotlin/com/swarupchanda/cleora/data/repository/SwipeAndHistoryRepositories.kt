package com.swarupchanda.cleora.data.repository

import androidx.sqlite.db.SimpleSQLiteQuery
import com.swarupchanda.cleora.data.local.CleanupLogEntity
import com.swarupchanda.cleora.data.local.ExclusionSql
import com.swarupchanda.cleora.data.local.HistoryDao
import com.swarupchanda.cleora.data.local.MediaDao
import com.swarupchanda.cleora.data.local.ScanRecordEntity
import com.swarupchanda.cleora.data.local.SwipeDao
import com.swarupchanda.cleora.data.local.SwipeDecisionEntity
import com.swarupchanda.cleora.data.local.SwipeSessionEntity
import com.swarupchanda.cleora.data.local.toDomain
import com.swarupchanda.cleora.data.prefs.SettingsRepository
import com.swarupchanda.cleora.di.Clock
import com.swarupchanda.cleora.domain.model.MediaItem
import com.swarupchanda.cleora.domain.model.MediaSource
import com.swarupchanda.cleora.domain.model.MessagingApp
import com.swarupchanda.cleora.domain.model.SwipeDecision
import com.swarupchanda.cleora.domain.model.SwipeFilter
import com.swarupchanda.cleora.domain.model.SwipeSessionSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** SwipeClean sessions. Decisions are stored locally; nothing is deleted until the user confirms in review. */
@Singleton
class SwipeRepository @Inject constructor(
    private val swipeDao: SwipeDao,
    private val mediaDao: MediaDao,
    private val settings: SettingsRepository,
    private val clock: Clock,
) {
    val sessions: Flow<List<SwipeSessionSummary>> =
        combine(swipeDao.observeSessions(), swipeDao.observeStats()) { sessions, stats ->
            val byId = stats.associateBy { it.sessionId }
            sessions.map { s ->
                val st = byId[s.id]
                SwipeSessionSummary(
                    id = s.id,
                    filter = SwipeFilter.entries.getOrElse(s.filter) { SwipeFilter.ALL },
                    createdAtMillis = s.createdAt,
                    updatedAtMillis = s.updatedAt,
                    totalCount = s.totalCount,
                    keptCount = st?.kept ?: 0,
                    markedCount = st?.marked ?: 0,
                    markedBytes = st?.markedBytes ?: 0L,
                    isCompleted = s.completed,
                )
            }
        }

    fun session(id: Long): Flow<SwipeSessionSummary?> = sessions.map { list -> list.firstOrNull { it.id == id } }

    suspend fun countFor(filter: SwipeFilter): Int {
        val excluded = exclusions()
        return mediaDao.rawCount(SimpleSQLiteQuery("SELECT COUNT(*) FROM media WHERE ${where(filter)}${excluded.sql}", excluded.args.toTypedArray()))
    }

    suspend fun start(filter: SwipeFilter): Long {
        val now = clock.now()
        return swipeDao.insertSession(
            SwipeSessionEntity(filter = filter.ordinal, createdAt = now, updatedAt = now, totalCount = countFor(filter), completed = false),
        )
    }

    /**
     * The next [limit] items of the session that have no decision yet, in the filter's order. Exclusions are
     * applied in SQL so a run of excluded photos can't produce an empty batch while photos remain.
     */
    suspend fun nextBatch(sessionId: Long, filter: SwipeFilter, limit: Int): List<MediaItem> {
        val excluded = exclusions()
        val query = SimpleSQLiteQuery(
            "SELECT * FROM media WHERE ${where(filter)}${excluded.sql} AND id NOT IN " +
                "(SELECT media_id FROM swipe_decision WHERE session_id = ?) ORDER BY ${order(filter)} LIMIT ?",
            (excluded.args + sessionId + limit).toTypedArray(),
        )
        return mediaDao.rawQuery(query).map { it.toDomain() }
    }

    suspend fun remaining(sessionId: Long, filter: SwipeFilter): Int {
        val excluded = exclusions()
        return mediaDao.rawCount(
            SimpleSQLiteQuery(
                "SELECT COUNT(*) FROM media WHERE ${where(filter)}${excluded.sql} AND id NOT IN " +
                    "(SELECT media_id FROM swipe_decision WHERE session_id = ?)",
                (excluded.args + sessionId).toTypedArray(),
            ),
        )
    }

    suspend fun decide(sessionId: Long, item: MediaItem, decision: SwipeDecision) {
        val now = clock.now()
        swipeDao.insertDecision(
            SwipeDecisionEntity(sessionId = sessionId, mediaId = item.id, decision = decision.ordinal, decidedAt = now, size = item.sizeBytes),
        )
        swipeDao.touch(sessionId, now)
    }

    /** Removes the most recent decision and returns the id of the item it applied to. */
    suspend fun undo(sessionId: Long): Long? {
        val last = swipeDao.lastDecision(sessionId) ?: return null
        swipeDao.deleteDecision(last.seq)
        swipeDao.touch(sessionId, clock.now())
        return last.mediaId
    }

    fun marked(sessionId: Long): Flow<List<MediaItem>> = swipeDao.observeMarked(sessionId).map { rows -> rows.map { it.toDomain() } }

    /** Moves items from the deletion queue back to "keep". */
    suspend fun keep(sessionId: Long, mediaIds: List<Long>) {
        mediaIds.chunked(500).forEach { swipeDao.setDecision(sessionId, it, SwipeDecision.KEEP.ordinal) }
        swipeDao.touch(sessionId, clock.now())
    }

    suspend fun setCompleted(sessionId: Long, completed: Boolean) = swipeDao.setCompleted(sessionId, completed, clock.now())

    suspend fun deleteSession(sessionId: Long) = swipeDao.deleteSession(sessionId)

    suspend fun sessionRecord(sessionId: Long): SwipeSessionEntity? = swipeDao.session(sessionId)

    private suspend fun exclusions(): ExclusionSql = settings.current().let { ExclusionSql.of(it.excludedFolders, it.excludedExtensions) }

    private fun where(filter: SwipeFilter): String = when (filter) {
        SwipeFilter.ALL, SwipeFilter.OLDEST, SwipeFilter.NEWEST, SwipeFilter.LARGEST, SwipeFilter.SMALLEST -> "kind = 0"
        SwipeFilter.SCREENSHOTS -> "kind = 0 AND source = ${MediaSource.SCREENSHOT.ordinal}"
        SwipeFilter.CAMERA -> "kind = 0 AND source = ${MediaSource.CAMERA.ordinal}"
        SwipeFilter.DOWNLOADS -> "kind = 0 AND in_downloads = 1"
        SwipeFilter.WHATSAPP -> "kind = 0 AND messaging_app IN (${MessagingApp.WHATSAPP.ordinal}, ${MessagingApp.WHATSAPP_BUSINESS.ordinal})"
        SwipeFilter.VIDEOS -> "kind = 1"
    }

    private fun order(filter: SwipeFilter): String = when (filter) {
        SwipeFilter.OLDEST -> "capture_time ASC, id ASC"
        SwipeFilter.LARGEST -> "size DESC, id DESC"
        SwipeFilter.SMALLEST -> "size ASC, id ASC"
        else -> "capture_time DESC, id DESC"
    }
}

enum class ScanStatus { COMPLETED, CANCELLED, FAILED }

data class ScanHistoryItem(
    val id: Long,
    val startedAtMillis: Long,
    val finishedAtMillis: Long,
    val mediaCount: Int,
    val fileCount: Int,
    val duplicateGroups: Int,
    val duplicateBytes: Long,
    val similarGroups: Int,
    val recoverableBytes: Long,
    val status: ScanStatus,
    val automatic: Boolean,
)

data class CleanupHistoryItem(
    val id: Long,
    val timestampMillis: Long,
    val source: String,
    val deletedCount: Int,
    val failedCount: Int,
    val bytesFreed: Long,
    val trashed: Boolean,
)

@Singleton
class HistoryRepository @Inject constructor(
    private val historyDao: HistoryDao,
) {
    fun scans(limit: Int = 50): Flow<List<ScanHistoryItem>> = historyDao.observeScans(limit).map { rows -> rows.map { it.toItem() } }

    fun cleanups(limit: Int = 50): Flow<List<CleanupHistoryItem>> = historyDao.observeCleanups(limit).map { rows -> rows.map { it.toItem() } }

    val totalFreed: Flow<Long> = historyDao.observeTotalFreed()

    suspend fun clear() {
        historyDao.clearScans()
        historyDao.clearCleanups()
        historyDao.clearSnapshots()
    }

    private fun ScanRecordEntity.toItem() = ScanHistoryItem(
        id = id,
        startedAtMillis = startedAt,
        finishedAtMillis = finishedAt,
        mediaCount = mediaCount,
        fileCount = fileCount,
        duplicateGroups = duplicateGroups,
        duplicateBytes = duplicateBytes,
        similarGroups = similarGroups,
        recoverableBytes = recoverableBytes,
        status = ScanStatus.entries.getOrElse(status) { ScanStatus.FAILED },
        automatic = trigger == 1,
    )

    private fun CleanupLogEntity.toItem() = CleanupHistoryItem(id, timestamp, source, deletedCount, failedCount, bytesFreed, trashed)
}
