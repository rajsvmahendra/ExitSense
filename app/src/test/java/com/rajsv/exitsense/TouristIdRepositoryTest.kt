package com.rajsv.exitsense

import com.rajsv.exitsense.data.model.tourist.DigitalTouristId
import com.rajsv.exitsense.data.model.tourist.EmergencyContact
import com.rajsv.exitsense.data.model.tourist.TouristIdStatus
import com.rajsv.exitsense.data.repository.tourist.TouristIdRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class TouristIdRepositoryTest {

    // =========================================================================
    // 1. SERIALIZATION & DESERIALIZATION ROUND TRIP (PRESERVES ALL FIELDS)
    // =========================================================================
    @Test
    fun testSerializationRoundTripPreservesAllFields() {
        val contact = EmergencyContact(
            name = "Jane Doe",
            relationship = "Spouse",
            phoneNumber = "+1-555-0199"
        )
        val now = System.currentTimeMillis()
        val expiry = now + (30L * 24 * 60 * 60 * 1000)

        val touristId = DigitalTouristId(
            id = "test-uuid-1234",
            publicId = "EXT-2026-AB12C",
            fullName = "John Doe",
            nationality = "Canada",
            emergencyContact = contact,
            issuedAtEpochMs = now,
            expiresAtEpochMs = expiry,
            status = TouristIdStatus.ACTIVE,
            schemaVersion = 1
        )

        val json = TouristIdRepository.touristIdToJson(touristId)
        assertNotNull(json)
        assertTrue(json.contains("EXT-2026-AB12C"))
        assertTrue(json.contains("John Doe"))
        assertTrue(json.contains("Canada"))
        assertTrue(json.contains("+1-555-0199"))

        val parsed = TouristIdRepository.parseTouristIdFromJson(json)
        assertNotNull(parsed)
        assertEquals(touristId.id, parsed?.id)
        assertEquals(touristId.publicId, parsed?.publicId)
        assertEquals(touristId.fullName, parsed?.fullName)
        assertEquals(touristId.nationality, parsed?.nationality)
        assertEquals(touristId.emergencyContact?.name, parsed?.emergencyContact?.name)
        assertEquals(touristId.emergencyContact?.relationship, parsed?.emergencyContact?.relationship)
        assertEquals(touristId.emergencyContact?.phoneNumber, parsed?.emergencyContact?.phoneNumber)
        assertEquals(touristId.issuedAtEpochMs, parsed?.issuedAtEpochMs)
        assertEquals(touristId.expiresAtEpochMs, parsed?.expiresAtEpochMs)
        assertEquals(touristId.status, parsed?.status)
        assertEquals(touristId.schemaVersion, parsed?.schemaVersion)
    }

    // =========================================================================
    // 2. OPTIONAL NATIONALITY HANDLING
    // =========================================================================
    @Test
    fun testOptionalNationality() {
        val withoutNationality = DigitalTouristId(
            id = UUID.randomUUID().toString(),
            publicId = "EXT-2026-9901A",
            fullName = "Anonymous Traveler",
            nationality = null,
            issuedAtEpochMs = System.currentTimeMillis()
        )
        assertTrue(withoutNationality.isValid)

        val json = TouristIdRepository.touristIdToJson(withoutNationality)
        val parsed = TouristIdRepository.parseTouristIdFromJson(json)
        assertNotNull(parsed)
        assertNull(parsed?.nationality)
    }

    // =========================================================================
    // 3. OPTIONAL EMERGENCY CONTACT HANDLING
    // =========================================================================
    @Test
    fun testOptionalEmergencyContact() {
        val withoutContact = DigitalTouristId(
            id = UUID.randomUUID().toString(),
            publicId = "EXT-2026-4482K",
            fullName = "Solo Traveler",
            emergencyContact = null,
            issuedAtEpochMs = System.currentTimeMillis()
        )
        assertTrue(withoutContact.isValid)

        val json = TouristIdRepository.touristIdToJson(withoutContact)
        val parsed = TouristIdRepository.parseTouristIdFromJson(json)
        assertNotNull(parsed)
        assertNull(parsed?.emergencyContact)
    }

    // =========================================================================
    // 4. OPTIONAL EXPIRY HANDLING
    // =========================================================================
    @Test
    fun testOptionalExpiry() {
        val withoutExpiry = DigitalTouristId(
            id = UUID.randomUUID().toString(),
            publicId = "EXT-2026-1184M",
            fullName = "Permanent Traveler",
            expiresAtEpochMs = null,
            issuedAtEpochMs = System.currentTimeMillis()
        )
        assertTrue(withoutExpiry.isValid)

        val json = TouristIdRepository.touristIdToJson(withoutExpiry)
        val parsed = TouristIdRepository.parseTouristIdFromJson(json)
        assertNotNull(parsed)
        assertNull(parsed?.expiresAtEpochMs)
    }

    // =========================================================================
    // 5. VALIDATION: FULL NAME CANNOT BE BLANK
    // =========================================================================
    @Test
    fun testValidationRejectsBlankFullName() {
        val blankName = DigitalTouristId(
            id = "uuid-1",
            publicId = "EXT-2026-12345",
            fullName = "   ",
            issuedAtEpochMs = System.currentTimeMillis()
        )
        assertFalse(blankName.isValid)
    }

    // =========================================================================
    // 6. VALIDATION: PUBLIC ID CANNOT BE BLANK
    // =========================================================================
    @Test
    fun testValidationRejectsBlankPublicId() {
        val blankPublicId = DigitalTouristId(
            id = "uuid-1",
            publicId = "   ",
            fullName = "John Doe",
            issuedAtEpochMs = System.currentTimeMillis()
        )
        assertFalse(blankPublicId.isValid)
    }

    // =========================================================================
    // 7. VALIDATION: INTERNAL ID CANNOT BE BLANK
    // =========================================================================
    @Test
    fun testValidationRejectsBlankInternalId() {
        val blankId = DigitalTouristId(
            id = "",
            publicId = "EXT-2026-12345",
            fullName = "John Doe",
            issuedAtEpochMs = System.currentTimeMillis()
        )
        assertFalse(blankId.isValid)
    }

    // =========================================================================
    // 8. VALIDATION: TIMESTAMPS
    // =========================================================================
    @Test
    fun testValidationRejectsInvalidTimestamps() {
        val zeroIssued = DigitalTouristId(
            id = "uuid-1",
            publicId = "EXT-2026-12345",
            fullName = "John Doe",
            issuedAtEpochMs = 0L
        )
        assertFalse(zeroIssued.isValid)

        val negativeIssued = DigitalTouristId(
            id = "uuid-1",
            publicId = "EXT-2026-12345",
            fullName = "John Doe",
            issuedAtEpochMs = -100L
        )
        assertFalse(negativeIssued.isValid)

        val expiryBeforeIssued = DigitalTouristId(
            id = "uuid-1",
            publicId = "EXT-2026-12345",
            fullName = "John Doe",
            issuedAtEpochMs = 1000L,
            expiresAtEpochMs = 999L
        )
        assertFalse(expiryBeforeIssued.isValid)

        val expiryEqualIssued = DigitalTouristId(
            id = "uuid-1",
            publicId = "EXT-2026-12345",
            fullName = "John Doe",
            issuedAtEpochMs = 1000L,
            expiresAtEpochMs = 1000L
        )
        assertTrue(expiryEqualIssued.isValid)
    }

    // =========================================================================
    // 9. VALIDATION: EMERGENCY CONTACT
    // =========================================================================
    @Test
    fun testValidationEmergencyContact() {
        val invalidContactName = EmergencyContact(name = "  ", relationship = "Friend", phoneNumber = "1234567890")
        assertFalse(invalidContactName.isValid)

        val invalidContactPhone = EmergencyContact(name = "Sarah", relationship = "Friend", phoneNumber = "  ")
        assertFalse(invalidContactPhone.isValid)

        val validContact = EmergencyContact(name = "Sarah", relationship = "", phoneNumber = "+1234567890")
        assertTrue(validContact.isValid)

        val idWithInvalidContact = DigitalTouristId(
            id = "uuid-1",
            publicId = "EXT-2026-12345",
            fullName = "John Doe",
            emergencyContact = invalidContactName,
            issuedAtEpochMs = System.currentTimeMillis()
        )
        assertFalse(idWithInvalidContact.isValid)
    }

    // =========================================================================
    // 10. VALIDATION: SCHEMA VERSION
    // =========================================================================
    @Test
    fun testValidationSchemaVersion() {
        val zeroSchema = DigitalTouristId(
            id = "uuid-1",
            publicId = "EXT-2026-12345",
            fullName = "John Doe",
            issuedAtEpochMs = System.currentTimeMillis(),
            schemaVersion = 0
        )
        assertFalse(zeroSchema.isValid)

        val negativeSchema = DigitalTouristId(
            id = "uuid-1",
            publicId = "EXT-2026-12345",
            fullName = "John Doe",
            issuedAtEpochMs = System.currentTimeMillis(),
            schemaVersion = -1
        )
        assertFalse(negativeSchema.isValid)

        val validSchema = DigitalTouristId(
            id = "uuid-1",
            publicId = "EXT-2026-12345",
            fullName = "John Doe",
            issuedAtEpochMs = System.currentTimeMillis(),
            schemaVersion = 1
        )
        assertTrue(validSchema.isValid)
    }

    // =========================================================================
    // 11. MALFORMED JSON FAIL-SAFE HANDLING (NO CRASHES)
    // =========================================================================
    @Test
    fun testMalformedJsonFailSafeHandling() {
        assertNull(TouristIdRepository.parseTouristIdFromJson(""))
        assertNull(TouristIdRepository.parseTouristIdFromJson("   "))
        assertNull(TouristIdRepository.parseTouristIdFromJson("{ not a valid json }"))
        assertNull(TouristIdRepository.parseTouristIdFromJson("[]"))
        assertNull(TouristIdRepository.parseTouristIdFromJson("""{"some_unknown_key": 123}"""))

        // Missing required field (fullName)
        val missingField = """
            {
              "id": "uuid-1",
              "publicId": "EXT-2026-12345",
              "issuedAtEpochMs": 1700000000000
            }
        """.trimIndent()
        assertNull(TouristIdRepository.parseTouristIdFromJson(missingField))

        // Corrupted status fallback to ACTIVE
        val corruptedStatus = """
            {
              "id": "uuid-1",
              "publicId": "EXT-2026-12345",
              "fullName": "Alice",
              "issuedAtEpochMs": 1700000000000,
              "status": "NON_EXISTENT_STATUS"
            }
        """.trimIndent()
        val parsed = TouristIdRepository.parseTouristIdFromJson(corruptedStatus)
        assertNotNull(parsed)
        assertEquals(TouristIdStatus.ACTIVE, parsed?.status)
    }

    // =========================================================================
    // 12. PUBLIC ID GENERATION
    // =========================================================================
    @Test
    fun testPublicIdGeneration() {
        val publicId1 = TouristIdRepository.generatePublicId("uuid-sample-token")
        assertTrue(publicId1.startsWith("EXT-"))
        assertTrue(publicId1.length >= 10)

        val publicId2 = TouristIdRepository.generatePublicId(null)
        assertTrue(publicId2.startsWith("EXT-"))
        assertTrue(publicId2.length >= 10)

        // Verifies no PII (e.g. "@", "+", spaces) in publicId
        assertFalse(publicId1.contains("@"))
        assertFalse(publicId1.contains(" "))
    }

    // =========================================================================
    // 13. DEFAULT TOURIST ID FACTORY
    // =========================================================================
    @Test
    fun testCreateDefaultIdFactory() {
        val defaultId = TouristIdRepository.createDefaultId("  Alex Rivera  ", "Mexico")
        assertTrue(defaultId.isValid)
        assertEquals("Alex Rivera", defaultId.fullName)
        assertEquals("Mexico", defaultId.nationality)
        assertEquals(TouristIdStatus.ACTIVE, defaultId.status)
        assertEquals(1, defaultId.schemaVersion)
        assertNull(defaultId.emergencyContact)
        assertNull(defaultId.expiresAtEpochMs)
        assertTrue(defaultId.issuedAtEpochMs > 0)
        assertTrue(defaultId.publicId.startsWith("EXT-"))
    }

    // =========================================================================
    // 14. STATUS ENUM VALUES AND DISPLAY NAMES
    // =========================================================================
    @Test
    fun testTouristIdStatusDisplayNames() {
        assertEquals("Active", TouristIdStatus.ACTIVE.displayName)
        assertEquals("Expired", TouristIdStatus.EXPIRED.displayName)
        assertEquals("Suspended", TouristIdStatus.SUSPENDED.displayName)
        assertEquals("Pending", TouristIdStatus.PENDING_VERIFICATION.displayName)
    }

    // =========================================================================
    // 15. DOMAIN ISOLATION FROM EXISTING DOMAINS
    // =========================================================================
    @Test
    fun testDomainIsolation() {
        val touristId = TouristIdRepository.createDefaultId("Jordan Lee")

        // Tourist ID has its own independent UUID, independent from any reminder/location IDs
        assertNotNull(touristId.id)
        assertNotNull(touristId.publicId)
        assertTrue(touristId.publicId.startsWith("EXT-"))
        assertFalse(touristId.id == touristId.publicId)
    }
}
