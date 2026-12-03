package com.rajsv.exitsense.data.repository.safety

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.rajsv.exitsense.data.model.AccountScope
import com.rajsv.exitsense.data.model.UserDataStore
import com.rajsv.exitsense.data.model.safety.RiskLevel
import com.rajsv.exitsense.data.model.safety.SafetyZone
import com.rajsv.exitsense.data.model.safety.ZoneType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.UUID

val Context.safetyZonesDataStore: DataStore<Preferences> by preferencesDataStore(name = "safety_zones_data")

object SafetyZonesRepository {

    private const val SAFETY_ZONES_KEY_PREFIX = "saved_safety_zones"
    private val gson = Gson()

    private fun scopedSafetyZonesKey(scopeId: String?): Preferences.Key<String>? {
        val keyName = AccountScope.scopedKeyName(SAFETY_ZONES_KEY_PREFIX, scopeId) ?: return null
        return stringPreferencesKey(keyName)
    }

    /**
     * Retrieves all saved safety zones as a reactive Flow.
     */
    fun getAllSafetyZones(context: Context): Flow<List<SafetyZone>> {
        return combine(
            UserDataStore.getActiveScopeIdFlow(context),
            context.safetyZonesDataStore.data
        ) { scopeId, preferences ->
            val key = scopedSafetyZonesKey(scopeId) ?: return@combine emptyList()
            val jsonString = preferences[key] ?: "[]"
            parseSafetyZonesFromJson(jsonString)
        }.distinctUntilChanged()
    }

    /**
     * Retrieves all active safety zones.
     */
    fun getActiveSafetyZones(context: Context): Flow<List<SafetyZone>> {
        return getAllSafetyZones(context).map { list ->
            list.filter { it.isActive }
        }
    }

    /**
     * Retrieves a safety zone by its unique ID.
     */
    fun getSafetyZoneById(context: Context, id: String): Flow<SafetyZone?> {
        return getAllSafetyZones(context).map { list ->
            list.firstOrNull { it.id == id }
        }
    }

    /**
     * Searches for a safety zone matching the given name (case-insensitive).
     */
    fun findSafetyZoneByName(context: Context, name: String): Flow<SafetyZone?> {
        val clean = name.trim().lowercase(java.util.Locale.getDefault())
        return getAllSafetyZones(context).map { list ->
            list.firstOrNull { it.name.trim().lowercase(java.util.Locale.getDefault()) == clean }
        }
    }

    /**
     * Adds a new safety zone after validating model constraints.
     * Returns true if saved successfully, false if validation failed.
     */
    suspend fun addSafetyZone(context: Context, zone: SafetyZone): Boolean {
        if (!zone.isValid) return false
        val key = scopedSafetyZonesKey(UserDataStore.getCurrentScopeId(context)) ?: return false

        context.safetyZonesDataStore.edit { preferences ->
            val currentJson = preferences[key] ?: "[]"
            val zones = parseSafetyZonesFromJson(currentJson).toMutableList()
            zones.add(zone)
            preferences[key] = safetyZonesToJson(zones)
        }
        return true
    }

    /**
     * Updates an existing safety zone if found and valid.
     * Returns true if updated successfully, false if validation failed or zone not found.
     */
    suspend fun updateSafetyZone(context: Context, zone: SafetyZone): Boolean {
        if (!zone.isValid) return false
        val key = scopedSafetyZonesKey(UserDataStore.getCurrentScopeId(context)) ?: return false

        var updated = false
        context.safetyZonesDataStore.edit { preferences ->
            val currentJson = preferences[key] ?: "[]"
            val zones = parseSafetyZonesFromJson(currentJson).toMutableList()
            val index = zones.indexOfFirst { it.id == zone.id }
            if (index != -1) {
                zones[index] = zone.copy(updatedAt = System.currentTimeMillis())
                preferences[key] = safetyZonesToJson(zones)
                updated = true
            }
        }
        return updated
    }

