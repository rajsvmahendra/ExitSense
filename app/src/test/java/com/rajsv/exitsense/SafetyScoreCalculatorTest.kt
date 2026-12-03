package com.rajsv.exitsense

import com.rajsv.exitsense.data.model.safety.RiskLevel
import com.rajsv.exitsense.data.model.safety.SafetyZone
import com.rajsv.exitsense.data.model.safety.ZoneType
import com.rajsv.exitsense.service.safety.SafetyScoreCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [SafetyScoreCalculator] deterministic scoring and advisory engine.
 */
class SafetyScoreCalculatorTest {

    private fun createSampleZone(
        name: String = "Test Area",
        riskLevel: RiskLevel = RiskLevel.SAFE,
        zoneType: ZoneType = ZoneType.SAFE_ZONE,
        advisoryNotes: String = "",
        isActive: Boolean = true
    ) = SafetyZone(
        id = "zone-123",
        name = name,
        latitude = 12.9716,
        longitude = 77.5946,
        radiusInMeters = 250,
        riskLevel = riskLevel,
        zoneType = zoneType,
        advisoryNotes = advisoryNotes,
        isActive = isActive
    )

    @Test
    fun testSafeRiskLevelProducesBaselineScoreAndAdvisory() {
        val zone = createSampleZone(riskLevel = RiskLevel.SAFE)
        val result = SafetyScoreCalculator.calculate(zone)

        assertEquals(100, result.score)
        assertEquals(RiskLevel.SAFE, result.riskLevel)
        assertEquals(ZoneType.SAFE_ZONE, result.zoneType)
        assertEquals("zone-123", result.zoneId)
        assertEquals("Test Area", result.zoneName)
        assertTrue(result.isBasedOnSafetyZone)
        assertTrue(result.hasSufficientData)
        assertEquals("Safety information indicates a normal area. No active advisories.", result.advisory)
    }

    @Test
    fun testLowRiskLevelProducesScore80() {
        val zone = createSampleZone(riskLevel = RiskLevel.LOW, zoneType = ZoneType.CAUTION_ZONE)
        val result = SafetyScoreCalculator.calculate(zone)

        assertEquals(80, result.score)
        assertEquals(RiskLevel.LOW, result.riskLevel)
        assertEquals(ZoneType.CAUTION_ZONE, result.zoneType)
        assertTrue(result.isBasedOnSafetyZone)
        assertTrue(result.hasSufficientData)
        assertEquals("Safety information is available for Test Area. Normal tourist awareness is advised.", result.advisory)
    }

    @Test
    fun testMediumRiskLevelProducesScore60() {
        val zone = createSampleZone(riskLevel = RiskLevel.MEDIUM, zoneType = ZoneType.CAUTION_ZONE)
        val result = SafetyScoreCalculator.calculate(zone)

        assertEquals(60, result.score)
        assertEquals(RiskLevel.MEDIUM, result.riskLevel)
        assertEquals(ZoneType.CAUTION_ZONE, result.zoneType)
        assertTrue(result.isBasedOnSafetyZone)
        assertTrue(result.hasSufficientData)
        assertEquals("Safety advisory active for Test Area. Stay aware of your surroundings.", result.advisory)
    }

    @Test
    fun testHighRiskLevelProducesScore40() {
        val zone = createSampleZone(riskLevel = RiskLevel.HIGH, zoneType = ZoneType.HIGH_RISK_ZONE)
        val result = SafetyScoreCalculator.calculate(zone)

        assertEquals(40, result.score)
        assertEquals(RiskLevel.HIGH, result.riskLevel)
        assertEquals(ZoneType.HIGH_RISK_ZONE, result.zoneType)
        assertTrue(result.isBasedOnSafetyZone)
        assertTrue(result.hasSufficientData)
        assertEquals("Exercise increased caution according to the configured local safety zone (Test Area).", result.advisory)
    }

