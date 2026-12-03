package com.rajsv.exitsense.service.safety

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Exported receiver dedicated strictly to device boot recovery (`ACTION_BOOT_COMPLETED`)
 * for Tourist Safety geofences, keeping [SafetyGeofenceReceiver] non-exported.
 */
class SafetyBootReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "SafetyBootReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        Log.d(TAG, "Device booted; re-registering safety geofences")
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                SafetyGeofenceHelper.registerAllSafetyGeofences(context)
            } catch (e: Exception) {
                Log.e(TAG, "Error re-registering safety geofences on boot: ${e.message}", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
