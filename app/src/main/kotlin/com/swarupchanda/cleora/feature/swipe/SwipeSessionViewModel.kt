package com.swarupchanda.cleora.feature.swipe

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.swarupchanda.cleora.data.prefs.SettingsRepository
import com.swarupchanda.cleora.data.repository.MediaRepository
import com.swarupchanda.cleora.data.repository.SwipeRepository
import com.swarupchanda.cleora.domain.model.CleanerSettings
import com.swarupchanda.cleora.domain.model.MediaItem
import com.swarupchanda.cleora.domain.model.SwipeDecision
import com.swarupchanda.cleora.domain.model.SwipeFilter
import com.swarupchanda.cleora.domain.model.SwipeSessionSummary
import com.swarupchanda.cleora.ui.navigation.SwipeSessionRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject

enum class SessionPhase { LOADING, READY, MISSING }

/** A card brought back by undo; it slides in from the side it left. */
data class CardEntry(val mediaId: Long, val fromLeft: Boolean)

data class SwipeSessionState(
    val phase: SessionPhase = SessionPhase.LOADING,
    /** Undecided items in review order, a small window at a time; the first one is the card on top. */
    val queue: List<MediaItem> = emptyList(),
    /** True when nothing undecided is left beyond [queue]. */
    val exhausted: Boolean = false,
    val entry: CardEntry? = null,
    val undoing: Boolean = false,
) {
    val finished: Boolean get() = phase == SessionPhase.READY && queue.isEmpty() && exhausted
}

/**
 * One SwipeClean session. Swipes only record decisions through [SwipeRepository]; files are deleted later, from
 * the review screen, after the user confirms.
 */
