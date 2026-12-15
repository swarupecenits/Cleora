package com.swarupchanda.cleora.data.repository

import com.swarupchanda.cleora.data.local.FileDao
import com.swarupchanda.cleora.data.local.MediaDao
import com.swarupchanda.cleora.data.local.MediaEntity
import com.swarupchanda.cleora.data.local.toDomain
import com.swarupchanda.cleora.data.prefs.SettingsRepository
import com.swarupchanda.cleora.di.ApplicationScope
import com.swarupchanda.cleora.di.Clock
import com.swarupchanda.cleora.domain.cleanup.SmartCleanupPlanner
import com.swarupchanda.cleora.domain.duplicates.DuplicateFinder
import com.swarupchanda.cleora.domain.model.CleanerSettings
import com.swarupchanda.cleora.domain.model.CleanupInput
import com.swarupchanda.cleora.domain.model.DuplicateGroup
import com.swarupchanda.cleora.domain.model.Recommendation
import com.swarupchanda.cleora.domain.model.SimilarGroup
import com.swarupchanda.cleora.domain.similarity.SimilarConfig
import com.swarupchanda.cleora.domain.similarity.SimilarPhotoClusterer
import com.swarupchanda.cleora.domain.util.ExclusionRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class AnalysisSummary(
    val duplicates: List<DuplicateGroup>,
    val similar: List<SimilarGroup>,
    val recommendations: List<Recommendation>,
) {
    val recoverableBytes: Long get() = SmartCleanupPlanner.recoverableBytes(recommendations)
    val duplicateBytes: Long get() = duplicates.sumOf { it.reclaimableBytes }
}

/**
 * Derived analysis (duplicate groups, similar groups, Smart Cleanup suggestions) computed from the index.
 * Flows are shared, debounced while a scan updates the index, and computed off the main thread.
 */
@Singleton
class AnalysisRepository @Inject constructor(
    private val mediaDao: MediaDao,
    private val fileDao: FileDao,
    private val settingsRepository: SettingsRepository,
    private val clock: Clock,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val rules = settingsRepository.exclusionRules

    val duplicates: StateFlow<List<DuplicateGroup>?> =
        combine(mediaDao.observeDuplicateRows().debounce(DEBOUNCE), rules) { rows, r -> duplicatesOf(rows, r) }
            .flowOn(Dispatchers.Default)
            .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    val similar: StateFlow<List<SimilarGroup>?> =
        combine(
            mediaDao.observePerceptuallyHashed().debounce(DEBOUNCE),
            settingsRepository.settings.map { it.similarSensitivity }.distinctUntilChanged(),
            rules,
        ) { rows, sensitivity, r ->
            SimilarPhotoClusterer(SimilarConfig(maxDistance = sensitivity.maxDistance)).cluster(rows.visible(r))
        }
            .flowOn(Dispatchers.Default)
            .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    val recommendations: StateFlow<List<Recommendation>?> =
        combine(
            mediaDao.observeAll().debounce(DEBOUNCE),
            fileDao.observeAll(),
            duplicates.filterNotNull(),
            similar.filterNotNull(),
            settingsRepository.settings,
        ) { media, files, dups, sim, settings ->
            plan(media, files.map { it.toDomain() }, dups, sim, settings)
        }
            .flowOn(Dispatchers.Default)
            .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    /** One-shot computation used at the end of a scan. */
    suspend fun summarize(): AnalysisSummary = withContext(Dispatchers.Default) {
        val settings = settingsRepository.current()
        val r = ExclusionRules(settings.excludedFolders, settings.excludedExtensions)
        val dups = duplicatesOf(mediaDao.duplicateRows(), r)
        val sim = SimilarPhotoClusterer(SimilarConfig(maxDistance = settings.similarSensitivity.maxDistance))
            .cluster(mediaDao.perceptuallyHashed().visible(r))
        val recs = plan(mediaDao.all(), fileDao.all().map { it.toDomain() }, dups, sim, settings)
        AnalysisSummary(dups, sim, recs)
    }

    private fun duplicatesOf(rows: List<MediaEntity>, r: ExclusionRules): List<DuplicateGroup> =
        DuplicateFinder.groups(rows.visible(r))

    private fun List<MediaEntity>.visible(r: ExclusionRules) =
        asSequence().filterNot { r.isExcluded(it.relativePath, it.displayName) }.map { it.toDomain() }.toList()

    private fun plan(
        media: List<MediaEntity>,
        files: List<com.swarupchanda.cleora.domain.model.FileItem>,
        dups: List<DuplicateGroup>,
        sim: List<SimilarGroup>,
        settings: CleanerSettings,
    ): List<Recommendation> {
        val r = ExclusionRules(settings.excludedFolders, settings.excludedExtensions)
        val visibleFiles = files.filterNot { r.isExcluded(it.location, it.name) }
        return SmartCleanupPlanner.plan(
            CleanupInput(
                media = media.visible(r),
                files = visibleFiles,
                duplicates = dups,
                similar = sim,
                settings = settings,
                nowMillis = clock.now(),
            ),
        )
    }

    private companion object {
        const val DEBOUNCE = 700L
        const val STOP_TIMEOUT = 15_000L
    }
}
