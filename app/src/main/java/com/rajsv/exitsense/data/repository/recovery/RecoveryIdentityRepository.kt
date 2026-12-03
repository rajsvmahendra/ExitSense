package com.rajsv.exitsense.data.repository.recovery

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.rajsv.exitsense.data.repository.tourist.TouristIdRepository
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.tasks.await

/**
 * Verified public Recovery Network identity for the currently signed-in Firebase user.
 * [uid] is strictly internal for Firestore ownership & participant checks and must never be rendered in UI.
 */
data class RecoveryIdentity(
    val uid: String,
    val publicId: String,
    val maskedPublicId: String,
    val displayName: String
)

sealed class RecoveryIdentityResult {
    object UnauthenticatedGuest : RecoveryIdentityResult()
    data class Ready(val identity: RecoveryIdentity) : RecoveryIdentityResult()
    data class Error(val message: String, val cause: Throwable? = null) : RecoveryIdentityResult()
}

/**
 * Safe auth metadata snapshot containing no OAuth tokens, emails, or sensitive personal data.
 */
internal data class AuthIdentitySnapshot(
    val uid: String,
    val isAnonymous: Boolean,
    val displayName: String?,
    val providers: List<String>
)

internal data class UserProfileSnapshot(
    val exists: Boolean,
    val publicId: String?,
    val displayName: String?,
    val hasCreatedAt: Boolean
)

internal sealed class PublicIdReservationLookup {
    object OwnedByUser : PublicIdReservationLookup()
    object OwnedByOther : PublicIdReservationLookup()
    object MissingOrUnreadable : PublicIdReservationLookup()
}

internal sealed class PublicIdReserveOutcome {
    object Reserved : PublicIdReserveOutcome()
    object AlreadyOwnedByCaller : PublicIdReserveOutcome()
    object TakenByOther : PublicIdReserveOutcome()
    data class Failed(val error: Exception) : PublicIdReserveOutcome()
}

internal interface IdentityProvisioningBackend {
    suspend fun getAuthenticatedUserSnapshot(): AuthIdentitySnapshot?
    suspend fun getUserProfile(uid: String): UserProfileSnapshot
    suspend fun lookupPublicIdReservation(uid: String, publicId: String): PublicIdReservationLookup
    suspend fun tryReservePublicId(uid: String, candidate: String): PublicIdReserveOutcome
    suspend fun createUserProfile(uid: String, publicId: String, displayName: String)
    suspend fun backfillUserProfile(uid: String, publicId: String, displayName: String, hasCreatedAt: Boolean)
}

/**
 * Abstraction for Recovery Network authentication checking and Public ID provisioning,
 * enabling deterministic JVM unit testing without live Firebase initialization.
 */
interface RecoveryIdentityGateway {
    fun isFirebaseSignedIn(): Boolean
    suspend fun ensureProvisionedIdentity(context: Context?): RecoveryIdentityResult
}

internal class IdentityStepException(
    val stepDescription: String,
    val collectionPath: String,
    val operation: String,
    cause: Throwable
) : Exception(cause.message, cause)

/**
 * Provisions and resolves the caller's unique `/public_ids/{publicId}` reservation and
 * `/users/{uid}` profile required by Firestore security rules.
 *
 * Privacy & Compatibility:
 * - Guest or anonymous sessions return [RecoveryIdentityResult.UnauthenticatedGuest]
 *   without touching Firestore or altering existing guest app behavior.
 * - Reuses existing local [TouristIdRepository] `publicId` if unclaimed, preventing unnecessary ID churn.
 * - Preserves existing `/users/{uid}` profiles and backfills missing `publicId` without overwriting `createdAt`.
 * - Never writes private email, phone, nationality, or emergency contact fields to Firestore.
 */
