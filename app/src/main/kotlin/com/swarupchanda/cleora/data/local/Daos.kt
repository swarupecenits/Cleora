package com.swarupchanda.cleora.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaDao {
    @Query("SELECT id, kind, size, date_modified, generation, partial_hash, sha256, phash, analysis_flags FROM media")
    suspend fun signatures(): List<MediaSignature>

    @Upsert
    suspend fun upsert(items: List<MediaEntity>)

    @Query("DELETE FROM media WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM media WHERE absolute_path IN (:paths)")
    suspend fun deleteByPaths(paths: List<String>)

    @Query("DELETE FROM media WHERE kind = :kind")
    suspend fun deleteKind(kind: Int)

    @Query("DELETE FROM media")
    suspend fun clear()

    @Query("SELECT * FROM media WHERE id = :id")
    suspend fun byId(id: Long): MediaEntity?

    @Query("SELECT * FROM media WHERE id IN (:ids)")
    suspend fun byIds(ids: List<Long>): List<MediaEntity>

    @Query("SELECT * FROM media WHERE id = :id")
    fun observeById(id: Long): Flow<MediaEntity?>

    @Query("SELECT * FROM media")
    fun observeAll(): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media")
    suspend fun all(): List<MediaEntity>

    @Query("SELECT absolute_path FROM media WHERE absolute_path IS NOT NULL")
    suspend fun absolutePaths(): List<String>

    @Query("SELECT * FROM media WHERE kind = :kind AND size >= :minSize ORDER BY size DESC")
    fun observeLarge(kind: Int, minSize: Long): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media WHERE size >= :minSize ORDER BY size DESC")
    fun observeLargeAnyKind(minSize: Long): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media WHERE source = :source ORDER BY capture_time DESC")
    fun observeBySource(source: Int): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media WHERE messaging_app IS NOT NULL ORDER BY size DESC")
    fun observeMessaging(): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media WHERE sha256 IN (SELECT sha256 FROM media WHERE sha256 IS NOT NULL GROUP BY sha256 HAVING COUNT(*) > 1)")
    fun observeDuplicateRows(): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media WHERE sha256 IN (SELECT sha256 FROM media WHERE sha256 IS NOT NULL GROUP BY sha256 HAVING COUNT(*) > 1)")
    suspend fun duplicateRows(): List<MediaEntity>

    @Query("SELECT * FROM media WHERE kind = 0 AND phash IS NOT NULL")
    fun observePerceptuallyHashed(): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media WHERE kind = 0 AND phash IS NOT NULL")
    suspend fun perceptuallyHashed(): List<MediaEntity>

    @Query("SELECT * FROM media WHERE kind IN (:kinds) AND size >= :minSize")
    suspend fun duplicateCandidates(kinds: List<Int>, minSize: Long): List<MediaEntity>

    @Query("SELECT * FROM media WHERE kind = 0 AND phash IS NULL AND (analysis_flags & 2) = 0")
    suspend fun imagesNeedingPerceptualHash(): List<MediaEntity>

    @Query("UPDATE media SET partial_hash = :hash WHERE id = :id")
    suspend fun setPartialHash(id: Long, hash: Long)

    @Query("UPDATE media SET sha256 = :sha WHERE id = :id")
    suspend fun setSha256(id: Long, sha: String)

    @Query("UPDATE media SET phash = :hash WHERE id = :id")
    suspend fun setPerceptualHash(id: Long, hash: Long)

    @Query("UPDATE media SET analysis_flags = analysis_flags | :flag WHERE id = :id")
    suspend fun addAnalysisFlag(id: Long, flag: Int)

    @Query("SELECT kind, in_downloads, COUNT(*) AS count, COALESCE(SUM(size), 0) AS bytes FROM media GROUP BY kind, in_downloads")
    fun observeTotals(): Flow<List<MediaTotalRow>>

    @Query("SELECT kind, in_downloads, COUNT(*) AS count, COALESCE(SUM(size), 0) AS bytes FROM media GROUP BY kind, in_downloads")
    suspend fun totals(): List<MediaTotalRow>

    @Query("SELECT COUNT(*) FROM media")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM media ORDER BY date_added DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<MediaEntity>>

    @RawQuery(observedEntities = [MediaEntity::class])
    suspend fun rawQuery(query: SupportSQLiteQuery): List<MediaEntity>

    @RawQuery(observedEntities = [MediaEntity::class])
    suspend fun rawCount(query: SupportSQLiteQuery): Int
}

