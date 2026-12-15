package com.swarupchanda.cleora.feature.clean.smart

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swarupchanda.cleora.data.delete.DeleteTarget
import com.swarupchanda.cleora.data.delete.toDeleteTarget
import com.swarupchanda.cleora.data.permission.AccessRepository
import com.swarupchanda.cleora.data.permission.AccessState
import com.swarupchanda.cleora.data.prefs.SettingsRepository
import com.swarupchanda.cleora.data.repository.AnalysisRepository
import com.swarupchanda.cleora.data.repository.FilesRepository
import com.swarupchanda.cleora.data.repository.MediaRepository
import com.swarupchanda.cleora.data.scan.ScanEngine
import com.swarupchanda.cleora.data.scan.ScanTrigger
import com.swarupchanda.cleora.domain.model.CleanerSettings
import com.swarupchanda.cleora.domain.model.Confidence
import com.swarupchanda.cleora.domain.model.FileItem
import com.swarupchanda.cleora.domain.model.ItemKey
import com.swarupchanda.cleora.domain.model.Recommendation
import com.swarupchanda.cleora.domain.model.RecommendationType
import com.swarupchanda.cleora.domain.model.ScanState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** One recommendation with the user's choices applied. */
data class RecommendationUi(
    val recommendation: Recommendation,
    val checked: Boolean,
    /** Items the user deselected in the review sheet. */
    val excludedCount: Int,
    val excludedBytes: Long,
    /** First few items for the thumbnail strip; null while they load. */
    val previews: List<FileItem>?,
) {
    val type: RecommendationType get() = recommendation.type
    val selectedCount: Int get() = if (checked) (recommendation.count - excludedCount).coerceAtLeast(0) else 0
    val selectedBytes: Long get() = if (checked) (recommendation.bytes - excludedBytes).coerceAtLeast(0) else 0
}

data class SmartCleanupUi(
    val items: List<RecommendationUi>,
    val selectedCount: Int,
    val selectedBytes: Long,
)

/** The "Review items" sheet for one recommendation; [items] is null while loading. */
data class ReviewSheet(val type: RecommendationType, val items: List<FileItem>?)

