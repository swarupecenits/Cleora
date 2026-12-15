package com.swarupchanda.cleora.domain.health

import com.swarupchanda.cleora.domain.DAY
import com.swarupchanda.cleora.domain.NOW
import com.swarupchanda.cleora.domain.model.Confidence
import com.swarupchanda.cleora.domain.model.HealthLevel
import com.swarupchanda.cleora.domain.model.HealthSignal
import com.swarupchanda.cleora.domain.model.HealthSignalType
import com.swarupchanda.cleora.domain.model.Recommendation
import com.swarupchanda.cleora.domain.model.RecommendationType
import com.swarupchanda.cleora.domain.model.VolumeStats
import kotlin.test.Test
import kotlin.test.assertEquals

class StorageHealthEvaluatorTest {
    private val total = 100_000_000_000L
    private val freshScan = NOW - DAY

    private fun volume(freePercent: Double) = VolumeStats(totalBytes = total, freeBytes = (total * freePercent / 100).toLong())

    private fun rec(type: RecommendationType, bytes: Long, count: Int = 1, confidence: Confidence = Confidence.HIGH) =
        Recommendation(type, List(count) { "m:$type$it" }, bytes, confidence)

    private fun evaluate(
        volume: VolumeStats? = volume(50.0),
        recommendations: List<Recommendation> = emptyList(),
        lastScan: Long? = freshScan,
    ) = StorageHealthEvaluator.evaluate(volume, recommendations, lastScan, NOW)

    @Test
    fun `healthy device`() {
        val health = evaluate()
        assertEquals(100, health.score)
        assertEquals(HealthLevel.EXCELLENT, health.level)
        assertEquals(emptyList(), health.signals)
    }

    @Test
    fun `free space penalties`() {
        assertEquals(45, evaluate(volume(4.9)).score)
        assertEquals(65, evaluate(volume(5.0)).score)
        assertEquals(65, evaluate(volume(9.9)).score)
        assertEquals(85, evaluate(volume(10.0)).score)
        assertEquals(85, evaluate(volume(19.9)).score)
        assertEquals(100, evaluate(volume(20.0)).score)
    }

    @Test
    fun `low free space signal below 15 percent`() {
        val low = evaluate(volume(12.0))
        assertEquals(listOf(HealthSignal(HealthSignalType.LOW_FREE_SPACE, bytes = 12_000_000_000L)), low.signals)
        assertEquals(emptyList(), evaluate(volume(15.0)).signals)
    }

    @Test
    fun `recoverable space penalties use high confidence bytes only`() {
        assertEquals(85, evaluate(recommendations = listOf(rec(RecommendationType.DUPLICATES, 5_000_000_001))).score)
        assertEquals(92, evaluate(recommendations = listOf(rec(RecommendationType.DUPLICATES, 5_000_000_000))).score)
        assertEquals(92, evaluate(recommendations = listOf(rec(RecommendationType.DUPLICATES, 2_000_000_001))).score)
        assertEquals(100, evaluate(recommendations = listOf(rec(RecommendationType.DUPLICATES, 2_000_000_000))).score)
        val review = rec(RecommendationType.SIMILAR_PHOTOS, 50_000_000_000, confidence = Confidence.REVIEW)
        assertEquals(100, evaluate(recommendations = listOf(review)).score)
    }

    @Test
    fun `scan freshness`() {
        val stale = evaluate(lastScan = NOW - 8 * DAY)
        assertEquals(95, stale.score)
        assertEquals(listOf(HealthSignal(HealthSignalType.STALE_SCAN)), stale.signals)

        assertEquals(100, evaluate(lastScan = NOW - 7 * DAY).score)

        val never = evaluate(lastScan = null)
        assertEquals(100, never.score)
        assertEquals(listOf(HealthSignal(HealthSignalType.NO_SCAN_YET)), never.signals)
    }

    @Test
    fun `level thresholds`() {
        assertEquals(HealthLevel.EXCELLENT, evaluate(volume(15.0)).level) // 85
        assertEquals(HealthLevel.GOOD, evaluate(volume(15.0), lastScan = NOW - 8 * DAY).level) // 80
        assertEquals(HealthLevel.GOOD, evaluate(volume(7.0)).level) // 65
        assertEquals(HealthLevel.FAIR, evaluate(volume(7.0), lastScan = NOW - 8 * DAY).level) // 60
        assertEquals(HealthLevel.FAIR, evaluate(volume(3.0)).level) // 45
        assertEquals(HealthLevel.FAIR, evaluate(volume(3.0), lastScan = NOW - 8 * DAY).level) // 40
        val critical = evaluate(
            volume(3.0),
            recommendations = listOf(rec(RecommendationType.DUPLICATES, 6_000_000_000)),
            lastScan = NOW - 8 * DAY,
        )
        assertEquals(25, critical.score)
        assertEquals(HealthLevel.CRITICAL, critical.level)
    }

    @Test
    fun `signals summarise recommendations, low space first then by bytes`() {
        val recommendations = listOf(
            rec(RecommendationType.DUPLICATES, 300, count = 3),
            rec(RecommendationType.OLD_SCREENSHOTS, 500, count = 5),
            rec(RecommendationType.MESSAGING_STATUSES, 100, count = 1),
            rec(RecommendationType.MESSAGING_SENT, 150, count = 2, confidence = Confidence.REVIEW),
            rec(RecommendationType.LARGE_OLD_VIDEOS, 10_000, count = 1, confidence = Confidence.REVIEW),
            rec(RecommendationType.INSTALLER_FILES, 99_999, count = 9, confidence = Confidence.REVIEW),
        )
        val health = evaluate(volume(1.0), recommendations, lastScan = NOW - 30 * DAY)
        assertEquals(
            listOf(
                HealthSignal(HealthSignalType.LOW_FREE_SPACE, bytes = 1_000_000_000L),
                HealthSignal(HealthSignalType.LARGE_VIDEOS, bytes = 10_000, count = 1),
                HealthSignal(HealthSignalType.OLD_SCREENSHOTS, bytes = 500, count = 5),
                HealthSignal(HealthSignalType.DUPLICATES, bytes = 300, count = 3),
                HealthSignal(HealthSignalType.MESSAGING_JUNK, bytes = 250, count = 3),
                HealthSignal(HealthSignalType.STALE_SCAN),
            ),
            health.signals,
        )
    }

    @Test
    fun `without volume stats the score comes from recommendations`() {
        assertEquals(100, evaluate(volume = null).score)
        val health = evaluate(volume = null, recommendations = listOf(rec(RecommendationType.DUPLICATES, 6_000_000_000)))
        assertEquals(85, health.score)
        assertEquals(listOf(HealthSignal(HealthSignalType.DUPLICATES, bytes = 6_000_000_000, count = 1)), health.signals)
        assertEquals(100, evaluate(volume = VolumeStats(0, 0)).score)
    }

    @Test
    fun `free bytes above the total are clamped`() {
        assertEquals(100, evaluate(volume = VolumeStats(totalBytes = 100, freeBytes = 500)).score)
        assertEquals(45, evaluate(volume = VolumeStats(totalBytes = 100, freeBytes = -5)).score)
    }
}