@Dao
interface FileDao {
    @Upsert
    suspend fun upsert(items: List<FileEntity>)

    @Query("DELETE FROM file WHERE origin = :origin AND scan_id != :scanId")
    suspend fun deleteStale(origin: Int, scanId: Long)

    @Query("DELETE FROM file WHERE tree_uri = :treeUri AND scan_id != :scanId")
    suspend fun deleteStaleInTree(treeUri: String, scanId: Long)

    @Query("DELETE FROM file WHERE tree_uri = :treeUri")
    suspend fun deleteTree(treeUri: String)

    @Query("DELETE FROM file WHERE origin = :origin")
    suspend fun deleteOrigin(origin: Int)

    @Query("DELETE FROM file WHERE file_key IN (:keys)")
    suspend fun deleteByKeys(keys: List<String>)

    @Query("SELECT * FROM file WHERE file_key IN (:keys)")
    suspend fun byKeys(keys: List<String>): List<FileEntity>

    @Query("SELECT * FROM file WHERE size >= :minSize ORDER BY size DESC")
    fun observeLarge(minSize: Long): Flow<List<FileEntity>>

    @Query("SELECT * FROM file WHERE messaging_app IS NOT NULL ORDER BY size DESC")
    fun observeMessaging(): Flow<List<FileEntity>>

    @Query("SELECT * FROM file")
    fun observeAll(): Flow<List<FileEntity>>

    @Query("SELECT * FROM file")
    suspend fun all(): List<FileEntity>

    @Query("SELECT * FROM file ORDER BY modified DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<FileEntity>>

    @Query("SELECT COUNT(*) FROM file")
    fun observeCount(): Flow<Int>
}

@Dao
interface CategoryTotalDao {
    @Query("SELECT * FROM category_total")
    fun observeAll(): Flow<List<CategoryTotalEntity>>

    @Query("SELECT * FROM category_total")
    suspend fun all(): List<CategoryTotalEntity>

    @Query("DELETE FROM category_total WHERE origin = :origin")
    suspend fun deleteOrigin(origin: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<CategoryTotalEntity>)

    @Transaction
    suspend fun replaceOrigin(origin: Int, items: List<CategoryTotalEntity>) {
        deleteOrigin(origin)
        insertAll(items)
    }
}

@Dao
interface HistoryDao {
    @Insert
    suspend fun insertScan(record: ScanRecordEntity): Long

    @Query("SELECT * FROM scan_record ORDER BY finished_at DESC LIMIT :limit")
    fun observeScans(limit: Int): Flow<List<ScanRecordEntity>>

    @Query("SELECT * FROM scan_record WHERE status = 0 ORDER BY finished_at DESC LIMIT 1")
    fun observeLastCompletedScan(): Flow<ScanRecordEntity?>

    @Query("SELECT * FROM scan_record WHERE status = 0 ORDER BY finished_at DESC LIMIT 1")
    suspend fun lastCompletedScan(): ScanRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSnapshot(snapshot: SnapshotEntity)

    @Query("SELECT * FROM storage_snapshot WHERE timestamp >= :since ORDER BY timestamp ASC")
    fun observeSnapshots(since: Long): Flow<List<SnapshotEntity>>

    @Query("DELETE FROM storage_snapshot WHERE timestamp < :before")
    suspend fun pruneSnapshots(before: Long)

