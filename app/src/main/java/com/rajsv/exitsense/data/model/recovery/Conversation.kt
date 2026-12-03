package com.rajsv.exitsense.data.model.recovery

/**
 * Domain model representing a private conversation channel between post participants.
 *
 * Security & Privacy:
 * - Access is authorized strictly if the authenticated user's Firebase UID is contained in [participantUids].
 * - User-facing communication displays [participantPublicIds] (e.g. "ExitSense ID ••1842").
 * - Firebase UIDs are never exposed as the public participant identity.
 */
data class Conversation(
    val conversationId: String = "",
    val postId: String,
    val participantUids: List<String>,
    val participantPublicIds: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val status: ConversationStatus = ConversationStatus.ACTIVE,
    val lastMessage: String? = null,
    val lastMessageTimestamp: Long? = null,
    val lastMessageSenderUid: String? = null,
    val lastMessageId: String? = null
) {
    /**
     * Checks if a given Firebase UID is a participant in this conversation.
     */
    fun isParticipant(uid: String?): Boolean =
        !uid.isNullOrBlank() && participantUids.contains(uid)

    /**
     * Serializes conversation to a Firestore document map.
     */
    fun toDocumentMap(): Map<String, Any?> = mapOf(
        "conversationId" to conversationId,
        "postId" to postId,
        "participantUids" to participantUids,
        "participantPublicIds" to participantPublicIds,
        "createdAt" to createdAt,
        "updatedAt" to updatedAt,
        "status" to status.name,
        "lastMessage" to lastMessage,
        "lastMessageTimestamp" to lastMessageTimestamp,
        "lastMessageSenderUid" to lastMessageSenderUid,
        "lastMessageId" to lastMessageId
    )

    companion object {
        private fun parseTime(value: Any?): Long? = when (value) {
            is Number -> value.toLong()
            is com.google.firebase.Timestamp -> value.toDate().time
            else -> null
        }

        /**
         * Safely deserializes a Firestore document snapshot data map into a [Conversation].
         */
        fun fromDocument(id: String, data: Map<String, Any?>): Conversation? {
            val postId = data["postId"] as? String ?: return null

            @Suppress("UNCHECKED_CAST")
            val rawUids = data["participantUids"] as? List<*>
            val participantUids = rawUids?.filterIsInstance<String>() ?: return null
            if (participantUids.isEmpty()) return null

            @Suppress("UNCHECKED_CAST")
            val rawPublicIds = data["participantPublicIds"] as? List<*>
            val participantPublicIds = rawPublicIds?.filterIsInstance<String>() ?: emptyList()

            val createdAt = parseTime(data["createdAt"]) ?: System.currentTimeMillis()
            val updatedAt = parseTime(data["updatedAt"]) ?: createdAt

            val statusStr = data["status"] as? String ?: ConversationStatus.ACTIVE.name
            val status = try {
                ConversationStatus.valueOf(statusStr)
            } catch (_: Exception) {
                ConversationStatus.ACTIVE
            }

            val lastMessage = data["lastMessage"] as? String
            val lastMessageTimestamp = parseTime(data["lastMessageTimestamp"])
            val lastMessageSenderUid = data["lastMessageSenderUid"] as? String
            val lastMessageId = data["lastMessageId"] as? String

            return Conversation(
                conversationId = id,
                postId = postId,
                participantUids = participantUids,
                participantPublicIds = participantPublicIds,
                createdAt = createdAt,
                updatedAt = updatedAt,
                status = status,
                lastMessage = lastMessage,
                lastMessageTimestamp = lastMessageTimestamp,
                lastMessageSenderUid = lastMessageSenderUid,
                lastMessageId = lastMessageId
            )
        }
    }
}
