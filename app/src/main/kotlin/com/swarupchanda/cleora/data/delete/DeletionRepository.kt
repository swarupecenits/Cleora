package com.swarupchanda.cleora.data.delete

import android.app.RecoverableSecurityException
import android.content.Context
import android.content.IntentSender
import android.media.MediaScannerConnection
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.net.toUri
import androidx.room.withTransaction
import com.swarupchanda.cleora.data.local.CleanupLogEntity
import com.swarupchanda.cleora.data.local.CleoraDatabase
import com.swarupchanda.cleora.data.media.MediaStoreSource
import com.swarupchanda.cleora.data.repository.StorageRepository
import com.swarupchanda.cleora.di.Clock
import com.swarupchanda.cleora.domain.model.DeleteMode
import com.swarupchanda.cleora.domain.model.FileItem
import com.swarupchanda.cleora.domain.model.FileOrigin
import com.swarupchanda.cleora.domain.model.ItemKey
import com.swarupchanda.cleora.domain.model.MediaItem
import com.swarupchanda.cleora.domain.model.MediaKind
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

enum class TargetKind { MEDIA, FILE, DOCUMENT }

/** Something the user chose to delete. */
data class DeleteTarget(
    val key: String,
    val uri: String,
    val name: String,
    val sizeBytes: Long,
    val kind: TargetKind,
    val mediaId: Long? = null,
    val mediaKind: MediaKind? = null,
    val path: String? = null,
)

fun MediaItem.toDeleteTarget() = DeleteTarget(
    key = ItemKey.media(id),
    uri = uri,
    name = displayName,
    sizeBytes = sizeBytes,
    kind = TargetKind.MEDIA,
    mediaId = id,
    mediaKind = kind,
    path = absolutePath,
)

fun FileItem.toDeleteTarget() = DeleteTarget(
    key = key,
    uri = uri,
    name = name,
    sizeBytes = sizeBytes,
    kind = when (origin) {
        FileOrigin.MEDIA_STORE -> TargetKind.MEDIA
        FileOrigin.FILE_SYSTEM -> TargetKind.FILE
        FileOrigin.DOCUMENT_TREE -> TargetKind.DOCUMENT
    },
    mediaId = mediaId,
    path = path,
)

enum class FailureReason {
    /** The user declined the system confirmation. */
    DECLINED,

    /** Android did not allow CLEORA to remove the file. */
    NOT_PERMITTED,

    /** The file could not be removed for another reason (still present afterwards). */
    FAILED,
}

data class FailedTarget(val target: DeleteTarget, val reason: FailureReason)

data class DeletionOutcome(
    val removed: List<DeleteTarget>,
    val failed: List<FailedTarget>,
    /** True when media went to the system trash instead of being deleted. */
    val trashed: Boolean,
) {
    val bytesFreed: Long get() = removed.sumOf { it.sizeBytes }
}

/** A system confirmation needed before MediaStore removes [targets]. */
data class ConsentRequest(val intentSender: IntentSender, val targets: List<DeleteTarget>)

/** Result of deleting media directly on Android 10. */
data class LegacyResult(
    val removed: List<DeleteTarget>,
    val failed: List<FailedTarget>,
    /** Items Android wants the user to approve one by one (RecoverableSecurityException). */
    val needsConsent: List<ConsentRequest>,
)

/**
 * Low-level deletion steps. The UI drives the sequence (confirm, system consent, verify, report) so that nothing
 * is ever deleted without the user's explicit approval.
 */
