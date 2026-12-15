package com.swarupchanda.cleora.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** A MediaStore item plus the analysis CLEORA computed for it. Hashes are cleared when the file changes. */
@Entity(
    tableName = "media",
    indices = [
        Index("kind"), Index("size"), Index("source"), Index("sha256"), Index("capture_time"),
        Index("messaging_app"), Index("in_downloads"),
    ],
)
data class MediaEntity(
    @PrimaryKey val id: Long,
    val uri: String,
    val kind: Int,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "relative_path") val relativePath: String,
    @ColumnInfo(name = "absolute_path") val absolutePath: String?,
    val volume: String,
    @ColumnInfo(name = "bucket_name") val bucketName: String?,
    @ColumnInfo(name = "mime_type") val mimeType: String?,
    val size: Long,
    @ColumnInfo(name = "date_taken") val dateTaken: Long?,
    @ColumnInfo(name = "date_modified") val dateModified: Long,
    @ColumnInfo(name = "date_added") val dateAdded: Long,
    @ColumnInfo(name = "capture_time") val captureTime: Long,
    val width: Int,
    val height: Int,
    val duration: Long,
    val source: Int,
    @ColumnInfo(name = "messaging_app") val messagingApp: Int?,
    @ColumnInfo(name = "messaging_bucket") val messagingBucket: Int?,
    @ColumnInfo(name = "messaging_sent") val messagingSent: Boolean,
    @ColumnInfo(name = "messaging_hidden") val messagingHidden: Boolean,
    @ColumnInfo(name = "is_favorite") val isFavorite: Boolean,
    @ColumnInfo(name = "in_downloads") val inDownloads: Boolean,
    val generation: Long,
    @ColumnInfo(name = "partial_hash") val partialHash: Long? = null,
    val sha256: String? = null,
    val phash: Long? = null,
    /** Bit flags of analysis steps that failed for this file (see [AnalysisFlags]). */
    @ColumnInfo(name = "analysis_flags") val analysisFlags: Int = 0,
)

object AnalysisFlags {
    const val CONTENT_HASH_FAILED = 1
    const val PERCEPTUAL_HASH_FAILED = 2
}

/** Fields needed to diff the index against MediaStore without loading whole rows. */
data class MediaSignature(
    val id: Long,
    val kind: Int,
    val size: Long,
    @ColumnInfo(name = "date_modified") val dateModified: Long,
    val generation: Long,
    @ColumnInfo(name = "partial_hash") val partialHash: Long?,
    val sha256: String?,
    val phash: Long?,
    @ColumnInfo(name = "analysis_flags") val analysisFlags: Int,
)

data class MediaTotalRow(
    val kind: Int,
    @ColumnInfo(name = "in_downloads") val inDownloads: Boolean,
    val count: Int,
    val bytes: Long,
)

/** A non-media file found by the file-system walk or inside a granted folder. */
@Entity(
    tableName = "file",
    indices = [Index("size"), Index("type"), Index("messaging_app"), Index("tree_uri"), Index("origin")],
)
data class FileEntity(
    @PrimaryKey @ColumnInfo(name = "file_key") val key: String,
    val uri: String,
    val name: String,
    val extension: String,
    val path: String?,
    val location: String,
    val size: Long,
    val modified: Long,
    val type: Int,
    val origin: Int,
    @ColumnInfo(name = "mime_type") val mimeType: String?,
    @ColumnInfo(name = "tree_uri") val treeUri: String?,
    @ColumnInfo(name = "messaging_app") val messagingApp: Int?,
    @ColumnInfo(name = "messaging_bucket") val messagingBucket: Int?,
    @ColumnInfo(name = "messaging_sent") val messagingSent: Boolean,
    @ColumnInfo(name = "messaging_hidden") val messagingHidden: Boolean,
    @ColumnInfo(name = "in_downloads") val inDownloads: Boolean,
    @ColumnInfo(name = "scan_id") val scanId: Long,
)

/** Bytes per storage category found by a file walk, including files too small to keep a row for. */
@Entity(tableName = "category_total", primaryKeys = ["origin", "category"])
data class CategoryTotalEntity(
    val origin: Int,
    val category: Int,
    val bytes: Long,
    val count: Int,
)

@Entity(tableName = "scan_record")
data class ScanRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "finished_at") val finishedAt: Long,
    @ColumnInfo(name = "media_count") val mediaCount: Int,
    @ColumnInfo(name = "file_count") val fileCount: Int,
    @ColumnInfo(name = "duplicate_groups") val duplicateGroups: Int,
    @ColumnInfo(name = "duplicate_bytes") val duplicateBytes: Long,
    @ColumnInfo(name = "similar_groups") val similarGroups: Int,
    @ColumnInfo(name = "recoverable_bytes") val recoverableBytes: Long,
    /** 0 completed, 1 cancelled, 2 failed. */
    val status: Int,
    /** 0 manual, 1 automatic refresh. */
    val trigger: Int,
)

@Entity(tableName = "storage_snapshot")
data class SnapshotEntity(
    @PrimaryKey val timestamp: Long,
    val total: Long,
    val used: Long,
    val images: Long,
    val videos: Long,
    val audio: Long,
    val documents: Long,
    val apps: Long,
    val downloads: Long,
    val other: Long,
)

@Entity(tableName = "cleanup_log")
data class CleanupLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val source: String,
    @ColumnInfo(name = "deleted_count") val deletedCount: Int,
    @ColumnInfo(name = "failed_count") val failedCount: Int,
    @ColumnInfo(name = "bytes_freed") val bytesFreed: Long,
    val trashed: Boolean,
)

@Entity(tableName = "swipe_session")
data class SwipeSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val filter: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "total_count") val totalCount: Int,
    val completed: Boolean,
)

@Entity(
    tableName = "swipe_decision",
    indices = [Index(value = ["session_id", "media_id"], unique = true), Index("media_id")],
    foreignKeys = [
        ForeignKey(
            entity = SwipeSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class SwipeDecisionEntity(
    @PrimaryKey(autoGenerate = true) val seq: Long = 0,
    @ColumnInfo(name = "session_id") val sessionId: Long,
    @ColumnInfo(name = "media_id") val mediaId: Long,
    val decision: Int,
    @ColumnInfo(name = "decided_at") val decidedAt: Long,
    val size: Long,
)

data class SwipeStatsRow(
    @ColumnInfo(name = "session_id") val sessionId: Long,
    val kept: Int,
    val marked: Int,
    @ColumnInfo(name = "marked_bytes") val markedBytes: Long,
)

@Entity(tableName = "folder_grant")
data class FolderGrantEntity(
    @PrimaryKey @ColumnInfo(name = "tree_uri") val treeUri: String,
    val label: String,
    /** 0 messaging media, 1 documents, 2 other. */
    val purpose: Int,
    @ColumnInfo(name = "granted_at") val grantedAt: Long,
)
