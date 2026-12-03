package com.rajsv.exitsense.service.safety

import com.rajsv.exitsense.data.model.safety.SafetyTransition
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe debouncer to prevent rapid duplicate notifications for safety geofence transitions.
 */
object SafetyEventDebouncer {

    const val DEFAULT_DEBOUNCE_WINDOW_MS = 10_000L

    private val lastEventTimestamps = ConcurrentHashMap<String, Long>()

    /**
     * Returns true if the event should be processed, false if it is within the debounce window.
     */
    fun shouldProcess(
        zoneId: String,
        transition: SafetyTransition,
        timestamp: Long = System.currentTimeMillis(),
        debounceWindowMs: Long = DEFAULT_DEBOUNCE_WINDOW_MS
    ): Boolean {
        if (zoneId.isBlank() || transition == SafetyTransition.UNKNOWN) return false

        val key = "$zoneId:${transition.name}"
        val lastTimestamp = lastEventTimestamps[key] ?: 0L

        if (timestamp - lastTimestamp >= debounceWindowMs) {
            lastEventTimestamps[key] = timestamp
            return true
        }
        return false
    }

    /**
     * Clears debounce history (useful for unit testing and state resets).
     */
    fun clear() {
        lastEventTimestamps.clear()
    }
}
