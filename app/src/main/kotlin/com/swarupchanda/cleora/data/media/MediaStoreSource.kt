package com.swarupchanda.cleora.data.media

import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.provider.MediaStore
import com.swarupchanda.cleora.domain.model.MediaKind
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Reads photos, videos and audio from MediaStore. All calls block and must run off the main thread. */
@Singleton
class MediaStoreSource @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val resolver get() = context.contentResolver

    data class Row(
        val id: Long,
        val kind: MediaKind,
        val displayName: String,
        val relativePath: String,
        val absolutePath: String?,
        val volume: String,
        val bucketName: String?,
        val mimeType: String?,
        val size: Long,
        val dateTakenMillis: Long?,
        val dateModifiedMillis: Long,
        val dateAddedMillis: Long,
        val width: Int,
        val height: Int,
        val durationMillis: Long,
        val isFavorite: Boolean,
        val generation: Long,
    )

    fun collection(kind: MediaKind): Uri = when (kind) {
        MediaKind.IMAGE -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        MediaKind.VIDEO -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        MediaKind.AUDIO -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    }

    fun itemUri(kind: MediaKind, id: Long): Uri = ContentUris.withAppendedId(collection(kind), id)

    /** Changes when MediaStore rebuilds its database, which invalidates stored ids. */
    fun version(): String = MediaStore.getVersion(context)

    /**
     * MediaStore's change counters for every external volume, such as "external_primary=412". Any added, changed
     * or deleted item moves it on. Null before Android 11, which has no generation numbers.
     */
    fun generationKey(): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return try {
            MediaStore.getExternalVolumeNames(context).sorted().joinToString(";") { "$it=${MediaStore.getGeneration(context, it)}" }
        } catch (_: Exception) {
            null
        }
    }

    /** Number of items of [kind], used to size scan progress. */
    fun count(kind: MediaKind): Int = runCatching {
        resolver.query(collection(kind), arrayOf(MediaStore.MediaColumns._ID), "${MediaStore.MediaColumns.SIZE} > 0", null, null)
            ?.use { it.count } ?: 0
    }.getOrDefault(0)

    /** Streams every item of [kind]. Returns the number of rows read. */
    fun forEach(kind: MediaKind, signal: CancellationSignal?, block: (Row) -> Unit): Int {
        val columns = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.RELATIVE_PATH)
            @Suppress("DEPRECATION")
            add(MediaStore.MediaColumns.DATA)
            add(MediaStore.MediaColumns.VOLUME_NAME)
            add(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            add(MediaStore.MediaColumns.MIME_TYPE)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_TAKEN)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.MediaColumns.WIDTH)
            add(MediaStore.MediaColumns.HEIGHT)
            add(MediaStore.MediaColumns.DURATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.MediaColumns.IS_FAVORITE)
                add(MediaStore.MediaColumns.GENERATION_MODIFIED)
            }
        }.toTypedArray()
        val selection = "${MediaStore.MediaColumns.SIZE} > 0"
        var count = 0
        resolver.query(collection(kind), columns, selection, null, null, signal)?.use { c ->
            val idx = Indexes(c)
            while (c.moveToNext()) {
                block(readRow(c, idx, kind))
                count++
            }
        }
        return count
    }

    /** Ids of [kind] that still exist (not deleted and not trashed). */
    fun existingIds(kind: MediaKind, ids: Collection<Long>): Set<Long> {
        if (ids.isEmpty()) return emptySet()
        val found = HashSet<Long>()
        ids.chunked(500).forEach { chunk ->
            val selection = "${MediaStore.MediaColumns._ID} IN (${chunk.joinToString(",")})"
            resolver.query(collection(kind), arrayOf(MediaStore.MediaColumns._ID), selection, null, null)?.use { c ->
                while (c.moveToNext()) found += c.getLong(0)
            }
        }
        return found
    }

    /** Total size of items currently in the system trash (Android 11+). */
    fun trashedBytes(): Long {
        var total = 0L
        forEachTrashed(MediaStore.MediaColumns.SIZE) { _, c -> total += c.getLong(0) }
        return total
    }

    /** Uris of items currently in the system trash, used to empty it (Android 11+). */
    fun trashedUris(): List<Uri> {
        val out = ArrayList<Uri>()
        forEachTrashed(MediaStore.MediaColumns._ID) { kind, c -> out += itemUri(kind, c.getLong(0)) }
        return out
    }

    private inline fun forEachTrashed(column: String, block: (MediaKind, Cursor) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        for (kind in MediaKind.entries) {
            val args = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY) }
            try {
                resolver.query(collection(kind), arrayOf(column), args, null)?.use { c ->
                    while (c.moveToNext()) block(kind, c)
                }
            } catch (_: Exception) {
                // Without permission for this media type the trash can't be read; count it as empty.
            }
        }
    }

    private class Indexes(c: Cursor) {
        val id = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
        val name = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
        val relative = c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)

        @Suppress("DEPRECATION")
        val data = c.getColumnIndex(MediaStore.MediaColumns.DATA)
        val volume = c.getColumnIndex(MediaStore.MediaColumns.VOLUME_NAME)
        val bucket = c.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
        val mime = c.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
        val size = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
        val taken = c.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN)
        val modified = c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
        val added = c.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
        val width = c.getColumnIndex(MediaStore.MediaColumns.WIDTH)
        val height = c.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
        val duration = c.getColumnIndex(MediaStore.MediaColumns.DURATION)
        val favorite = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) c.getColumnIndex(MediaStore.MediaColumns.IS_FAVORITE) else -1
        val generation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) c.getColumnIndex(MediaStore.MediaColumns.GENERATION_MODIFIED) else -1
    }

    private fun Cursor.str(i: Int): String? = if (i >= 0 && !isNull(i)) getString(i) else null
    private fun Cursor.long(i: Int): Long = if (i >= 0 && !isNull(i)) getLong(i) else 0L
    private fun Cursor.int(i: Int): Int = if (i >= 0 && !isNull(i)) getInt(i) else 0

    private fun readRow(c: Cursor, i: Indexes, kind: MediaKind): Row {
        val id = c.getLong(i.id)
        val absolute = c.str(i.data)
        val name = c.str(i.name) ?: absolute?.substringAfterLast('/') ?: "item-$id"
        return Row(
            id = id,
            kind = kind,
            displayName = name,
            relativePath = c.str(i.relative) ?: "",
            absolutePath = absolute,
            volume = c.str(i.volume) ?: MediaStore.VOLUME_EXTERNAL_PRIMARY,
            bucketName = c.str(i.bucket),
            mimeType = c.str(i.mime),
            size = c.long(i.size),
            dateTakenMillis = c.long(i.taken).takeIf { it > 0 },
            dateModifiedMillis = c.long(i.modified) * 1000L,
            dateAddedMillis = c.long(i.added) * 1000L,
            width = c.int(i.width),
            height = c.int(i.height),
            durationMillis = c.long(i.duration),
            isFavorite = c.int(i.favorite) == 1,
            generation = c.long(i.generation),
        )
    }
}
