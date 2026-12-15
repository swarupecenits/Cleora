package com.swarupchanda.cleora.data.scan

import android.net.Uri
import android.os.CancellationSignal
import android.os.Environment
import androidx.core.net.toUri
import androidx.room.withTransaction
import com.swarupchanda.cleora.data.files.DocumentTreeSource
import com.swarupchanda.cleora.data.files.FileSystemSource
import com.swarupchanda.cleora.data.files.WalkedFile
import com.swarupchanda.cleora.data.hash.ContentHasher
import com.swarupchanda.cleora.data.hash.PerceptualHasher
import com.swarupchanda.cleora.data.local.AnalysisFlags
import com.swarupchanda.cleora.data.local.CategoryTotalEntity
import com.swarupchanda.cleora.data.local.CleoraDatabase
import com.swarupchanda.cleora.data.local.FileEntity
import com.swarupchanda.cleora.data.local.MediaEntity
import com.swarupchanda.cleora.data.local.MediaSignature
import com.swarupchanda.cleora.data.local.ScanRecordEntity
import com.swarupchanda.cleora.data.local.SnapshotEntity
import com.swarupchanda.cleora.data.media.MediaStoreSource
import com.swarupchanda.cleora.data.permission.AccessRepository
import com.swarupchanda.cleora.data.permission.AccessState
import com.swarupchanda.cleora.data.permission.MediaAccess
import com.swarupchanda.cleora.data.prefs.SettingsRepository
import com.swarupchanda.cleora.data.repository.AnalysisRepository
import com.swarupchanda.cleora.data.storage.StorageStatsSource
import com.swarupchanda.cleora.di.ApplicationScope
import com.swarupchanda.cleora.di.Clock
import com.swarupchanda.cleora.domain.classify.FileTypeClassifier
import com.swarupchanda.cleora.domain.classify.MediaClassifier
import com.swarupchanda.cleora.domain.classify.MessagingPaths
import com.swarupchanda.cleora.domain.classify.StoragePaths
import com.swarupchanda.cleora.domain.duplicates.DuplicateFinder
import com.swarupchanda.cleora.domain.model.CleanerSettings
import com.swarupchanda.cleora.domain.model.FileOrigin
import com.swarupchanda.cleora.domain.model.FileType
import com.swarupchanda.cleora.domain.model.ItemKey
import com.swarupchanda.cleora.domain.model.MediaKind
import com.swarupchanda.cleora.domain.model.ScanPhase
import com.swarupchanda.cleora.domain.model.ScanProgress
import com.swarupchanda.cleora.domain.model.ScanResult
import com.swarupchanda.cleora.domain.model.ScanState
import com.swarupchanda.cleora.domain.model.StorageCategory
import com.swarupchanda.cleora.domain.util.ExclusionRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

enum class ScanTrigger { MANUAL, AUTO }

/**
 * Builds and refreshes CLEORA's storage index. One scan runs at a time in the application scope, so it keeps
 * going while the user moves between screens. Every phase is cancellable and incremental: unchanged files keep
 * their hashes, so rescans only do work for new or modified files.
 */