class RecoveryIdentityRepository internal constructor(
    private val firebaseAuthInstance: FirebaseAuth? = null,
    private val firestoreInstance: FirebaseFirestore? = null,
    private val customBackend: IdentityProvisioningBackend? = null
) : RecoveryIdentityGateway {

    constructor(
        firebaseAuthInstance: FirebaseAuth? = null,
        firestoreInstance: FirebaseFirestore? = null
    ) : this(firebaseAuthInstance, firestoreInstance, null)

    private val firebaseAuth: FirebaseAuth
        get() = firebaseAuthInstance ?: FirebaseAuth.getInstance()

    private val firestore: FirebaseFirestore
        get() = firestoreInstance ?: FirebaseFirestore.getInstance()

    private val backend: IdentityProvisioningBackend by lazy {
        customBackend ?: FirebaseIdentityProvisioningBackend(firebaseAuth, firestore)
    }

    /**
     * Returns whether a non-anonymous authenticated Firebase user is currently active.
     */
    override fun isFirebaseSignedIn(): Boolean {
        val user = runCatching { firebaseAuth.currentUser }.getOrNull() ?: return false
        return !user.isAnonymous && user.uid.isNotBlank()
    }

    /**
     * Ensures the authenticated Firebase user has both a `/public_ids/{publicId}` reservation
     * and a matching `/users/{uid}` document before performing Recovery Network writes.
     */
    override suspend fun ensureProvisionedIdentity(context: Context?): RecoveryIdentityResult {
        if (customBackend == null && firebaseAuthInstance == null && firestoreInstance == null) {
            val quickCheck = runCatching { firebaseAuth.currentUser }.getOrNull()
            if (quickCheck == null || quickCheck.isAnonymous || quickCheck.uid.isBlank()) {
                safeLogD("Auth check: no permanent signed-in user (guest mode)")
                return RecoveryIdentityResult.UnauthenticatedGuest
            }
        }

        val authSnap = try {
            backend.getAuthenticatedUserSnapshot()
        } catch (e: Exception) {
            safeLogW("Auth token readiness check failed: ${e::class.java.simpleName}")
            return mapStepFailure("verifying your Firebase session", e)
        }

        if (authSnap == null || authSnap.isAnonymous || authSnap.uid.isBlank()) {
            safeLogD("Auth check returned guest/anonymous session (anonymous=${authSnap?.isAnonymous})")
            return RecoveryIdentityResult.UnauthenticatedGuest
        }

        val uid = authSnap.uid
        val uidTail = uid.takeLast(4)
        safeLogD("Auth verified: uidTail=...$uidTail, providers=${authSnap.providers}")

        return try {
            val safeName = sanitizeDisplayName(authSnap.displayName)
            safeLogD("Step 1: GET /users/...$uidTail")
            val userProfile = runStep("reading your Recovery profile (/users)", "users", "GET") {
                backend.getUserProfile(uid)
            }
            safeLogD(
                "Step 1 OK: exists=${userProfile.exists}, hasValidPublicId=${isValidPublicId(userProfile.publicId)}"
            )

            if (userProfile.exists && isValidPublicId(userProfile.publicId)) {
                val existingPublicId = userProfile.publicId!!.trim()
                val existingDisplayName = sanitizeDisplayName(userProfile.displayName ?: safeName)
                safeLogD("Step 2: verify reservation public_ids/${maskPublicId(existingPublicId)}")
                val reservationVerified = ensureReservationMatchesUser(uid, existingPublicId)
                if (reservationVerified) {
                    safeLogD("Identity ready (existing profile): ${maskPublicId(existingPublicId)}")
                    return RecoveryIdentityResult.Ready(
                        RecoveryIdentity(
                            uid = uid,
                            publicId = existingPublicId,
                            maskedPublicId = maskPublicId(existingPublicId),
                            displayName = existingDisplayName
                        )
                    )
                } else {
                    safeLogW("Public ID reservation ownership mismatch for existing profile")
                    return RecoveryIdentityResult.Error(
                        "Your ExitSense Public ID reservation conflicts with an existing account record. Please contact support or sign out and back in."
                    )
                }
            }

            // New user or legacy /users/{uid} missing publicId: reuse local Digital Tourist ID if available.
            val localTouristId = context?.let { ctx ->
                runCatching {
                    TouristIdRepository.getTouristId(ctx).firstOrNull()
                }.getOrNull()
            }
            val preferredCandidate = localTouristId?.publicId?.takeIf { isValidPublicId(it) }

            safeLogD("Step 3: reserving /public_ids candidate (hasLocalCandidate=${preferredCandidate != null})")
            val reservedPublicId = reserveWithRetry(
                preferredPublicId = preferredCandidate,
                maxAttempts = MAX_RESERVATION_ATTEMPTS,
                tryReserve = { candidate ->
                    when (val outcome = runStep("reserving your ExitSense Public ID (/public_ids)", "public_ids", "SET") {
                        backend.tryReservePublicId(uid, candidate)
                    }) {
                        PublicIdReserveOutcome.Reserved,
                        PublicIdReserveOutcome.AlreadyOwnedByCaller -> true
                        PublicIdReserveOutcome.TakenByOther -> false
                        is PublicIdReserveOutcome.Failed -> throw outcome.error
                    }
                },
                generateCandidate = { TouristIdRepository.generatePublicId() }
            ) ?: return RecoveryIdentityResult.Error(
                "Could not reserve a unique ExitSense Public ID after multiple attempts. Please tap Retry."
            )

            if (userProfile.exists) {
                safeLogD("Step 4: backfill existing /users/...$uidTail with ${maskPublicId(reservedPublicId)}")
                runStep("updating your Recovery profile (/users)", "users", "UPDATE") {
                    backend.backfillUserProfile(
                        uid = uid,
                        publicId = reservedPublicId,
                        displayName = sanitizeDisplayName(userProfile.displayName ?: safeName),
                        hasCreatedAt = userProfile.hasCreatedAt
                    )
                }
            } else {
                safeLogD("Step 4: create new /users/...$uidTail with ${maskPublicId(reservedPublicId)}")
                runStep("creating your Recovery profile (/users)", "users", "CREATE") {
                    backend.createUserProfile(
                        uid = uid,
                        publicId = reservedPublicId,
                        displayName = safeName
                    )
                }
            }

            safeLogD("Identity ready (provisioned): ${maskPublicId(reservedPublicId)}")
            RecoveryIdentityResult.Ready(
                RecoveryIdentity(
                    uid = uid,
                    publicId = reservedPublicId,
                    maskedPublicId = maskPublicId(reservedPublicId),
                    displayName = safeName
                )
            )
        } catch (e: IdentityStepException) {
            val rootCause = e.cause ?: e
            val code = (rootCause as? FirebaseFirestoreException)?.code?.name ?: rootCause::class.java.simpleName
            safeLogW("Identity failed at op=${e.operation} path=${e.collectionPath} code=$code msg=${rootCause.message}")
            mapStepFailure(e.stepDescription, rootCause)
        } catch (e: Exception) {
            safeLogW("Identity failed unexpectedly: ${e::class.java.simpleName} msg=${e.message}")
            mapStepFailure("verifying your Recovery identity", e)
        }
    }

    private suspend fun ensureReservationMatchesUser(uid: String, publicId: String): Boolean {
        val lookup = runStep("verifying your Public ID reservation (/public_ids)", "public_ids", "GET") {
            backend.lookupPublicIdReservation(uid, publicId)
        }
        return when (lookup) {
            PublicIdReservationLookup.OwnedByUser -> true
            PublicIdReservationLookup.OwnedByOther -> false
            PublicIdReservationLookup.MissingOrUnreadable -> {
                safeLogD("Reservation missing or unreadable on GET; attempting idempotent create/claim")
                when (val outcome = runStep("verifying your Public ID reservation (/public_ids)", "public_ids", "SET") {
                    backend.tryReservePublicId(uid, publicId)
                }) {
                    PublicIdReserveOutcome.Reserved,
                    PublicIdReserveOutcome.AlreadyOwnedByCaller -> true
                    PublicIdReserveOutcome.TakenByOther -> false
                    is PublicIdReserveOutcome.Failed -> throw outcome.error
                }
            }
        }
    }

    private suspend inline fun <T> runStep(
        stepDescription: String,
        collectionPath: String,
        operation: String,
        block: () -> T
    ): T {
        return try {
            block()
        } catch (e: IdentityStepException) {
            throw e
        } catch (e: Exception) {
            throw IdentityStepException(stepDescription, collectionPath, operation, e)
        }
    }

    companion object {
        private const val TAG = "RecoveryIdentityRepo"
        const val MAX_RESERVATION_ATTEMPTS = 5

        internal fun mapStepFailure(stepDescription: String, error: Throwable): RecoveryIdentityResult {
            val firestoreEx = error as? FirebaseFirestoreException
            if (firestoreEx?.code == FirebaseFirestoreException.Code.UNAUTHENTICATED) {
                return RecoveryIdentityResult.UnauthenticatedGuest
            }
            if (firestoreEx?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                return RecoveryIdentityResult.Error(
                    message = "Cloud Firestore denied permission while $stepDescription. Verify that Firestore security rules for project exitsense-545c8a7d are deployed and you are signed in with Google, then tap Retry.",
                    cause = error
                )
            }
            if (error is FirebaseNetworkException ||
                firestoreEx?.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
                firestoreEx?.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED
            ) {
                return RecoveryIdentityResult.Error(
                    message = "Unable to reach Cloud Firestore while $stepDescription. Check your internet connection and tap Retry.",
                    cause = error
                )
            }
            return RecoveryIdentityResult.Error(
                message = "Failed while $stepDescription (${error.localizedMessage ?: error::class.java.simpleName}).",
                cause = error
            )
        }

        private fun safeLogD(msg: String) {
            runCatching { Log.d(TAG, msg) }
        }

        private fun safeLogW(msg: String) {
            runCatching { Log.w(TAG, msg) }
        }

        fun isValidPublicId(publicId: String?): Boolean {
            val clean = publicId?.trim() ?: return false
            return clean.length >= 5
        }

        /**
         * Formats a public ExitSense ID for display without exposing UIDs or contact details
         * (e.g. `"EXT-2026-X89K2"` -> `"EXT-••89K2"`).
         */
        fun maskPublicId(publicId: String): String {
            val clean = publicId.trim()
            if (clean.length <= 4) return "EXT-••••"
            val suffix = clean.takeLast(4)
            return "EXT-••$suffix"
        }

        /**
         * Sanitizes display name so email addresses or blanks are never published to public posts.
         */
        fun sanitizeDisplayName(rawName: String?): String {
            val trimmed = rawName?.trim().orEmpty()
            if (trimmed.isBlank() || trimmed.contains("@")) {
                return "ExitSense User"
            }
            return trimmed.take(100)
        }

        /**
         * Deterministic, unit-testable collision-retry loop for reserving a unique public ID.
         */
        suspend fun reserveWithRetry(
            preferredPublicId: String?,
            maxAttempts: Int = MAX_RESERVATION_ATTEMPTS,
            tryReserve: suspend (String) -> Boolean,
            generateCandidate: () -> String
        ): String? {
            if (maxAttempts <= 0) return null
            val tried = HashSet<String>()

            for (attempt in 0 until maxAttempts) {
                var candidate = if (attempt == 0 && isValidPublicId(preferredPublicId)) {
                    preferredPublicId!!.trim()
                } else {
                    generateCandidate().trim()
                }
                if (!isValidPublicId(candidate) || !tried.add(candidate)) {
                    candidate = generateCandidate().trim()
                    if (!isValidPublicId(candidate)) continue
                    tried.add(candidate)
                }
                if (tryReserve(candidate)) {
                    return candidate
                }
            }
            return null
        }
    }
}

