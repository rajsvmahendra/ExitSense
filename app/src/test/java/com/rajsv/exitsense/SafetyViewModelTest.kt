package com.rajsv.exitsense

import com.rajsv.exitsense.data.model.safety.RiskLevel
import com.rajsv.exitsense.data.model.safety.SafetyZone
import com.rajsv.exitsense.data.model.safety.ZoneType
import com.rajsv.exitsense.ui.screens.safety.SafetyViewModel
import com.rajsv.exitsense.ui.screens.safety.toDisplayName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for [SafetyViewModel] and [SafetyUiState] integration.
 */
class SafetyViewModelTest {

    private lateinit var viewModel: SafetyViewModel

    @Before
    fun setUp() {
        viewModel = SafetyViewModel()
    }

    private fun createSampleZone(
        id: String = "zone-1",
        name: String = "Test Area",
        riskLevel: RiskLevel = RiskLevel.SAFE,
        zoneType: ZoneType = ZoneType.SAFE_ZONE,
        advisoryNotes: String = "",
        isActive: Boolean = true
    ) = SafetyZone(
        id = id,
        name = name,
        latitude = 12.9716,
        longitude = 77.5946,
        radiusInMeters = 200,
        riskLevel = riskLevel,
        zoneType = zoneType,
        advisoryNotes = advisoryNotes,
        isActive = isActive
    )

    @Test
    fun testNoSafetyZoneProducesNoFakeScore() {
        viewModel.setZones(emptyList())
        val state = viewModel.uiState.value

        assertNull(state.selectedZone)
        assertTrue(state.allZones.isEmpty())
        assertNull(state.scoreResult?.score)
        assertEquals("--", state.formattedScore)
        assertNotEquals("0", state.formattedScore)
        assertFalse(state.hasSufficientData)
        assertFalse(state.hasActiveZone)
        assertEquals("Safety information is not available for this area.", state.scoreResult?.advisory)
    }

    @Test
    fun testActiveSafetyZoneScoreDisplayed() {
        val zone = createSampleZone(riskLevel = RiskLevel.SAFE)
        viewModel.setZones(listOf(zone))
        val state = viewModel.uiState.value

        assertEquals(100, state.scoreResult?.score)
        assertEquals("100", state.formattedScore)
        assertEquals(RiskLevel.SAFE, state.scoreResult?.riskLevel)
        assertEquals("Test Area", state.scoreResult?.zoneName)
        assertTrue(state.hasSufficientData)
        assertTrue(state.hasActiveZone)
    }

    @Test
    fun testInactiveSafetyZoneTreatedAsUnavailable() {
        val zone = createSampleZone(riskLevel = RiskLevel.HIGH, isActive = false)
        viewModel.setZones(listOf(zone))
        val state = viewModel.uiState.value

        assertNull(state.selectedZone)
        assertNull(state.scoreResult?.score)
        assertEquals("--", state.formattedScore)
        assertFalse(state.hasSufficientData)
        assertFalse(state.hasActiveZone)
    }

    @Test
    fun testSafeRiskLevelDisplayedCorrectly() {
        val zone = createSampleZone(riskLevel = RiskLevel.SAFE, name = "Harbor Walk")
        viewModel.setZones(listOf(zone))
        val state = viewModel.uiState.value

        assertEquals(100, state.scoreResult?.score)
        assertEquals(RiskLevel.SAFE, state.scoreResult?.riskLevel)
        assertEquals("Harbor Walk", state.scoreResult?.zoneName)
        assertEquals("Safety information indicates a normal area. No active advisories.", state.scoreResult?.advisory)
    }

    @Test
    fun testLowRiskLevelDisplayedCorrectly() {
        val zone = createSampleZone(riskLevel = RiskLevel.LOW, name = "Old Bazaar", zoneType = ZoneType.CAUTION_ZONE)
        viewModel.setZones(listOf(zone))
        val state = viewModel.uiState.value

        assertEquals(80, state.scoreResult?.score)
        assertEquals(RiskLevel.LOW, state.scoreResult?.riskLevel)
        assertEquals(ZoneType.CAUTION_ZONE, state.scoreResult?.zoneType)
        assertEquals("Old Bazaar", state.scoreResult?.zoneName)
        assertEquals("Safety information is available for Old Bazaar. Normal tourist awareness is advised.", state.scoreResult?.advisory)
    }

