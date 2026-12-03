package com.rajsv.exitsense.data.model.recovery

/**
 * Domain model representing an individual message within an in-app conversation subcollection.
 *
 * Stored at: conversations/{conversationId}/messages/{messageId}
 */
data class Message(
    val messageId: String = "",
    val conversationId: String,
    val senderUid: String,
    val senderPublicId: String,
    val text: String,
    val createdAt: Long = System.currentTimeMillis()
) {
    /**
     * Serializes message to a Firestore document map.
     */
    fun toDocumentMap(): Map<String, Any?> = mapOf(
        "messageId" to messageId,
        "conversationId" to conversationId,
        "senderUid" to senderUid,
        "senderPublicId" to senderPublicId,
        "text" to text,
        "createdAt" to createdAt
    )

    companion object {
        private fun parseTime(value: Any?): Long? = when (value) {
            is Number -> value.toLong()
            is com.google.firebase.Timestamp -> value.toDate().time
            else -> null
        }

        /**
         * Safely deserializes a Firestore document snapshot data map into a [Message].
         */
        fun fromDocument(id: String, data: Map<String, Any?>): Message? {
            val conversationId = data["conversationId"] as? String ?: return null
            val senderUid = data["senderUid"] as? String ?: return null
            val senderPublicId = data["senderPublicId"] as? String ?: ""
            val text = data["text"] as? String ?: return null
            val createdAt = parseTime(data["createdAt"]) ?: System.currentTimeMillis()

            return Message(
                messageId = id,
                conversationId = conversationId,
                senderUid = senderUid,
                senderPublicId = senderPublicId,
                text = text,
                createdAt = createdAt
            )
        }
    }
}
