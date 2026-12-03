package com.rajsv.exitsense.service.safety

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.rajsv.exitsense.data.model.safety.SafetyZone
import com.rajsv.exitsense.data.repository.safety.SafetyZonesRepository
import kotlinx.coroutines.flow.first

object SafetyGeofenceHelper {

    private const val TAG = "SafetyGeofenceHelper"
    const val ACTION_SAFETY_GEOFENCE_EVENT = "com.rajsv.exitsense.ACTION_SAFETY_GEOFENCE_EVENT"
    const val GEOFENCE_ID_PREFIX = "safety_zone_"

    /**
     * Builds unique geofence request ID for safety zones.
     */
    fun buildGeofenceRequestId(zoneId: String): String {
        return "$GEOFENCE_ID_PREFIX$zoneId"
    }

    /**
     * Extracts original SafetyZone ID from geofence request ID.
     */
    fun extractZoneId(requestId: String): String {
        return requestId.removePrefix(GEOFENCE_ID_PREFIX)
    }

    private fun getSafetyGeofencePendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, SafetyGeofenceReceiver::class.java).apply {
            action = ACTION_SAFETY_GEOFENCE_EVENT
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getBroadcast(context, 101, intent, flags)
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
     * Synchronizes all active, valid SafetyZones with Google Play Services GeofencingClient.
     */
    suspend fun registerAllSafetyGeofences(context: Context) {
        if (!hasLocationPermission(context)) {
            Log.w(TAG, "Cannot register safety geofences: Location permissions not granted")
            return
        }

        val activeZones = SafetyZonesRepository.getActiveSafetyZones(context).first().filter { zone ->
            zone.isValid && zone.latitude != 0.0 && zone.longitude != 0.0
        }

        if (activeZones.isEmpty()) {
            Log.d(TAG, "No active safety zones with valid coordinates found; clearing safety geofences")
            removeAllSafetyGeofences(context)
            return
        }

        val geofences = activeZones.map { zone ->
            buildGeofence(zone)
        }

        val request = GeofencingRequest.Builder()
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
            .addGeofences(geofences)
            .build()

        val pendingIntent = getSafetyGeofencePendingIntent(context)
        val geofencingClient = LocationServices.getGeofencingClient(context)

        try {
            geofencingClient.removeGeofences(pendingIntent).addOnCompleteListener {
                try {
                    geofencingClient.addGeofences(request, pendingIntent)
                        .addOnSuccessListener {
                            Log.d(TAG, "Successfully registered ${geofences.size} safety geofence(s): ${activeZones.map { it.name }}")
                        }
                        .addOnFailureListener { e ->
                            Log.e(TAG, "Failed to add safety geofences: ${e.message}", e)
                        }
                } catch (se: SecurityException) {
                    Log.e(TAG, "SecurityException while adding safety geofences: ${se.message}", se)
                } catch (e: Exception) {
                    Log.e(TAG, "Exception while adding safety geofences: ${e.message}", e)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in registerAllSafetyGeofences: ${e.message}", e)
        }
    }

    private fun buildGeofence(zone: SafetyZone): Geofence {
        val radius = zone.radiusInMeters.toFloat().coerceAtLeast(SafetyZone.MIN_RADIUS_METERS.toFloat())
        return Geofence.Builder()
            .setRequestId(buildGeofenceRequestId(zone.id))
            .setCircularRegion(
                zone.latitude,
                zone.longitude,
                radius
            )
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
            .setNotificationResponsiveness(15000)
            .build()
    }

    /**
     * Removes a specific safety geofence by SafetyZone ID.
     */
    fun removeSafetyGeofence(context: Context, zoneId: String) {
        if (zoneId.isBlank()) return
        try {
            val geofencingClient = LocationServices.getGeofencingClient(context)
            val requestId = buildGeofenceRequestId(zoneId)
            geofencingClient.removeGeofences(listOf(requestId))
                .addOnSuccessListener {
                    Log.d(TAG, "Successfully removed safety geofence with ID: $requestId")
                }
                .addOnFailureListener { e ->
                    Log.w(TAG, "Failed to remove safety geofence $requestId: ${e.message}")
                }
        } catch (e: Exception) {
            Log.e(TAG, "Exception in removeSafetyGeofence: ${e.message}", e)
        }
    }

    /**
     * Removes all active safety geofences registered for ExitSense Safety Intelligence.
     */
    fun removeAllSafetyGeofences(context: Context) {
        try {
            val geofencingClient = LocationServices.getGeofencingClient(context)
            val pendingIntent = getSafetyGeofencePendingIntent(context)
            geofencingClient.removeGeofences(pendingIntent)
                .addOnSuccessListener {
                    Log.d(TAG, "Successfully removed all ExitSense safety geofences")
                }
                .addOnFailureListener { e ->
                    Log.w(TAG, "Failed to remove all safety geofences: ${e.message}")
                }
        } catch (e: Exception) {
            Log.e(TAG, "Exception in removeAllSafetyGeofences: ${e.message}", e)
        }
    }
}
