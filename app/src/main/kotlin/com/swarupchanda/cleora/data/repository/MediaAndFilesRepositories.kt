package com.swarupchanda.cleora.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import com.swarupchanda.cleora.data.files.DocumentTreeSource
import com.swarupchanda.cleora.data.files.isSystemMarker
import com.swarupchanda.cleora.data.local.FileDao
import com.swarupchanda.cleora.data.local.FolderGrantDao
import com.swarupchanda.cleora.data.local.FolderGrantEntity
import com.swarupchanda.cleora.data.local.MediaDao
import com.swarupchanda.cleora.data.local.MediaEntity
import com.swarupchanda.cleora.data.local.asFileItem
import com.swarupchanda.cleora.data.local.toDomain
import com.swarupchanda.cleora.data.permission.AccessRepository
import com.swarupchanda.cleora.data.prefs.SettingsRepository
import com.swarupchanda.cleora.di.Clock
import com.swarupchanda.cleora.domain.classify.FileTypeClassifier
import com.swarupchanda.cleora.domain.model.FileItem
import com.swarupchanda.cleora.domain.model.FileType
import com.swarupchanda.cleora.domain.model.ItemKey
import com.swarupchanda.cleora.domain.model.MediaItem
import com.swarupchanda.cleora.domain.model.MediaKind
import com.swarupchanda.cleora.domain.model.MediaSource
import com.swarupchanda.cleora.domain.util.ExclusionRules
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Media lists for the Clean screens, with the user's exclusions applied. */
@Singleton
class MediaRepository @Inject constructor(
    private val mediaDao: MediaDao,
    private val settings: SettingsRepository,
) {
    private fun Flow<List<MediaEntity>>.visible(): Flow<List<MediaItem>> =
        combine(this, settings.exclusionRules) { rows, rules -> rows.visible(rules) }.flowOn(Dispatchers.Default)

    fun largeVideos(minBytes: Long): Flow<List<MediaItem>> = mediaDao.observeLarge(MediaKind.VIDEO.ordinal, minBytes).visible()

    fun largeImages(minBytes: Long): Flow<List<MediaItem>> = mediaDao.observeLarge(MediaKind.IMAGE.ordinal, minBytes).visible()

    fun screenshots(): Flow<List<MediaItem>> = mediaDao.observeBySource(MediaSource.SCREENSHOT.ordinal).visible()

    fun messagingMedia(): Flow<List<MediaItem>> = mediaDao.observeMessaging().visible()

    fun recent(limit: Int): Flow<List<MediaItem>> = mediaDao.observeRecent(limit).map { rows -> rows.map { it.toDomain() } }

    fun observe(id: Long): Flow<MediaItem?> = mediaDao.observeById(id).map { it?.toDomain() }

    suspend fun get(id: Long): MediaItem? = mediaDao.byId(id)?.toDomain()

    suspend fun get(ids: Collection<Long>): List<MediaItem> =
        ids.chunked(500).flatMap { chunk -> mediaDao.byIds(chunk).map { it.toDomain() } }

    val indexedCount: Flow<Int> = mediaDao.observeCount()
}

internal fun List<MediaEntity>.visible(rules: ExclusionRules): List<MediaItem> =
    asSequence().filterNot { rules.isExcluded(it.relativePath, it.displayName) }.map { it.toDomain() }.toList()

enum class GrantPurpose { MESSAGING, DOCUMENTS, OTHER }

data class FolderGrant(val treeUri: String, val label: String, val purpose: GrantPurpose, val grantedAtMillis: Long)

data class DirectoryEntry(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedMillis: Long,
    val childCount: Int,
    val type: FileType?,
)

data class DirectoryListing(
    val path: String,
    /** Path relative to the storage root, empty for the root itself. */
    val relativePath: String,
    val parentPath: String?,
    val entries: List<DirectoryEntry>,
)

