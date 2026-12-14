package com.pathsense.ai.ai

import com.pathsense.ai.data.model.DetectedHazard
import com.pathsense.ai.data.model.HazardDirection
import com.pathsense.ai.data.model.HazardSeverity

data class PrioritizedAlert(
    val hazard: DetectedHazard,
    val score: Float,
    val message: String,
    val interruptCurrent: Boolean,
    val triggerUrgentVibration: Boolean
)

class AlertPrioritizer(
    private val minGlobalGapMs: Long = 1_200L
) {
    private data class SpokenRecord(
        val timestampMs: Long,
        val severityRank: Int
    )

    private val lastSpokenByKey = mutableMapOf<String, SpokenRecord>()
    private var lastGlobalSpokenMs: Long = 0L

    fun score(hazard: DetectedHazard): Float {
        val severityWeight = hazard.severity.rank * 100f
        val classWeight = when (hazard.className) {
            "open_manhole" -> 60f
            "stairs" -> 55f
            "pothole" -> 50f
            "construction_barrier" -> 42f
            "broken_pavement" -> 38f
            "parked_motorcycle" -> 35f
            else -> 25f
        }
        val directionWeight = when (hazard.direction) {
            HazardDirection.CENTER -> 40f
            HazardDirection.LEFT, HazardDirection.RIGHT -> 15f
        }
        val proximityWeight = hazard.heightFraction.coerceIn(0f, 1f) * 45f
        val confidenceWeight = hazard.confidence.coerceIn(0f, 1f) * 10f
        return severityWeight + classWeight + directionWeight + proximityWeight + confidenceWeight
    }

    fun rank(hazards: List<DetectedHazard>): List<DetectedHazard> {
        return hazards.sortedByDescending { score(it) }
    }

    /**
     * Selects the highest-priority hazard that passes cooldown / preemption rules.
     */
    @Synchronized
    fun selectNextAlert(
        hazards: List<DetectedHazard>,
        nowMs: Long = System.currentTimeMillis(),
        baseCooldownMs: Long = 4_000L,
        useAdvisoryWording: Boolean = false
    ): PrioritizedAlert? {
        if (hazards.isEmpty()) return null
        val ranked = rank(hazards)

        for (candidate in ranked) {
            val key = "${candidate.className}:${candidate.direction.wireValue}"
            val previous = lastSpokenByKey[key]
            val isUrgent = candidate.severity.rank >= HazardSeverity.HIGH.rank
            val effectiveCooldown = if (isUrgent) baseCooldownMs else (baseCooldownMs * 1.6f).toLong()
            val escalated = previous != null && candidate.severity.rank > previous.severityRank

            val keyReady = previous == null || escalated || (nowMs - previous.timestampMs) >= effectiveCooldown
            if (!keyReady) continue

            val globalGapSatisfied = (nowMs - lastGlobalSpokenMs) >= minGlobalGapMs
            val allowPreempt = isUrgent && (previous == null || escalated || (nowMs - previous.timestampMs) >= effectiveCooldown)

            if (!globalGapSatisfied && !allowPreempt) continue

            lastSpokenByKey[key] = SpokenRecord(timestampMs = nowMs, severityRank = candidate.severity.rank)
            lastGlobalSpokenMs = nowMs

            val msg = if (useAdvisoryWording) {
                HazardSpeechFormatter.formatAdvisoryDetectionAlert(candidate)
            } else {
                HazardSpeechFormatter.formatDetectionAlert(candidate)
            }

            return PrioritizedAlert(
                hazard = candidate,
                score = score(candidate),
                message = msg,
                interruptCurrent = isUrgent,
                triggerUrgentVibration = isUrgent
            )
        }
        return null
    }

    @Synchronized
    fun reset() {
        lastSpokenByKey.clear()
        lastGlobalSpokenMs = 0L
    }
}