    @Test
    fun testMediumRiskLevelDisplayedCorrectly() {
        val zone = createSampleZone(riskLevel = RiskLevel.MEDIUM, name = "Night Market")
        viewModel.setZones(listOf(zone))
        val state = viewModel.uiState.value

        assertEquals(60, state.scoreResult?.score)
        assertEquals(RiskLevel.MEDIUM, state.scoreResult?.riskLevel)
        assertEquals("Night Market", state.scoreResult?.zoneName)
        assertEquals("Safety advisory active for Night Market. Stay aware of your surroundings.", state.scoreResult?.advisory)
    }

    @Test
    fun testHighRiskLevelDisplayedCorrectly() {
        val zone = createSampleZone(riskLevel = RiskLevel.HIGH, name = "Industrial Zone", zoneType = ZoneType.HIGH_RISK_ZONE)
        viewModel.setZones(listOf(zone))
        val state = viewModel.uiState.value

        assertEquals(40, state.scoreResult?.score)
        assertEquals(RiskLevel.HIGH, state.scoreResult?.riskLevel)
        assertEquals(ZoneType.HIGH_RISK_ZONE, state.scoreResult?.zoneType)
        assertEquals("Industrial Zone", state.scoreResult?.zoneName)
        assertEquals("Exercise increased caution according to the configured local safety zone (Industrial Zone).", state.scoreResult?.advisory)
    }

    @Test
    fun testCriticalRiskLevelDisplayedCorrectly() {
        val zone = createSampleZone(riskLevel = RiskLevel.CRITICAL, name = "Restricted Sector", zoneType = ZoneType.EMERGENCY_ZONE)
        viewModel.setZones(listOf(zone))
        val state = viewModel.uiState.value

        assertEquals(20, state.scoreResult?.score)
        assertEquals(RiskLevel.CRITICAL, state.scoreResult?.riskLevel)
        assertEquals(ZoneType.EMERGENCY_ZONE, state.scoreResult?.zoneType)
        assertEquals("Restricted Sector", state.scoreResult?.zoneName)
        assertEquals("Critical safety advisory active for Restricted Sector. Please follow local safety guidance.", state.scoreResult?.advisory)
    }

    @Test
    fun testCustomAdvisoryNotesPropagation() {
        val zone = createSampleZone(
            riskLevel = RiskLevel.MEDIUM,
            name = "Market Square",
            advisoryNotes = "Beware of crowded pedestrian pathways."
        )
        viewModel.setZones(listOf(zone))
        val state = viewModel.uiState.value

        assertEquals("Safety advisory active for Market Square: Beware of crowded pedestrian pathways.", state.scoreResult?.advisory)
    }

    @Test
    fun testSelectZoneByIdUpdatesState() {
        val zone1 = createSampleZone(id = "z-1", name = "Zone 1", riskLevel = RiskLevel.SAFE)
        val zone2 = createSampleZone(id = "z-2", name = "Zone 2", riskLevel = RiskLevel.HIGH)

        viewModel.setZones(listOf(zone1, zone2))
        assertEquals("z-1", viewModel.uiState.value.selectedZone?.id)
        assertEquals(100, viewModel.uiState.value.scoreResult?.score)

        viewModel.selectZoneById("z-2")
        assertEquals("z-2", viewModel.uiState.value.selectedZone?.id)
        assertEquals("Zone 2", viewModel.uiState.value.selectedZone?.name)
        assertEquals(40, viewModel.uiState.value.scoreResult?.score)
        assertEquals(RiskLevel.HIGH, viewModel.uiState.value.scoreResult?.riskLevel)
    }

    @Test
    fun testInsufficientDataStateDoesNotDisplayZeroOutOfHundred() {
        viewModel.setZones(emptyList())
        val state = viewModel.uiState.value

        assertNull(state.scoreResult?.score)
        assertEquals("--", state.formattedScore)
        assertFalse(state.hasSufficientData)
    }

    @Test
    fun testZoneTypeDisplayNames() {
        assertEquals("Safe Zone", ZoneType.SAFE_ZONE.toDisplayName())
        assertEquals("Caution Zone", ZoneType.CAUTION_ZONE.toDisplayName())
        assertEquals("High-Risk Zone", ZoneType.HIGH_RISK_ZONE.toDisplayName())
        assertEquals("Restricted Zone", ZoneType.RESTRICTED_ZONE.toDisplayName())
        assertEquals("Emergency Zone", ZoneType.EMERGENCY_ZONE.toDisplayName())
    }
}