@Singleton
class ScanEngine @Inject constructor(
    private val mediaStore: MediaStoreSource,
    private val fileSystem: FileSystemSource,
    private val documentTrees: DocumentTreeSource,
    private val contentHasher: ContentHasher,
    private val perceptualHasher: PerceptualHasher,
    private val db: CleoraDatabase,
    private val settingsRepository: SettingsRepository,
    private val accessRepository: AccessRepository,
    private val storageStats: StorageStatsSource,
    private val analysis: AnalysisRepository,
    private val clock: Clock,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val mediaDao = db.mediaDao()
    private val fileDao = db.fileDao()
    private val totalsDao = db.categoryTotalDao()
    private val historyDao = db.historyDao()
    private val swipeDao = db.swipeDao()
    private val grantDao = db.folderGrantDao()

    private val _state = MutableStateFlow<ScanState>(ScanState.Idle)
    val state: StateFlow<ScanState> = _state.asStateFlow()

    private val _trigger = MutableStateFlow(ScanTrigger.MANUAL)
    val trigger: StateFlow<ScanTrigger> = _trigger.asStateFlow()

    private var job: Job? = null
    private var jobTrigger = ScanTrigger.MANUAL
    private var jobIncludesFiles = true
    private var jobAccessKey: String? = null

    /** A pass that was cancelled only to make way for a newer request; it ends quietly. */
    @Volatile
    private var superseded: Job? = null

    val isRunning: Boolean get() = job?.isActive == true

    /**
     * Starts a scan. With [includeFiles] false only media is refreshed; the slower file walk keeps its last results.
     * A running pass is replaced when it can't satisfy the request: a manual request replaces an automatic pass,
     * a request that needs the file walk replaces a media-only pass, and any request replaces a pass that started
     * with different access (a folder granted a moment ago, for example). Returns false when the running scan
     * already covers the request.
     */
    fun start(trigger: ScanTrigger = ScanTrigger.MANUAL, includeFiles: Boolean = true): Boolean = synchronized(this) {
        val accessKey = accessKeyOf(accessRepository.refresh())
        val running = job?.takeIf { it.isActive }
        if (running != null) {
            val replace = (trigger == ScanTrigger.MANUAL && jobTrigger == ScanTrigger.AUTO) ||
                (includeFiles && !jobIncludesFiles) ||
                accessKey != jobAccessKey
            if (!replace) {
                if (trigger == ScanTrigger.MANUAL) _trigger.value = ScanTrigger.MANUAL
                return false
            }
            superseded = running
            running.cancel()
        }
        jobTrigger = trigger
        jobIncludesFiles = includeFiles
        jobAccessKey = accessKey
        _trigger.value = trigger
        job = scope.launch(Dispatchers.IO) {
            running?.join()
            run(trigger, includeFiles)
        }
        true
    }

    fun cancel() {
        job?.cancel()
    }

    /**
     * Brings the index up to date when the app returns. A full scan runs when the last one is older than
     * [maxAgeMillis] or was made with different access (permissions, All files access or folders changed, even
     * while CLEORA wasn't running). Otherwise a quick media-only pass runs when MediaStore changed (Android 11+).
     */
    fun refreshIfStale(maxAgeMillis: Long = 10 * 60_000L) {
        scope.launch(Dispatchers.IO) {
            val last = settingsRepository.lastScanAt.first() ?: return@launch
            val access = accessRepository.refresh()
            when {
                clock.now() - last >= maxAgeMillis || accessKeyOf(access) != settingsRepository.accessKey() -> start(ScanTrigger.AUTO)
                // Picking other photos to share changes what CLEORA sees without moving MediaStore's generation.
                access.visualPartial -> start(ScanTrigger.AUTO, includeFiles = false)
                else -> {
                    val generation = mediaStore.generationKey()
                    if (generation != null && generation != settingsRepository.mediaGeneration()) {
                        start(ScanTrigger.AUTO, includeFiles = false)
                    }
                }
            }
        }
    }

    /** What an index built with [access] covers; one built with a different key is out of date. */
    private fun accessKeyOf(access: AccessState): String = buildString {
        append(access.images).append('|').append(access.videos).append('|').append(access.audio)
        append('|').append(access.allFiles)
        access.grantedTrees.map(Uri::toString).sorted().forEach { append('|').append(it) }
    }

    /** Clears the dismissible finished/failed state after the UI has shown it. */
    fun acknowledge() {
        if (_state.value is ScanState.Finished || _state.value is ScanState.Failed) _state.value = ScanState.Idle
    }

    private suspend fun run(trigger: ScanTrigger, includeFiles: Boolean) {
        val startedAt = clock.now()
        var mediaCount = 0
        var fileCount = 0
        var changes = 0
        try {
            publish(ScanPhase.PREPARING, 0, 0, startedAt)
            val access = accessRepository.refresh()
            val settings = settingsRepository.current()
            val rules = ExclusionRules(settings.excludedFolders, settings.excludedExtensions)
            ensureMediaStoreVersion()
            // Read before syncing: anything that changes during the scan moves it on and is picked up next time.
            val generation = mediaStore.generationKey()

            val media = syncMedia(access, startedAt)
            mediaCount = media.first
            changes += media.second
            fileCount = if (includeFiles) indexFiles(access, settings, startedAt) else fileDao.observeCount().first()
            hashDuplicates(settings, rules, startedAt)
            hashPerceptually(rules, startedAt)

            publish(ScanPhase.SUMMARY, 0, 0, startedAt)
            val summary = analysis.summarize()
            val now = clock.now()
            writeSnapshot(now, force = trigger == ScanTrigger.MANUAL)
            val result = ScanResult(
                finishedAtMillis = now,
                durationMillis = now - startedAt,
                mediaCount = mediaCount,
                fileCount = fileCount,
                duplicateGroups = summary.duplicates.size,
                similarGroups = summary.similar.size,
                recoverableBytes = summary.recoverableBytes,
                cancelled = false,
            )
            if (trigger == ScanTrigger.MANUAL || changes > 0) {
                historyDao.insertScan(record(result, startedAt, summary.duplicateBytes, status = 0, trigger))
            }
            settingsRepository.setLastScanAt(now)
            generation?.let { settingsRepository.setMediaGeneration(it) }
            // A media-only pass didn't re-walk files, so only a full pass vouches for the current access.
            if (includeFiles) settingsRepository.setAccessKey(accessKeyOf(access))
            _state.value = ScanState.Finished(result)
        } catch (e: CancellationException) {
            val replaced = superseded === currentCoroutineContext().job
            withContext(NonCancellable) {
                val now = clock.now()
                val result = ScanResult(now, now - startedAt, mediaCount, fileCount, 0, 0, 0, cancelled = true)
                if (!replaced) {
                    if (trigger == ScanTrigger.MANUAL) historyDao.insertScan(record(result, startedAt, 0, status = 1, trigger))
                    _state.value = ScanState.Finished(result)
                }
            }
            throw e
        } catch (e: Exception) {
            withContext(NonCancellable) {
                val now = clock.now()
                val result = ScanResult(now, now - startedAt, mediaCount, fileCount, 0, 0, 0, cancelled = false)
                historyDao.insertScan(record(result, startedAt, 0, status = 2, trigger))
            }
            _state.value = ScanState.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun publish(phase: ScanPhase, processed: Int, total: Int, startedAt: Long) {
        lastPublish = System.nanoTime()
        _state.value = ScanState.Running(ScanProgress(phase, processed, total, startedAt))
    }

    @Volatile
    private var lastPublish = 0L

    /** Publishes at most every ~120 ms (and always for the last item) to avoid flooding the UI. */
    private fun publishThrottled(phase: ScanPhase, processed: Int, total: Int, startedAt: Long) {
        val now = System.nanoTime()
        if (processed >= total || now - lastPublish > 120_000_000L) publish(phase, processed, total, startedAt)
    }

    private suspend fun ensureMediaStoreVersion() {
        val current = runCatching { mediaStore.version() }.getOrNull() ?: return
        val stored = settingsRepository.mediaStoreVersion()
        if (stored != null && stored != current) {
            // MediaStore rebuilt its database, so stored ids no longer match.
            db.withTransaction {
                mediaDao.clear()
                swipeDao.clearDecisions()
            }
        }
        if (stored != current) settingsRepository.setMediaStoreVersion(current)
    }

    // ---------------------------------------------------------------- media

    /** Returns (indexed count, number of added/changed/removed rows). */
    private suspend fun syncMedia(access: AccessState, startedAt: Long): Pair<Int, Int> {
        val job = currentCoroutineContext().job
        val existing: Map<Long, MediaSignature> = mediaDao.signatures().associateBy { it.id }
        val readable = MediaKind.entries.filter { kind ->
            when (kind) {
                MediaKind.IMAGE -> access.images != MediaAccess.NONE
                MediaKind.VIDEO -> access.videos != MediaAccess.NONE
                MediaKind.AUDIO -> access.audio != MediaAccess.NONE
            }
        }
        MediaKind.entries.filterNot { it in readable }.forEach { mediaDao.deleteKind(it.ordinal) }

        val total = readable.sumOf { mediaStore.count(it) }
        val seen = HashSet<Long>(total + 64)
        val changed = ArrayList<MediaEntity>()
        var processed = 0
        publish(ScanPhase.MEDIA, 0, total, startedAt)
        val signal = CancellationSignal()
        val cancelHandle = job.invokeOnCompletion { if (job.isCancelled) signal.cancel() }
        try {
            for (kind in readable) {
                currentCoroutineContext().ensureActive()
                runCatching {
                    mediaStore.forEach(kind, signal) { row ->
                        seen += row.id
                        processed++
                        if (processed % 250 == 0) publish(ScanPhase.MEDIA, processed, total, startedAt)
                        val sig = existing[row.id]
                        val sameContent = sig != null && sig.size == row.size && sig.dateModified == row.dateModifiedMillis
                        val sameMetadata = sameContent && (row.generation == 0L || sig.generation == row.generation)
                        if (sameMetadata) return@forEach
                        changed += toEntity(row, if (sameContent) sig else null)
                    }
                }.onFailure { if (it is android.os.OperationCanceledException) throw CancellationException("scan cancelled") }
            }
        } finally {
            cancelHandle.dispose()
        }
        currentCoroutineContext().ensureActive()

        val removed = existing.values
            .filter { sig -> MediaKind.entries.getOrNull(sig.kind) in readable && sig.id !in seen }
            .map { it.id }
        db.withTransaction {
            changed.chunked(BATCH).forEach { mediaDao.upsert(it) }
            removed.chunked(BATCH).forEach {
                mediaDao.deleteByIds(it)
                swipeDao.deleteDecisionsForMedia(it)
            }
        }
        publish(ScanPhase.MEDIA, total, total, startedAt)
        return seen.size to (changed.size + removed.size)
    }

    private fun toEntity(row: MediaStoreSource.Row, keep: MediaSignature?): MediaEntity {
        val classification = MediaClassifier.classify(row.relativePath, row.absolutePath, row.displayName, row.kind)
        val messaging = classification.messaging
        val pathForDownloads = row.relativePath.ifEmpty { row.absolutePath ?: "" }
        return MediaEntity(
            id = row.id,
            uri = mediaStore.itemUri(row.kind, row.id).toString(),
            kind = row.kind.ordinal,
            displayName = row.displayName,
            relativePath = row.relativePath.ifEmpty { row.absolutePath?.let { StoragePaths.relativeFromAbsolute(it)?.substringBeforeLast('/', "")?.let { p -> if (p.isEmpty()) "" else "$p/" } } ?: "" },
            absolutePath = row.absolutePath,
            volume = row.volume,
            bucketName = row.bucketName,
            mimeType = row.mimeType,
            size = row.size,
            dateTaken = row.dateTakenMillis,
            dateModified = row.dateModifiedMillis,
            dateAdded = row.dateAddedMillis,
            captureTime = row.dateTakenMillis?.takeIf { it > 0 } ?: row.dateModifiedMillis.takeIf { it > 0 } ?: row.dateAddedMillis,
            width = row.width,
            height = row.height,
            duration = row.durationMillis,
            source = classification.source.ordinal,
            messagingApp = messaging?.app?.ordinal,
            messagingBucket = messaging?.bucket?.ordinal,
            messagingSent = messaging?.isSent == true,
            messagingHidden = messaging?.isHidden == true,
            isFavorite = row.isFavorite,
            inDownloads = StoragePaths.isInDownloads(pathForDownloads),
            generation = row.generation,
            partialHash = keep?.partialHash,
            sha256 = keep?.sha256,
            phash = keep?.phash,
            analysisFlags = keep?.analysisFlags ?: 0,
        )
    }

    // ---------------------------------------------------------------- files

    private suspend fun indexFiles(access: AccessState, settings: CleanerSettings, startedAt: Long): Int {
        val scanId = startedAt
        return when {
            access.allFiles -> {
                fileDao.deleteOrigin(FileOrigin.DOCUMENT_TREE.ordinal)
                totalsDao.deleteOrigin(FileOrigin.DOCUMENT_TREE.ordinal)
                walkFileSystem(settings, scanId, startedAt)
            }
            access.grantedTrees.isNotEmpty() -> {
                fileDao.deleteOrigin(FileOrigin.FILE_SYSTEM.ordinal)
                totalsDao.deleteOrigin(FileOrigin.FILE_SYSTEM.ordinal)
                walkGrantedTrees(access.grantedTrees, scanId, startedAt)
            }
            else -> {
                fileDao.deleteOrigin(FileOrigin.FILE_SYSTEM.ordinal)
                fileDao.deleteOrigin(FileOrigin.DOCUMENT_TREE.ordinal)
                totalsDao.deleteOrigin(FileOrigin.FILE_SYSTEM.ordinal)
                totalsDao.deleteOrigin(FileOrigin.DOCUMENT_TREE.ordinal)
                0
            }
        }
    }

    private class WalkAccumulator(val origin: FileOrigin, val scanId: Long) {
        val bytes = LongArray(StorageCategory.entries.size)
        val counts = IntArray(StorageCategory.entries.size)
        val rows = ArrayList<FileEntity>()
        var files = 0

        fun totals(): List<CategoryTotalEntity> = StorageCategory.entries
            .filter { counts[it.ordinal] > 0 }
            .map { CategoryTotalEntity(origin.ordinal, it.ordinal, bytes[it.ordinal], counts[it.ordinal]) }
    }

    private fun accumulate(acc: WalkAccumulator, file: WalkedFile, key: String, treeUri: String?) {
        acc.files++
        val type = FileTypeClassifier.classify(file.name, file.mimeType)
        val messaging = MessagingPaths.detect(file.relativePath)
        val inDownloads = StoragePaths.isInDownloads(file.relativePath)
        val category = categoryOf(type, inDownloads)
        acc.bytes[category.ordinal] += file.size
        acc.counts[category.ordinal]++
        if (file.size >= ROW_MIN_BYTES || messaging != null) {
            acc.rows += FileEntity(
                key = key,
                uri = file.uri,
                name = file.name,
                extension = FileTypeClassifier.extensionOf(file.name),
                path = file.absolutePath,
                location = StoragePaths.parentLabel(file.relativePath),
                size = file.size,
                modified = file.modifiedMillis,
                type = type.ordinal,
                origin = acc.origin.ordinal,
                mimeType = file.mimeType,
                treeUri = treeUri,
                messagingApp = messaging?.app?.ordinal,
                messagingBucket = messaging?.bucket?.ordinal,
                messagingSent = messaging?.isSent == true,
                messagingHidden = messaging?.isHidden == true,
                inDownloads = inDownloads,
                scanId = acc.scanId,
            )
        }
    }

    private suspend fun walkFileSystem(settings: CleanerSettings, scanId: Long, startedAt: Long): Int {
        val job = currentCoroutineContext().job
        val mediaPaths = HashSet(mediaDao.absolutePaths())
        val acc = WalkAccumulator(FileOrigin.FILE_SYSTEM, scanId)
        publish(ScanPhase.FILES, 0, 0, startedAt)
        val root = Environment.getExternalStorageDirectory()
        fileSystem.walk(
            root = root,
            includeHidden = settings.includeHiddenFiles,
            isActive = { job.isActive },
            onDirectory = {},
            onFile = { file ->
                if (file.absolutePath in mediaPaths) return@walk
                accumulate(acc, file, ItemKey.file(file.absolutePath ?: file.uri), treeUri = null)
                if (acc.files % 500 == 0) publish(ScanPhase.FILES, acc.files, 0, startedAt)
            },
        )
        currentCoroutineContext().ensureActive()
        db.withTransaction {
            acc.rows.chunked(BATCH).forEach { fileDao.upsert(it) }
            fileDao.deleteStale(FileOrigin.FILE_SYSTEM.ordinal, scanId)
            totalsDao.replaceOrigin(FileOrigin.FILE_SYSTEM.ordinal, acc.totals())
        }
        return acc.files
    }

    private suspend fun walkGrantedTrees(trees: List<Uri>, scanId: Long, startedAt: Long): Int {
        val job = currentCoroutineContext().job
        // Files MediaStore already lists are counted from the media index; walking them again would double them.
        val mediaPaths = HashSet(mediaDao.absolutePaths())
        val acc = WalkAccumulator(FileOrigin.DOCUMENT_TREE, scanId)
        publish(ScanPhase.FILES, 0, 0, startedAt)
        val granted = trees.map { it.toString() }.toSet()
        grantDao.all().filter { it.treeUri !in granted }.forEach {
            fileDao.deleteTree(it.treeUri)
            grantDao.delete(it.treeUri)
        }
        for (tree in trees) {
            currentCoroutineContext().ensureActive()
            documentTrees.walk(tree, isActive = { job.isActive }) { file ->
                if (documentTrees.storagePathOf(file.uri)?.let { it in mediaPaths } == true) return@walk
                accumulate(acc, file, ItemKey.document(file.uri), treeUri = tree.toString())
                if (acc.files % 250 == 0) publish(ScanPhase.FILES, acc.files, 0, startedAt)
            }
        }
        currentCoroutineContext().ensureActive()
        db.withTransaction {
            acc.rows.chunked(BATCH).forEach { fileDao.upsert(it) }
            fileDao.deleteStale(FileOrigin.DOCUMENT_TREE.ordinal, scanId)
            totalsDao.replaceOrigin(FileOrigin.DOCUMENT_TREE.ordinal, acc.totals())
        }
        return acc.files
    }

    private fun categoryOf(type: FileType, inDownloads: Boolean): StorageCategory = when {
        inDownloads -> StorageCategory.DOWNLOADS
        type == FileType.IMAGE -> StorageCategory.IMAGES
        type == FileType.VIDEO -> StorageCategory.VIDEOS
        type == FileType.AUDIO -> StorageCategory.AUDIO
        type == FileType.DOCUMENT || type == FileType.PDF -> StorageCategory.DOCUMENTS
        else -> StorageCategory.OTHER
    }

    // ---------------------------------------------------------------- duplicates

    private suspend fun hashDuplicates(settings: CleanerSettings, rules: ExclusionRules, startedAt: Long) {
        val kinds = buildList {
            add(MediaKind.IMAGE.ordinal)
            if (settings.duplicatesIncludeVideos) add(MediaKind.VIDEO.ordinal)
        }
        val candidates = mediaDao.duplicateCandidates(kinds, settings.duplicateMinSizeBytes).filter {
            it.analysisFlags and AnalysisFlags.CONTENT_HASH_FAILED == 0 && !rules.isExcluded(it.relativePath, it.displayName)
        }
        val bySize = DuplicateFinder.sizeCollisions(candidates, settings.duplicateMinSizeBytes) { it.size }
        val partials = ConcurrentHashMap<Long, Long>()
        bySize.flatten().forEach { e -> e.partialHash?.let { partials[e.id] = it } }
        val needPartial = bySize.flatten().filter { it.partialHash == null }
        val done = AtomicInteger(0)
        var total = needPartial.size
        publish(ScanPhase.DUPLICATES, 0, total, startedAt)

        for (chunk in needPartial.chunked(HASH_CHUNK)) {
            val results = processInBatches(chunk, parallelism = 4) { e ->
                val hash = contentHasher.headTail(e.uri.toUri(), e.size)
                publishThrottled(ScanPhase.DUPLICATES, done.incrementAndGet(), total, startedAt)
                if (hash != null) partials[e.id] = hash
                e.id to hash
            }
            db.withTransaction {
                results.forEach { (id, hash) ->
                    if (hash != null) mediaDao.setPartialHash(id, hash) else mediaDao.addAnalysisFlag(id, AnalysisFlags.CONTENT_HASH_FAILED)
                }
            }
        }

        val refined = DuplicateFinder.refine(bySize) { partials[it.id] }
        val needFull = refined.flatten().filter { it.sha256 == null }
        total += needFull.size
        for (chunk in needFull.chunked(HASH_CHUNK / 4)) {
            val results = processInBatches(chunk, parallelism = 3) { e ->
                val sha = contentHasher.sha256(e.uri.toUri())
                publishThrottled(ScanPhase.DUPLICATES, done.incrementAndGet(), total, startedAt)
                e.id to sha
            }
            db.withTransaction {
                results.forEach { (id, sha) ->
                    if (sha != null) mediaDao.setSha256(id, sha) else mediaDao.addAnalysisFlag(id, AnalysisFlags.CONTENT_HASH_FAILED)
                }
            }
        }
    }

    // ---------------------------------------------------------------- similar

    private suspend fun hashPerceptually(rules: ExclusionRules, startedAt: Long) {
        val images = mediaDao.imagesNeedingPerceptualHash().filterNot { rules.isExcluded(it.relativePath, it.displayName) }
        val done = AtomicInteger(0)
        publish(ScanPhase.SIMILAR, 0, images.size, startedAt)
        images.chunked(PHASH_CHUNK).forEach { chunk ->
            val results = processInBatches(chunk, parallelism = 4) { e ->
                val hash = perceptualHasher.hash(e.uri.toUri())
                publishThrottled(ScanPhase.SIMILAR, done.incrementAndGet(), images.size, startedAt)
                e.id to hash
            }
            db.withTransaction {
                results.forEach { (id, hash) ->
                    if (hash != null) mediaDao.setPerceptualHash(id, hash) else mediaDao.addAnalysisFlag(id, AnalysisFlags.PERCEPTUAL_HASH_FAILED)
                }
            }
        }
    }

    /** Runs [block] for every item with bounded parallelism on the IO dispatcher. */
    private suspend fun <T, R> processInBatches(items: List<T>, parallelism: Int, block: suspend (T) -> R): List<R> {
        if (items.isEmpty()) return emptyList()
        val permits = Semaphore(parallelism)
        return coroutineScope {
            items.map { item ->
                async(Dispatchers.IO) { permits.withPermit { block(item) } }
            }.awaitAll()
        }
    }

    // ---------------------------------------------------------------- summary

    private suspend fun writeSnapshot(now: Long, force: Boolean) {
        val last = settingsRepository.lastSnapshotAt()
        if (!force && now - last < SNAPSHOT_INTERVAL) return
        val volume = storageStats.volume() ?: return
        val totals = mediaDao.totals()
        val walk = totalsDao.all()
        val access = accessRepository.state.value
        val walkOrigin = if (access.allFiles) FileOrigin.FILE_SYSTEM.ordinal else FileOrigin.DOCUMENT_TREE.ordinal
        fun media(kind: MediaKind) = totals.filter { it.kind == kind.ordinal && !it.inDownloads }.sumOf { it.bytes }
        fun walked(category: StorageCategory) = walk.filter { it.origin == walkOrigin && it.category == category.ordinal }.sumOf { it.bytes }
        historyDao.insertSnapshot(
            SnapshotEntity(
                timestamp = now,
                total = volume.totalBytes,
                used = volume.usedBytes,
                images = media(MediaKind.IMAGE) + walked(StorageCategory.IMAGES),
                videos = media(MediaKind.VIDEO) + walked(StorageCategory.VIDEOS),
                audio = media(MediaKind.AUDIO) + walked(StorageCategory.AUDIO),
                documents = walked(StorageCategory.DOCUMENTS),
                apps = if (access.usageAccess) storageStats.appsBytes() ?: 0 else 0,
                downloads = totals.filter { it.inDownloads }.sumOf { it.bytes } + walked(StorageCategory.DOWNLOADS),
                other = walked(StorageCategory.OTHER),
            ),
        )
        historyDao.pruneSnapshots(now - SNAPSHOT_RETENTION)
        settingsRepository.setLastSnapshotAt(now)
    }

    private fun record(result: ScanResult, startedAt: Long, duplicateBytes: Long, status: Int, trigger: ScanTrigger) =
        ScanRecordEntity(
            startedAt = startedAt,
            finishedAt = result.finishedAtMillis,
            mediaCount = result.mediaCount,
            fileCount = result.fileCount,
            duplicateGroups = result.duplicateGroups,
            duplicateBytes = duplicateBytes,
            similarGroups = result.similarGroups,
            recoverableBytes = result.recoverableBytes,
            status = status,
            trigger = trigger.ordinal,
        )

    private companion object {
        const val BATCH = 400
        const val HASH_CHUNK = 200
        const val PHASH_CHUNK = 96
        const val ROW_MIN_BYTES = 256_000L
        const val SNAPSHOT_INTERVAL = 6 * 60 * 60_000L
        const val SNAPSHOT_RETENTION = 400L * 24 * 60 * 60_000L
    }
}