    /**
     * Deletes a safety zone by its ID.
     */
    suspend fun deleteSafetyZone(context: Context, zoneId: String) {
        if (zoneId.isBlank()) return
        val key = scopedSafetyZonesKey(UserDataStore.getCurrentScopeId(context)) ?: return
        context.safetyZonesDataStore.edit { preferences ->
            val currentJson = preferences[key] ?: "[]"
            val zones = parseSafetyZonesFromJson(currentJson).toMutableList()
            zones.removeAll { it.id == zoneId }
            preferences[key] = safetyZonesToJson(zones)
        }
    }

    /**
     * Clears all saved safety zones.
     */
    suspend fun clearAllSafetyZones(context: Context) {
        val key = scopedSafetyZonesKey(UserDataStore.getCurrentScopeId(context)) ?: return
        context.safetyZonesDataStore.edit { preferences ->
            preferences[key] = "[]"
        }
    }

    /**
     * Safely parses JSON string into a list of [SafetyZone]s.
     * Guarantees fail-safe parsing: malformed elements or corrupted JSON return a safe fallback list without crashing.
     */
    fun parseSafetyZonesFromJson(jsonString: String): List<SafetyZone> {
        val zones = mutableListOf<SafetyZone>()
        if (jsonString.isBlank()) return zones

        try {
            val element = JsonParser.parseString(jsonString)
            if (!element.isJsonArray) return zones

            val jsonArray = element.asJsonArray
            for (i in 0 until jsonArray.size()) {
                try {
                    val itemEl = jsonArray.get(i)
                    if (!itemEl.isJsonObject) continue

                    val obj = itemEl.asJsonObject
                    val id = obj.get("id")?.asString ?: UUID.randomUUID().toString()
                    val name = obj.get("name")?.asString ?: ""
                    val latitude = obj.get("latitude")?.asDouble ?: 0.0
                    val longitude = obj.get("longitude")?.asDouble ?: 0.0
                    val radiusInMeters = obj.get("radiusInMeters")?.asInt ?: 200

                    val riskLevelStr = obj.get("riskLevel")?.asString ?: "SAFE"
                    val riskLevel = try {
                        RiskLevel.valueOf(riskLevelStr)
                    } catch (e: Exception) {
                        RiskLevel.SAFE
                    }

                    val zoneTypeStr = obj.get("zoneType")?.asString ?: "SAFE_ZONE"
                    val zoneType = try {
                        ZoneType.valueOf(zoneTypeStr)
                    } catch (e: Exception) {
                        ZoneType.SAFE_ZONE
                    }

                    val description = obj.get("description")?.asString ?: ""
                    val advisoryNotes = obj.get("advisoryNotes")?.asString ?: ""
                    val isActive = obj.get("isActive")?.asBoolean ?: true
                    val source = obj.get("source")?.asString ?: ""
                    val updatedAt = obj.get("updatedAt")?.asLong ?: System.currentTimeMillis()

                    zones.add(
                        SafetyZone(
                            id = id,
                            name = name,
                            latitude = latitude,
                            longitude = longitude,
                            radiusInMeters = radiusInMeters,
                            riskLevel = riskLevel,
                            zoneType = zoneType,
                            description = description,
                            advisoryNotes = advisoryNotes,
                            isActive = isActive,
                            source = source,
                            updatedAt = updatedAt
                        )
                    )
                } catch (e: Exception) {
                    // Skip malformed individual element safely
                }
            }
        } catch (e: Exception) {
            // Return empty list on complete parse failure
        }
        return zones
    }

    /**
     * Serializes a list of [SafetyZone]s to JSON.
     */
    fun safetyZonesToJson(zones: List<SafetyZone>): String {
        val jsonArray = JsonArray()
        zones.forEach { zone ->
            val obj = JsonObject().apply {
                addProperty("id", zone.id)
                addProperty("name", zone.name)
                addProperty("latitude", zone.latitude)
                addProperty("longitude", zone.longitude)
                addProperty("radiusInMeters", zone.radiusInMeters)
                addProperty("riskLevel", zone.riskLevel.name)
                addProperty("zoneType", zone.zoneType.name)
                addProperty("description", zone.description)
                addProperty("advisoryNotes", zone.advisoryNotes)
                addProperty("isActive", zone.isActive)
                addProperty("source", zone.source)
                addProperty("updatedAt", zone.updatedAt)
            }
            jsonArray.add(obj)
        }
        return gson.toJson(jsonArray)
    }
}
