package com.swarupchanda.cleora.domain.health

import com.swarupchanda.cleora.domain.cleanup.SmartCleanupPlanner
import com.swarupchanda.cleora.domain.model.HealthLevel
import com.swarupchanda.cleora.domain.model.HealthSignal
import com.swarupchanda.cleora.domain.model.HealthSignalType
import com.swarupchanda.cleora.domain.model.Recommendation
import com.swarupchanda.cleora.domain.model.RecommendationType
import com.swarupchanda.cleora.domain.model.StorageHealth
import com.swarupchanda.cleora.domain.model.VolumeStats

/** Turns free space, Smart Cleanup suggestions and scan freshness into a 0..100 health score. */
object StorageHealthEvaluator {
    private const val STALE_SCAN_MILLIS = 7 * 86_400_000L
    private const val LOW_FREE_SPACE_SIGNAL = 0.15

    /** Without volume stats the recoverable-space penalty is measured against this nominal volume size. */
    private const val NOMINAL_TOTAL_BYTES = 100_000_000_000L

    fun evaluate(
        volume: VolumeStats?,
        recommendations: List<Recommendation>,
        lastScanMillis: Long?,
        nowMillis: Long,
    ): StorageHealth {
        val knownVolume = volume?.takeIf { it.totalBytes > 0 }
        val freeBytes = knownVolume?.let { it.freeBytes.coerceIn(0, it.totalBytes) }
        val freeFraction = knownVolume?.let { freeBytes!!.toDouble() / it.totalBytes }
        val totalBytes = knownVolume?.totalBytes ?: NOMINAL_TOTAL_BYTES
        val recoverableFraction = SmartCleanupPlanner.recoverableBytes(recommendations).toDouble() / totalBytes
        val isStale = lastScanMillis != null && nowMillis - lastScanMillis > STALE_SCAN_MILLIS

        var score = 100
        if (freeFraction != null) {
            score -= when {
                freeFraction < 0.05 -> 55
                freeFraction < 0.10 -> 35
                freeFraction < 0.20 -> 15
                else -> 0
            }
        }
        score -= when {
            recoverableFraction > 0.05 -> 15
            recoverableFraction > 0.02 -> 8
            else -> 0
        }
        if (isStale) score -= 5
        score = score.coerceIn(0, 100)

        val signals = ArrayList<HealthSignal>()
        if (freeFraction != null && freeFraction < LOW_FREE_SPACE_SIGNAL) {
            signals.add(HealthSignal(HealthSignalType.LOW_FREE_SPACE, bytes = freeBytes!!))
        }
        val others = ArrayList<HealthSignal>()
        others.addSignal(HealthSignalType.DUPLICATES, recommendations, RecommendationType.DUPLICATES)
        others.addSignal(HealthSignalType.OLD_SCREENSHOTS, recommendations, RecommendationType.OLD_SCREENSHOTS)
        others.addSignal(
            HealthSignalType.MESSAGING_JUNK,
            recommendations,
            RecommendationType.MESSAGING_STATUSES,
            RecommendationType.MESSAGING_SENT,
        )
        others.addSignal(HealthSignalType.LARGE_VIDEOS, recommendations, RecommendationType.LARGE_OLD_VIDEOS)
        if (lastScanMillis == null) {
            others.add(HealthSignal(HealthSignalType.NO_SCAN_YET))
        } else if (isStale) {
            others.add(HealthSignal(HealthSignalType.STALE_SCAN))
        }
        others.sortWith(compareByDescending<HealthSignal> { it.bytes }.thenBy { it.type.ordinal })
        signals.addAll(others)

        return StorageHealth(level = levelOf(score), score = score, signals = signals)
    }

    private fun levelOf(score: Int): HealthLevel = when {
        score >= 85 -> HealthLevel.EXCELLENT
        score >= 65 -> HealthLevel.GOOD
        score >= 40 -> HealthLevel.FAIR
        else -> HealthLevel.CRITICAL
    }

    private fun MutableList<HealthSignal>.addSignal(
        signal: HealthSignalType,
        recommendations: List<Recommendation>,
        vararg types: RecommendationType,
    ) {
        var bytes = 0L
        var count = 0
        for (recommendation in recommendations) {
            if (recommendation.type in types) {
                bytes += recommendation.bytes
                count += recommendation.count
            }
        }
        if (count > 0 || bytes > 0) add(HealthSignal(signal, bytes = bytes, count = count))
    }
}
