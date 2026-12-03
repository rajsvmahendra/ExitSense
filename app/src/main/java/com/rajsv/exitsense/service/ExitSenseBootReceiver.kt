package com.rajsv.exitsense.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Exported receiver dedicated strictly to device boot recovery (`ACTION_BOOT_COMPLETED`).
 * Re-registers Saved Places leave-behind geofences after reboot while keeping the internal
 * geofence transition receiver non-exported.
 */
class ExitSenseBootReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "ExitSenseBootReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        Log.d(TAG, "Device booted; re-registering all saved geofences")
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                GeofenceHelper.registerAllGeofences(context)
            } catch (e: Exception) {
                Log.e(TAG, "Error re-registering geofences on boot: ${e.message}", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
