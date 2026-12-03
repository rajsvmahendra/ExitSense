package com.rajsv.exitsense.data.repository.recovery

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.rajsv.exitsense.data.model.recovery.ReturnRecord
import com.rajsv.exitsense.data.model.recovery.ReturnStatus
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Interface abstracting mutual handover/return record operations for testability.
 */
interface ReturnRecordGateway {
    suspend fun createReturnRecord(record: ReturnRecord): Result<String>
    suspend fun getReturnRecord(returnId: String): Result<ReturnRecord?>
    fun observeReturnRecord(returnId: String): Flow<ReturnRecord?>
    fun observeReturnRecordsForPost(postId: String, currentUid: String): Flow<List<ReturnRecord>>
    suspend fun confirmReturn(
        returnId: String,
        callerUid: String,
        postId: String? = null,
        isPostOwner: Boolean = false
    ): Result<ReturnRecord>
    suspend fun cancelReturn(returnId: String, callerUid: String): Result<Unit>
}

/**
 * Production Cloud Firestore repository for verified return/handover records.
 *
 * Interacts with collection: return_records/{returnId}
 */
class ReturnRecordRepository(
    private val firestoreInstance: FirebaseFirestore? = null
) : ReturnRecordGateway {
    private val firestore: FirebaseFirestore
        get() = firestoreInstance ?: FirebaseFirestore.getInstance()

    private val returnsCollection
        get() = firestore.collection("return_records")

    /**
     * Creates a new ReturnRecord in Cloud Firestore.
     * Enforces non-blank postId, distinct reporterUid and finderUid,
     * and strictly initializes mutual confirmation flags to false.
     * Uses server-authoritative FieldValue.serverTimestamp() for creation.
     */
    override suspend fun createReturnRecord(record: ReturnRecord): Result<String> {
        return try {
            if (record.postId.isBlank()) {
                return Result.failure(IllegalArgumentException("postId cannot be blank"))
            }
            if (record.reporterUid.isBlank()) {
                return Result.failure(IllegalArgumentException("reporterUid cannot be blank"))
            }
            if (record.finderUid.isBlank()) {
                return Result.failure(IllegalArgumentException("finderUid cannot be blank"))
            }
            if (record.reporterUid == record.finderUid) {
                return Result.failure(IllegalArgumentException("reporterUid and finderUid must be distinct"))
            }

            val docRef = if (record.returnId.isNotBlank()) {
                returnsCollection.document(record.returnId)
            } else {
                returnsCollection.document()
            }
            val returnId = docRef.id

            val recordMap = hashMapOf<String, Any?>(
                "returnId" to returnId,
                "postId" to record.postId,
                "reporterUid" to record.reporterUid,
                "finderUid" to record.finderUid,
                "reporterPublicId" to record.reporterPublicId,
                "finderPublicId" to record.finderPublicId,
                "reporterConfirmed" to false,
                "finderConfirmed" to false,
                "reporterConfirmedAt" to null,
                "finderConfirmedAt" to null,
                "verificationCodeHash" to record.verificationCodeHash,
                "status" to ReturnStatus.PENDING.name,
                "returnedAt" to null,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            docRef.set(recordMap).await()
            Result.success(returnId)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Retrieves a single ReturnRecord by ID.
     */
    override suspend fun getReturnRecord(returnId: String): Result<ReturnRecord?> {
        return try {
            if (returnId.isBlank()) {
                return Result.failure(IllegalArgumentException("returnId cannot be blank"))
            }
            val snapshot = returnsCollection.document(returnId).get().await()
            val data = snapshot.data
            val record = if (snapshot.exists() && data != null) {
                ReturnRecord.fromDocument(snapshot.id, data)
            } else {
                null
            }
            Result.success(record)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Observes a ReturnRecord in real-time.
     */
    override fun observeReturnRecord(returnId: String): Flow<ReturnRecord?> = callbackFlow {
        if (returnId.isBlank()) {
            trySend(null)
            close()
            return@callbackFlow
        }

        val registration = returnsCollection.document(returnId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val data = snapshot?.data
                val record = if (snapshot != null && snapshot.exists() && data != null) {
                    ReturnRecord.fromDocument(snapshot.id, data)
                } else {
                    null
                }
                trySend(record)
            }

        awaitClose { registration.remove() }
    }

    /**
     * Observes return records associated with [postId] where [currentUid] is either the
     * reporter or finder. Queries single-field owner indexes separately so Firestore security rules
     * (`reporterUid == auth.uid || finderUid == auth.uid`) authorize the query cleanly.
     */
    override fun observeReturnRecordsForPost(postId: String, currentUid: String): Flow<List<ReturnRecord>> = callbackFlow {
        if (postId.isBlank() || currentUid.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val reporterMap = linkedMapOf<String, ReturnRecord>()
        val finderMap = linkedMapOf<String, ReturnRecord>()

        fun emitMerged() {
            val combined = (reporterMap.values + finderMap.values)
                .distinctBy { it.returnId }
                .filter { it.postId == postId }
                .sortedWith(
                    compareBy<ReturnRecord> {
                        when (it.status) {
                            ReturnStatus.PENDING -> 0
                            ReturnStatus.CONFIRMED -> 1
                            ReturnStatus.CANCELLED -> 2
                        }
                    }.thenByDescending { it.updatedAt }
                )
            trySend(combined)
        }

        val reporterReg = returnsCollection
            .whereEqualTo("reporterUid", currentUid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                reporterMap.clear()
                snapshot?.documents?.forEach { doc ->
                    val data = doc.data ?: return@forEach
                    ReturnRecord.fromDocument(doc.id, data)?.let { reporterMap[doc.id] = it }
                }
                emitMerged()
            }

        val finderReg = returnsCollection
            .whereEqualTo("finderUid", currentUid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                finderMap.clear()
                snapshot?.documents?.forEach { doc ->
                    val data = doc.data ?: return@forEach
                    ReturnRecord.fromDocument(doc.id, data)?.let { finderMap[doc.id] = it }
                }
                emitMerged()
            }

        awaitClose {
            reporterReg.remove()
            finderReg.remove()
        }
    }

    /**
     * Concurrency-Safe Two-Party Mutual Return Confirmation using a Firestore Transaction.
     *
     * - Evaluates the latest state inside the transaction (concurrency/retry safe).
     * - First confirmation: The authenticated participant sets their confirmation flag and
     *   server-authoritative confirmation timestamp. The record remains in PENDING status.
     * - Duplicate attempts/retries: Idempotently preserves existing confirmation timestamps.
     * - Second confirmation: When both participants have confirmed, atomically transitions both
     *   the return record to CONFIRMED and the linked lost_found_posts document to RETURNED.
     * - All timestamp operations strictly use FieldValue.serverTimestamp().
     */
    override suspend fun confirmReturn(
        returnId: String,
        callerUid: String,
        postId: String?,
        isPostOwner: Boolean
    ): Result<ReturnRecord> {
        return try {
            if (returnId.isBlank()) {
                return Result.failure(IllegalArgumentException("returnId cannot be blank"))
            }
            if (callerUid.isBlank()) {
                return Result.failure(IllegalArgumentException("callerUid cannot be blank"))
            }

            val returnDocRef = returnsCollection.document(returnId)

            val updatedRecord = firestore.runTransaction { transaction ->
                val snapshot = transaction.get(returnDocRef)
                if (!snapshot.exists()) {
                    throw NoSuchElementException("Return record $returnId not found")
                }
                val data = snapshot.data ?: throw IllegalStateException("Return record data is empty")
                val existing = ReturnRecord.fromDocument(snapshot.id, data)
                    ?: throw IllegalStateException("Could not parse return record")

                // Terminal status: already CONFIRMED is idempotent success
                if (existing.status == ReturnStatus.CONFIRMED) {
                    return@runTransaction existing
                }

                if (existing.status != ReturnStatus.PENDING) {
                    throw IllegalStateException("Cannot confirm return record in status: ${existing.status}")
                }

                if (!existing.isParticipant(callerUid)) {
                    throw SecurityException("Caller $callerUid is not an authorized participant in return $returnId")
                }

                val targetPostId = if (!postId.isNullOrBlank()) postId else existing.postId
                val postDocRef = if (targetPostId.isNotBlank()) {
                    firestore.collection("lost_found_posts").document(targetPostId)
                } else null

                // In Firestore transactions, ALL reads must execute before any writes
                val postSnapshot = postDocRef?.let { transaction.get(it) }

                val isReporter = (callerUid == existing.reporterUid)
                val isFinder = (callerUid == existing.finderUid)

                // Concurrency & Retry Idempotency:
                // If caller already confirmed and awaiting other party, do not overwrite or modify timestamps
                if (isReporter && existing.reporterConfirmed && !existing.finderConfirmed) {
                    return@runTransaction existing
                }
                if (isFinder && existing.finderConfirmed && !existing.reporterConfirmed) {
                    return@runTransaction existing
                }

                val newReporterConfirmed = isReporter || existing.reporterConfirmed
                val newFinderConfirmed = isFinder || existing.finderConfirmed
                val bothConfirmed = newReporterConfirmed && newFinderConfirmed

                val returnUpdates = mutableMapOf<String, Any?>()
                returnUpdates["updatedAt"] = FieldValue.serverTimestamp()

                if (isReporter) {
                    returnUpdates["reporterConfirmed"] = true
                    if (!existing.reporterConfirmed) {
                        returnUpdates["reporterConfirmedAt"] = FieldValue.serverTimestamp()
                    }
                }
                if (isFinder) {
                    returnUpdates["finderConfirmed"] = true
                    if (!existing.finderConfirmed) {
                        returnUpdates["finderConfirmedAt"] = FieldValue.serverTimestamp()
                    }
                }

                if (bothConfirmed) {
                    if (postDocRef == null || postSnapshot == null || !postSnapshot.exists()) {
                        throw NoSuchElementException("Linked post $targetPostId not found")
                    }

                    returnUpdates["status"] = ReturnStatus.CONFIRMED.name
                    returnUpdates["returnedAt"] = FieldValue.serverTimestamp()

                    val postUpdates = mapOf<String, Any?>(
                        "status" to "RETURNED",
                        "returnId" to returnId,
                        "returnedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                        "returnedByPublicId" to existing.finderPublicId,
                        "returnedToPublicId" to existing.reporterPublicId
                    )
                    transaction.update(returnDocRef, returnUpdates)
                    transaction.update(postDocRef, postUpdates)
                } else {
                    transaction.update(returnDocRef, returnUpdates)
                }

                existing.copy(
                    reporterConfirmed = newReporterConfirmed,
                    finderConfirmed = newFinderConfirmed,
                    status = if (bothConfirmed) ReturnStatus.CONFIRMED else ReturnStatus.PENDING
                )
            }.await()

            Result.success(updatedRecord)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Cancels an in-progress PENDING return workflow.
     * Either participant may cancel if the exchange cannot be completed.
     * CANCELLED is a terminal state.
     */
    override suspend fun cancelReturn(returnId: String, callerUid: String): Result<Unit> {
        return try {
            if (returnId.isBlank()) {
                return Result.failure(IllegalArgumentException("returnId cannot be blank"))
            }
            if (callerUid.isBlank()) {
                return Result.failure(IllegalArgumentException("callerUid cannot be blank"))
            }

            val existing = getReturnRecord(returnId).getOrThrow()
                ?: return Result.failure(NoSuchElementException("Return record $returnId not found"))

            if (existing.status != ReturnStatus.PENDING) {
                return Result.failure(IllegalStateException("Cannot cancel return record in terminal status: ${existing.status}"))
            }

            if (!existing.isParticipant(callerUid)) {
                return Result.failure(SecurityException("Caller $callerUid is not authorized to cancel return $returnId"))
            }

            val updates = mapOf<String, Any?>(
                "status" to ReturnStatus.CANCELLED.name,
                "returnedAt" to null,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            returnsCollection.document(returnId).update(updates).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Legacy single-party status helper. Blocked by Phase 2 security rules for CONFIRMED transitions;
     * use [confirmReturn] or [cancelReturn] instead.
     */
    @Deprecated(
        message = "Single-party CONFIRMED updates are blocked by Firestore rules. Use confirmReturn() or cancelReturn().",
        replaceWith = ReplaceWith("confirmReturn(returnId, callerUid)")
    )
    suspend fun updateReturnStatus(returnId: String, status: ReturnStatus): Result<Unit> {
        return try {
            if (returnId.isBlank()) {
                return Result.failure(IllegalArgumentException("returnId cannot be blank"))
            }
            val updates = mutableMapOf<String, Any?>(
                "status" to status.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (status == ReturnStatus.CONFIRMED) {
                updates["returnedAt"] = FieldValue.serverTimestamp()
                updates["reporterConfirmed"] = true
                updates["finderConfirmed"] = true
                updates["reporterConfirmedAt"] = FieldValue.serverTimestamp()
                updates["finderConfirmedAt"] = FieldValue.serverTimestamp()
            } else if (status == ReturnStatus.CANCELLED) {
                updates["returnedAt"] = null
            }
            returnsCollection.document(returnId).update(updates).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
