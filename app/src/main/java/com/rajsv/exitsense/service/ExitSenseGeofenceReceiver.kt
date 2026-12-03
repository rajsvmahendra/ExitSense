package com.rajsv.exitsense.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofenceStatusCodes
import com.google.android.gms.location.GeofencingEvent
import com.rajsv.exitsense.data.repository.AIRepository
import com.rajsv.exitsense.data.repository.ItemsRepository
import com.rajsv.exitsense.data.repository.LocationsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ExitSenseGeofenceReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "GeofenceReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        Log.d(TAG, "onReceive triggered with action: $action")

        if (GeofenceHelper.ACTION_GEOFENCE_EVENT != action) {
            return
        }

        val geofencingEvent = GeofencingEvent.fromIntent(intent)
        if (geofencingEvent == null) {
            Log.w(TAG, "Received intent but GeofencingEvent is null")
            return
        }

        if (geofencingEvent.hasError()) {
            val errorMessage = GeofenceStatusCodes.getStatusCodeString(geofencingEvent.errorCode)
            Log.e(TAG, "GeofencingEvent error: $errorMessage (code: ${geofencingEvent.errorCode})")
            return
        }

        val transition = geofencingEvent.geofenceTransition
        val triggeringGeofences = geofencingEvent.triggeringGeofences ?: emptyList()

        if (triggeringGeofences.isEmpty()) {
            Log.w(TAG, "No triggering geofences in event")
            return
        }

        Log.d(TAG, "Geofence transition: $transition for ${triggeringGeofences.size} geofence(s)")

        if (transition == Geofence.GEOFENCE_TRANSITION_EXIT) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    handleGeofenceExit(context, triggeringGeofences)
                } catch (e: Exception) {
                    Log.e(TAG, "Error handling geofence exit: ${e.message}", e)
                } finally {
                    pendingResult.finish()
                }
            }
        } else if (transition == Geofence.GEOFENCE_TRANSITION_ENTER) {
            Log.d(TAG, "User entered geofence(s): ${triggeringGeofences.map { it.requestId }}")
        }
    }

    private suspend fun handleGeofenceExit(
        context: Context,
        triggeringGeofences: List<Geofence>
    ) {
        val allLocations = LocationsRepository.getLocations(context).first()
        val allItems = ItemsRepository.getItems(context).first()

        for (geofence in triggeringGeofences) {
            val locationId = geofence.requestId
            val exitedLocation = allLocations.firstOrNull { it.id == locationId }

            if (exitedLocation == null) {
                Log.w(TAG, "Exited geofence with ID '$locationId' not found in saved locations")
                continue
            }

            if (!exitedLocation.isActive) {
                Log.d(TAG, "Location '${exitedLocation.name}' is inactive; skipping reminder")
                continue
            }

            // Retrieve items strictly associated with this specific location and active for exit
            val matchingItems = allItems.filter { item ->
                item.isActive &&
                (item.condition == com.rajsv.exitsense.data.model.ReminderCondition.LEAVING_LOCATION || item.condition == com.rajsv.exitsense.data.model.ReminderCondition.ALWAYS) &&
                (item.locationId == exitedLocation.id || item.locationName.equals(exitedLocation.name, ignoreCase = true))
            }

            if (matchingItems.isEmpty()) {
                Log.d(TAG, "No active exit reminders found for location '${exitedLocation.name}'; skipping notification")
                continue
            }

            Log.d(TAG, "Processing real geofence EXIT for '${exitedLocation.name}' with items: ${matchingItems.map { it.name }}")

            // Execute unified AI reminder pipeline (AI prioritization -> validation -> fallback -> notification + voice + history)
            AIRepository.processExitReminder(
                context = context,
                location = exitedLocation,
                items = matchingItems
            )
        }
    }
}
