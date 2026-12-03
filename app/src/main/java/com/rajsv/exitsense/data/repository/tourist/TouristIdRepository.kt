package com.rajsv.exitsense.data.repository.tourist

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.rajsv.exitsense.data.model.AccountScope
import com.rajsv.exitsense.data.model.UserDataStore
import com.rajsv.exitsense.data.model.tourist.DigitalTouristId
import com.rajsv.exitsense.data.model.tourist.EmergencyContact
import com.rajsv.exitsense.data.model.tourist.TouristIdStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import java.util.Locale
import java.util.UUID

val Context.touristIdDataStore: DataStore<Preferences> by preferencesDataStore(name = "tourist_id_prefs")

object TouristIdRepository {

    private const val TOURIST_ID_KEY_PREFIX = "saved_tourist_id"
    private val gson = Gson()

    private fun scopedTouristIdKey(scopeId: String?): Preferences.Key<String>? {
        val keyName = AccountScope.scopedKeyName(TOURIST_ID_KEY_PREFIX, scopeId) ?: return null
        return stringPreferencesKey(keyName)
    }

    /**
     * Observes the active [DigitalTouristId] as a reactive Flow.
     * Emits null if no identity is saved or if stored data is corrupted.
     */
    fun getTouristId(context: Context): Flow<DigitalTouristId?> {
        return combine(
            UserDataStore.getActiveScopeIdFlow(context),
            context.touristIdDataStore.data
        ) { scopeId, preferences ->
            val key = scopedTouristIdKey(scopeId) ?: return@combine null
            val jsonString = preferences[key]
            if (jsonString.isNullOrBlank()) null else parseTouristIdFromJson(jsonString)
        }.distinctUntilChanged()
    }

    /**
     * Saves or replaces the [DigitalTouristId] after validating model constraints.
     * Returns true if saved, false if validation failed.
     */
    suspend fun saveTouristId(context: Context, touristId: DigitalTouristId): Boolean {
        if (!touristId.isValid) return false
        val key = scopedTouristIdKey(UserDataStore.getCurrentScopeId(context)) ?: return false

        context.touristIdDataStore.edit { preferences ->
            preferences[key] = touristIdToJson(touristId)
        }
        return true
    }

    /**
     * Clears the stored [DigitalTouristId].
     */
    suspend fun clearTouristId(context: Context) {
        val key = scopedTouristIdKey(UserDataStore.getCurrentScopeId(context)) ?: return
        context.touristIdDataStore.edit { preferences ->
            preferences.remove(key)
        }
    }

    /**
     * Generates a non-sensitive public identifier (e.g. "EXT-2026-X89K2").
     * Uses an application-level prefix and alphanumeric token (never device ID or PII).
     */
    fun generatePublicId(seed: String? = null): String {
        val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        val token = if (!seed.isNullOrBlank()) {
            val clean = seed.filter { it.isLetterOrDigit() }.uppercase(Locale.getDefault())
            if (clean.length >= 5) clean.take(5) else (clean + "ABCDE").take(5)
        } else {
            val raw = UUID.randomUUID().toString().replace("-", "").uppercase(Locale.getDefault())
            raw.take(5)
        }
        return "EXT-$year-$token"
    }

    /**
     * Utility to create a valid default [DigitalTouristId] instance for UI flows.
     * NOTE: This is a factory helper and does not automatically persist to DataStore.
     */
    fun createDefaultId(name: String, nationality: String? = null): DigitalTouristId {
        val now = System.currentTimeMillis()
        val cleanName = name.trim().ifBlank { "Tourist" }
        val internalId = UUID.randomUUID().toString()
        val publicId = generatePublicId(internalId)

        return DigitalTouristId(
            id = internalId,
            publicId = publicId,
            fullName = cleanName,
            nationality = nationality?.trim()?.ifBlank { null },
            emergencyContact = null,
            issuedAtEpochMs = now,
            expiresAtEpochMs = null,
            status = TouristIdStatus.ACTIVE,
            schemaVersion = 1
        )
    }

    /**
     * Safely parses JSON string into a [DigitalTouristId].
     * Fail-safe: returns null on malformed JSON without crashing or throwing exceptions.
     */
    fun parseTouristIdFromJson(jsonString: String): DigitalTouristId? {
        if (jsonString.isBlank()) return null

        return try {
            val element = JsonParser.parseString(jsonString)
            if (!element.isJsonObject) return null

            val obj = element.asJsonObject
            val id = obj.get("id")?.asString ?: return null
            val publicId = obj.get("publicId")?.asString ?: return null
            val fullName = obj.get("fullName")?.asString ?: return null
            val nationality = obj.get("nationality")?.let { if (it.isJsonNull) null else it.asString }

            val emergencyContact = if (obj.has("emergencyContact") && !obj.get("emergencyContact").isJsonNull) {
                val ecObj = obj.getAsJsonObject("emergencyContact")
                val ecName = ecObj.get("name")?.asString ?: ""
                val ecRel = ecObj.get("relationship")?.asString ?: ""
                val ecPhone = ecObj.get("phoneNumber")?.asString ?: ""
                if (ecName.isNotBlank() && ecPhone.isNotBlank()) {
                    EmergencyContact(ecName, ecRel, ecPhone)
                } else null
            } else null

            val issuedAtEpochMs = obj.get("issuedAtEpochMs")?.asLong ?: return null
            val expiresAtEpochMs = obj.get("expiresAtEpochMs")?.let { if (it.isJsonNull) null else it.asLong }

            val statusStr = obj.get("status")?.asString ?: "ACTIVE"
            val status = try {
                TouristIdStatus.valueOf(statusStr)
            } catch (e: Exception) {
                TouristIdStatus.ACTIVE
            }

            val schemaVersion = obj.get("schemaVersion")?.asInt ?: 1

            val parsed = DigitalTouristId(
                id = id,
                publicId = publicId,
                fullName = fullName,
                nationality = nationality,
                emergencyContact = emergencyContact,
                issuedAtEpochMs = issuedAtEpochMs,
                expiresAtEpochMs = expiresAtEpochMs,
                status = status,
                schemaVersion = schemaVersion
            )

            if (parsed.isValid) parsed else null
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Serializes a [DigitalTouristId] to JSON string.
     */
    fun touristIdToJson(touristId: DigitalTouristId): String {
        val obj = JsonObject().apply {
            addProperty("id", touristId.id)
            addProperty("publicId", touristId.publicId)
            addProperty("fullName", touristId.fullName)
            if (touristId.nationality != null) {
                addProperty("nationality", touristId.nationality)
            } else {
                add("nationality", null)
            }
            if (touristId.emergencyContact != null) {
                val ecObj = JsonObject().apply {
                    addProperty("name", touristId.emergencyContact.name)
                    addProperty("relationship", touristId.emergencyContact.relationship)
                    addProperty("phoneNumber", touristId.emergencyContact.phoneNumber)
                }
                add("emergencyContact", ecObj)
            } else {
                add("emergencyContact", null)
            }
            addProperty("issuedAtEpochMs", touristId.issuedAtEpochMs)
            if (touristId.expiresAtEpochMs != null) {
                addProperty("expiresAtEpochMs", touristId.expiresAtEpochMs)
            } else {
                add("expiresAtEpochMs", null)
            }
            addProperty("status", touristId.status.name)
            addProperty("schemaVersion", touristId.schemaVersion)
        }
        return gson.toJson(obj)
    }
}