private class FirebaseIdentityProvisioningBackend(
    private val firebaseAuth: FirebaseAuth,
    private val firestore: FirebaseFirestore
) : IdentityProvisioningBackend {

    override suspend fun getAuthenticatedUserSnapshot(): AuthIdentitySnapshot? {
        val currentUser = runCatching { firebaseAuth.currentUser }.getOrNull() ?: return null
        if (!currentUser.isAnonymous && currentUser.uid.isNotBlank()) {
            // Ensure Firebase Auth ID token is ready before issuing owner-restricted Firestore calls.
            runCatching { currentUser.getIdToken(false).await() }
        }
        val providers = currentUser.providerData
            .mapNotNull { it.providerId }
            .filter { it != "firebase" }
        return AuthIdentitySnapshot(
            uid = currentUser.uid,
            isAnonymous = currentUser.isAnonymous,
            displayName = currentUser.displayName,
            providers = providers
        )
    }

    override suspend fun getUserProfile(uid: String): UserProfileSnapshot {
        val snap = firestore.collection("users").document(uid).get().await()
        return if (snap.exists()) {
            UserProfileSnapshot(
                exists = true,
                publicId = snap.getString("publicId"),
                displayName = snap.getString("displayName"),
                hasCreatedAt = snap.get("createdAt") != null
            )
        } else {
            UserProfileSnapshot(
                exists = false,
                publicId = null,
                displayName = null,
                hasCreatedAt = false
            )
        }
    }

    override suspend fun lookupPublicIdReservation(uid: String, publicId: String): PublicIdReservationLookup {
        val docRef = firestore.collection("public_ids").document(publicId)
        val snap = try {
            docRef.get().await()
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                // Under owner-only /public_ids rules, missing doc OR another user's doc both return PERMISSION_DENIED on get.
                return PublicIdReservationLookup.MissingOrUnreadable
            }
            throw e
        }
        if (!snap.exists()) return PublicIdReservationLookup.MissingOrUnreadable
        return if (snap.getString("uid") == uid) {
            PublicIdReservationLookup.OwnedByUser
        } else {
            PublicIdReservationLookup.OwnedByOther
        }
    }

    override suspend fun tryReservePublicId(uid: String, candidate: String): PublicIdReserveOutcome {
        val docRef = firestore.collection("public_ids").document(candidate)
        val payload = hashMapOf<String, Any?>(
            "uid" to uid,
            "createdAt" to FieldValue.serverTimestamp()
        )
        return try {
            docRef.set(payload).await()
            PublicIdReserveOutcome.Reserved
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                e.code == FirebaseFirestoreException.Code.ALREADY_EXISTS
            ) {
                // Check if caller already owns this exact publicId; if owned by another user or rules block all writes,
                // verify carefully so real rules lockouts propagate clearly instead of masking everything as "taken".
                try {
                    val existing = docRef.get().await()
                    when {
                        existing.exists() && existing.getString("uid") == uid -> PublicIdReserveOutcome.AlreadyOwnedByCaller
                        existing.exists() -> PublicIdReserveOutcome.TakenByOther
                        else -> PublicIdReserveOutcome.Failed(e)
                    }
                } catch (readErr: FirebaseFirestoreException) {
                    // Under strict rules, reading another user's /public_ids/{id} throws PERMISSION_DENIED;
                    // treat as taken so reserveWithRetry checks next candidate cleanly.
                    if (readErr.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        PublicIdReserveOutcome.TakenByOther
                    } else {
                        PublicIdReserveOutcome.Failed(readErr)
                    }
                }
            } else {
                PublicIdReserveOutcome.Failed(e)
            }
        }
    }

    override suspend fun createUserProfile(uid: String, publicId: String, displayName: String) {
        val payload = hashMapOf<String, Any?>(
            "userId" to uid,
            "uid" to uid,
            "publicId" to publicId,
            "displayName" to displayName,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        firestore.collection("users").document(uid).set(payload).await()
    }

    override suspend fun backfillUserProfile(
        uid: String,
        publicId: String,
        displayName: String,
        hasCreatedAt: Boolean
    ) {
        val updates = hashMapOf<String, Any>(
            "userId" to uid,
            "uid" to uid,
            "publicId" to publicId,
            "displayName" to displayName,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (!hasCreatedAt) {
            updates["createdAt"] = FieldValue.serverTimestamp()
        }
        firestore.collection("users").document(uid).update(updates).await()
    }
}
