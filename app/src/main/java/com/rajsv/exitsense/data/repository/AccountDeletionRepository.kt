package com.rajsv.exitsense.data.repository

import android.content.Context
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.rajsv.exitsense.data.model.SettingsDataStore
import com.rajsv.exitsense.data.model.UserDataStore
import com.rajsv.exitsense.data.model.recovery.Conversation
import com.rajsv.exitsense.data.model.recovery.LostAndFoundPost
import com.rajsv.exitsense.data.model.recovery.PostStatus
import com.rajsv.exitsense.data.model.recovery.ReturnRecord
import com.rajsv.exitsense.data.model.recovery.ReturnStatus
import com.rajsv.exitsense.data.repository.recovery.LostAndFoundRepository
import com.rajsv.exitsense.data.repository.recovery.ReturnRecordRepository
import com.rajsv.exitsense.data.repository.safety.SafetyZonesRepository
import com.rajsv.exitsense.data.repository.tourist.TouristIdRepository
import com.rajsv.exitsense.service.GeofenceHelper
import com.rajsv.exitsense.service.safety.SafetyGeofenceHelper
import kotlinx.coroutines.tasks.await

/**
 * Outcome of an in-app user account deletion request.
 */
sealed class AccountDeletionResult {
    object Success : AccountDeletionResult()
    object RequiresReauthentication : AccountDeletionResult()
    object NoCloudAccount : AccountDeletionResult()
    data class Failure(
        val message: String,
        val isOffline: Boolean = false,
        val partialCleanupOccurred: Boolean = false
    ) : AccountDeletionResult()
}

/**
 * Low-level backend operations for [AccountDeletionRepository], extracted for deterministic
 * unit testing across orphaned-thread protection, handover cancellation, reauthentication, and offline retry.
 */
interface AccountDeletionBackend {
    fun currentUid(): String?
    fun isRecentSignInRequired(recentWindowMs: Long = RECENT_AUTH_WINDOW_MS): Boolean
    suspend fun reauthenticateWithGoogleToken(idToken: String): Result<Unit>
    suspend fun getUserConversations(uid: String): Result<List<Conversation>>
    suspend fun getUserReturnRecords(uid: String): Result<List<ReturnRecord>>
    suspend fun cancelPendingReturnRecord(returnId: String, callerUid: String): Result<Unit>
    suspend fun getUserRecoveryPosts(uid: String): Result<List<LostAndFoundPost>>
    suspend fun closeAndAnonymizeRecoveryPost(post: LostAndFoundPost): Result<Unit>
    suspend fun deleteRecoveryPost(postId: String): Result<Unit>
    suspend fun scrubUserProfilePii(uid: String): Result<Unit>
    suspend fun deleteFirebaseAuthAccount(): Result<Unit>
    suspend fun clearLocalAppData(context: Context?)

    companion object {
        const val RECENT_AUTH_WINDOW_MS = 4 * 60 * 1000L
    }
}

/**
 * Coordinates safe account deletion in alignment with Phase 3H Firestore & privacy requirements:
 * 1. Verifies Firebase session & checks recent authentication before mutating cloud state.
 * 2. Inspects all conversations and return records involving [uid] before deleting any post:
 *    - Cancels any active `PENDING` return records so handovers do not stall indefinitely.
 *    - Never deletes a post referenced by a conversation, `PENDING`/`CONFIRMED` handover, `IN_CONTACT`,
 *      or `RETURNED` status; instead safely closes `ACTIVE`/`IN_CONTACT` shared posts with `"Deleted User"`,
 *      enabling surviving peers to close or archive their conversations cleanly.
 *    - Deletes only standalone `ACTIVE`/`CLOSED` posts that have zero conversations/handovers.
 * 3. Scrubs optional PII fields on `/users/{uid}` via server-timestamped update.
 * 4. Deletes the Firebase Authentication user (catching `FirebaseAuthRecentLoginRequiredException`).
 * 5. Clears local DataStore/Room stores—including custom AI Gateway credentials via
 *    [SettingsDataStore.resetAiConfig]—ONLY after Auth and cloud steps succeed.
 */
