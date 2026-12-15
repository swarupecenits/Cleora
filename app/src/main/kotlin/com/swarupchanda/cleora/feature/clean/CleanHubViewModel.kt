package com.swarupchanda.cleora.feature.clean

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swarupchanda.cleora.data.permission.AccessRepository
import com.swarupchanda.cleora.data.permission.AccessState
import com.swarupchanda.cleora.data.prefs.SettingsRepository
import com.swarupchanda.cleora.data.repository.AnalysisRepository
import com.swarupchanda.cleora.data.repository.FilesRepository
import com.swarupchanda.cleora.data.repository.MediaRepository
import com.swarupchanda.cleora.data.scan.ScanEngine
import com.swarupchanda.cleora.data.scan.ScanTrigger
import com.swarupchanda.cleora.domain.cleanup.SmartCleanupPlanner
import com.swarupchanda.cleora.domain.model.CleanerSettings
import com.swarupchanda.cleora.domain.model.Confidence
import com.swarupchanda.cleora.domain.model.ScanState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** Number of items (or groups) and their size for one Clean category. */
data class CategoryStat(val count: Int, val bytes: Long)

/** Smart Cleanup numbers: HIGH confidence suggestions are what the hero card promises. */
data class SmartStat(val safeBytes: Long, val safeCount: Int, val reviewBytes: Long, val reviewCount: Int)

data class Thresholds(val video: Long, val image: Long, val file: Long)

/** Live numbers for the Clean hub; null values are still being computed. */
data class CleanHubStats(
    val smart: SmartStat? = null,
    val duplicates: CategoryStat? = null,
    val similar: CategoryStat? = null,
    val largeVideos: CategoryStat? = null,
    val screenshots: CategoryStat? = null,
    val largeImages: CategoryStat? = null,
    val largeFiles: CategoryStat? = null,
    val messaging: CategoryStat? = null,
    val thresholds: Thresholds? = null,
)

data class IndexInfo(val neverScanned: Boolean, val indexedCount: Int)

@HiltViewModel
class CleanHubViewModel @Inject constructor(
    analysis: AnalysisRepository,
    media: MediaRepository,
    files: FilesRepository,
    settings: SettingsRepository,
    private val scanEngine: ScanEngine,
    private val accessRepository: AccessRepository,
) : ViewModel() {

    private val thresholds: Flow<Thresholds> = settings.settings
        .map(CleanerSettings::thresholds)
        .distinctUntilChanged()

    private val analysisStats: Flow<Triple<SmartStat?, CategoryStat?, CategoryStat?>> = combine(
        analysis.recommendations,
        analysis.duplicates,
        analysis.similar,
    ) { recs, dups, similar ->
        Triple(
            recs?.let { list ->
                val (safe, review) = list.partition { it.confidence == Confidence.HIGH }
                SmartStat(
                    safeBytes = SmartCleanupPlanner.recoverableBytes(list),
                    safeCount = safe.sumOf { it.count },
                    reviewBytes = review.sumOf { it.bytes },
                    reviewCount = review.sumOf { it.count },
                )
            },
            dups?.let { groups -> CategoryStat(groups.size, groups.sumOf { it.reclaimableBytes }) },
            similar?.let { groups -> CategoryStat(groups.size, groups.sumOf { it.reclaimableBytes }) },
        )
    }

    private val mediaStats: Flow<Triple<CategoryStat?, CategoryStat?, CategoryStat?>> = combine(
        thresholds.flatMapLatest { t -> media.largeVideos(t.video).map { list -> list.stat { it.sizeBytes } }.startNull() },
        media.screenshots().map { list -> list.stat { it.sizeBytes } }.startNull(),
        thresholds.flatMapLatest { t -> media.largeImages(t.image).map { list -> list.stat { it.sizeBytes } }.startNull() },
    ) { videos, screenshots, images -> Triple(videos, screenshots, images) }

    private val fileStats: Flow<Pair<CategoryStat?, CategoryStat?>> = combine(
        thresholds.flatMapLatest { t -> files.largeFiles(t.file).map { list -> list.stat { it.sizeBytes } }.startNull() },
        files.messagingFiles().map { list -> list.stat { it.sizeBytes } }.startNull(),
    ) { large, messaging -> large to messaging }

    val stats: StateFlow<CleanHubStats> = combine(
        analysisStats,
        mediaStats,
        fileStats,
        thresholds.startNull(),
    ) { (smart, dups, similar), (videos, screenshots, images), (large, messaging), t ->
        CleanHubStats(
            smart = smart,
            duplicates = dups,
            similar = similar,
            largeVideos = videos,
            screenshots = screenshots,
            largeImages = images,
            largeFiles = large,
            messaging = messaging,
            thresholds = t,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), CleanHubStats())

    /** Null until the index state is known, so no "scan first" banner flashes on open. */
    val index: StateFlow<IndexInfo?> = combine(settings.lastScanAt, media.indexedCount) { last, count ->
        IndexInfo(neverScanned = last == null, indexedCount = count)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    val scanState: StateFlow<ScanState> = scanEngine.state
    val scanTrigger: StateFlow<ScanTrigger> = scanEngine.trigger
    val access: StateFlow<AccessState> = accessRepository.state

    fun startScan() {
        scanEngine.start(ScanTrigger.MANUAL)
    }

    fun cancelScan() = scanEngine.cancel()

    /** After the permission dialog: refresh access and run the first scan when access was just granted. */
    fun onPermissionResult() {
        val state = accessRepository.refresh()
        if (state.hasAnyVisualMedia && index.value?.neverScanned != false) scanEngine.start(ScanTrigger.MANUAL)
    }

    private companion object {
        const val STOP_TIMEOUT = 5_000L
    }
}

private fun CleanerSettings.thresholds() = Thresholds(largeVideoThresholdBytes, largeImageThresholdBytes, largeFileThresholdBytes)

private inline fun <T> List<T>.stat(size: (T) -> Long): CategoryStat = CategoryStat(this.size, sumOf(size))

/** Emits null first so combined UI state shows other numbers while this one is still loading. */
private fun <T> Flow<T>.startNull(): Flow<T?> = map<T, T?> { it }.onStart { emit(null) }