@Singleton
class DeletionRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val db: CleoraDatabase,
    private val mediaStore: MediaStoreSource,
    private val storageRepository: StorageRepository,
    private val clock: Clock,
) {
    private val resolver get() = context.contentResolver

    val supportsTrash: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    /** Android 11+: system confirmations for MediaStore items, in batches. */
    fun consentRequests(media: List<DeleteTarget>, mode: DeleteMode): List<ConsentRequest> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || media.isEmpty()) return emptyList()
        return media.chunked(CONSENT_BATCH).map { batch ->
            val uris = batch.map { it.uri.toUri() }
            val pending = if (mode == DeleteMode.TRASH) {
                MediaStore.createTrashRequest(resolver, uris, true)
            } else {
                MediaStore.createDeleteRequest(resolver, uris)
            }
            ConsentRequest(pending.intentSender, batch)
        }
    }

    /** Android 10: delete media directly (legacy storage), collecting items that need per-item consent. */
    suspend fun deleteLegacyMedia(media: List<DeleteTarget>): LegacyResult = withContext(Dispatchers.IO) {
        val removed = ArrayList<DeleteTarget>()
        val failed = ArrayList<FailedTarget>()
        val consent = ArrayList<ConsentRequest>()
        for (target in media) {
            try {
                val rows = resolver.delete(target.uri.toUri(), null, null)
                if (rows > 0 || !exists(target)) removed += target else failed += FailedTarget(target, FailureReason.FAILED)
            } catch (e: RecoverableSecurityException) {
                consent += ConsentRequest(e.userAction.actionIntent.intentSender, listOf(target))
            } catch (_: SecurityException) {
                failed += FailedTarget(target, FailureReason.NOT_PERMITTED)
            } catch (_: Exception) {
                failed += FailedTarget(target, FailureReason.FAILED)
            }
        }
        LegacyResult(removed, failed, consent)
    }

    /** Android 10: retry one item after the user approved its RecoverableSecurityException. */
    suspend fun retryLegacy(target: DeleteTarget): Boolean = withContext(Dispatchers.IO) {
        runCatching { resolver.delete(target.uri.toUri(), null, null) > 0 || !exists(target) }.getOrDefault(false)
    }

    /** Checks which MediaStore items are gone (deleted or trashed) after a system confirmation. */
    suspend fun verifyMedia(batch: List<DeleteTarget>): Pair<List<DeleteTarget>, List<DeleteTarget>> = withContext(Dispatchers.IO) {
        val byKind = batch.groupBy { it.mediaKind ?: MediaKind.IMAGE }
        val stillThere = HashSet<Long>()
        byKind.forEach { (kind, items) ->
            stillThere += mediaStore.existingIds(kind, items.mapNotNull { it.mediaId })
        }
        batch.partition { it.mediaId == null || it.mediaId !in stillThere }
    }

    /** Deletes files found by the file walk or inside granted folders. These cannot go to the system trash. */
    suspend fun deleteFiles(targets: List<DeleteTarget>): Pair<List<DeleteTarget>, List<FailedTarget>> = withContext(Dispatchers.IO) {
        val removed = ArrayList<DeleteTarget>()
        val failed = ArrayList<FailedTarget>()
        val scanned = ArrayList<String>()
        for (target in targets) {
            val ok = when (target.kind) {
                TargetKind.FILE -> {
                    val file = target.path?.let(::File) ?: target.uri.toUri().path?.let(::File)
                    if (file == null) {
                        false
                    } else {
                        val deleted = file.delete() || !file.exists()
                        if (deleted) scanned += file.absolutePath
                        deleted
                    }
                }
                TargetKind.DOCUMENT -> runCatching { DocumentsContract.deleteDocument(resolver, target.uri.toUri()) }.getOrDefault(false)
                TargetKind.MEDIA -> false
            }
            if (ok) removed += target else failed += FailedTarget(target, FailureReason.NOT_PERMITTED)
        }
        if (scanned.isNotEmpty()) MediaScannerConnection.scanFile(context, scanned.toTypedArray(), null, null)
        removed to failed
    }

    /** Removes deleted items from the index, records the cleanup and refreshes storage numbers. */
    suspend fun commit(outcome: DeletionOutcome, source: String) {
        val mediaIds = outcome.removed.mapNotNull { it.mediaId }
        val fileKeys = outcome.removed.filter { it.kind != TargetKind.MEDIA }.map { it.key }
        val filePaths = outcome.removed.filter { it.kind == TargetKind.FILE }.mapNotNull { it.path }
        db.withTransaction {
            mediaIds.chunked(500).forEach {
                db.mediaDao().deleteByIds(it)
                db.swipeDao().deleteDecisionsForMedia(it)
            }
            fileKeys.chunked(500).forEach { db.fileDao().deleteByKeys(it) }
            filePaths.chunked(500).forEach { db.mediaDao().deleteByPaths(it) }
            if (outcome.removed.isNotEmpty() || outcome.failed.isNotEmpty()) {
                db.historyDao().insertCleanup(
                    CleanupLogEntity(
                        timestamp = clock.now(),
                        source = source,
                        deletedCount = outcome.removed.size,
                        failedCount = outcome.failed.count { it.reason != FailureReason.DECLINED },
                        bytesFreed = if (outcome.trashed) 0 else outcome.bytesFreed,
                        trashed = outcome.trashed,
                    ),
                )
            }
        }
        storageRepository.refreshDeviceStats()
    }

    /** Android 11+: confirmation to permanently delete everything in the system trash. */
    suspend fun emptyTrashRequest(): ConsentRequest? = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@withContext null
        val uris = mediaStore.trashedUris()
        if (uris.isEmpty()) return@withContext null
        val pending = MediaStore.createDeleteRequest(resolver, uris)
        ConsentRequest(
            pending.intentSender,
            uris.map { DeleteTarget(key = it.toString(), uri = it.toString(), name = "", sizeBytes = 0, kind = TargetKind.MEDIA) },
        )
    }

    private fun exists(target: DeleteTarget): Boolean {
        val kind = target.mediaKind ?: return false
        val id = target.mediaId ?: return false
        return id in mediaStore.existingIds(kind, listOf(id))
    }

    private companion object {
        const val CONSENT_BATCH = 500
    }
}