class AccountDeletionRepository(
    private val backend: AccountDeletionBackend = FirebaseAccountDeletionBackend()
) {
    private var freshlyReauthenticated = false

    fun hasSignedInCloudAccount(): Boolean = !backend.currentUid().isNullOrBlank()

    suspend fun reauthenticateWithGoogleToken(idToken: String): Result<Unit> {
        val result = backend.reauthenticateWithGoogleToken(idToken)
        if (result.isSuccess) {
            freshlyReauthenticated = true
        }
        return result
    }

    suspend fun deleteAccount(context: Context?): AccountDeletionResult {
        val uid = backend.currentUid()?.takeIf { it.isNotBlank() }
            ?: return AccountDeletionResult.NoCloudAccount

        if (!freshlyReauthenticated && backend.isRecentSignInRequired()) {
            return AccountDeletionResult.RequiresReauthentication
        }

        // Step 1: Discover existing conversations & return records so shared posts are never orphaned
        val convResult = backend.getUserConversations(uid)
        if (convResult.isFailure) {
            val err = convResult.exceptionOrNull()
            return AccountDeletionResult.Failure(
                message = mapDeletionError(err, "Unable to inspect Recovery conversations before deletion."),
                isOffline = isOfflineThrowable(err),
                partialCleanupOccurred = false
            )
        }

        val returnResult = backend.getUserReturnRecords(uid)
        if (returnResult.isFailure) {
            val err = returnResult.exceptionOrNull()
            return AccountDeletionResult.Failure(
                message = mapDeletionError(err, "Unable to inspect handover records before deletion."),
                isOffline = isOfflineThrowable(err),
                partialCleanupOccurred = false
            )
        }

        val postsResult = backend.getUserRecoveryPosts(uid)
        if (postsResult.isFailure) {
            val err = postsResult.exceptionOrNull()
            return AccountDeletionResult.Failure(
                message = mapDeletionError(err, "Unable to verify cloud posts before deletion."),
                isOffline = isOfflineThrowable(err),
                partialCleanupOccurred = false
            )
        }

        val conversations = convResult.getOrThrow()
        val returnRecords = returnResult.getOrThrow()
        val userPosts = postsResult.getOrThrow().filter { it.createdByUid == uid }

        var partialMutationOccurred = false

        // Step 2: Cancel any in-flight PENDING return records so surviving peer sees terminal CANCELLED
        for (record in returnRecords) {
            if (record.status == ReturnStatus.PENDING && record.isParticipant(uid)) {
                val cancelRes = backend.cancelPendingReturnRecord(record.returnId, uid)
                if (cancelRes.isFailure) {
                    val err = cancelRes.exceptionOrNull()
                    return AccountDeletionResult.Failure(
                        message = mapDeletionError(err, "Could not cancel pending handover before deletion."),
                        isOffline = isOfflineThrowable(err),
                        partialCleanupOccurred = partialMutationOccurred
                    )
                }
                partialMutationOccurred = true
            }
        }

        // Any post tied to a conversation or PENDING/CONFIRMED return record must remain intact
        val protectedPostIds = buildSet {
            conversations.mapTo(this) { it.postId }
            returnRecords
                .filter { it.status == ReturnStatus.PENDING || it.status == ReturnStatus.CONFIRMED }
                .mapTo(this) { it.postId }
        }

        // Step 3: Close & anonymize shared ACTIVE/IN_CONTACT/CLOSED posts; delete only unreferenced ACTIVE/CLOSED posts
        for (post in userPosts) {
            when {
                post.status == PostStatus.RETURNED -> {
                    // Terminal handover audit evidence must remain untouched by client writes
                }

                post.status == PostStatus.IN_CONTACT || post.id in protectedPostIds -> {
                    val needsCloseOrScrub = post.status != PostStatus.CLOSED ||
                        post.posterDisplayName != DELETED_USER_LABEL
                    if (needsCloseOrScrub) {
                        val closeRes = backend.closeAndAnonymizeRecoveryPost(post)
                        if (closeRes.isFailure) {
                            val err = closeRes.exceptionOrNull()
                            return AccountDeletionResult.Failure(
                                message = mapDeletionError(err, "Could not safely close shared Recovery posts."),
                                isOffline = isOfflineThrowable(err),
                                partialCleanupOccurred = partialMutationOccurred
                            )
                        }
                        partialMutationOccurred = true
                    }
                }

                post.status == PostStatus.ACTIVE || post.status == PostStatus.CLOSED -> {
                    val delRes = backend.deleteRecoveryPost(post.id)
                    if (delRes.isFailure) {
                        val err = delRes.exceptionOrNull()
                        return AccountDeletionResult.Failure(
                            message = mapDeletionError(err, "Could not finish removing unused Recovery posts."),
                            isOffline = isOfflineThrowable(err),
                            partialCleanupOccurred = partialMutationOccurred
                        )
                    }
                    partialMutationOccurred = true
                }
            }
        }

        // Step 4: Scrub optional PII fields on /users/{uid} (users/{uid} has allow delete: false)
        val scrubResult = backend.scrubUserProfilePii(uid)
        if (scrubResult.isFailure) {
            val err = scrubResult.exceptionOrNull()
            return AccountDeletionResult.Failure(
                message = mapDeletionError(err, "Could not anonymize your cloud user profile."),
                isOffline = isOfflineThrowable(err),
                partialCleanupOccurred = partialMutationOccurred
            )
        }
        partialMutationOccurred = true

        // Step 5: Delete Firebase Authentication user
        val authDeleteRes = backend.deleteFirebaseAuthAccount()
        if (authDeleteRes.isFailure) {
            val err = authDeleteRes.exceptionOrNull()
            if (err is FirebaseAuthRecentLoginRequiredException) {
                freshlyReauthenticated = false
                return AccountDeletionResult.RequiresReauthentication
            }
            return AccountDeletionResult.Failure(
                message = mapDeletionError(err, "Failed to delete your authentication account."),
                isOffline = isOfflineThrowable(err),
                partialCleanupOccurred = partialMutationOccurred
            )
        }

        // Step 6: Clear local storage, custom AI credentials, and geofences ONLY after Auth deletion succeeds
        freshlyReauthenticated = false
        backend.clearLocalAppData(context)
        return AccountDeletionResult.Success
    }

    companion object {
        const val DELETED_USER_LABEL = "Deleted User"

        internal fun isOfflineThrowable(throwable: Throwable?): Boolean = when (throwable) {
            is FirebaseNetworkException -> true
            is FirebaseFirestoreException ->
                throwable.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
                    throwable.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED
            else -> throwable?.message?.contains("network", ignoreCase = true) == true ||
                throwable?.message?.contains("offline", ignoreCase = true) == true ||
                throwable?.message?.contains("unavailable", ignoreCase = true) == true
        }

        internal fun mapDeletionError(throwable: Throwable?, fallback: String): String {
            if (isOfflineThrowable(throwable)) {
                return "You appear to be offline or unable to reach Firebase. Reconnect and retry; your account has not been deleted."
            }
            return throwable?.localizedMessage?.takeIf { it.isNotBlank() } ?: fallback
        }
    }
}

