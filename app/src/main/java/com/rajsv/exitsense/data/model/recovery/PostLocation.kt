package com.rajsv.exitsense.data.model.recovery

import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Geographic and contextual location of a Lost or Found item.
 *
 * Privacy & Security:
 * - Public Firestore writes must use [toApproximate] + [toFirestoreMap] so coordinates are rounded
 *   and only keys permitted by `firestore.rules` (`latitude`, `longitude`, `displayName`,
 *   `accuracy`, `geohash`) are emitted.
 */
data class PostLocation(
    val latitude: Double,
    val longitude: Double,
    val displayName: String,
    val placeTag: String? = null,
    val accuracy: Double? = null,
    val geohash: String? = null
) {
    /**
     * Combines [displayName] with optional contextual [placeTag] into a single human-readable
     * approximate area string without adding non-whitelisted Firestore keys.
     */
    fun formattedDisplayName(): String {
        val base = displayName.trim()
        val tag = placeTag?.trim().orEmpty()
        return when {
            base.isEmpty() && tag.isNotEmpty() -> tag
            tag.isEmpty() || base.contains(tag, ignoreCase = true) -> base
            else -> "$base • $tag"
        }
    }

    /**
     * Returns a copy of this location with coordinates rounded to [decimals] decimal places
     * (default 2 decimals ≈ 1.1 km grid) to avoid exposing precise GPS coordinates publicly.
     */
    fun toApproximate(decimals: Int = DEFAULT_APPROX_DECIMALS): PostLocation {
        return copy(
            latitude = roundCoordinate(latitude, decimals),
            longitude = roundCoordinate(longitude, decimals),
            displayName = formattedDisplayName().ifBlank { "Approximate Area" }
        )
    }

    /**
     * Local/domain map representation preserving [placeTag] for in-app serialization round-trips.
     * For Cloud Firestore writes, use [toFirestoreMap].
     */
    fun toMap(): Map<String, Any?> = mapOf(
        "latitude" to latitude,
        "longitude" to longitude,
        "displayName" to displayName,
        "placeTag" to placeTag
    )

    /**
     * Strict Cloud Firestore representation aligned with `firestore.rules` (`isValidPostData`).
     * Never emits `placeTag` as a separate map key; folds it into `displayName` instead.
     */
    fun toFirestoreMap(): Map<String, Any?> {
        val result = linkedMapOf<String, Any?>(
            "latitude" to latitude,
            "longitude" to longitude,
            "displayName" to formattedDisplayName().ifBlank { "Approximate Area" }
        )
        accuracy?.let { result["accuracy"] = it }
        geohash?.takeIf { it.isNotBlank() }?.let { result["geohash"] = it }
        return result
    }

    companion object {
        const val DEFAULT_APPROX_DECIMALS = 2

        /**
         * Rounds a geographic coordinate to [decimals] decimal places.
         */
        fun roundCoordinate(value: Double, decimals: Int = DEFAULT_APPROX_DECIMALS): Double {
            if (value.isNaN() || value.isInfinite()) return 0.0
            val safeDecimals = decimals.coerceIn(0, 4)
            val factor = 10.0.pow(safeDecimals)
            return (value * factor).roundToLong() / factor
        }

        fun fromMap(map: Map<String, Any?>?): PostLocation? {
            if (map == null) return null
            val lat = (map["latitude"] as? Number)?.toDouble() ?: return null
            val lng = (map["longitude"] as? Number)?.toDouble() ?: return null
            val displayName = map["displayName"] as? String ?: ""
            val placeTag = map["placeTag"] as? String
            val accuracy = (map["accuracy"] as? Number)?.toDouble()
            val geohash = map["geohash"] as? String
            return PostLocation(
                latitude = lat,
                longitude = lng,
                displayName = displayName,
                placeTag = placeTag,
                accuracy = accuracy,
                geohash = geohash
            )
        }
    }
}
