package com.rajsv.exitsense.data.model.tourist

/**
 * Status of a [DigitalTouristId].
 */
enum class TouristIdStatus(val displayName: String) {
    ACTIVE("Active"),
    EXPIRED("Expired"),
    SUSPENDED("Suspended"),
    PENDING_VERIFICATION("Pending")
}

/**
 * Emergency contact information associated with a tourist's safety identity.
 *
 * Privacy Boundaries:
 * - PRIVATE DATA: Stored locally in app sandbox.
 * - NOT exposed publicly by default.
 */
data class EmergencyContact(
    val name: String,
    val relationship: String,
    val phoneNumber: String
) {
    val isValid: Boolean
        get() = name.isNotBlank() && phoneNumber.isNotBlank()
}

/**
 * Core application-level safety identity model for ExitSense tourists.
 *
 * Privacy Boundaries:
 * - PRIVATE DATA: [id] (internal UUID), [nationality], [emergencyContact].
 * - PUBLIC DATA: [publicId], [fullName], [status], [issuedAtEpochMs], [expiresAtEpochMs].
 *
 * Explicitly Excludes:
 * - Firebase UID / OAuth tokens / passwords
 * - Hardware / Android Device IDs / IMEI / MAC
 * - Location trails / GPS coordinates
 * - AI chat logs / reminders
 */
data class DigitalTouristId(
    val id: String,
    val publicId: String,
    val fullName: String,
    val nationality: String? = null,
    val emergencyContact: EmergencyContact? = null,
    val issuedAtEpochMs: Long,
    val expiresAtEpochMs: Long? = null,
    val status: TouristIdStatus = TouristIdStatus.ACTIVE,
    val schemaVersion: Int = 1
) {
    /**
     * Domain validation rules:
     * - id, publicId, fullName must not be blank
     * - issuedAtEpochMs must be positive (> 0)
     * - expiresAtEpochMs, when present, must not be before issuedAtEpochMs
     * - emergencyContact, when present, must satisfy [EmergencyContact.isValid]
     * - schemaVersion must be positive (> 0)
     */
    val isValid: Boolean
        get() = id.isNotBlank() &&
                publicId.isNotBlank() &&
                fullName.isNotBlank() &&
                issuedAtEpochMs > 0 &&
                (expiresAtEpochMs == null || expiresAtEpochMs >= issuedAtEpochMs) &&
                (emergencyContact == null || emergencyContact.isValid) &&
                schemaVersion > 0
}
