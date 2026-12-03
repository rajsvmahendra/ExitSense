package com.rajsv.exitsense.data.model.tourist

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Dedicated QR Payload data model for Digital Tourist ID presentation.
 *
 * Privacy Boundaries:
 * - CONTAINS ONLY MINIMAL PUBLIC DATA: [version], [publicId], [displayName], [status], [issuedAtEpochMs], [expiresAtEpochMs], [integrity].
 * - EXPLICITLY OMITS ALL PRIVATE DATA:
 *   - Internal DB UUID (id)
 *   - Nationality / Country
 *   - Emergency Contact details (Name, Phone, Relationship)
 *   - Firebase UID / Auth tokens / Email
 *   - Device identifiers / IMEI / MAC
 *   - Geofence logs / GPS trails
 *   - Reminder items / AI chat records
 *
 * Integrity Note:
 * - [integrity] is a nullable placeholder for future cryptographic / tamper-resistant proofs.
 * - Cryptographic verification / signatures are NOT implemented in this phase.
 */
data class TouristIdQrPayload(
    val version: Int = CURRENT_SCHEMA_VERSION,
    val publicId: String,
    val displayName: String,
    val status: String,
    val issuedAtEpochMs: Long,
    val expiresAtEpochMs: Long? = null,
    val integrity: String? = null
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }

    /**
     * Domain validation rules for QR Payload:
     * - Version must match supported [CURRENT_SCHEMA_VERSION]
     * - publicId and displayName must not be blank
     * - issuedAtEpochMs must be positive (> 0)
     * - expiresAtEpochMs, when present, must not be before issuedAtEpochMs
     * - status must be a recognized [TouristIdStatus]
     */
    val isValid: Boolean
        get() = version == CURRENT_SCHEMA_VERSION &&
                publicId.isNotBlank() &&
                displayName.isNotBlank() &&
                issuedAtEpochMs > 0 &&
                (expiresAtEpochMs == null || expiresAtEpochMs >= issuedAtEpochMs) &&
                try {
                    TouristIdStatus.valueOf(status)
                    true
                } catch (e: Exception) {
                    false
                }
}

/**
 * Pure Kotlin builder, encoder, and decoder for [TouristIdQrPayload].
 * Contains zero dependencies on Android Context, Firebase, UI, or camera hardware.
 */
object TouristIdQrPayloadBuilder {

    private val gson = Gson()

    /**
     * Transforms a full [DigitalTouristId] into a minimal [TouristIdQrPayload],
     * stripping all private fields (internal ID, nationality, emergency contact).
     */
    fun fromTouristId(touristId: DigitalTouristId): TouristIdQrPayload {
        return TouristIdQrPayload(
            version = TouristIdQrPayload.CURRENT_SCHEMA_VERSION,
            publicId = touristId.publicId,
            displayName = touristId.fullName,
            status = touristId.status.name,
            issuedAtEpochMs = touristId.issuedAtEpochMs,
            expiresAtEpochMs = touristId.expiresAtEpochMs,
            integrity = null // Placeholder for future signature
        )
    }

    /**
     * Encodes a [TouristIdQrPayload] into a deterministic compact JSON string.
     */
    fun encode(payload: TouristIdQrPayload): String {
        val obj = JsonObject().apply {
            addProperty("v", payload.version)
            addProperty("pid", payload.publicId)
            addProperty("name", payload.displayName)
            addProperty("status", payload.status)
            addProperty("iat", payload.issuedAtEpochMs)
            if (payload.expiresAtEpochMs != null) {
                addProperty("exp", payload.expiresAtEpochMs)
            } else {
                add("exp", null)
            }
            if (payload.integrity != null) {
                addProperty("sig", payload.integrity)
            } else {
                add("sig", null)
            }
        }
        return gson.toJson(obj)
    }

    /**
     * Decodes a JSON string into a validated [TouristIdQrPayload].
     * Fail-safe: returns null on malformed JSON, unsupported version, or invalid constraints without throwing.
     */
    fun decode(json: String): TouristIdQrPayload? {
        if (json.isBlank()) return null

        return try {
            val element = JsonParser.parseString(json)
            if (!element.isJsonObject) return null

            val obj = element.asJsonObject
            val version = obj.get("v")?.asInt ?: return null
            if (version != TouristIdQrPayload.CURRENT_SCHEMA_VERSION) return null

            val publicId = obj.get("pid")?.asString ?: return null
            val displayName = obj.get("name")?.asString ?: return null
            val status = obj.get("status")?.asString ?: return null
            val issuedAtEpochMs = obj.get("iat")?.asLong ?: return null
            val expiresAtEpochMs = obj.get("exp")?.let { if (it.isJsonNull) null else it.asLong }
            val integrity = obj.get("sig")?.let { if (it.isJsonNull) null else it.asString }

            val payload = TouristIdQrPayload(
                version = version,
                publicId = publicId,
                displayName = displayName,
                status = status,
                issuedAtEpochMs = issuedAtEpochMs,
                expiresAtEpochMs = expiresAtEpochMs,
                integrity = integrity
            )

            if (payload.isValid) payload else null
        } catch (e: Exception) {
            null
        }
    }
}
