package com.rajsv.exitsense.service.safety

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofenceStatusCodes
import com.google.android.gms.location.GeofencingEvent
import com.rajsv.exitsense.data.model.safety.SafetyTransition
import com.rajsv.exitsense.data.repository.safety.SafetyZonesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Independent broadcast receiver for tourist safety geofence transitions and device boot recovery.
 * Kept strictly isolated from ExitSense checklist reminder geofencing.
 */
class SafetyGeofenceReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "SafetyGeofenceReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        Log.d(TAG, "onReceive triggered with action: $action")

        if (SafetyGeofenceHelper.ACTION_SAFETY_GEOFENCE_EVENT != action) {
            return
        }

        val geofencingEvent = GeofencingEvent.fromIntent(intent)
        if (geofencingEvent == null) {
            Log.w(TAG, "Received safety geofence intent but GeofencingEvent is null")
            return
        }

        if (geofencingEvent.hasError()) {
            val errorMessage = GeofenceStatusCodes.getStatusCodeString(geofencingEvent.errorCode)
            Log.e(TAG, "Safety GeofencingEvent error: $errorMessage (code: ${geofencingEvent.errorCode})")
            return
        }

        val transitionType = geofencingEvent.geofenceTransition
        val triggeringGeofences = geofencingEvent.triggeringGeofences ?: emptyList()

        if (triggeringGeofences.isEmpty()) {
            Log.w(TAG, "No triggering geofences in safety event")
            return
        }

        val safetyTransition = when (transitionType) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> SafetyTransition.ENTER
            Geofence.GEOFENCE_TRANSITION_EXIT -> SafetyTransition.EXIT
            Geofence.GEOFENCE_TRANSITION_DWELL -> SafetyTransition.DWELL
            else -> SafetyTransition.UNKNOWN
        }

        if (safetyTransition == SafetyTransition.UNKNOWN) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                handleSafetyGeofenceEvent(context, triggeringGeofences, safetyTransition)
            } catch (e: Exception) {
                Log.e(TAG, "Error handling safety geofence event: ${e.message}", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun handleSafetyGeofenceEvent(
        context: Context,
        triggeringGeofences: List<Geofence>,
        transition: SafetyTransition
    ) {
        val allZones = SafetyZonesRepository.getAllSafetyZones(context).first()

        for (geofence in triggeringGeofences) {
            val zoneId = SafetyGeofenceHelper.extractZoneId(geofence.requestId)
            val matchedZone = allZones.firstOrNull { it.id == zoneId }

            if (matchedZone == null) {
                Log.w(TAG, "Safety geofence triggered for unknown or deleted zone ID: $zoneId")
                continue
            }

            if (!matchedZone.isActive) {
                Log.d(TAG, "SafetyZone '${matchedZone.name}' is inactive; skipping event")
                continue
            }

            val now = System.currentTimeMillis()
            if (!SafetyEventDebouncer.shouldProcess(matchedZone.id, transition, now)) {
                Log.d(TAG, "Debounced duplicate safety event for zone '${matchedZone.name}' ($transition)")
                continue
            }

            val event = SafetyGeofenceEvaluator.createEvent(matchedZone, transition, now)
            Log.d(TAG, "Dispatched SafetyEvent: $event")

            SafetyNotificationHelper.showSafetyAlert(context, event)
        }
    }
}
