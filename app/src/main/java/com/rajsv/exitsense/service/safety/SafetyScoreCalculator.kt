package com.rajsv.exitsense.service.safety

import com.rajsv.exitsense.data.model.safety.RiskLevel
import com.rajsv.exitsense.data.model.safety.SafetyScoreResult
import com.rajsv.exitsense.data.model.safety.SafetyZone

/**
 * Pure, deterministic calculator for evaluating the ExitSense local safety indicator
 * and advisory text from configured [SafetyZone] data.
 *
 * NOTE: This is an application-level local indicator heuristic. It does NOT represent
 * official government safety ratings, verified crime statistics, or real-world danger metrics.
 */
object SafetyScoreCalculator {

    // Transparent, bounded heuristic score values (0..100)
    const val SCORE_SAFE = 100
    const val SCORE_LOW = 80
    const val SCORE_MEDIUM = 60
    const val SCORE_HIGH = 40
    const val SCORE_CRITICAL = 20

    const val INSUFFICIENT_DATA_ADVISORY = "Safety information is not available for this area."

    /**
     * Evaluates a [SafetyScoreResult] given an optional [SafetyZone].
     * If the zone is null or inactive, returns an indicator reflecting insufficient local safety data.
     */
    fun calculate(
        zone: SafetyZone?,
        timestamp: Long = System.currentTimeMillis()
    ): SafetyScoreResult {
        if (zone == null || !zone.isActive) {
            return SafetyScoreResult(
                score = null,
                riskLevel = null,
                zoneType = null,
                zoneId = zone?.id,
                zoneName = zone?.name,
                advisory = INSUFFICIENT_DATA_ADVISORY,
                isBasedOnSafetyZone = false,
                generatedAt = timestamp
            )
        }

        val score = calculateScore(zone.riskLevel)
        val advisory = generateAdvisory(zone)

        return SafetyScoreResult(
            score = score,
            riskLevel = zone.riskLevel,
            zoneType = zone.zoneType,
            zoneId = zone.id,
            zoneName = zone.name,
            advisory = advisory,
            isBasedOnSafetyZone = true,
            generatedAt = timestamp
        )
    }

    /**
     * Maps a [RiskLevel] to a bounded local safety indicator score.
     */
    fun calculateScore(riskLevel: RiskLevel): Int {
        return when (riskLevel) {
            RiskLevel.SAFE -> SCORE_SAFE
            RiskLevel.LOW -> SCORE_LOW
            RiskLevel.MEDIUM -> SCORE_MEDIUM
            RiskLevel.HIGH -> SCORE_HIGH
            RiskLevel.CRITICAL -> SCORE_CRITICAL
        }
    }

    /**
     * Generates deterministic, neutral advisory text strictly based on the supplied [SafetyZone].
     */
    fun generateAdvisory(zone: SafetyZone): String {
        val hasCustomAdvisory = zone.advisoryNotes.isNotBlank()
        val customAdvisory = if (hasCustomAdvisory) zone.advisoryNotes.trim() else ""

        return when (zone.riskLevel) {
            RiskLevel.SAFE -> {
                if (hasCustomAdvisory) {
                    "Safety information indicates a normal area: $customAdvisory"
                } else {
                    "Safety information indicates a normal area. No active advisories."
                }
            }
            RiskLevel.LOW -> {
                if (hasCustomAdvisory) {
                    "Safety information is available for ${zone.name}: $customAdvisory"
                } else {
                    "Safety information is available for ${zone.name}. Normal tourist awareness is advised."
                }
            }
            RiskLevel.MEDIUM -> {
                if (hasCustomAdvisory) {
                    "Safety advisory active for ${zone.name}: $customAdvisory"
                } else {
                    "Safety advisory active for ${zone.name}. Stay aware of your surroundings."
                }
            }
            RiskLevel.HIGH -> {
                if (hasCustomAdvisory) {
                    "Exercise increased caution in ${zone.name}: $customAdvisory"
                } else {
                    "Exercise increased caution according to the configured local safety zone (${zone.name})."
                }
            }
            RiskLevel.CRITICAL -> {
                if (hasCustomAdvisory) {
                    "Critical safety advisory active for ${zone.name}: $customAdvisory"
                } else {
                    "Critical safety advisory active for ${zone.name}. Please follow local safety guidance."
                }
            }
        }
    }
}
