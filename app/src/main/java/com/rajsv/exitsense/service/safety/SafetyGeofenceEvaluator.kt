package com.rajsv.exitsense.service.safety

import com.rajsv.exitsense.data.model.safety.SafetyEvent
import com.rajsv.exitsense.data.model.safety.SafetyTransition
import com.rajsv.exitsense.data.model.safety.SafetyZone

/**
 * Pure deterministic evaluator for safety geofence events.
 */
object SafetyGeofenceEvaluator {

    /**
     * Constructs a deterministic [SafetyEvent] from a [SafetyZone] entity and transition.
     */
    fun createEvent(
        zone: SafetyZone,
        transition: SafetyTransition,
        timestamp: Long = System.currentTimeMillis()
    ): SafetyEvent {
        return SafetyEvent(
            zoneId = zone.id,
            zoneName = zone.name,
            transition = transition,
            riskLevel = zone.riskLevel,
            zoneType = zone.zoneType,
            description = zone.description,
            advisoryNotes = zone.advisoryNotes,
            timestamp = timestamp
        )
    }
}
