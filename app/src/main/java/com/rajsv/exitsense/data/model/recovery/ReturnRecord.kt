package com.rajsv.exitsense.data.model.recovery

/**
 * Domain model representing a verified handover / return record in Cloud Firestore.
 *
 * Stored at: return_records/{returnId}
 *
 * Lifecycle:
 * PENDING -> CONFIRMED (or CANCELLED)
 *
 * Security:
 * Restricted strictly to [reporterUid] and [finderUid].
 */
data class ReturnRecord(
    val returnId: String = "",
    val postId: String,
    val reporterUid: String,
    val finderUid: String,
    val reporterPublicId: String,
    val finderPublicId: String,
    val reporterConfirmed: Boolean = false,
    val finderConfirmed: Boolean = false,
    val reporterConfirmedAt: Long? = null,
    val finderConfirmedAt: Long? = null,
    val verificationCodeHash: String? = null,
    val status: ReturnStatus = ReturnStatus.PENDING,
    val returnedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    /**
     * Checks if a given Firebase UID is either the reporter or finder in this return workflow.
     */
    fun isParticipant(uid: String?): Boolean =
        !uid.isNullOrBlank() && (uid == reporterUid || uid == finderUid)

    /**
     * Serializes return record to a Firestore document map.
     */
    fun toDocumentMap(): Map<String, Any?> = mapOf(
        "returnId" to returnId,
        "postId" to postId,
        "reporterUid" to reporterUid,
        "finderUid" to finderUid,
        "reporterPublicId" to reporterPublicId,
        "finderPublicId" to finderPublicId,
        "reporterConfirmed" to reporterConfirmed,
        "finderConfirmed" to finderConfirmed,
        "reporterConfirmedAt" to reporterConfirmedAt,
        "finderConfirmedAt" to finderConfirmedAt,
        "verificationCodeHash" to verificationCodeHash,
        "status" to status.name,
        "returnedAt" to returnedAt,
        "createdAt" to createdAt,
        "updatedAt" to updatedAt
    )

    companion object {
        private fun parseTime(value: Any?): Long? = when (value) {
            is Number -> value.toLong()
            is com.google.firebase.Timestamp -> value.toDate().time
            else -> null
        }

        /**
         * Safely deserializes a Firestore document snapshot data map into a [ReturnRecord].
         */
        fun fromDocument(id: String, data: Map<String, Any?>): ReturnRecord? {
            val postId = data["postId"] as? String ?: return null
            val reporterUid = data["reporterUid"] as? String ?: return null
            val finderUid = data["finderUid"] as? String ?: return null
            val reporterPublicId = data["reporterPublicId"] as? String ?: ""
            val finderPublicId = data["finderPublicId"] as? String ?: ""
            val verificationCodeHash = data["verificationCodeHash"] as? String

            val reporterConfirmed = data["reporterConfirmed"] as? Boolean ?: false
            val finderConfirmed = data["finderConfirmed"] as? Boolean ?: false
            val reporterConfirmedAt = parseTime(data["reporterConfirmedAt"])
            val finderConfirmedAt = parseTime(data["finderConfirmedAt"])

            val statusStr = data["status"] as? String ?: ReturnStatus.PENDING.name
            val status = try {
                ReturnStatus.valueOf(statusStr)
            } catch (_: Exception) {
                ReturnStatus.PENDING
            }

            val returnedAt = parseTime(data["returnedAt"])
            val createdAt = parseTime(data["createdAt"]) ?: System.currentTimeMillis()
            val updatedAt = parseTime(data["updatedAt"]) ?: createdAt

            return ReturnRecord(
                returnId = id,
                postId = postId,
                reporterUid = reporterUid,
                finderUid = finderUid,
                reporterPublicId = reporterPublicId,
                finderPublicId = finderPublicId,
                reporterConfirmed = reporterConfirmed,
                finderConfirmed = finderConfirmed,
                reporterConfirmedAt = reporterConfirmedAt,
                finderConfirmedAt = finderConfirmedAt,
                verificationCodeHash = verificationCodeHash,
                status = status,
                returnedAt = returnedAt,
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        }
    }
}
