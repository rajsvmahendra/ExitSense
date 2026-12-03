package com.rajsv.exitsense

import androidx.core.app.NotificationCompat
import com.rajsv.exitsense.data.model.safety.RiskLevel
import com.rajsv.exitsense.data.model.safety.SafetyEvent
import com.rajsv.exitsense.data.model.safety.SafetyTransition
import com.rajsv.exitsense.data.model.safety.SafetyZone
import com.rajsv.exitsense.data.model.safety.ZoneType
import com.rajsv.exitsense.service.GeofenceHelper
import com.rajsv.exitsense.service.safety.SafetyEventDebouncer
import com.rajsv.exitsense.service.safety.SafetyGeofenceEvaluator
import com.rajsv.exitsense.service.safety.SafetyGeofenceHelper
import com.rajsv.exitsense.service.safety.SafetyNotificationHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SafetyGeofenceTest {

    private val testSafeZone = SafetyZone(
        id = "zone_market",
        name = "Central Market Plaza",
        latitude = 28.6139,
        longitude = 77.2090,
        radiusInMeters = 200,
        riskLevel = RiskLevel.SAFE,
        zoneType = ZoneType.SAFE_ZONE,
        description = "Open market tourist hub"
    )

    private val testMediumZone = SafetyZone(
        id = "zone_station",
        name = "Transit Terminal",
        latitude = 28.6400,
        longitude = 77.2200,
        radiusInMeters = 150,
        riskLevel = RiskLevel.MEDIUM,
        zoneType = ZoneType.CAUTION_ZONE,
        description = "High congestion transit zone",
        advisoryNotes = "Watch your belongings."
    )

    private val testHighRiskZone = SafetyZone(
        id = "zone_isolated",
        name = "Deserted Warehouse Lane",
        latitude = 28.6600,
        longitude = 77.2400,
        radiusInMeters = 300,
        riskLevel = RiskLevel.HIGH,
        zoneType = ZoneType.HIGH_RISK_ZONE,
        description = "Unlit industrial corridor",
        advisoryNotes = "Avoid late night transit."
    )

    private val testCriticalZone = SafetyZone(
        id = "zone_restricted",
        name = "Perimeter Construction Trench",
        latitude = 28.6800,
        longitude = 77.2600,
        radiusInMeters = 100,
        riskLevel = RiskLevel.CRITICAL,
        zoneType = ZoneType.RESTRICTED_ZONE,
        description = "Active demolition hazard",
        advisoryNotes = "Immediate structural collapse hazard."
    )

    @Before
    fun setUp() {
        SafetyEventDebouncer.clear()
    }

    // =========================================================================
    // 1. SAFETY ZONE ENTER EVENT CREATION
    // =========================================================================
    @Test
    fun testSafetyZoneEnterEventCreation() {
        val event = SafetyGeofenceEvaluator.createEvent(
            zone = testMediumZone,
            transition = SafetyTransition.ENTER,
            timestamp = 1700000000L
        )

        assertEquals("zone_station", event.zoneId)
        assertEquals("Transit Terminal", event.zoneName)
        assertEquals(SafetyTransition.ENTER, event.transition)
        assertEquals(RiskLevel.MEDIUM, event.riskLevel)
        assertEquals(ZoneType.CAUTION_ZONE, event.zoneType)
        assertEquals(1700000000L, event.timestamp)
    }

    // =========================================================================
    // 2. SAFETY ZONE EXIT EVENT CREATION
    // =========================================================================
    @Test
    fun testSafetyZoneExitEventCreation() {
        val event = SafetyGeofenceEvaluator.createEvent(
            zone = testHighRiskZone,
            transition = SafetyTransition.EXIT,
            timestamp = 1700001000L
        )

        assertEquals("zone_isolated", event.zoneId)
        assertEquals(SafetyTransition.EXIT, event.transition)
        assertEquals(RiskLevel.HIGH, event.riskLevel)

        val alert = SafetyNotificationHelper.buildAlertContent(event)
        assertNotNull(alert)
        assertEquals("Area Update", alert?.title)
        assertEquals("You're leaving Deserted Warehouse Lane.", alert?.message)
        assertEquals(NotificationCompat.PRIORITY_DEFAULT, alert?.priority)
        assertFalse(alert?.isUrgent ?: true)
    }

    // =========================================================================
    // 3. CORRECT ZONE ID EXTRACTION & REQUEST ID FORMATTING
    // =========================================================================
    @Test
    fun testGeofenceRequestIdExtraction() {
        val rawZoneId = "abc-123-xyz"
        val requestId = SafetyGeofenceHelper.buildGeofenceRequestId(rawZoneId)

        assertEquals("safety_zone_abc-123-xyz", requestId)
        assertTrue(requestId.startsWith(SafetyGeofenceHelper.GEOFENCE_ID_PREFIX))

        val extracted = SafetyGeofenceHelper.extractZoneId(requestId)
        assertEquals("abc-123-xyz", extracted)
    }

    // =========================================================================
    // 4. CORRECT RISK LEVEL PROPAGATION
    // =========================================================================
    @Test
    fun testRiskLevelPropagation() {
        val safeEvent = SafetyGeofenceEvaluator.createEvent(testSafeZone, SafetyTransition.ENTER)
        val highEvent = SafetyGeofenceEvaluator.createEvent(testHighRiskZone, SafetyTransition.ENTER)
        val criticalEvent = SafetyGeofenceEvaluator.createEvent(testCriticalZone, SafetyTransition.ENTER)

        assertEquals(RiskLevel.SAFE, safeEvent.riskLevel)
        assertEquals(RiskLevel.HIGH, highEvent.riskLevel)
        assertEquals(RiskLevel.CRITICAL, criticalEvent.riskLevel)
    }

    // =========================================================================
    // 5. CORRECT ZONE TYPE PROPAGATION
    // =========================================================================
    @Test
    fun testZoneTypePropagation() {
        val safeEvent = SafetyGeofenceEvaluator.createEvent(testSafeZone, SafetyTransition.ENTER)
        val cautionEvent = SafetyGeofenceEvaluator.createEvent(testMediumZone, SafetyTransition.ENTER)
        val restrictedEvent = SafetyGeofenceEvaluator.createEvent(testCriticalZone, SafetyTransition.ENTER)

        assertEquals(ZoneType.SAFE_ZONE, safeEvent.zoneType)
        assertEquals(ZoneType.CAUTION_ZONE, cautionEvent.zoneType)
        assertEquals(ZoneType.RESTRICTED_ZONE, restrictedEvent.zoneType)
    }

    // =========================================================================
    // 6. UNKNOWN / MISSING ZONE ID HANDLED SAFELY
    // =========================================================================
    @Test
    fun testUnknownZoneHandling() {
        val blankIdDebounce = SafetyEventDebouncer.shouldProcess("", SafetyTransition.ENTER)
        assertFalse("Blank zone ID must not be processed", blankIdDebounce)

        val unknownTransitionDebounce = SafetyEventDebouncer.shouldProcess("zone_1", SafetyTransition.UNKNOWN)
        assertFalse("UNKNOWN transition must not be processed", unknownTransitionDebounce)
    }

    // =========================================================================
    // 7. DUPLICATE EVENT SUPPRESSION (DEBOUNCE)
    // =========================================================================
    @Test
    fun testDuplicateEventSuppression() {
        val zoneId = "zone_debounce_test"
        val t0 = 100_000L

        // First event at t0: should be allowed
        assertTrue(SafetyEventDebouncer.shouldProcess(zoneId, SafetyTransition.ENTER, t0))

        // Duplicate event 2 seconds later (within 10s debounce window): must be suppressed
        assertFalse(SafetyEventDebouncer.shouldProcess(zoneId, SafetyTransition.ENTER, t0 + 2000L))

        // Duplicate event 8 seconds later: must be suppressed
        assertFalse(SafetyEventDebouncer.shouldProcess(zoneId, SafetyTransition.ENTER, t0 + 8000L))

        // Different transition (EXIT) at t0 + 3s: should be allowed (different trigger key)
        assertTrue(SafetyEventDebouncer.shouldProcess(zoneId, SafetyTransition.EXIT, t0 + 3000L))

        // Event after debounce window (10.5 seconds later): should be allowed
        assertTrue(SafetyEventDebouncer.shouldProcess(zoneId, SafetyTransition.ENTER, t0 + 10_500L))
    }

    // =========================================================================
    // 8. SAFE ZONE PRODUCES NO URGENT NOTIFICATION
    // =========================================================================
    @Test
    fun testSafeZoneProducesNoUrgentNotification() {
        val event = SafetyGeofenceEvaluator.createEvent(testSafeZone, SafetyTransition.ENTER)
        val alert = SafetyNotificationHelper.buildAlertContent(event)

        assertNull("SAFE zone enter must not produce urgent notification", alert)
    }

    // =========================================================================
    // 9. MEDIUM ZONE PRODUCES WARNING CLASSIFICATION
    // =========================================================================
    @Test
    fun testMediumZoneProducesWarningClassification() {
        val event = SafetyGeofenceEvaluator.createEvent(testMediumZone, SafetyTransition.ENTER)
        val alert = SafetyNotificationHelper.buildAlertContent(event)

        assertNotNull(alert)
        assertEquals("Safety Advisory", alert?.title)
        assertTrue(alert?.message?.contains("Transit Terminal") == true)
        assertTrue(alert?.message?.contains("Watch your belongings.") == true)
        assertEquals(NotificationCompat.PRIORITY_HIGH, alert?.priority)
        assertTrue(alert?.isUrgent == true)
    }

    // =========================================================================
    // 10. HIGH ZONE PRODUCES HIGH-RISK CLASSIFICATION
    // =========================================================================
    @Test
    fun testHighZoneProducesHighRiskClassification() {
        val event = SafetyGeofenceEvaluator.createEvent(testHighRiskZone, SafetyTransition.ENTER)
        val alert = SafetyNotificationHelper.buildAlertContent(event)

        assertNotNull(alert)
        assertEquals("High-Risk Area", alert?.title)
        assertTrue(alert?.message?.contains("Deserted Warehouse Lane") == true)
        assertTrue(alert?.message?.contains("Avoid late night transit.") == true)
        assertEquals(NotificationCompat.PRIORITY_HIGH, alert?.priority)
        assertTrue(alert?.isUrgent == true)
    }

    // =========================================================================
    // 11. CRITICAL ZONE PRODUCES CRITICAL CLASSIFICATION
    // =========================================================================
    @Test
    fun testCriticalZoneProducesCriticalClassification() {
        val event = SafetyGeofenceEvaluator.createEvent(testCriticalZone, SafetyTransition.ENTER)
        val alert = SafetyNotificationHelper.buildAlertContent(event)

        assertNotNull(alert)
        assertEquals("Critical Safety Alert", alert?.title)
        assertTrue(alert?.message?.contains("Perimeter Construction Trench") == true)
        assertTrue(alert?.message?.contains("Immediate structural collapse hazard.") == true)
        assertEquals(NotificationCompat.PRIORITY_MAX, alert?.priority)
        assertTrue(alert?.isUrgent == true)
    }

    // =========================================================================
    // 12. EXISTING REMINDER GEOFENCE BEHAVIOR REMAINS UNAFFECTED
    // =========================================================================
    @Test
    fun testReminderGeofenceSeparation() {
        // Verify action string separation
        assertNotEquals(
            GeofenceHelper.ACTION_GEOFENCE_EVENT,
            SafetyGeofenceHelper.ACTION_SAFETY_GEOFENCE_EVENT
        )
        assertEquals("com.rajsv.exitsense.ACTION_GEOFENCE_EVENT", GeofenceHelper.ACTION_GEOFENCE_EVENT)
        assertEquals("com.rajsv.exitsense.ACTION_SAFETY_GEOFENCE_EVENT", SafetyGeofenceHelper.ACTION_SAFETY_GEOFENCE_EVENT)

        // Verify request ID format separation
        val reminderLocationId = "loc_1"
        val safetyZoneId = "loc_1"

        val safetyRequestId = SafetyGeofenceHelper.buildGeofenceRequestId(safetyZoneId)
        assertNotEquals(reminderLocationId, safetyRequestId)
        assertEquals("safety_zone_loc_1", safetyRequestId)
    }
}
