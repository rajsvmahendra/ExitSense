package com.rajsv.exitsense.data.model.safety

import java.util.UUID

/**
 * Represents a geographical safety area for tourist monitoring, risk assessment, and incident response.
 * Maintained completely independent of the checklist reminder locations.
 */
data class SafetyZone(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val radiusInMeters: Int = 200,
    val riskLevel: RiskLevel = RiskLevel.SAFE,
    val zoneType: ZoneType = ZoneType.SAFE_ZONE,
    val description: String = "",
    val advisoryNotes: String = "",
    val isActive: Boolean = true,
    val source: String = "",
    val updatedAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val MIN_RADIUS_METERS = 30
        const val MAX_RADIUS_METERS = 50_000

        /**
         * Validates safety zone constraints:
         * - Name must not be blank
         * - Latitude in -90.0..90.0
         * - Longitude in -180.0..180.0
         * - Radius must be at least [MIN_RADIUS_METERS]
         */
        fun validate(zone: SafetyZone): SafetyZoneValidationResult {
            if (zone.name.isBlank()) {
                return SafetyZoneValidationResult.Invalid("Zone name cannot be blank")
            }
            if (zone.latitude !in -90.0..90.0) {
                return SafetyZoneValidationResult.Invalid("Latitude must be between -90.0 and 90.0")
            }
            if (zone.longitude !in -180.0..180.0) {
                return SafetyZoneValidationResult.Invalid("Longitude must be between -180.0 and 180.0")
            }
            if (zone.radiusInMeters < MIN_RADIUS_METERS) {
                return SafetyZoneValidationResult.Invalid("Radius must be at least $MIN_RADIUS_METERS meters")
            }
            if (zone.radiusInMeters > MAX_RADIUS_METERS) {
                return SafetyZoneValidationResult.Invalid("Radius exceeds maximum allowed limit of $MAX_RADIUS_METERS meters")
            }
            return SafetyZoneValidationResult.Valid
        }
    }

    val isValid: Boolean
        get() = validate(this) is SafetyZoneValidationResult.Valid
}

sealed class SafetyZoneValidationResult {
    object Valid : SafetyZoneValidationResult()
    data class Invalid(val reason: String) : SafetyZoneValidationResult()
}
