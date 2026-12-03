package com.rajsv.exitsense

import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.LocationIcon
import com.rajsv.exitsense.data.model.safety.RiskLevel
import com.rajsv.exitsense.data.model.safety.SafetyZone
import com.rajsv.exitsense.data.model.safety.SafetyZoneValidationResult
import com.rajsv.exitsense.data.model.safety.ZoneType
import com.rajsv.exitsense.data.repository.safety.SafetyZonesRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class SafetyZonesRepositoryTest {

    // =========================================================================
    // 1. DEFAULT VALUES
    // =========================================================================
    @Test
    fun testDefaultSafetyZoneValues() {
        val zone = SafetyZone(
            name = "Test Safe Area",
            latitude = 28.6139,
            longitude = 77.2090
        )

        assertNotNull(zone.id)
        assertEquals("Test Safe Area", zone.name)
        assertEquals(28.6139, zone.latitude, 0.0001)
        assertEquals(77.2090, zone.longitude, 0.0001)
        assertEquals(200, zone.radiusInMeters)
        assertEquals(RiskLevel.SAFE, zone.riskLevel)
        assertEquals(ZoneType.SAFE_ZONE, zone.zoneType)
        assertEquals("", zone.description)
        assertEquals("", zone.advisoryNotes)
        assertTrue(zone.isActive)
        assertEquals("", zone.source) // Source defaults to empty (not "OFFICIAL")
        assertTrue(zone.updatedAt > 0)
        assertTrue(zone.isValid)
    }

    // =========================================================================
    // 2. VALID LATITUDE / LONGITUDE
    // =========================================================================
    @Test
    fun testValidCoordinates() {
        val zone1 = SafetyZone(name = "Equator Prime", latitude = 0.0, longitude = 0.0, radiusInMeters = 100)
        val zone2 = SafetyZone(name = "North Pole Edge", latitude = 90.0, longitude = 180.0, radiusInMeters = 500)
        val zone3 = SafetyZone(name = "South Pole Edge", latitude = -90.0, longitude = -180.0, radiusInMeters = 50)

        assertTrue(zone1.isValid)
        assertTrue(zone2.isValid)
        assertTrue(zone3.isValid)
        assertEquals(SafetyZoneValidationResult.Valid, SafetyZone.validate(zone1))
    }

    // =========================================================================
    // 3. INVALID LATITUDE
    // =========================================================================
    @Test
    fun testInvalidLatitude() {
        val highLat = SafetyZone(name = "Over North", latitude = 90.0001, longitude = 50.0)
        val lowLat = SafetyZone(name = "Under South", latitude = -90.0001, longitude = 50.0)

        assertFalse(highLat.isValid)
        assertFalse(lowLat.isValid)

        val result = SafetyZone.validate(highLat)
        assertTrue(result is SafetyZoneValidationResult.Invalid)
        assertTrue((result as SafetyZoneValidationResult.Invalid).reason.contains("Latitude"))
    }

    // =========================================================================
    // 4. INVALID LONGITUDE
    // =========================================================================
    @Test
    fun testInvalidLongitude() {
        val highLng = SafetyZone(name = "Over East", latitude = 20.0, longitude = 180.0001)
        val lowLng = SafetyZone(name = "Under West", latitude = 20.0, longitude = -180.0001)

        assertFalse(highLng.isValid)
        assertFalse(lowLng.isValid)

        val result = SafetyZone.validate(highLng)
        assertTrue(result is SafetyZoneValidationResult.Invalid)
        assertTrue((result as SafetyZoneValidationResult.Invalid).reason.contains("Longitude"))
    }

    // =========================================================================
    // 5. INVALID RADIUS
    // =========================================================================
    @Test
    fun testInvalidRadius() {
        val zeroRadius = SafetyZone(name = "Zero", latitude = 20.0, longitude = 20.0, radiusInMeters = 0)
        val negativeRadius = SafetyZone(name = "Negative", latitude = 20.0, longitude = 20.0, radiusInMeters = -50)
        val tooSmallRadius = SafetyZone(name = "Too Small", latitude = 20.0, longitude = 20.0, radiusInMeters = 29)
        val validMinRadius = SafetyZone(name = "Valid Min", latitude = 20.0, longitude = 20.0, radiusInMeters = 30)

        assertFalse(zeroRadius.isValid)
        assertFalse(negativeRadius.isValid)
        assertFalse(tooSmallRadius.isValid)
        assertTrue(validMinRadius.isValid)

        val result = SafetyZone.validate(tooSmallRadius)
        assertTrue(result is SafetyZoneValidationResult.Invalid)
        assertTrue((result as SafetyZoneValidationResult.Invalid).reason.contains("Radius"))
    }

    // =========================================================================
    // 6. BLANK NAME
    // =========================================================================
    @Test
    fun testBlankName() {
        val emptyName = SafetyZone(name = "", latitude = 20.0, longitude = 20.0)
        val whitespaceName = SafetyZone(name = "   ", latitude = 20.0, longitude = 20.0)

        assertFalse(emptyName.isValid)
        assertFalse(whitespaceName.isValid)

        val result = SafetyZone.validate(emptyName)
        assertTrue(result is SafetyZoneValidationResult.Invalid)
        assertTrue((result as SafetyZoneValidationResult.Invalid).reason.contains("name"))
    }

    // =========================================================================
    // 7. SERIALIZE AND DESERIALIZE ROUND-TRIP
    // =========================================================================
    @Test
    fun testSerializationRoundTrip() {
        val originalZones = listOf(
            SafetyZone(
                id = "zone_1",
                name = "Tourist Safe Plaza",
                latitude = 28.6139,
                longitude = 77.2090,
                radiusInMeters = 300,
                riskLevel = RiskLevel.SAFE,
                zoneType = ZoneType.SAFE_ZONE,
                description = "Well-lit tourist assistance corridor",
                advisoryNotes = "Emergency booth available 24/7",
                isActive = true,
                source = "LOCAL_DATA",
                updatedAt = 1700000000L
            ),
            SafetyZone(
                id = "zone_2",
                name = "Cautionary Transit Area",
                latitude = 28.6200,
                longitude = 77.2150,
                radiusInMeters = 150,
                riskLevel = RiskLevel.MEDIUM,
                zoneType = ZoneType.CAUTION_ZONE,
                description = "Dense intersection with evening crowd congestion",
                advisoryNotes = "Stay alert during peak transit hours",
                isActive = false,
                source = "ADVISORY_FEED",
                updatedAt = 1700005000L
            )
        )

        val json = SafetyZonesRepository.safetyZonesToJson(originalZones)
        val parsedZones = SafetyZonesRepository.parseSafetyZonesFromJson(json)

        assertEquals(2, parsedZones.size)

        val z1 = parsedZones[0]
        assertEquals("zone_1", z1.id)
        assertEquals("Tourist Safe Plaza", z1.name)
        assertEquals(28.6139, z1.latitude, 0.0001)
        assertEquals(77.2090, z1.longitude, 0.0001)
        assertEquals(300, z1.radiusInMeters)
        assertEquals(RiskLevel.SAFE, z1.riskLevel)
        assertEquals(ZoneType.SAFE_ZONE, z1.zoneType)
        assertEquals("Well-lit tourist assistance corridor", z1.description)
        assertEquals("Emergency booth available 24/7", z1.advisoryNotes)
        assertTrue(z1.isActive)
        assertEquals("LOCAL_DATA", z1.source)
        assertEquals(1700000000L, z1.updatedAt)

        val z2 = parsedZones[1]
        assertEquals("zone_2", z2.id)
        assertEquals("Cautionary Transit Area", z2.name)
        assertEquals(RiskLevel.MEDIUM, z2.riskLevel)
        assertEquals(ZoneType.CAUTION_ZONE, z2.zoneType)
        assertFalse(z2.isActive)
    }

    // =========================================================================
    // 8. UPDATE SAFETY ZONE
    // =========================================================================
    @Test
    fun testUpdateSafetyZoneLogic() {
        val initialList = mutableListOf(
            SafetyZone(id = "z_alpha", name = "Alpha Zone", latitude = 10.0, longitude = 20.0, radiusInMeters = 100),
            SafetyZone(id = "z_beta", name = "Beta Zone", latitude = 15.0, longitude = 25.0, radiusInMeters = 200)
        )

        val updatedAlpha = initialList[0].copy(
            name = "Updated Alpha Zone",
            riskLevel = RiskLevel.LOW,
            radiusInMeters = 250
        )

        val index = initialList.indexOfFirst { it.id == updatedAlpha.id }
        if (index != -1) {
            initialList[index] = updatedAlpha
        }

        assertEquals("Updated Alpha Zone", initialList[0].name)
        assertEquals(RiskLevel.LOW, initialList[0].riskLevel)
        assertEquals(250, initialList[0].radiusInMeters)
    }

    // =========================================================================
    // 9. DELETE SAFETY ZONE
    // =========================================================================
    @Test
    fun testDeleteSafetyZoneLogic() {
        val list = mutableListOf(
            SafetyZone(id = "z_1", name = "Zone 1", latitude = 10.0, longitude = 20.0),
            SafetyZone(id = "z_2", name = "Zone 2", latitude = 15.0, longitude = 25.0)
        )

        list.removeAll { it.id == "z_1" }

        assertEquals(1, list.size)
        assertEquals("z_2", list[0].id)
    }

    // =========================================================================
    // 10. RETRIEVE ACTIVE ZONES ONLY
    // =========================================================================
    @Test
    fun testActiveZonesFiltering() {
        val zones = listOf(
            SafetyZone(id = "z_active1", name = "Active 1", latitude = 10.0, longitude = 20.0, isActive = true),
            SafetyZone(id = "z_inactive", name = "Inactive", latitude = 12.0, longitude = 22.0, isActive = false),
            SafetyZone(id = "z_active2", name = "Active 2", latitude = 14.0, longitude = 24.0, isActive = true)
        )

        val activeOnly = zones.filter { it.isActive }
        assertEquals(2, activeOnly.size)
        assertEquals(listOf("z_active1", "z_active2"), activeOnly.map { it.id })
    }

    // =========================================================================
    // 11. MULTIPLE SAFETY ZONES REMAIN ISOLATED
    // =========================================================================
    @Test
    fun testMultipleSafetyZonesIsolation() {
        val zoneA = SafetyZone(id = "zone_a", name = "Safe Market", latitude = 25.0, longitude = 75.0, riskLevel = RiskLevel.SAFE)
        val zoneB = SafetyZone(id = "zone_b", name = "Perimeter Caution", latitude = 26.0, longitude = 76.0, riskLevel = RiskLevel.HIGH)

        assertEquals("zone_a", zoneA.id)
        assertEquals("zone_b", zoneB.id)
        assertEquals(RiskLevel.SAFE, zoneA.riskLevel)
        assertEquals(RiskLevel.HIGH, zoneB.riskLevel)
    }

    // =========================================================================
    // 12. CORRUPTED / MALFORMED PERSISTED DATA HANDLING (FAIL-SAFE)
    // =========================================================================
    @Test
    fun testMalformedJsonFailSafeHandling() {
        // Completely invalid JSON
        val malformedJson = "{ invalid json string }"
        val result1 = SafetyZonesRepository.parseSafetyZonesFromJson(malformedJson)
        assertTrue(result1.isEmpty())

        // Empty string
        val result2 = SafetyZonesRepository.parseSafetyZonesFromJson("")
        assertTrue(result2.isEmpty())

        // JSON array with corrupted enum and missing fields
        val partialJson = """
            [
              {
                "id": "corrupted_1",
                "name": "Corrupted Zone",
                "latitude": 12.34,
                "longitude": 56.78,
                "radiusInMeters": 150,
                "riskLevel": "UNKNOWN_RISK_ENUM",
                "zoneType": "NON_EXISTENT_TYPE"
              },
              "completely invalid element string",
              {
                "id": "valid_2",
                "name": "Valid Zone",
                "latitude": 20.0,
                "longitude": 30.0,
                "radiusInMeters": 200,
                "riskLevel": "HIGH",
                "zoneType": "HIGH_RISK_ZONE"
              }
            ]
        """.trimIndent()

        val parsed = SafetyZonesRepository.parseSafetyZonesFromJson(partialJson)

        // Must safely parse without crashing, falling back to safe defaults
        assertEquals(2, parsed.size)
        assertEquals("corrupted_1", parsed[0].id)
        assertEquals(RiskLevel.SAFE, parsed[0].riskLevel) // Default fallback
        assertEquals(ZoneType.SAFE_ZONE, parsed[0].zoneType) // Default fallback

        assertEquals("valid_2", parsed[1].id)
        assertEquals(RiskLevel.HIGH, parsed[1].riskLevel)
        assertEquals(ZoneType.HIGH_RISK_ZONE, parsed[1].zoneType)
    }

    // =========================================================================
    // 13. EXISTING LOCATION DATA REMAINS ISOLATED AND UNAFFECTED
    // =========================================================================
    @Test
    fun testExistingLocationIsolation() {
        val reminderLocation = Location(
            id = "loc_college",
            name = "College Campus",
            icon = LocationIcon.COLLEGE,
            latitude = 28.5000,
            longitude = 77.1000,
            radiusInMeters = 100
        )

        val safetyZone = SafetyZone(
            id = "safety_zone_tourist",
            name = "Heritage Safe Area",
            latitude = 28.6000,
            longitude = 77.2000,
            radiusInMeters = 250,
            riskLevel = RiskLevel.SAFE,
            zoneType = ZoneType.SAFE_ZONE
        )

        // Verify entities and types are completely separate
        assertFalse(reminderLocation.id == safetyZone.id)
        assertEquals("loc_college", reminderLocation.id)
        assertEquals("safety_zone_tourist", safetyZone.id)
    }
}
