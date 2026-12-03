package com.rajsv.exitsense.data.model.safety

import java.util.UUID

/**
 * Represents a deterministic, structured safety event triggered by a geofence transition.
 */
data class SafetyEvent(
    val id: String = UUID.randomUUID().toString(),
    val zoneId: String,
    val zoneName: String,
    val transition: SafetyTransition,
    val riskLevel: RiskLevel,
    val zoneType: ZoneType,
    val description: String = "",
    val advisoryNotes: String = "",
    val timestamp: Long = System.currentTimeMillis()
)