@HiltViewModel
class SmartCleanupViewModel @Inject constructor(
    private val analysis: AnalysisRepository,
    private val files: FilesRepository,
    private val media: MediaRepository,
    settingsRepository: SettingsRepository,
    private val scanEngine: ScanEngine,
    private val accessRepository: AccessRepository,
) : ViewModel() {

    private val _checked = MutableStateFlow<Set<RecommendationType>>(emptySet())
    val checked: StateFlow<Set<RecommendationType>> = _checked.asStateFlow()

    /** Keys the user deselected inside a recommendation, with their sizes. */
    private val _excluded = MutableStateFlow<Map<String, Long>>(emptyMap())
    val excluded: StateFlow<Map<String, Long>> = _excluded.asStateFlow()

    private val _review = MutableStateFlow<ReviewSheet?>(null)
    val review: StateFlow<ReviewSheet?> = _review.asStateFlow()
    private var reviewJob: Job? = null

    private val previews: StateFlow<Map<RecommendationType, List<FileItem>>> = analysis.recommendations
        .filterNotNull()
        .mapLatest { recs -> recs.associate { it.type to resolveOrdered(it.itemKeys.take(PREVIEW_COUNT)) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), emptyMap())

    val ui: StateFlow<SmartCleanupUi?> = combine(analysis.recommendations, _checked, _excluded, previews) { recs, checked, excluded, previews ->
        recs?.let { buildUi(it, checked, excluded, previews) }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    val settings: StateFlow<CleanerSettings?> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    /** Null until known. */
    val neverScanned: StateFlow<Boolean?> = settingsRepository.lastScanAt
        .map<Long?, Boolean?> { it == null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    val scanning: StateFlow<Boolean> = scanEngine.state
        .map { it is ScanState.Running }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), scanEngine.isRunning)

    val access: StateFlow<AccessState> = accessRepository.state

    private val seenTypes = HashSet<RecommendationType>()

    init {
        // HIGH confidence suggestions start selected (once per type, so the user's choice sticks); REVIEW never.
        viewModelScope.launch {
            analysis.recommendations.filterNotNull().collect { recs ->
                val fresh = recs.filter { seenTypes.add(it.type) }
                val preselect = fresh.filter { it.confidence == Confidence.HIGH }.map { it.type }
                if (preselect.isNotEmpty()) _checked.update { it + preselect }
            }
        }
    }

    fun refreshAccess() {
        accessRepository.refresh()
    }

    fun startScan() {
        scanEngine.start(ScanTrigger.MANUAL)
    }

    /** Checks or unchecks a recommendation. Checking one whose items were all deselected selects them again. */
    fun toggle(type: RecommendationType) {
        val item = ui.value?.items?.firstOrNull { it.type == type } ?: return
        if (item.checked && item.selectedCount > 0) {
            _checked.update { it - type }
        } else {
            if (item.excludedCount >= item.recommendation.count) clearExclusions(item.recommendation)
            _checked.update { it + type }
        }
    }

    fun openReview(type: RecommendationType) {
        val rec = analysis.recommendations.value?.firstOrNull { it.type == type } ?: return
        reviewJob?.cancel()
        _review.value = ReviewSheet(type, null)
        reviewJob = viewModelScope.launch {
            val items = resolveOrdered(rec.itemKeys)
            if (_review.value?.type == type) _review.value = ReviewSheet(type, items)
        }
    }

    fun closeReview() {
        reviewJob?.cancel()
        _review.value = null
    }

    /** Toggles one file in the review sheet. In an unchecked recommendation this starts a selection of just that file. */
    fun toggleItem(type: RecommendationType, item: FileItem) {
        if (type !in _checked.value) {
            val others = _review.value?.takeIf { it.type == type }?.items ?: return
            _excluded.update { current ->
                current + others.asSequence().filter { it.key != item.key }.map { it.key to it.sizeBytes } - item.key
            }
            _checked.update { it + type }
        } else {
            _excluded.update { if (item.key in it) it - item.key else it + (item.key to item.sizeBytes) }
        }
    }

    fun selectAllIn(type: RecommendationType) {
        val rec = analysis.recommendations.value?.firstOrNull { it.type == type } ?: return
        clearExclusions(rec)
        _checked.update { it + type }
    }

    fun selectNoneIn(type: RecommendationType) {
        val rec = analysis.recommendations.value?.firstOrNull { it.type == type } ?: return
        clearExclusions(rec)
        _checked.update { it - type }
    }

    /** Resolves everything the user chose into delete targets. Media keep their kind so deletion can verify them. */
    suspend fun targetsToClean(): List<DeleteTarget> = withContext(Dispatchers.Default) {
        val recs = analysis.recommendations.value ?: return@withContext emptyList()
        val checked = _checked.value
        val excluded = _excluded.value
        val keys = recs.asSequence()
            .filter { it.type in checked }
            .flatMap { it.itemKeys.asSequence() }
            .filter { it !in excluded }
            .distinct()
            .toList()
        val mediaIds = keys.mapNotNull(ItemKey::mediaIdOrNull)
        val mediaTargets = media.get(mediaIds).map { it.toDeleteTarget() }
        val fileTargets = files.resolve(keys.filterNot(ItemKey::isMedia)).map { it.toDeleteTarget() }
        mediaTargets + fileTargets
    }

    fun onDeleted(removedKeys: Collection<String>) {
        if (removedKeys.isEmpty()) return
        _excluded.update { it - removedKeys.toSet() }
        closeReview()
    }

    private fun clearExclusions(rec: Recommendation) {
        if (_excluded.value.isEmpty()) return
        val keys = rec.itemKeys.toHashSet()
        _excluded.update { current -> current.filterKeys { it !in keys } }
    }

    /** Resolves [keys] to files, in the same order (the planner lists the largest first). */
    private suspend fun resolveOrdered(keys: List<String>): List<FileItem> {
        if (keys.isEmpty()) return emptyList()
        val byKey = files.resolve(keys).associateBy { it.key }
        return keys.mapNotNull(byKey::get)
    }

    private fun buildUi(
        recs: List<Recommendation>,
        checked: Set<RecommendationType>,
        excluded: Map<String, Long>,
        previews: Map<RecommendationType, List<FileItem>>,
    ): SmartCleanupUi {
        val items = recs.map { rec ->
            var excludedCount = 0
            var excludedBytes = 0L
            if (excluded.isNotEmpty()) {
                for (key in rec.itemKeys) {
                    val size = excluded[key] ?: continue
                    excludedCount++
                    excludedBytes += size
                }
            }
            RecommendationUi(
                recommendation = rec,
                checked = rec.type in checked,
                excludedCount = excludedCount,
                excludedBytes = excludedBytes,
                previews = previews[rec.type],
            )
        }
        return SmartCleanupUi(
            items = items,
            selectedCount = items.sumOf { it.selectedCount },
            selectedBytes = items.sumOf { it.selectedBytes },
        )
    }

    private companion object {
        const val STOP_TIMEOUT = 5_000L
        const val PREVIEW_COUNT = 8
    }
}
