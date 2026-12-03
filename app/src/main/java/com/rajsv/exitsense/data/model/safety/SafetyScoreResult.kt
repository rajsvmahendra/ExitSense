package com.rajsv.exitsense.data.model.safety

/**
 * Result model representing the ExitSense local safety indicator and advisory.
 *
 * NOTE: This score is a deterministic, application-level local indicator based
 * exclusively on locally configured [SafetyZone] data. It does NOT represent an
 * official government safety rating, verified crime statistics, or real-world danger metrics.
 */
data class SafetyScoreResult(
    /**
     * Bounded local indicator score on a 0..100 scale derived from the active safety zone's
     * [RiskLevel], or null if insufficient local safety data is available.
     */
    val score: Int?,

    /**
     * The [RiskLevel] of the active safety zone, or null if no active zone is present.
     */
    val riskLevel: RiskLevel?,

    /**
     * The [ZoneType] classification of the active safety zone, or null if no active zone is present.
     */
    val zoneType: ZoneType?,

    /**
     * The unique identifier of the active safety zone, or null if not based on a safety zone.
     */
    val zoneId: String?,

    /**
     * The display name of the active safety zone, or null if not based on a safety zone.
     */
    val zoneName: String?,

    /**
     * Deterministic, neutral local safety advisory text.
     */
    val advisory: String,

    /**
     * Indicates whether this result is backed by a valid, active [SafetyZone].
     */
    val isBasedOnSafetyZone: Boolean,

    /**
     * Timestamp (in milliseconds) when this indicator result was evaluated.
     */
    val generatedAt: Long = System.currentTimeMillis()
) {
    /**
     * Returns true if there is sufficient active local safety zone data to compute an indicator.
     */
    val hasSufficientData: Boolean
        get() = isBasedOnSafetyZone && score != null
}
