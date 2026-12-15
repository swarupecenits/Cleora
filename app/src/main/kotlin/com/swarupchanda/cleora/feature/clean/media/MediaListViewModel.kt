package com.swarupchanda.cleora.feature.clean.media

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.swarupchanda.cleora.data.delete.DeleteTarget
import com.swarupchanda.cleora.data.delete.DeletionOutcome
import com.swarupchanda.cleora.data.delete.toDeleteTarget
import com.swarupchanda.cleora.data.permission.AccessRepository
import com.swarupchanda.cleora.data.permission.AccessState
import com.swarupchanda.cleora.data.permission.MediaAccess
import com.swarupchanda.cleora.data.prefs.SettingsRepository
import com.swarupchanda.cleora.data.repository.MediaRepository
import com.swarupchanda.cleora.data.scan.ScanEngine
import com.swarupchanda.cleora.data.scan.ScanTrigger
import com.swarupchanda.cleora.di.Clock
import com.swarupchanda.cleora.domain.model.CleanerSettings
import com.swarupchanda.cleora.domain.model.MediaItem
import com.swarupchanda.cleora.domain.model.ScanState
import com.swarupchanda.cleora.domain.model.SizePresets
import com.swarupchanda.cleora.ui.navigation.MediaListRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

enum class MediaSort { LARGEST, NEWEST, OLDEST, LONGEST, RESOLUTION }

internal val MediaListType.sortOptions: List<MediaSort>
    get() = when (this) {
        MediaListType.LARGE_VIDEOS -> listOf(MediaSort.LARGEST, MediaSort.NEWEST, MediaSort.OLDEST, MediaSort.LONGEST)
        MediaListType.SCREENSHOTS -> listOf(MediaSort.NEWEST, MediaSort.OLDEST, MediaSort.LARGEST)
        MediaListType.LARGE_IMAGES -> listOf(MediaSort.LARGEST, MediaSort.NEWEST, MediaSort.OLDEST, MediaSort.RESOLUTION)
    }

private val MediaListType.sizePresets: List<Long>
    get() = when (this) {
        MediaListType.LARGE_VIDEOS -> SizePresets.largeVideo
        MediaListType.LARGE_IMAGES -> SizePresets.largeImage
        MediaListType.SCREENSHOTS -> emptyList()
    }

private fun MediaListType.defaultThreshold(settings: CleanerSettings): Long = when (this) {
    MediaListType.LARGE_VIDEOS -> settings.largeVideoThresholdBytes
    MediaListType.LARGE_IMAGES -> settings.largeImageThresholdBytes
    MediaListType.SCREENSHOTS -> 0L
}

/** Items shown together. Screenshots sorted by date are grouped by month; everything else is one section. */
data class MediaSection(
    val key: String,
    /** Month of the group, or null for an ungrouped list. */
    val month: YearMonth?,
    val items: List<MediaItem>,
    val bytes: Long,
)

data class MediaListContent(
    val items: List<MediaItem>,
    val sections: List<MediaSection>,
    val totalBytes: Long,
    /** Size of every listed item by id, for quick selection totals. */
    val sizes: Map<Long, Long>,
)

/** Screenshots older than [days] days (favourites excluded), offered as a one-tap selection. */
data class OldScreenshots(val days: Int, val ids: List<Long>, val bytes: Long)

data class MediaListUiState(
    val type: MediaListType,
    /** Null until the first list arrives. */
    val content: MediaListContent? = null,
    val thresholds: List<Long> = emptyList(),
    val threshold: Long = 0L,
    val sort: MediaSort = type.sortOptions.first(),
    /** Selected ids that are currently listed. */
    val selected: Set<Long> = emptySet(),
    val selectedBytes: Long = 0L,
    val oldScreenshots: OldScreenshots? = null,
    val access: MediaAccess = MediaAccess.FULL,
    /** Number of indexed media items, null until known. */
    val indexedCount: Int? = null,
    val scanning: Boolean = false,
    /** False until a scan has completed at least once. */
    val scannedOnce: Boolean = true,
)

