package com.rajsv.exitsense.data.repository.recovery

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.rajsv.exitsense.data.model.recovery.LostAndFoundPost
import com.rajsv.exitsense.data.model.recovery.PostStatus
import com.rajsv.exitsense.data.model.recovery.PostType
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Abstraction for Lost & Found post operations to support ViewModel JVM unit testing
 * while delegating production operations to Cloud Firestore.
 */
interface LostAndFoundGateway {
    suspend fun createPost(post: LostAndFoundPost): Result<String>
    suspend fun getPost(postId: String): Result<LostAndFoundPost?>
    fun observePost(postId: String): Flow<LostAndFoundPost?>
    fun observeFeedPosts(): Flow<List<LostAndFoundPost>>
    fun observeUserPosts(userId: String): Flow<List<LostAndFoundPost>>
    suspend fun updatePost(post: LostAndFoundPost): Result<Unit>
    suspend fun updatePostStatus(postId: String, status: PostStatus): Result<Unit>
    suspend fun closePost(postId: String): Result<Unit>
    suspend fun deletePost(postId: String): Result<Unit>
}

/**
 * Production Cloud Firestore repository for Lost & Found posts.
 *
 * Interacts with collection: lost_found_posts/{postId}
 */
class LostAndFoundRepository(
    private val firestoreInstance: FirebaseFirestore? = null
) : LostAndFoundGateway {
    private val firestore: FirebaseFirestore
        get() = firestoreInstance ?: FirebaseFirestore.getInstance()

    private val postsCollection
        get() = firestore.collection("lost_found_posts")

    /**
     * Creates a new Lost & Found post in Cloud Firestore.
     * Enforces field validation, approximate coordinate rounding, clock-skew clamping on [eventTime],
     * and server-authoritative FieldValue.serverTimestamp() for createdAt and updatedAt.
     */
    override suspend fun createPost(post: LostAndFoundPost): Result<String> {
        return try {
            val cleanTitle = post.title.trim()
            val cleanCategory = post.category.trim()
            val cleanDesc = post.description.trim()
            if (cleanTitle.isBlank()) {
                return Result.failure(IllegalArgumentException("Post title cannot be blank"))
            }
            if (cleanTitle.length > MAX_TITLE_LENGTH) {
                return Result.failure(IllegalArgumentException("Post title cannot exceed $MAX_TITLE_LENGTH characters"))
            }
            if (cleanDesc.length > MAX_DESCRIPTION_LENGTH) {
                return Result.failure(IllegalArgumentException("Description cannot exceed $MAX_DESCRIPTION_LENGTH characters"))
            }
            if (cleanCategory.isBlank() || cleanCategory.length > MAX_CATEGORY_LENGTH) {
                return Result.failure(IllegalArgumentException("Invalid category"))
            }
            if (post.createdByUid.isBlank()) {
                return Result.failure(IllegalArgumentException("createdByUid (Firebase UID) cannot be blank"))
            }
            if (post.creatorPublicId.trim().length < 5) {
                return Result.failure(IllegalArgumentException("creatorPublicId must be provisioned before posting"))
            }
            if (post.location.formattedDisplayName().isBlank()) {
                return Result.failure(IllegalArgumentException("Approximate location name cannot be blank"))
            }
            if (post.eventTime <= 0L) {
                return Result.failure(IllegalArgumentException("eventTime must be positive"))
            }

            val safeEventTime = clampEventTime(post.eventTime)
            val safeLocation = post.location.toApproximate().toFirestoreMap()

            val docRef = if (post.id.isNotBlank()) {
                postsCollection.document(post.id)
            } else {
                postsCollection.document()
            }
            val postId = docRef.id

            val postMap = hashMapOf<String, Any?>(
                "id" to postId,
                "type" to post.type.name,
                "title" to cleanTitle,
                "description" to cleanDesc,
                "category" to cleanCategory,
                "imageUrls" to post.imageUrls,
                "location" to safeLocation,
                "eventTime" to safeEventTime,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
                "createdByUid" to post.createdByUid,
                "creatorPublicId" to post.creatorPublicId.trim(),
                "posterDisplayName" to post.posterDisplayName.trim().ifBlank { "ExitSense User" }.take(100),
                "status" to PostStatus.ACTIVE.name,
                "linkedPostId" to post.linkedPostId,
                "matchStatus" to post.matchStatus.name,
                "returnedByPublicId" to null,
                "returnedToPublicId" to null,
                "returnedAt" to null,
                "returnId" to null
            )

            docRef.set(postMap).await()
            Result.success(postId)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Fetches a single post snapshot by ID.
     */
    override suspend fun getPost(postId: String): Result<LostAndFoundPost?> {
        return try {
            if (postId.isBlank()) {
                return Result.failure(IllegalArgumentException("postId cannot be blank"))
            }
            val snapshot = postsCollection.document(postId).get().await()
            val data = snapshot.data
            val post = if (snapshot.exists() && data != null) {
                LostAndFoundPost.fromDocument(snapshot.id, data)
            } else {
                null
            }
            Result.success(post)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Observes a single post in real-time.
     * Emits null if post does not exist or was deleted.
     */
    override fun observePost(postId: String): Flow<LostAndFoundPost?> = callbackFlow {
        if (postId.isBlank()) {
            trySend(null)
            close()
            return@callbackFlow
        }

        val registration = postsCollection.document(postId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val data = snapshot?.data
                val post = if (snapshot != null && snapshot.exists() && data != null) {
                    LostAndFoundPost.fromDocument(snapshot.id, data)
                } else {
                    null
                }
                trySend(post)
            }

        awaitClose { registration.remove() }
    }

    /**
     * Real-time observation of all active posts (both LOST and FOUND).
     * Filtered by status == ACTIVE and sorted newest first.
     */
    fun observeActivePosts(): Flow<List<LostAndFoundPost>> = callbackFlow {
        val registration = postsCollection
            .whereEqualTo("status", PostStatus.ACTIVE.name)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val posts = snapshot?.documents?.mapNotNull { doc ->
                    val data = doc.data
                    if (data != null) LostAndFoundPost.fromDocument(doc.id, data) else null
                }?.sortedByDescending { it.createdAt } ?: emptyList()

                trySend(posts)
            }

        awaitClose { registration.remove() }
    }

    /**
     * Real-time observation of community feed posts across ACTIVE, IN_CONTACT, and RETURNED
     * statuses (excluding privately CLOSED listings). Uses a single-field `whereIn` query and
     * sorts newest first.
     */
    override fun observeFeedPosts(): Flow<List<LostAndFoundPost>> = callbackFlow {
        val registration = postsCollection
            .whereIn(
                "status",
                listOf(PostStatus.ACTIVE.name, PostStatus.IN_CONTACT.name, PostStatus.RETURNED.name)
            )
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val posts = snapshot?.documents?.mapNotNull { doc ->
                    val data = doc.data
                    if (data != null) LostAndFoundPost.fromDocument(doc.id, data) else null
                }?.sortedByDescending { it.createdAt } ?: emptyList()

                trySend(posts)
            }

        awaitClose { registration.remove() }
    }

    /**
     * Real-time observation of posts by type (LOST or FOUND).
     * Sorted newest first.
     */
    fun observePostsByType(type: PostType): Flow<List<LostAndFoundPost>> = callbackFlow {
        val registration = postsCollection
            .whereEqualTo("type", type.name)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val posts = snapshot?.documents?.mapNotNull { doc ->
                    val data = doc.data
                    if (data != null) LostAndFoundPost.fromDocument(doc.id, data) else null
                }?.sortedByDescending { it.createdAt } ?: emptyList()

                trySend(posts)
            }

        awaitClose { registration.remove() }
    }

    /**
     * Real-time observation of all posts created by a specific user (by Firebase UID).
     * Sorted newest first.
     */
    override fun observeUserPosts(userId: String): Flow<List<LostAndFoundPost>> = callbackFlow {
        if (userId.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val registration = postsCollection
            .whereEqualTo("createdByUid", userId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val posts = snapshot?.documents?.mapNotNull { doc ->
                    val data = doc.data
                    if (data != null) LostAndFoundPost.fromDocument(doc.id, data) else null
                }?.sortedByDescending { it.createdAt } ?: emptyList()

                trySend(posts)
            }

        awaitClose { registration.remove() }
    }

    /**
     * Updates an existing post. Uses FieldValue.serverTimestamp() for updatedAt and enforces
     * approximate coordinate rounding + Firestore-compliant location map keys.
     * Note: Transitioning a post to RETURNED is blocked here; use [ReturnRecordRepository.confirmReturn].
     */
    override suspend fun updatePost(post: LostAndFoundPost): Result<Unit> {
        return try {
            if (post.id.isBlank()) {
                return Result.failure(IllegalArgumentException("Cannot update post without an id"))
            }
            val cleanTitle = post.title.trim()
            val cleanCategory = post.category.trim()
            val cleanDesc = post.description.trim()
            if (cleanTitle.isBlank()) {
                return Result.failure(IllegalArgumentException("Post title cannot be blank"))
            }
            if (cleanTitle.length > MAX_TITLE_LENGTH) {
                return Result.failure(IllegalArgumentException("Post title cannot exceed $MAX_TITLE_LENGTH characters"))
            }
            if (cleanDesc.length > MAX_DESCRIPTION_LENGTH) {
                return Result.failure(IllegalArgumentException("Description cannot exceed $MAX_DESCRIPTION_LENGTH characters"))
            }
            if (cleanCategory.isBlank() || cleanCategory.length > MAX_CATEGORY_LENGTH) {
                return Result.failure(IllegalArgumentException("Invalid category"))
            }
            if (post.status == PostStatus.RETURNED) {
                return Result.failure(IllegalArgumentException("Cannot set RETURNED via updatePost; mutual confirmation is required"))
            }
            if (post.eventTime <= 0L) {
                return Result.failure(IllegalArgumentException("eventTime must be positive"))
            }

            val updates = mapOf<String, Any?>(
                "title" to cleanTitle,
                "description" to cleanDesc,
                "category" to cleanCategory,
                "imageUrls" to post.imageUrls,
                "location" to post.location.toApproximate().toFirestoreMap(),
                "eventTime" to clampEventTime(post.eventTime),
                "posterDisplayName" to post.posterDisplayName.trim().ifBlank { "ExitSense User" }.take(100),
                "status" to post.status.name,
                "linkedPostId" to post.linkedPostId,
                "matchStatus" to post.matchStatus.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            postsCollection.document(post.id).update(updates).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Updates status of an existing post. Uses FieldValue.serverTimestamp() for updatedAt.
     * Direct transition to [PostStatus.RETURNED] is rejected client-side to preserve mutual handover.
     */
    override suspend fun updatePostStatus(postId: String, status: PostStatus): Result<Unit> {
        return try {
            if (postId.isBlank()) {
                return Result.failure(IllegalArgumentException("postId cannot be blank"))
            }
            if (status == PostStatus.RETURNED) {
                return Result.failure(IllegalArgumentException("Cannot set RETURNED directly; mutual confirmation is required"))
            }
            val updates = mapOf(
                "status" to status.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            postsCollection.document(postId).update(updates).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Convenience function to close a post.
     */
    override suspend fun closePost(postId: String): Result<Unit> {
        return updatePostStatus(postId, PostStatus.CLOSED)
    }

    /**
     * Deletes a post where permitted by Firestore security rules.
     */
    override suspend fun deletePost(postId: String): Result<Unit> {
        return try {
            if (postId.isBlank()) {
                return Result.failure(IllegalArgumentException("postId cannot be blank"))
            }
            postsCollection.document(postId).delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        const val MAX_TITLE_LENGTH = 200
        const val MAX_DESCRIPTION_LENGTH = 2000
        const val MAX_CATEGORY_LENGTH = 50
        private const val CLOCK_SKEW_BUFFER_MS = 5_000L

        /**
         * Clamps client-selected [eventTimeMs] below server time tolerance so slight forward
         * device clock skew does not violate `eventTime <= request.time.toMillis()`.
         */
        fun clampEventTime(
            eventTimeMs: Long,
            nowMs: Long = System.currentTimeMillis()
        ): Long {
            val maxAllowed = (nowMs - CLOCK_SKEW_BUFFER_MS).coerceAtLeast(1L)
            return eventTimeMs.coerceIn(1L, maxAllowed)
        }
    }
}
