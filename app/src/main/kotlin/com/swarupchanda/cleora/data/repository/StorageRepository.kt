package com.swarupchanda.cleora.data.repository

import com.swarupchanda.cleora.data.local.CategoryTotalDao
import com.swarupchanda.cleora.data.local.CategoryTotalEntity
import com.swarupchanda.cleora.data.local.HistoryDao
import com.swarupchanda.cleora.data.local.MediaDao
import com.swarupchanda.cleora.data.local.MediaTotalRow
import com.swarupchanda.cleora.data.local.toDomain
import com.swarupchanda.cleora.data.media.MediaStoreSource
import com.swarupchanda.cleora.data.permission.AccessRepository
import com.swarupchanda.cleora.data.permission.AccessState
import com.swarupchanda.cleora.data.permission.MediaAccess
import com.swarupchanda.cleora.data.prefs.SettingsRepository
import com.swarupchanda.cleora.data.storage.StorageStatsSource
import com.swarupchanda.cleora.di.Clock
import com.swarupchanda.cleora.domain.cleanup.SmartCleanupPlanner
import com.swarupchanda.cleora.domain.health.StorageHealthEvaluator
import com.swarupchanda.cleora.domain.model.Availability
import com.swarupchanda.cleora.domain.model.CategoryUsage
import com.swarupchanda.cleora.domain.model.FileOrigin
import com.swarupchanda.cleora.domain.model.MediaKind
import com.swarupchanda.cleora.domain.model.Recommendation
import com.swarupchanda.cleora.domain.model.StorageCategory
import com.swarupchanda.cleora.domain.model.StorageHealth
import com.swarupchanda.cleora.domain.model.StorageSnapshot
import com.swarupchanda.cleora.domain.model.VolumeStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class StorageOverview(
    val volume: VolumeStats?,
    val categories: List<CategoryUsage>,
    val lastScanMillis: Long?,
    /** Null until the analysis has been computed at least once. */
    val recommendations: List<Recommendation>?,
    val recoverableBytes: Long,
    val health: StorageHealth,
    val trend: List<StorageSnapshot>,
    val trashBytes: Long,
    val totalFreedBytes: Long,
    val indexedCount: Int,
)