@HiltViewModel
class SwipeSessionViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val swipe: SwipeRepository,
    private val media: MediaRepository,
    settingsRepository: SettingsRepository,
) : ViewModel() {
    private val sessionId = savedStateHandle.toRoute<SwipeSessionRoute>().sessionId

    private val _state = MutableStateFlow(SwipeSessionState())
    val state: StateFlow<SwipeSessionState> = _state.asStateFlow()

    val summary: StateFlow<SwipeSessionSummary?> =
        swipe.session(sessionId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val settings: StateFlow<CleanerSettings?> =
        settingsRepository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Writes and page reads run one at a time and in order, so a page never misses an earlier decision. */
    private val mutex = Mutex()

    /** Cards taken off the queue whose decision is not stored yet; a page read meanwhile must not bring them back. */
    private val pending = HashSet<Long>()

    /** Recent decisions made here, newest last, used to slide undone cards back in from the right side. */
    private val history = ArrayDeque<Pair<Long, SwipeDecision>>()

    private var filter = SwipeFilter.ALL
    private var loadJob: Job? = null

    init {
        loadJob = viewModelScope.launch {
            val record = swipe.sessionRecord(sessionId)
            if (record == null) {
                _state.update { it.copy(phase = SessionPhase.MISSING) }
                return@launch
            }
            filter = SwipeFilter.entries.getOrElse(record.filter) { SwipeFilter.ALL }
            loadMore()
        }
    }

    /** Records [decision] for the card on top. Returns false when [item] is no longer on top. */
    fun decide(item: MediaItem, decision: SwipeDecision): Boolean {
        if (!takeTop(item)) return false
        record(item.id, decision)
        store(item.id) { swipe.decide(sessionId, item, decision) }
        ensureBuffer()
        return true
    }

    /** Moves past a card whose file can't be shown, keeping it so it doesn't come back in this session. */
    fun skip(item: MediaItem): Boolean {
        if (!takeTop(item)) return false
        record(item.id, SwipeDecision.KEEP)
        store(item.id) { if (media.get(item.id) != null) swipe.decide(sessionId, item, SwipeDecision.KEEP) }
        ensureBuffer()
        return true
    }

    /** Reverses the most recent decision and puts its card back on top. */
    fun undo() {
        val current = _state.value
        if (current.phase != SessionPhase.READY || current.undoing) return
        _state.value = current.copy(undoing = true)
        viewModelScope.launch {
            val restored = withContext(NonCancellable) { mutex.withLock { runCatching { undoLatest() }.getOrNull() } }
            _state.update { s ->
                if (restored == null) {
                    s.copy(undoing = false)
                } else {
                    val (item, fromLeft) = restored
                    s.copy(
                        queue = listOf(item) + s.queue.filterNot { it.id == item.id },
                        entry = CardEntry(item.id, fromLeft),
                        undoing = false,
                    )
                }
            }
        }
    }

    fun consumeEntry(mediaId: Long) {
        _state.update { if (it.entry?.mediaId == mediaId) it.copy(entry = null) else it }
    }

    /** Drops cards whose files were deleted elsewhere (for example from the viewer) and tops up the queue. */
    fun revalidate() {
        if (_state.value.phase != SessionPhase.READY) return
        viewModelScope.launch {
            val ids = _state.value.queue.map { it.id }
            if (ids.isNotEmpty()) {
                val existing = media.get(ids).mapTo(HashSet()) { it.id }
                if (existing.size < ids.size) {
                    val gone = ids.filterNotTo(HashSet()) { it in existing }
                    _state.update { s -> s.copy(queue = s.queue.filterNot { it.id in gone }) }
                }
            }
            ensureBuffer()
        }
    }

    /** Marks the session as completed once every earlier decision is stored, then calls [onDone]. */
    fun complete(onDone: () -> Unit) {
        viewModelScope.launch {
            withContext(NonCancellable) { mutex.withLock { runCatching { swipe.setCompleted(sessionId, true) } } }
            onDone()
        }
    }

    private fun takeTop(item: MediaItem): Boolean {
        val s = _state.value
        if (s.undoing || s.queue.firstOrNull()?.id != item.id) return false
        pending += item.id
        _state.value = s.copy(queue = s.queue.drop(1), entry = null)
        return true
    }

    private fun record(mediaId: Long, decision: SwipeDecision) {
        history.addLast(mediaId to decision)
        if (history.size > MAX_HISTORY) history.removeFirst()
    }

    /** Stores a decision after the earlier ones. It completes even when the screen closes right away. */
    private fun store(mediaId: Long, write: suspend () -> Unit) {
        viewModelScope.launch {
            withContext(NonCancellable) {
                mutex.withLock {
                    try {
                        write()
                    } catch (_: Exception) {
                        // Not stored: the card is still undecided, so it simply comes back on a later page.
                    } finally {
                        pending -= mediaId
                    }
                }
            }
        }
    }

    private fun ensureBuffer() {
        val s = _state.value
        if (s.phase != SessionPhase.READY || s.exhausted || s.queue.size >= LOW_WATER || loadJob?.isActive == true) return
        loadJob = viewModelScope.launch { loadMore() }
    }

    private suspend fun loadMore() {
        mutex.withLock {
            val known = HashSet(pending)
            _state.value.queue.mapTo(known) { it.id }
            val fresh = freshItems(known)
            _state.update { s ->
                val shown = s.queue.mapTo(HashSet()) { it.id }
                val added = fresh.filter { it.id !in shown && it.id !in pending }
                s.copy(phase = SessionPhase.READY, queue = s.queue + added, exhausted = fresh.isEmpty())
            }
        }
    }

    /**
     * The next undecided items that are not on screen yet. Pages also contain the undecided cards already queued
     * (and those whose decision is still being stored), so the page is widened by that many; an empty result
     * means nothing is left.
     */
    private suspend fun freshItems(known: Set<Long>): List<MediaItem> {
        val page = swipe.nextBatch(sessionId, filter, known.size + PAGE_SIZE)
        return page.filterNot { item -> item.id in known }
    }

    /** Removes the latest stored decision; returns its item and whether it had been swiped left. */
    private suspend fun undoLatest(): Pair<MediaItem, Boolean>? {
        repeat(MAX_UNDO_ATTEMPTS) {
            // Decisions from an earlier visit aren't in history, so check whether the next one was a deletion mark.
            val marked = if (history.isEmpty()) swipe.marked(sessionId).first().mapTo(HashSet()) { it.id } else null
            val id = swipe.undo(sessionId) ?: return null
            var fromLeft = marked?.contains(id) == true
            while (history.isNotEmpty()) {
                val (lastId, decision) = history.removeLast()
                if (lastId == id) {
                    fromLeft = decision == SwipeDecision.DELETE
                    break
                }
            }
            // Items deleted since then can't come back; keep undoing until one can.
            media.get(id)?.let { return it to fromLeft }
        }
        return null
    }

    private companion object {
        const val PAGE_SIZE = 24
        const val LOW_WATER = 6
        const val MAX_HISTORY = 500
        const val MAX_UNDO_ATTEMPTS = 20
    }
}