/**
 * Production Firebase + DataStore implementation of [AccountDeletionBackend].
 */
class FirebaseAccountDeletionBackend(
    private val authInstance: FirebaseAuth? = null,
    private val firestoreInstance: FirebaseFirestore? = null
) : AccountDeletionBackend {

    private val auth: FirebaseAuth
        get() = authInstance ?: FirebaseAuth.getInstance()

    private val firestore: FirebaseFirestore
        get() = firestoreInstance ?: FirebaseFirestore.getInstance()

    private val postsRepo: LostAndFoundRepository by lazy {
        LostAndFoundRepository(firestoreInstance)
    }

    private val returnRepo: ReturnRecordRepository by lazy {
        ReturnRecordRepository(firestoreInstance)
    }

    override fun currentUid(): String? = runCatching { auth.currentUser?.uid }.getOrNull()

    override fun isRecentSignInRequired(recentWindowMs: Long): Boolean {
        val lastSignIn = runCatching { auth.currentUser?.metadata?.lastSignInTimestamp }.getOrNull()
            ?: return false
        if (lastSignIn <= 0L) return false
        return (System.currentTimeMillis() - lastSignIn) > recentWindowMs
    }

    override suspend fun reauthenticateWithGoogleToken(idToken: String): Result<Unit> {
        return try {
            val user = auth.currentUser
                ?: return Result.failure(IllegalStateException("No signed-in Firebase user"))
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            user.reauthenticate(credential).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getUserConversations(uid: String): Result<List<Conversation>> {
        return try {
            val snap = firestore.collection("conversations")
                .whereArrayContains("participantUids", uid)
                .get()
                .await()
            val list = snap.documents.mapNotNull { doc ->
                doc.data?.let { Conversation.fromDocument(doc.id, it) }
            }
            Result.success(list)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getUserReturnRecords(uid: String): Result<List<ReturnRecord>> {
        return try {
            val reporterSnap = firestore.collection("return_records")
                .whereEqualTo("reporterUid", uid)
                .get()
                .await()
            val finderSnap = firestore.collection("return_records")
                .whereEqualTo("finderUid", uid)
                .get()
                .await()
            val combined = linkedMapOf<String, ReturnRecord>()
            (reporterSnap.documents + finderSnap.documents).forEach { doc ->
                doc.data?.let { data ->
                    ReturnRecord.fromDocument(doc.id, data)?.let { combined[doc.id] = it }
                }
            }
            Result.success(combined.values.toList())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun cancelPendingReturnRecord(returnId: String, callerUid: String): Result<Unit> {
        return returnRepo.cancelReturn(returnId, callerUid)
    }

    override suspend fun getUserRecoveryPosts(uid: String): Result<List<LostAndFoundPost>> {
        return try {
            val snap = firestore.collection("lost_found_posts")
                .whereEqualTo("createdByUid", uid)
                .get()
                .await()
            val list = snap.documents.mapNotNull { doc ->
                doc.data?.let { LostAndFoundPost.fromDocument(doc.id, it) }
            }
            Result.success(list)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun closeAndAnonymizeRecoveryPost(post: LostAndFoundPost): Result<Unit> {
        val anonymized = post.copy(
            status = PostStatus.CLOSED,
            posterDisplayName = AccountDeletionRepository.DELETED_USER_LABEL
        )
        return postsRepo.updatePost(anonymized)
    }

    override suspend fun deleteRecoveryPost(postId: String): Result<Unit> {
        return postsRepo.deletePost(postId)
    }

    override suspend fun scrubUserProfilePii(uid: String): Result<Unit> {
        return try {
            val docRef = firestore.collection("users").document(uid)
            val snap = docRef.get().await()
            if (snap.exists()) {
                val scrubUpdates = mapOf<String, Any?>(
                    "displayName" to AccountDeletionRepository.DELETED_USER_LABEL,
                    "name" to null,
                    "email" to null,
                    "photoUrl" to null,
                    "phoneNumber" to null,
                    "emergencyContact" to null,
                    "nationality" to null,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(scrubUpdates).await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteFirebaseAuthAccount(): Result<Unit> {
        return try {
            val user = auth.currentUser
                ?: return Result.failure(IllegalStateException("No signed-in Firebase user"))
            user.delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun clearLocalAppData(context: Context?) {
        val ctx = context ?: return
        runCatching { AuthRepository(ctx).getGoogleSignInClient().signOut().await() }
        runCatching { GeofenceHelper.removeAllGeofences(ctx) }
        runCatching { SafetyGeofenceHelper.removeAllSafetyGeofences(ctx) }
        runCatching { ItemsRepository.clearAllItems(ctx) }
        runCatching { LocationsRepository.clearAllLocations(ctx) }
        runCatching { HistoryRepository.clearHistory(ctx) }
        runCatching { SafetyZonesRepository.clearAllSafetyZones(ctx) }
        runCatching { TouristIdRepository.clearTouristId(ctx) }
        runCatching { SettingsDataStore.resetAiConfig(ctx) }
        runCatching { UserDataStore.clearAllData(ctx) }
    }
}
