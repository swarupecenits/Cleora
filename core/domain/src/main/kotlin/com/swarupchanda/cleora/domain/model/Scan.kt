package com.swarupchanda.cleora.domain.model

enum class ScanPhase { PREPARING, MEDIA, FILES, DUPLICATES, SIMILAR, SUMMARY }

data class ScanProgress(
    val phase: ScanPhase,
    val processed: Int,
    val total: Int,
    val startedAtMillis: Long,
) {
    /** Progress within the current phase, or null when the total is not known yet. */
    val phaseFraction: Float? get() = if (total > 0) (processed.toFloat() / total).coerceIn(0f, 1f) else null

    /** Rough overall progress across all phases. */
    val overallFraction: Float
        get() {
            var done = 0f
            for (p in ScanPhase.entries) {
                if (p == phase) break
                done += weightOf(p)
            }
            return (done + weightOf(phase) * (phaseFraction ?: 0f)).coerceIn(0f, 1f)
        }

    private fun weightOf(p: ScanPhase): Float = when (p) {
        ScanPhase.PREPARING -> 0.02f
        ScanPhase.MEDIA -> 0.18f
        ScanPhase.FILES -> 0.15f
        ScanPhase.DUPLICATES -> 0.30f
        ScanPhase.SIMILAR -> 0.30f
        ScanPhase.SUMMARY -> 0.05f
    }
}

data class ScanResult(
    val finishedAtMillis: Long,
    val durationMillis: Long,
    val mediaCount: Int,
    val fileCount: Int,
    val duplicateGroups: Int,
    val similarGroups: Int,
    val recoverableBytes: Long,
    val cancelled: Boolean,
)

sealed interface ScanState {
    data object Idle : ScanState
    data class Running(val progress: ScanProgress) : ScanState
    data class Finished(val result: ScanResult) : ScanState
    data class Failed(val message: String) : ScanState
}