/** Device-level storage numbers combined with the index into the Home dashboard model. */
@Singleton
class StorageRepository @Inject constructor(
    private val statsSource: StorageStatsSource,
    private val mediaStore: MediaStoreSource,
    private val mediaDao: MediaDao,
    private val totalsDao: CategoryTotalDao,
    private val historyDao: HistoryDao,
    private val access: AccessRepository,
    private val settings: SettingsRepository,
    private val analysis: AnalysisRepository,
    private val clock: Clock,
) {
    private data class DeviceStats(val volume: VolumeStats?, val appsBytes: Long?, val trashBytes: Long)

    private val device = MutableStateFlow(DeviceStats(null, null, 0))

    /** Re-reads total/free space, app sizes and trash size. Call on resume and after deletions. */
    suspend fun refreshDeviceStats() = withContext(Dispatchers.IO) {
        val usage = access.state.value.usageAccess
        device.value = DeviceStats(
            volume = statsSource.volume(),
            appsBytes = if (usage) statsSource.appsBytes() else null,
            trashBytes = mediaStore.trashedBytes(),
        )
    }

    private val trend: Flow<List<StorageSnapshot>> = flowOf(Unit).flatMapLatest {
        historyDao.observeSnapshots(clock.now() - TREND_WINDOW).map { rows -> rows.map { it.toDomain() } }
    }

    val overview: Flow<StorageOverview> = combine(
        combine(device, access.state) { d, a -> d to a },
        combine(mediaDao.observeTotals(), totalsDao.observeAll()) { m, w -> m to w },
        combine(analysis.recommendations, settings.lastScanAt) { r, l -> r to l },
        trend,
        combine(historyDao.observeTotalFreed(), mediaDao.observeCount()) { f, c -> f to c },
    ) { (dev, acc), (mediaTotals, walk), (recs, lastScan), snapshots, (freed, count) ->
        StorageOverview(
            volume = dev.volume,
            categories = categoriesOf(dev, acc, mediaTotals, walk),
            lastScanMillis = lastScan,
            recommendations = recs,
            recoverableBytes = recs?.let(SmartCleanupPlanner::recoverableBytes) ?: 0L,
            health = StorageHealthEvaluator.evaluate(dev.volume, recs.orEmpty(), lastScan, clock.now()),
            trend = snapshots,
            trashBytes = dev.trashBytes,
            totalFreedBytes = freed,
            indexedCount = count,
        )
    }.flowOn(Dispatchers.Default)

    private fun categoriesOf(
        dev: DeviceStats,
        acc: AccessState,
        media: List<MediaTotalRow>,
        walkRows: List<CategoryTotalEntity>,
    ): List<CategoryUsage> {
        val origin = if (acc.allFiles) FileOrigin.FILE_SYSTEM else FileOrigin.DOCUMENT_TREE
        val walk = walkRows.filter { it.origin == origin.ordinal }.associateBy { it.category }
        val haveWalk = acc.allFiles || (acc.grantedTrees.isNotEmpty() && walk.isNotEmpty())

        fun mediaBytes(kind: MediaKind) = media.filter { it.kind == kind.ordinal && !it.inDownloads }.sumOf { it.bytes }
        fun mediaCount(kind: MediaKind) = media.filter { it.kind == kind.ordinal && !it.inDownloads }.sumOf { it.count }
        fun walked(c: StorageCategory) = walk[c.ordinal]?.bytes ?: 0L
        fun walkedCount(c: StorageCategory) = walk[c.ordinal]?.count ?: 0
        fun mediaAvailability(a: MediaAccess) = when {
            a == MediaAccess.NONE -> Availability.NEEDS_ACCESS
            a == MediaAccess.PARTIAL -> Availability.PARTIAL
            else -> Availability.MEASURED
        }
        val fileAvailability = when {
            acc.allFiles -> Availability.MEASURED
            haveWalk -> Availability.PARTIAL
            else -> Availability.NEEDS_ACCESS
        }

        val list = mutableListOf(
            CategoryUsage(StorageCategory.IMAGES, mediaBytes(MediaKind.IMAGE) + walked(StorageCategory.IMAGES), mediaCount(MediaKind.IMAGE) + walkedCount(StorageCategory.IMAGES), mediaAvailability(acc.images)),
            CategoryUsage(StorageCategory.VIDEOS, mediaBytes(MediaKind.VIDEO) + walked(StorageCategory.VIDEOS), mediaCount(MediaKind.VIDEO) + walkedCount(StorageCategory.VIDEOS), mediaAvailability(acc.videos)),
            CategoryUsage(StorageCategory.AUDIO, mediaBytes(MediaKind.AUDIO) + walked(StorageCategory.AUDIO), mediaCount(MediaKind.AUDIO) + walkedCount(StorageCategory.AUDIO), mediaAvailability(acc.audio)),
            CategoryUsage(StorageCategory.DOCUMENTS, walked(StorageCategory.DOCUMENTS), walkedCount(StorageCategory.DOCUMENTS), fileAvailability),
            CategoryUsage(
                StorageCategory.APPS,
                dev.appsBytes ?: 0L,
                null,
                if (dev.appsBytes != null) Availability.MEASURED else Availability.NEEDS_ACCESS,
            ),
            CategoryUsage(
                StorageCategory.DOWNLOADS,
                media.filter { it.inDownloads }.sumOf { it.bytes } + walked(StorageCategory.DOWNLOADS),
                media.filter { it.inDownloads }.sumOf { it.count } + walkedCount(StorageCategory.DOWNLOADS),
                if (acc.allFiles) Availability.MEASURED else Availability.PARTIAL,
            ),
            CategoryUsage(StorageCategory.OTHER, walked(StorageCategory.OTHER), walkedCount(StorageCategory.OTHER), fileAvailability),
        )
        val measured = list.sumOf { it.bytes }
        val used = dev.volume?.usedBytes ?: measured
        list += CategoryUsage(StorageCategory.SYSTEM, (used - measured).coerceAtLeast(0), null, Availability.ESTIMATED)
        return list
    }

    private companion object {
        const val TREND_WINDOW = 90L * 24 * 60 * 60_000L
    }
}