/** Files beyond MediaStore: large files, messaging junk, granted folders and the folder browser. */
@Singleton
class FilesRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val mediaDao: MediaDao,
    private val fileDao: FileDao,
    private val grantDao: FolderGrantDao,
    private val documentTrees: DocumentTreeSource,
    private val access: AccessRepository,
    private val settings: SettingsRepository,
    private val clock: Clock,
) {
    /** Media and other files at or above [minBytes], largest first. */
    fun largeFiles(minBytes: Long): Flow<List<FileItem>> =
        combine(mediaDao.observeLargeAnyKind(minBytes), fileDao.observeLarge(minBytes), settings.exclusionRules) { media, files, rules ->
            val fromMedia = media.visible(rules).map { it.asFileItem() }
            val fromFiles = files.asSequence()
                .map { it.toDomain() }
                .filterNot { rules.isExcluded(it.location, it.name) }
                .toList()
            (fromMedia + fromFiles).sortedByDescending { it.sizeBytes }
        }.flowOn(Dispatchers.Default)

    /** Messaging media from MediaStore plus hidden messaging files from a walk or granted folder. */
    fun messagingFiles(): Flow<List<FileItem>> =
        combine(mediaDao.observeMessaging(), fileDao.observeMessaging(), settings.exclusionRules) { media, files, rules ->
            media.visible(rules).map { it.asFileItem() } +
                files.map { it.toDomain() }.filterNot { rules.isExcluded(it.location, it.name) }
        }.flowOn(Dispatchers.Default)

    fun recentFiles(limit: Int): Flow<List<FileItem>> =
        combine(mediaDao.observeRecent(limit), fileDao.observeRecent(limit)) { media, files ->
            (media.map { it.toDomain().asFileItem() } + files.map { it.toDomain() })
                .sortedByDescending { it.modifiedMillis }
                .take(limit)
        }.flowOn(Dispatchers.Default)

    val grants: Flow<List<FolderGrant>> = grantDao.observeAll().map { rows ->
        rows.map { FolderGrant(it.treeUri, it.label, GrantPurpose.entries.getOrElse(it.purpose) { GrantPurpose.OTHER }, it.grantedAt) }
    }

    /** Persists access to a folder the user picked with ACTION_OPEN_DOCUMENT_TREE. */
    suspend fun addGrant(treeUri: Uri, purpose: GrantPurpose) = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val readWrite = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            resolver.takePersistableUriPermission(treeUri, readWrite)
        } catch (_: SecurityException) {
            // The picker granted read access only; cleaning inside this folder will then be refused per file.
            resolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        grantDao.insert(FolderGrantEntity(treeUri.toString(), documentTrees.labelOf(treeUri), purpose.ordinal, clock.now()))
        access.refresh()
    }

    suspend fun removeGrant(treeUri: String) = withContext(Dispatchers.IO) {
        val uri = treeUri.toUri()
        val resolver = context.contentResolver
        try {
            resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        } catch (_: SecurityException) {
            try {
                resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // Already released by the system.
            }
        }
        grantDao.delete(treeUri)
        fileDao.deleteTree(treeUri)
        access.refresh()
    }

    suspend fun resolve(keys: Collection<String>): List<FileItem> = withContext(Dispatchers.IO) {
        val mediaIds = keys.mapNotNull(ItemKey::mediaIdOrNull)
        val fileKeys = keys.filterNot(ItemKey::isMedia)
        val media = mediaIds.chunked(500).flatMap { chunk -> mediaDao.byIds(chunk).map { it.toDomain().asFileItem() } }
        val files = fileKeys.chunked(500).flatMap { chunk -> fileDao.byKeys(chunk).map { it.toDomain() } }
        media + files
    }

    /** Lists a folder of shared storage. Needs "All files access" (or legacy storage on Android 10). */
    suspend fun listDirectory(path: String?): DirectoryListing? = withContext(Dispatchers.IO) {
        if (!access.state.value.allFiles) return@withContext null
        val root = android.os.Environment.getExternalStorageDirectory()
        val dir = path?.let(::File)?.takeIf { it.isDirectory && it.absolutePath.startsWith(root.absolutePath) } ?: root
        val includeHidden = settings.current().includeHiddenFiles
        val entries = (dir.listFiles() ?: emptyArray())
            .asSequence()
            .filter { (includeHidden || !it.name.startsWith('.')) && !(it.isFile && isSystemMarker(it.name)) }
            .map { f ->
                if (f.isDirectory) {
                    DirectoryEntry(f.absolutePath, f.name, true, 0, f.lastModified(), f.list()?.size ?: 0, null)
                } else {
                    DirectoryEntry(f.absolutePath, f.name, false, f.length(), f.lastModified(), 0, FileTypeClassifier.classify(f.name))
                }
            }
            .sortedWith(compareByDescending<DirectoryEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
            .toList()
        val relative = dir.absolutePath.removePrefix(root.absolutePath).trimStart('/')
        DirectoryListing(
            path = dir.absolutePath,
            relativePath = relative,
            parentPath = if (dir.absolutePath == root.absolutePath) null else dir.parentFile?.absolutePath,
            entries = entries,
        )
    }
}
