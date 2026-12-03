package com.rajsv.exitsense

import com.rajsv.exitsense.data.model.tourist.DigitalTouristId
import com.rajsv.exitsense.data.model.tourist.EmergencyContact
import com.rajsv.exitsense.data.model.tourist.TouristIdQrPayloadBuilder
import com.rajsv.exitsense.data.model.tourist.TouristIdStatus
import com.rajsv.exitsense.data.repository.tourist.TouristIdRepository
import com.rajsv.exitsense.ui.screens.tourist.QrCodeGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TouristIdViewModelTest {

    @Test
    fun testTouristIdToQrGenerationPipeline() {
        val touristId = DigitalTouristId(
            id = "db-uuid-555",
            publicId = "EXT-2026-X89K2",
            fullName = "Taylor Swift",
            nationality = "USA",
            emergencyContact = EmergencyContact("Tree Paine", "Manager", "+1-555-0100"),
            issuedAtEpochMs = 1790000000000L,
            expiresAtEpochMs = 1799000000000L,
            status = TouristIdStatus.ACTIVE,
            schemaVersion = 1
        )

        val payload = TouristIdQrPayloadBuilder.fromTouristId(touristId)
        val encoded = TouristIdQrPayloadBuilder.encode(payload)

        // Verify payload content
        assertEquals("EXT-2026-X89K2", payload.publicId)
        assertEquals("Taylor Swift", payload.displayName)
        assertEquals("ACTIVE", payload.status)
        assertEquals(1790000000000L, payload.issuedAtEpochMs)
        assertEquals(1799000000000L, payload.expiresAtEpochMs)

        // Verify privacy boundaries in encoded QR payload
        assertFalse(encoded.contains("db-uuid-555"))
        assertFalse(encoded.contains("USA"))
        assertFalse(encoded.contains("Tree Paine"))
        assertFalse(encoded.contains("+1-555-0100"))
        assertFalse(encoded.contains("firebase"))
        assertFalse(encoded.contains("coordinates"))
    }

    @Test
    fun testQrCodeGeneratorFailSafeOnEmptyContent() {
        val bitmap = QrCodeGenerator.generateQrBitmap("")
        assertNull(bitmap)

        val invalidSizeBitmap = QrCodeGenerator.generateQrBitmap("Valid Content", size = 0)
        assertNull(invalidSizeBitmap)
    }

    @Test
    fun testDefaultIdFactoryForNewUsers() {
        val created = TouristIdRepository.createDefaultId("Morgan Freeman")
        assertTrue(created.isValid)
        assertEquals("Morgan Freeman", created.fullName)
        assertEquals(TouristIdStatus.ACTIVE, created.status)
        assertNull(created.emergencyContact)
        assertNull(created.expiresAtEpochMs)
        assertTrue(created.publicId.startsWith("EXT-"))
    }

    @Test
    fun testExpiredStatusFormatting() {
        val expiredId = DigitalTouristId(
            id = "uuid-expired",
            publicId = "EXT-2026-EXPD1",
            fullName = "Expired Traveler",
            issuedAtEpochMs = 1000000L,
            expiresAtEpochMs = 2000000L,
            status = TouristIdStatus.EXPIRED
        )
        assertTrue(expiredId.isValid)
        assertEquals(TouristIdStatus.EXPIRED, expiredId.status)
        assertEquals("Expired", expiredId.status.displayName)

        val qrPayload = TouristIdQrPayloadBuilder.fromTouristId(expiredId)
        assertEquals("EXPIRED", qrPayload.status)
    }
}
