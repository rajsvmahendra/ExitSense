package com.rajsv.exitsense.data.model.recovery

/**
 * Domain model representing a Lost or Found post in Cloud Firestore.
 *
 * Privacy Boundaries:
 * - [createdByUid] is the internal Firebase UID used exclusively for Firestore security rules and document ownership.
 * - [creatorPublicId] is the user-facing identity (e.g., "ExitSense ID ••1842" / "EXT-2026-X89K2").
 * - Sensitive credentials (tokens, email, phone, device ID) are NEVER stored in public post fields.
 */
data class LostAndFoundPost(
    val id: String = "",
    val type: PostType,
    val title: String,
    val description: String,
    val category: String,
    val imageUrls: List<String> = emptyList(),
    val location: PostLocation,
    val eventTime: Long,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val createdByUid: String,
    val creatorPublicId: String,
    val posterDisplayName: String = "ExitSense User",
    val status: PostStatus = PostStatus.ACTIVE,
    val linkedPostId: String? = null,
    val matchStatus: MatchStatus = MatchStatus.NONE,
    val returnedByPublicId: String? = null,
    val returnedToPublicId: String? = null,
    val returnedAt: Long? = null,
    val returnId: String? = null
) {
    /**
     * Aliases matching naming conventions across ExitSense modules.
     */
    val posterUid: String get() = createdByUid
    val posterPublicId: String get() = creatorPublicId

    /**
     * Validates whether a given Firebase UID owns this post.
     */
    fun isOwner(currentUid: String?): Boolean =
        !currentUid.isNullOrBlank() && currentUid == createdByUid

    /**
     * Serializes post to a Firestore document map.
     */
    fun toDocumentMap(): Map<String, Any?> = mapOf(
        "id" to id,
        "type" to type.name,
        "title" to title,
        "description" to description,
        "category" to category,
        "imageUrls" to imageUrls,
        "location" to location.toMap(),
        "eventTime" to eventTime,
        "createdAt" to createdAt,
        "updatedAt" to updatedAt,
        "createdByUid" to createdByUid,
        "creatorPublicId" to creatorPublicId,
        "posterDisplayName" to posterDisplayName,
        "status" to status.name,
        "linkedPostId" to linkedPostId,
        "matchStatus" to matchStatus.name,
        "returnedByPublicId" to returnedByPublicId,
        "returnedToPublicId" to returnedToPublicId,
        "returnedAt" to returnedAt,
        "returnId" to returnId
    )

    companion object {
        private fun parseTime(value: Any?): Long? = when (value) {
            is Number -> value.toLong()
            is com.google.firebase.Timestamp -> value.toDate().time
            else -> null
        }

        /**
         * Safely deserializes a Firestore document snapshot data map into a [LostAndFoundPost].
         * Returns null if required schema fields are missing or corrupted.
         */
        fun fromDocument(id: String, data: Map<String, Any?>): LostAndFoundPost? {
            val typeStr = data["type"] as? String ?: return null
            val type = try {
                PostType.valueOf(typeStr)
            } catch (_: Exception) {
                return null
            }

            val title = data["title"] as? String ?: return null
            val description = data["description"] as? String ?: ""
            val category = data["category"] as? String ?: "General"

            @Suppress("UNCHECKED_CAST")
            val rawImages = data["imageUrls"] as? List<*>
            val imageUrls = rawImages?.filterIsInstance<String>() ?: emptyList()

            @Suppress("UNCHECKED_CAST")
            val locationMap = data["location"] as? Map<String, Any?>
            val location = PostLocation.fromMap(locationMap) ?: return null

            val eventTime = parseTime(data["eventTime"]) ?: 0L
            val createdAt = parseTime(data["createdAt"]) ?: System.currentTimeMillis()
            val updatedAt = parseTime(data["updatedAt"]) ?: createdAt

            val createdByUid = data["createdByUid"] as? String ?: return null
            val creatorPublicId = data["creatorPublicId"] as? String ?: ""
            val posterDisplayName = data["posterDisplayName"] as? String ?: "ExitSense User"

            val statusStr = data["status"] as? String ?: PostStatus.ACTIVE.name
            val status = try {
                PostStatus.valueOf(statusStr)
            } catch (_: Exception) {
                PostStatus.ACTIVE
            }

            val linkedPostId = data["linkedPostId"] as? String
            val matchStatusStr = data["matchStatus"] as? String ?: MatchStatus.NONE.name
            val matchStatus = try {
                MatchStatus.valueOf(matchStatusStr)
            } catch (_: Exception) {
                MatchStatus.NONE
            }

            val returnedByPublicId = data["returnedByPublicId"] as? String
            val returnedToPublicId = data["returnedToPublicId"] as? String
            val returnedAt = parseTime(data["returnedAt"])
            val returnId = data["returnId"] as? String

            return LostAndFoundPost(
                id = id,
                type = type,
                title = title,
                description = description,
                category = category,
                imageUrls = imageUrls,
                location = location,
                eventTime = eventTime,
                createdAt = createdAt,
                updatedAt = updatedAt,
                createdByUid = createdByUid,
                creatorPublicId = creatorPublicId,
                posterDisplayName = posterDisplayName,
                status = status,
                linkedPostId = linkedPostId,
                matchStatus = matchStatus,
                returnedByPublicId = returnedByPublicId,
                returnedToPublicId = returnedToPublicId,
                returnedAt = returnedAt,
                returnId = returnId
            )
        }
    }
}
