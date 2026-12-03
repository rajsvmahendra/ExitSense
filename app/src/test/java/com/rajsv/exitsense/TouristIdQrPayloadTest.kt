package com.rajsv.exitsense

import com.rajsv.exitsense.data.model.tourist.DigitalTouristId
import com.rajsv.exitsense.data.model.tourist.EmergencyContact
import com.rajsv.exitsense.data.model.tourist.TouristIdQrPayload
import com.rajsv.exitsense.data.model.tourist.TouristIdQrPayloadBuilder
import com.rajsv.exitsense.data.model.tourist.TouristIdStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class TouristIdQrPayloadTest {

    private val sampleContact = EmergencyContact(
        name = "Sarah Connor",
        relationship = "Guardian",
        phoneNumber = "+1-555-0199"
    )

    private val sampleTouristId = DigitalTouristId(
        id = "internal-db-uuid-8888",
        publicId = "EXT-2026-K92A1",
        fullName = "Alex Morgan",
        nationality = "Australia",
        emergencyContact = sampleContact,
        issuedAtEpochMs = 1790856000000L,
        expiresAtEpochMs = 1793448000000L,
        status = TouristIdStatus.ACTIVE,
        schemaVersion = 1
    )

    // =========================================================================
    // 1. DIGITAL TOURIST ID CONVERTS TO QR PAYLOAD CORRECTLY
    // =========================================================================
    @Test
    fun testConversionFromDigitalTouristId() {
        val payload = TouristIdQrPayloadBuilder.fromTouristId(sampleTouristId)
        assertNotNull(payload)
        assertTrue(payload.isValid)
    }

    // =========================================================================
    // 2. PUBLIC ID IS PRESERVED
    // =========================================================================
    @Test
    fun testPublicIdPreserved() {
        val payload = TouristIdQrPayloadBuilder.fromTouristId(sampleTouristId)
        assertEquals("EXT-2026-K92A1", payload.publicId)
    }

    // =========================================================================
    // 3. DISPLAY NAME IS PRESERVED
    // =========================================================================
    @Test
    fun testDisplayNamePreserved() {
        val payload = TouristIdQrPayloadBuilder.fromTouristId(sampleTouristId)
        assertEquals("Alex Morgan", payload.displayName)
    }

    // =========================================================================
    // 4. STATUS IS PRESERVED
    // =========================================================================
    @Test
    fun testStatusPreserved() {
        val payload = TouristIdQrPayloadBuilder.fromTouristId(sampleTouristId)
        assertEquals("ACTIVE", payload.status)
    }

    // =========================================================================
    // 5. ISSUED TIMESTAMP IS PRESERVED
    // =========================================================================
    @Test
    fun testIssuedTimestampPreserved() {
        val payload = TouristIdQrPayloadBuilder.fromTouristId(sampleTouristId)
        assertEquals(1790856000000L, payload.issuedAtEpochMs)
    }

    // =========================================================================
    // 6. EXPIRY IS PRESERVED
    // =========================================================================
    @Test
    fun testExpiryPreserved() {
        val payload = TouristIdQrPayloadBuilder.fromTouristId(sampleTouristId)
        assertEquals(1793448000000L, payload.expiresAtEpochMs)
    }

    // =========================================================================
    // 7. PRIVACY TEST: INTERNAL ID IS NOT PRESENT IN ENCODED QR
    // =========================================================================
    @Test
    fun testInternalIdNotPresentInPayloadOrJson() {
        val payload = TouristIdQrPayloadBuilder.fromTouristId(sampleTouristId)
        val json = TouristIdQrPayloadBuilder.encode(payload)

        assertFalse(json.contains("internal-db-uuid-8888"))
        assertFalse(json.contains(sampleTouristId.id))
    }

    // =========================================================================
    // 8. PRIVACY TEST: NATIONALITY IS NOT PRESENT IN ENCODED QR
    // =========================================================================
    @Test
    fun testNationalityNotPresentInPayloadOrJson() {
        val payload = TouristIdQrPayloadBuilder.fromTouristId(sampleTouristId)
        val json = TouristIdQrPayloadBuilder.encode(payload)

        assertFalse(json.contains("Australia"))
        assertFalse(json.contains("nationality"))
    }

    // =========================================================================
    // 9. PRIVACY TEST: EMERGENCY CONTACT NAME IS NOT PRESENT IN ENCODED QR
    // =========================================================================
    @Test
    fun testEmergencyContactNameNotPresentInPayloadOrJson() {
        val payload = TouristIdQrPayloadBuilder.fromTouristId(sampleTouristId)
        val json = TouristIdQrPayloadBuilder.encode(payload)

        assertFalse(json.contains("Sarah Connor"))
        assertFalse(json.contains("emergencyContact"))
    }

    // =========================================================================
    // 10. PRIVACY TEST: EMERGENCY CONTACT PHONE IS NOT PRESENT IN ENCODED QR
    // =========================================================================
    @Test
    fun testEmergencyContactPhoneNotPresentInPayloadOrJson() {
        val payload = TouristIdQrPayloadBuilder.fromTouristId(sampleTouristId)
        val json = TouristIdQrPayloadBuilder.encode(payload)

        assertFalse(json.contains("+1-555-0199"))
        assertFalse(json.contains("phoneNumber"))
    }

    // =========================================================================
    // 11. PRIVACY TEST: FIREBASE IDENTIFIERS CANNOT APPEAR
    // =========================================================================
    @Test
    fun testFirebaseIdentifiersCannotAppear() {
        val payload = TouristIdQrPayloadBuilder.fromTouristId(sampleTouristId)
        val json = TouristIdQrPayloadBuilder.encode(payload)

        assertFalse(json.contains("firebase"))
        assertFalse(json.contains("uid"))
        assertFalse(json.contains("auth"))
        assertFalse(json.contains("token"))
    }

    // =========================================================================
    // 12. PRIVACY TEST: GPS / LOCATION DATA CANNOT APPEAR
    // =========================================================================
    @Test
    fun testGpsDataCannotAppear() {
        val payload = TouristIdQrPayloadBuilder.fromTouristId(sampleTouristId)
        val json = TouristIdQrPayloadBuilder.encode(payload)

        assertFalse(json.contains("latitude"))
        assertFalse(json.contains("longitude"))
        assertFalse(json.contains("coordinates"))
        assertFalse(json.contains("geofence"))
    }

    // =========================================================================
    // 13. PRIVACY TEST: AI / REMINDER DATA CANNOT APPEAR
    // =========================================================================
    @Test
    fun testAiAndReminderDataCannotAppear() {
        val payload = TouristIdQrPayloadBuilder.fromTouristId(sampleTouristId)
        val json = TouristIdQrPayloadBuilder.encode(payload)

        assertFalse(json.contains("reminder"))
        assertFalse(json.contains("assistant"))
        assertFalse(json.contains("conversation"))
        assertFalse(json.contains("prompt"))
    }

    // =========================================================================
    // 14. ENCODE / DECODE ROUND TRIP SUCCEEDS
    // =========================================================================
    @Test
    fun testEncodeDecodeRoundTrip() {
        val payload = TouristIdQrPayloadBuilder.fromTouristId(sampleTouristId)
        val json = TouristIdQrPayloadBuilder.encode(payload)
        val decoded = TouristIdQrPayloadBuilder.decode(json)

        assertNotNull(decoded)
        assertEquals(payload.version, decoded?.version)
        assertEquals(payload.publicId, decoded?.publicId)
        assertEquals(payload.displayName, decoded?.displayName)
        assertEquals(payload.status, decoded?.status)
        assertEquals(payload.issuedAtEpochMs, decoded?.issuedAtEpochMs)
        assertEquals(payload.expiresAtEpochMs, decoded?.expiresAtEpochMs)
        assertEquals(payload.integrity, decoded?.integrity)
    }

    // =========================================================================
    // 15. MALFORMED JSON RETURNS NULL WITHOUT CRASHING
    // =========================================================================
    @Test
    fun testMalformedJsonReturnsNull() {
        assertNull(TouristIdQrPayloadBuilder.decode(""))
        assertNull(TouristIdQrPayloadBuilder.decode("   "))
        assertNull(TouristIdQrPayloadBuilder.decode("{ invalid_json ]"))
        assertNull(TouristIdQrPayloadBuilder.decode("[]"))
        assertNull(TouristIdQrPayloadBuilder.decode("""{"random_key": "random_value"}"""))
    }

    // =========================================================================
    // 16. UNSUPPORTED VERSION IS REJECTED
    // =========================================================================
    @Test
    fun testUnsupportedVersionIsRejected() {
        val futureVersionJson = """
            {
              "v": 2,
              "pid": "EXT-2026-K92A1",
              "name": "Alex Morgan",
              "status": "ACTIVE",
              "iat": 1790856000000
            }
        """.trimIndent()
        assertNull(TouristIdQrPayloadBuilder.decode(futureVersionJson))

        val zeroVersionJson = """
            {
              "v": 0,
              "pid": "EXT-2026-K92A1",
              "name": "Alex Morgan",
              "status": "ACTIVE",
              "iat": 1790856000000
            }
        """.trimIndent()
        assertNull(TouristIdQrPayloadBuilder.decode(zeroVersionJson))
    }

    // =========================================================================
    // 17. INVALID TIMESTAMPS ARE REJECTED
    // =========================================================================
    @Test
    fun testInvalidTimestampsAreRejected() {
        val zeroIssued = TouristIdQrPayload(
            version = 1,
            publicId = "EXT-2026-12345",
            displayName = "Valid Name",
            status = "ACTIVE",
            issuedAtEpochMs = 0L
        )
        assertFalse(zeroIssued.isValid)

        val expiryBeforeIssued = TouristIdQrPayload(
            version = 1,
            publicId = "EXT-2026-12345",
            displayName = "Valid Name",
            status = "ACTIVE",
            issuedAtEpochMs = 2000L,
            expiresAtEpochMs = 1999L
        )
        assertFalse(expiryBeforeIssued.isValid)
    }

    // =========================================================================
    // 18. BLANK PUBLIC ID IS REJECTED
    // =========================================================================
    @Test
    fun testBlankPublicIdIsRejected() {
        val blankPublicId = TouristIdQrPayload(
            version = 1,
            publicId = "   ",
            displayName = "Valid Name",
            status = "ACTIVE",
            issuedAtEpochMs = 1000L
        )
        assertFalse(blankPublicId.isValid)

        val json = TouristIdQrPayloadBuilder.encode(blankPublicId)
        assertNull(TouristIdQrPayloadBuilder.decode(json))
    }

    // =========================================================================
    // 19. BLANK DISPLAY NAME IS REJECTED
    // =========================================================================
    @Test
    fun testBlankDisplayNameIsRejected() {
        val blankName = TouristIdQrPayload(
            version = 1,
            publicId = "EXT-2026-12345",
            displayName = "   ",
            status = "ACTIVE",
            issuedAtEpochMs = 1000L
        )
        assertFalse(blankName.isValid)

        val json = TouristIdQrPayloadBuilder.encode(blankName)
        assertNull(TouristIdQrPayloadBuilder.decode(json))
    }

    // =========================================================================
    // 20. SAME INPUT PRODUCES DETERMINISTIC PAYLOAD & JSON
    // =========================================================================
    @Test
    fun testDeterministicPayloadEncoding() {
        val payloadA = TouristIdQrPayloadBuilder.fromTouristId(sampleTouristId)
        val payloadB = TouristIdQrPayloadBuilder.fromTouristId(sampleTouristId)

        assertEquals(payloadA, payloadB)

        val jsonA = TouristIdQrPayloadBuilder.encode(payloadA)
        val jsonB = TouristIdQrPayloadBuilder.encode(payloadB)

        assertEquals(jsonA, jsonB)
    }
}