    @Test
    fun testCriticalRiskLevelProducesScore20() {
        val zone = createSampleZone(riskLevel = RiskLevel.CRITICAL, zoneType = ZoneType.EMERGENCY_ZONE)
        val result = SafetyScoreCalculator.calculate(zone)

        assertEquals(20, result.score)
        assertEquals(RiskLevel.CRITICAL, result.riskLevel)
        assertEquals(ZoneType.EMERGENCY_ZONE, result.zoneType)
        assertTrue(result.isBasedOnSafetyZone)
        assertTrue(result.hasSufficientData)
        assertEquals("Critical safety advisory active for Test Area. Please follow local safety guidance.", result.advisory)
    }

    @Test
    fun testInactiveSafetyZoneTreatedAsInsufficientData() {
        val zone = createSampleZone(riskLevel = RiskLevel.HIGH, isActive = false)
        val result = SafetyScoreCalculator.calculate(zone)

        assertNull(result.score)
        assertNull(result.riskLevel)
        assertNull(result.zoneType)
        assertFalse(result.isBasedOnSafetyZone)
        assertFalse(result.hasSufficientData)
        assertEquals("Safety information is not available for this area.", result.advisory)
    }

    @Test
    fun testNullSafetyZoneProducesInsufficientDataState() {
        val result = SafetyScoreCalculator.calculate(null)

        assertNull(result.score)
        assertNull(result.riskLevel)
        assertNull(result.zoneType)
        assertNull(result.zoneId)
        assertNull(result.zoneName)
        assertFalse(result.isBasedOnSafetyZone)
        assertFalse(result.hasSufficientData)
        assertEquals("Safety information is not available for this area.", result.advisory)
    }

    @Test
    fun testZoneIdAndNamePropagation() {
        val zone = SafetyZone(
            id = "custom-id-999",
            name = "Historic Quarter",
            latitude = 13.0827,
            longitude = 80.2707,
            radiusInMeters = 500,
            riskLevel = RiskLevel.LOW,
            zoneType = ZoneType.SAFE_ZONE
        )
        val result = SafetyScoreCalculator.calculate(zone)

        assertEquals("custom-id-999", result.zoneId)
        assertEquals("Historic Quarter", result.zoneName)
    }

    @Test
    fun testCustomAdvisoryNotesIncludedWhenPresent() {
        val zone = createSampleZone(
            name = "Market Lane",
            riskLevel = RiskLevel.MEDIUM,
            advisoryNotes = "Keep personal belongings secure in crowded walkways."
        )
        val result = SafetyScoreCalculator.calculate(zone)

        assertEquals(
            "Safety advisory active for Market Lane: Keep personal belongings secure in crowded walkways.",
            result.advisory
        )
    }

    @Test
    fun testAdvisoryGenerationIsDeterministicAndIdempotent() {
        val zone = createSampleZone(name = "Central Park", riskLevel = RiskLevel.LOW)

        val result1 = SafetyScoreCalculator.calculate(zone, timestamp = 1000L)
        val result2 = SafetyScoreCalculator.calculate(zone, timestamp = 1000L)

        assertEquals(result1, result2)
        assertEquals(result1.score, result2.score)
        assertEquals(result1.advisory, result2.advisory)
    }

    @Test
    fun testZoneTypesHandling() {
        for (zoneType in ZoneType.values()) {
            val zone = createSampleZone(zoneType = zoneType, riskLevel = RiskLevel.SAFE)
            val result = SafetyScoreCalculator.calculate(zone)
            assertEquals(zoneType, result.zoneType)
            assertEquals(100, result.score)
        }
    }

    @Test
    fun testCalculateScoreDirectMapping() {
        assertEquals(100, SafetyScoreCalculator.calculateScore(RiskLevel.SAFE))
        assertEquals(80, SafetyScoreCalculator.calculateScore(RiskLevel.LOW))
        assertEquals(60, SafetyScoreCalculator.calculateScore(RiskLevel.MEDIUM))
        assertEquals(40, SafetyScoreCalculator.calculateScore(RiskLevel.HIGH))
        assertEquals(20, SafetyScoreCalculator.calculateScore(RiskLevel.CRITICAL))
    }
}