    @Insert
    suspend fun insertCleanup(log: CleanupLogEntity)

    @Query("SELECT * FROM cleanup_log ORDER BY timestamp DESC LIMIT :limit")
    fun observeCleanups(limit: Int): Flow<List<CleanupLogEntity>>

    @Query("SELECT COALESCE(SUM(bytes_freed), 0) FROM cleanup_log")
    fun observeTotalFreed(): Flow<Long>

    @Query("DELETE FROM scan_record")
    suspend fun clearScans()

    @Query("DELETE FROM cleanup_log")
    suspend fun clearCleanups()

    @Query("DELETE FROM storage_snapshot")
    suspend fun clearSnapshots()
}

@Dao
interface SwipeDao {
    @Insert
    suspend fun insertSession(session: SwipeSessionEntity): Long

    @Query("SELECT * FROM swipe_session WHERE id = :id")
    suspend fun session(id: Long): SwipeSessionEntity?

    @Query("SELECT * FROM swipe_session WHERE id = :id")
    fun observeSession(id: Long): Flow<SwipeSessionEntity?>

    @Query("SELECT * FROM swipe_session ORDER BY updated_at DESC")
    fun observeSessions(): Flow<List<SwipeSessionEntity>>

    @Query("UPDATE swipe_session SET updated_at = :now WHERE id = :id")
    suspend fun touch(id: Long, now: Long)

    @Query("UPDATE swipe_session SET completed = :completed, updated_at = :now WHERE id = :id")
    suspend fun setCompleted(id: Long, completed: Boolean, now: Long)

    @Query("DELETE FROM swipe_session WHERE id = :id")
    suspend fun deleteSession(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDecision(decision: SwipeDecisionEntity): Long

    @Query("SELECT * FROM swipe_decision WHERE session_id = :sessionId ORDER BY seq DESC LIMIT 1")
    suspend fun lastDecision(sessionId: Long): SwipeDecisionEntity?

    @Query("DELETE FROM swipe_decision WHERE seq = :seq")
    suspend fun deleteDecision(seq: Long)

    @Query("UPDATE swipe_decision SET decision = :decision WHERE session_id = :sessionId AND media_id IN (:mediaIds)")
    suspend fun setDecision(sessionId: Long, mediaIds: List<Long>, decision: Int)

    @Query("DELETE FROM swipe_decision WHERE media_id IN (:mediaIds)")
    suspend fun deleteDecisionsForMedia(mediaIds: List<Long>)

    @Query("DELETE FROM swipe_decision")
    suspend fun clearDecisions()

    @Query(
        "SELECT session_id, " +
            "SUM(CASE WHEN decision = 0 THEN 1 ELSE 0 END) AS kept, " +
            "SUM(CASE WHEN decision = 1 THEN 1 ELSE 0 END) AS marked, " +
            "COALESCE(SUM(CASE WHEN decision = 1 THEN size ELSE 0 END), 0) AS marked_bytes " +
            "FROM swipe_decision GROUP BY session_id",
    )
    fun observeStats(): Flow<List<SwipeStatsRow>>

    @Query(
        "SELECT m.* FROM media m INNER JOIN swipe_decision d ON d.media_id = m.id " +
            "WHERE d.session_id = :sessionId AND d.decision = 1 ORDER BY d.seq DESC",
    )
    fun observeMarked(sessionId: Long): Flow<List<MediaEntity>>
}

@Dao
interface FolderGrantDao {
    @Query("SELECT * FROM folder_grant ORDER BY granted_at DESC")
    fun observeAll(): Flow<List<FolderGrantEntity>>

    @Query("SELECT * FROM folder_grant")
    suspend fun all(): List<FolderGrantEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(grant: FolderGrantEntity)

    @Query("DELETE FROM folder_grant WHERE tree_uri = :treeUri")
    suspend fun delete(treeUri: String)
}
