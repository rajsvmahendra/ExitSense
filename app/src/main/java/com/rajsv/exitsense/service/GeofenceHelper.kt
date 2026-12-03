package com.rajsv.exitsense.service

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingClient
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.SettingsDataStore
import com.rajsv.exitsense.data.repository.LocationsRepository
import kotlinx.coroutines.flow.first

object GeofenceHelper {

    private const val TAG = "GeofenceHelper"
    const val ACTION_GEOFENCE_EVENT = "com.rajsv.exitsense.ACTION_GEOFENCE_EVENT"

    private fun getGeofencePendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, ExitSenseGeofenceReceiver::class.java).apply {
            action = ACTION_GEOFENCE_EVENT
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getBroadcast(context, 0, intent, flags)
    }

    /**
     * Checks if standard location permissions are granted.
     */
    fun hasLocationPermission(context: Context): Boolean {
        val fineGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val coarseGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        return fineGranted || coarseGranted
    }

    /**
     * Synchronizes all active, valid locations with Google Play Services GeofencingClient.
     */
    suspend fun registerAllGeofences(context: Context) {
        if (!hasLocationPermission(context)) {
            Log.w(TAG, "Cannot register geofences: Location permissions not granted")
            return
        }

        val locationServicesEnabled = SettingsDataStore.getLocationServices(context).first()
        if (!locationServicesEnabled) {
            Log.d(TAG, "Location services disabled in settings; removing all geofences")
            removeAllGeofences(context)
            return
        }

        val locations = LocationsRepository.getLocations(context).first()
        val activeValidLocations = locations.filter { location ->
            location.isActive &&
            location.latitude != 0.0 &&
            location.longitude != 0.0 &&
            location.radiusInMeters > 0
        }

        if (activeValidLocations.isEmpty()) {
            Log.d(TAG, "No active locations with valid coordinates found; clearing geofences")
            removeAllGeofences(context)
            return
        }

        val geofences = activeValidLocations.map { location ->
            buildGeofence(location)
        }

        val request = GeofencingRequest.Builder()
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
            .addGeofences(geofences)
            .build()

        val pendingIntent = getGeofencePendingIntent(context)
        val geofencingClient = LocationServices.getGeofencingClient(context)

        try {
            // Remove previous geofences for this pendingIntent to prevent duplicates, then add
            geofencingClient.removeGeofences(pendingIntent).addOnCompleteListener {
                try {
                    geofencingClient.addGeofences(request, pendingIntent)
                        .addOnSuccessListener {
                            Log.d(TAG, "Successfully registered ${geofences.size} geofence(s): ${activeValidLocations.map { it.name }}")
                        }
                        .addOnFailureListener { e ->
                            Log.e(TAG, "Failed to add geofences: ${e.message}", e)
                        }
                } catch (se: SecurityException) {
                    Log.e(TAG, "SecurityException while adding geofences: ${se.message}", se)
                } catch (e: Exception) {
                    Log.e(TAG, "Exception while adding geofences: ${e.message}", e)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in registerAllGeofences: ${e.message}", e)
        }
    }

    private fun buildGeofence(location: Location): Geofence {
        val radius = location.radiusInMeters.toFloat().coerceAtLeast(30f)
        return Geofence.Builder()
            .setRequestId(location.id)
            .setCircularRegion(
                location.latitude,
                location.longitude,
                radius
            )
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
            .setNotificationResponsiveness(15000)
            .build()
    }

    /**
     * Removes a specific geofence by location ID.
     */
    fun removeGeofence(context: Context, locationId: String) {
        if (locationId.isBlank()) return
        try {
            val geofencingClient = LocationServices.getGeofencingClient(context)
            geofencingClient.removeGeofences(listOf(locationId))
                .addOnSuccessListener {
                    Log.d(TAG, "Successfully removed geofence with ID: $locationId")
                }
                .addOnFailureListener { e ->
                    Log.w(TAG, "Failed to remove geofence $locationId: ${e.message}")
                }
        } catch (e: Exception) {
            Log.e(TAG, "Exception in removeGeofence: ${e.message}", e)
        }
    }

    /**
     * Removes all active geofences registered for ExitSense.
     */
    fun removeAllGeofences(context: Context) {
        try {
            val geofencingClient = LocationServices.getGeofencingClient(context)
            val pendingIntent = getGeofencePendingIntent(context)
            geofencingClient.removeGeofences(pendingIntent)
                .addOnSuccessListener {
                    Log.d(TAG, "Successfully removed all ExitSense geofences")
                }
                .addOnFailureListener { e ->
                    Log.w(TAG, "Failed to remove all geofences: ${e.message}")
                }
        } catch (e: Exception) {
            Log.e(TAG, "Exception in removeAllGeofences: ${e.message}", e)
        }
    }
}