private data class Filters(val thresholds: List<Long>, val threshold: Long, val sort: MediaSort)

private data class Status(val access: MediaAccess, val indexedCount: Int, val scanning: Boolean, val scannedOnce: Boolean)

@HiltViewModel
class MediaListViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val media: MediaRepository,
    private val settings: SettingsRepository,
    private val access: AccessRepository,
    private val scanEngine: ScanEngine,
    private val clock: Clock,
) : ViewModel() {

    // Same fallback as the navigation host, so the screen and this view model always agree on the type.
    val type: MediaListType = runCatching { MediaListType.valueOf(savedStateHandle.toRoute<MediaListRoute>().type) }
        .getOrDefault(MediaListType.LARGE_VIDEOS)

    private val defaultThreshold: Flow<Long> = settings.settings
        .map { type.defaultThreshold(it) }
        .distinctUntilChanged()

    private val threshold: Flow<Long> = combine(savedStateHandle.getStateFlow(KEY_THRESHOLD, 0L), defaultThreshold) { chosen, default ->
        if (chosen > 0) chosen else default
    }.distinctUntilChanged()

    private val sort: Flow<MediaSort> = savedStateHandle.getStateFlow(KEY_SORT, type.sortOptions.first().name)
        .map { name -> type.sortOptions.firstOrNull { it.name == name } ?: type.sortOptions.first() }
        .distinctUntilChanged()

    private val filters: Flow<Filters> = combine(threshold, defaultThreshold, sort) { current, default, s ->
        val presets = type.sizePresets
        val options = if (presets.isEmpty()) emptyList() else (presets + default + current).filter { it > 0 }.distinct().sorted()
        Filters(options, current, s)
    }

    // Shared: screenshots feed both the list and the "older than N days" shortcut.
    private val items: Flow<List<MediaItem>> = when (type) {
        MediaListType.LARGE_VIDEOS -> threshold.flatMapLatest { media.largeVideos(it) }
        MediaListType.LARGE_IMAGES -> threshold.flatMapLatest { media.largeImages(it) }
        MediaListType.SCREENSHOTS -> media.screenshots()
    }.shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    private val content: StateFlow<MediaListContent?> = combine(items, sort) { list, s -> buildContent(list, s) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val oldScreenshots: Flow<OldScreenshots?> =
        if (type != MediaListType.SCREENSHOTS) {
            flowOf(null)
        } else {
            combine(items, settings.settings.map { it.oldScreenshotDays }.distinctUntilChanged()) { list, days ->
                val cutoff = clock.now() - days.coerceAtLeast(0) * DAY_MILLIS
                val old = list.filter { !it.isFavorite && it.captureTimeMillis < cutoff }
                OldScreenshots(days, old.map { it.id }, old.sumOf { it.sizeBytes })
            }.flowOn(Dispatchers.Default)
        }

    private val status: Flow<Status> = combine(access.state, media.indexedCount, scanEngine.state, settings.lastScanAt) { a, count, scan, last ->
        Status(a.relevantAccess(), count, scan is ScanState.Running, last != null)
    }

    private val selection = MutableStateFlow<Set<Long>>(emptySet())

    val state: StateFlow<MediaListUiState> = combine(content, filters, selection, status, oldScreenshots) { c, f, sel, st, old ->
        val visible = if (c == null) emptySet() else sel.filterTo(HashSet()) { it in c.sizes }
        MediaListUiState(
            type = type,
            content = c,
            thresholds = f.thresholds,
            threshold = f.threshold,
            sort = f.sort,
            selected = visible,
            selectedBytes = if (c == null) 0L else visible.sumOf { c.sizes[it] ?: 0L },
            oldScreenshots = old,
            access = st.access,
            indexedCount = st.indexedCount,
            scanning = st.scanning,
            scannedOnce = st.scannedOnce,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MediaListUiState(type))

    private var hadAccess = access.state.value.relevantAccess() != MediaAccess.NONE

    fun setThreshold(bytes: Long) {
        savedStateHandle[KEY_THRESHOLD] = bytes
    }

    fun setSort(sort: MediaSort) {
        savedStateHandle[KEY_SORT] = sort.name
    }

    fun toggle(id: Long) = selection.update { if (id in it) it - id else it + id }

    fun selectAll() {
        val listed = content.value?.items ?: return
        selection.value = listed.mapTo(HashSet()) { it.id }
    }

    fun clearSelection() {
        selection.value = emptySet()
    }

    /** Selects the whole [section], or clears it when everything in it is already selected. */
    fun toggleSection(section: MediaSection) = selection.update { current ->
        val ids = section.items.map { it.id }
        if (ids.all { it in current }) current - ids.toSet() else current + ids
    }

    fun selectOldScreenshots() {
        val old = state.value.oldScreenshots ?: return
        selection.update { it + old.ids }
    }

    fun deletionTargets(): List<DeleteTarget> {
        val listed = content.value?.items ?: return emptyList()
        val chosen = selection.value
        return listed.filter { it.id in chosen }.map { it.toDeleteTarget() }
    }

    fun onDeleted(outcome: DeletionOutcome) {
        val removed = outcome.removed.mapNotNullTo(HashSet()) { it.mediaId }
        if (removed.isNotEmpty()) selection.update { it - removed }
    }

    /** Re-reads permissions (they may change in system settings) and indexes media that just became readable. */
    fun refreshAccess() {
        val granted = access.refresh().relevantAccess() != MediaAccess.NONE
        if (granted && !hadAccess) scanEngine.start(ScanTrigger.MANUAL)
        hadAccess = granted
    }

    fun scan() {
        scanEngine.start(ScanTrigger.MANUAL)
    }

    private fun AccessState.relevantAccess(): MediaAccess = if (type == MediaListType.LARGE_VIDEOS) videos else images

    private fun buildContent(list: List<MediaItem>, sort: MediaSort): MediaListContent {
        val sorted = when (sort) {
            MediaSort.LARGEST -> list.sortedWith(compareByDescending<MediaItem> { it.sizeBytes }.thenByDescending { it.captureTimeMillis })
            MediaSort.NEWEST -> list.sortedByDescending { it.captureTimeMillis }
            MediaSort.OLDEST -> list.sortedBy { it.captureTimeMillis }
            MediaSort.LONGEST -> list.sortedWith(compareByDescending<MediaItem> { it.durationMillis }.thenByDescending { it.sizeBytes })
            MediaSort.RESOLUTION -> list.sortedWith(compareByDescending<MediaItem> { it.pixelCount }.thenByDescending { it.sizeBytes })
        }
        val total = sorted.sumOf { it.sizeBytes }
        val byMonth = type == MediaListType.SCREENSHOTS && (sort == MediaSort.NEWEST || sort == MediaSort.OLDEST)
        val sections = if (byMonth) groupByMonth(sorted) else listOf(MediaSection(ALL_SECTION, null, sorted, total))
        val sizes = HashMap<Long, Long>(sorted.size * 2)
        sorted.forEach { sizes[it.id] = it.sizeBytes }
        return MediaListContent(sorted, sections, total, sizes)
    }

    /** [sorted] is ordered by capture time, so each month is one contiguous run. */
    private fun groupByMonth(sorted: List<MediaItem>): List<MediaSection> {
        val zone = ZoneId.systemDefault()
        val sections = ArrayList<MediaSection>()
        var month: YearMonth? = null
        var run = ArrayList<MediaItem>()
        fun flush() {
            val m = month ?: return
            sections += MediaSection("month-$m", m, run, run.sumOf { it.sizeBytes })
        }
        for (item in sorted) {
            val itemMonth = YearMonth.from(Instant.ofEpochMilli(item.captureTimeMillis).atZone(zone))
            if (itemMonth != month) {
                flush()
                month = itemMonth
                run = ArrayList()
            }
            run += item
        }
        flush()
        return sections
    }

    private companion object {
        const val KEY_THRESHOLD = "media_list_threshold"
        const val KEY_SORT = "media_list_sort"
        const val ALL_SECTION = "all"
        const val DAY_MILLIS = 86_400_000L
    }
}
