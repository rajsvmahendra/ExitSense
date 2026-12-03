package com.rajsv.exitsense.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.rajsv.exitsense.data.model.AccountScope
import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.LocationIcon
import com.rajsv.exitsense.data.model.UserDataStore
import com.rajsv.exitsense.service.GeofenceHelper
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

val Context.locationsDataStore: DataStore<Preferences> by preferencesDataStore(name = "locations_data")

object LocationsRepository {

    private const val LOCATIONS_KEY_PREFIX = "saved_locations"

    private fun scopedLocationsKey(scopeId: String?): Preferences.Key<String>? {
        val keyName = AccountScope.scopedKeyName(LOCATIONS_KEY_PREFIX, scopeId) ?: return null
        return stringPreferencesKey(keyName)
    }

    fun getLocations(context: Context): Flow<List<Location>> {
        return combine(
            UserDataStore.getActiveScopeIdFlow(context),
            context.locationsDataStore.data
        ) { scopeId, preferences ->
            val key = scopedLocationsKey(scopeId) ?: return@combine emptyList()
            val jsonString = preferences[key] ?: "[]"
            parseLocationsFromJson(jsonString)
        }.distinctUntilChanged()
    }

    suspend fun addLocation(context: Context, location: Location) {
        val key = scopedLocationsKey(UserDataStore.getCurrentScopeId(context)) ?: return
        context.locationsDataStore.edit { preferences ->
            val currentJson = preferences[key] ?: "[]"
            val locations = parseLocationsFromJson(currentJson).toMutableList()
            locations.add(location)
            preferences[key] = locationsToJson(locations)
        }
        // Synchronize geofences
        GeofenceHelper.registerAllGeofences(context)
    }

    suspend fun updateLocation(context: Context, location: Location) {
        val key = scopedLocationsKey(UserDataStore.getCurrentScopeId(context)) ?: return
        context.locationsDataStore.edit { preferences ->
            val currentJson = preferences[key] ?: "[]"
            val locations = parseLocationsFromJson(currentJson).toMutableList()
            val index = locations.indexOfFirst { it.id == location.id }
            if (index != -1) {
                locations[index] = location
            }
            preferences[key] = locationsToJson(locations)
        }
        // Synchronize geofences
        GeofenceHelper.registerAllGeofences(context)
    }

    suspend fun deleteLocation(context: Context, locationId: String) {
        val key = scopedLocationsKey(UserDataStore.getCurrentScopeId(context)) ?: return
        context.locationsDataStore.edit { preferences ->
            val currentJson = preferences[key] ?: "[]"
            val locations = parseLocationsFromJson(currentJson).toMutableList()
            locations.removeAll { it.id == locationId }
            preferences[key] = locationsToJson(locations)
        }
        // Remove specific geofence
        GeofenceHelper.removeGeofence(context, locationId)
    }

    suspend fun clearAllLocations(context: Context) {
        val key = scopedLocationsKey(UserDataStore.getCurrentScopeId(context)) ?: return
        context.locationsDataStore.edit { preferences ->
            preferences[key] = "[]"
        }
        // Clear all geofences
        GeofenceHelper.removeAllGeofences(context)
    }

    private fun parseLocationsFromJson(jsonString: String): List<Location> {
        val locations = mutableListOf<Location>()
        try {
            val jsonArray = JSONArray(jsonString)
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                locations.add(
                    Location(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        name = obj.optString("name", ""),
                        icon = try { LocationIcon.valueOf(obj.optString("icon", "OTHER")) } catch (e: Exception) { LocationIcon.OTHER },
                        address = obj.optString("address", ""),
                        latitude = obj.optDouble("latitude", 0.0),
                        longitude = obj.optDouble("longitude", 0.0),
                        radiusInMeters = obj.optInt("radiusInMeters", 100),
                        isActive = obj.optBoolean("isActive", true),
                        isPinned = obj.optBoolean("isPinned", false),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return locations
    }

    private fun locationsToJson(locations: List<Location>): String {
        val jsonArray = JSONArray()
        locations.forEach { location ->
            val obj = JSONObject().apply {
                put("id", location.id)
                put("name", location.name)
                put("icon", location.icon.name)
                put("address", location.address)
                put("latitude", location.latitude)
                put("longitude", location.longitude)
                put("radiusInMeters", location.radiusInMeters)
                put("isActive", location.isActive)
                put("isPinned", location.isPinned)
                put("createdAt", location.createdAt)
            }
            jsonArray.put(obj)
        }
        return jsonArray.toString()
    }
}