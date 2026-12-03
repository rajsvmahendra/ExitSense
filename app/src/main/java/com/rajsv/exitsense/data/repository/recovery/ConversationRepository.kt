package com.rajsv.exitsense.data.repository.recovery

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.rajsv.exitsense.data.model.recovery.Conversation
import com.rajsv.exitsense.data.model.recovery.ConversationStatus
import com.rajsv.exitsense.data.model.recovery.LostAndFoundPost
import com.rajsv.exitsense.data.model.recovery.PostStatus
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Abstraction for Recovery conversation operations to enable deterministic JVM unit testing.
 */
interface ConversationGateway {
    suspend fun getConversation(conversationId: String): Result<Conversation?>
    fun observeConversation(conversationId: String): Flow<Conversation?>
    fun observeUserConversations(userId: String): Flow<List<Conversation>>
    suspend fun findConversationForPost(postId: String, currentUid: String): Result<Conversation?>
    suspend fun getOrCreateConversation(
        post: LostAndFoundPost,
        currentUid: String,
        currentPublicId: String
    ): Result<String>
    suspend fun closeConversation(conversationId: String): Result<Unit>
}

/**
 * Production Cloud Firestore repository for in-app recovery conversations.
 *
 * Interacts with collection: conversations/{conversationId}
 */
class ConversationRepository(
    private val firestoreInstance: FirebaseFirestore? = null
) : ConversationGateway {
    private val firestore: FirebaseFirestore
        get() = firestoreInstance ?: FirebaseFirestore.getInstance()

    private val conversationsCollection
        get() = firestore.collection("conversations")

    /**
     * Creates or updates a conversation between participants in Cloud Firestore.
     * Enforces that postId and at least one participant UID are present.
     * Uses server-authoritative FieldValue.serverTimestamp() for timestamps.
     */
    suspend fun createConversation(conversation: Conversation): Result<String> {
        return try {
            if (conversation.postId.isBlank()) {
                return Result.failure(IllegalArgumentException("postId cannot be blank"))
            }
            if (conversation.participantUids.isEmpty()) {
                return Result.failure(IllegalArgumentException("participantUids cannot be empty"))
            }

            val docRef = if (conversation.conversationId.isNotBlank()) {
                conversationsCollection.document(conversation.conversationId)
            } else {
                conversationsCollection.document()
            }
            val conversationId = docRef.id

            val convMap = hashMapOf<String, Any?>(
                "conversationId" to conversationId,
                "postId" to conversation.postId,
                "participantUids" to conversation.participantUids,
                "participantPublicIds" to conversation.participantPublicIds,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
                "status" to conversation.status.name,
                "lastMessage" to null,
                "lastMessageTimestamp" to null,
                "lastMessageSenderUid" to null,
                "lastMessageId" to null
            )

            docRef.set(convMap).await()
            Result.success(conversationId)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Retrieves a single conversation by ID.
     */
    override suspend fun getConversation(conversationId: String): Result<Conversation?> {
        return try {
            if (conversationId.isBlank()) {
                return Result.failure(IllegalArgumentException("conversationId cannot be blank"))
            }
            val snapshot = conversationsCollection.document(conversationId).get().await()
            val data = snapshot.data
            val conv = if (snapshot.exists() && data != null) {
                Conversation.fromDocument(snapshot.id, data)
            } else {
                null
            }
            Result.success(conv)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Observes a conversation in real-time.
     */
    override fun observeConversation(conversationId: String): Flow<Conversation?> = callbackFlow {
        if (conversationId.isBlank()) {
            trySend(null)
            close()
            return@callbackFlow
        }

        val registration = conversationsCollection.document(conversationId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val data = snapshot?.data
                val conv = if (snapshot != null && snapshot.exists() && data != null) {
                    Conversation.fromDocument(snapshot.id, data)
                } else {
                    null
                }
                trySend(conv)
            }

        awaitClose { registration.remove() }
    }

    /**
     * Real-time observation of all conversations where the specified user is a participant.
     * Uses whereArrayContains("participantUids", userId) and sorts newest first.
     */
    override fun observeUserConversations(userId: String): Flow<List<Conversation>> = callbackFlow {
        if (userId.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val registration = conversationsCollection
            .whereArrayContains("participantUids", userId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val convs = snapshot?.documents?.mapNotNull { doc ->
                    val data = doc.data
                    if (data != null) Conversation.fromDocument(doc.id, data) else null
                }?.sortedByDescending { it.updatedAt } ?: emptyList()

                trySend(convs)
            }

        awaitClose { registration.remove() }
    }

    /**
     * Searches existing conversations where [currentUid] is a participant for one tied to [postId].
     * Uses `whereArrayContains("participantUids", currentUid)` to satisfy `allow read` rules
     * without failing on nonexistent document reads or requiring composite indexes.
     */
    override suspend fun findConversationForPost(postId: String, currentUid: String): Result<Conversation?> {
        return try {
            if (postId.isBlank()) {
                return Result.failure(IllegalArgumentException("postId cannot be blank"))
            }
            if (currentUid.isBlank()) {
                return Result.failure(IllegalArgumentException("currentUid cannot be blank"))
            }
            val snapshot = conversationsCollection
                .whereArrayContains("participantUids", currentUid)
                .get()
                .await()

            val match = snapshot.documents
                .mapNotNull { doc -> doc.data?.let { Conversation.fromDocument(doc.id, it) } }
                .filter { it.postId == postId }
                .sortedWith(
                    compareBy<Conversation> { if (it.status == ConversationStatus.ACTIVE) 0 else 1 }
                        .thenByDescending { it.updatedAt }
                )
                .firstOrNull()

            Result.success(match)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Returns an existing conversation for ([post], [currentUid]) or creates one deterministically.
     * Prevents self-contact and duplicate conversations for the same post and initiating user.
     */
    override suspend fun getOrCreateConversation(
        post: LostAndFoundPost,
        currentUid: String,
        currentPublicId: String
    ): Result<String> {
        return try {
            if (post.id.isBlank()) {
                return Result.failure(IllegalArgumentException("postId cannot be blank"))
            }
            if (currentUid.isBlank()) {
                return Result.failure(IllegalArgumentException("currentUid cannot be blank"))
            }
            if (currentPublicId.trim().length < 5) {
                return Result.failure(IllegalArgumentException("currentPublicId must be provisioned before messaging"))
            }
            if (post.isOwner(currentUid)) {
                return Result.failure(IllegalArgumentException("Cannot start a conversation on your own post"))
            }
            if (post.status != PostStatus.ACTIVE && post.status != PostStatus.IN_CONTACT) {
                return Result.failure(IllegalStateException("Post is ${post.status.name} and no longer accepts new conversations"))
            }

            val existingResult = findConversationForPost(post.id, currentUid)
            if (existingResult.isFailure) {
                return Result.failure(existingResult.exceptionOrNull() ?: IllegalStateException("Conversation lookup failed"))
            }
            existingResult.getOrNull()?.let { existing ->
                return Result.success(existing.conversationId)
            }

            val deterministicId = deterministicConversationId(post.id, currentUid)
            val newConv = Conversation(
                conversationId = deterministicId,
                postId = post.id,
                participantUids = listOf(post.createdByUid, currentUid),
                participantPublicIds = listOf(post.creatorPublicId, currentPublicId.trim()),
                status = ConversationStatus.ACTIVE
            )

            val createResult = createConversation(newConv)
            if (createResult.isSuccess) {
                return createResult
            }

            // Concurrent tap recovery: if deterministic document was just created by another call,
            // re-query to return the existing conversation instead of failing.
            val retryLookup = findConversationForPost(post.id, currentUid).getOrNull()
            if (retryLookup != null) {
                Result.success(retryLookup.conversationId)
            } else {
                createResult
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Transitions an existing conversation to CLOSED using FieldValue.serverTimestamp().
     * Note: Firestore security rules permit CLOSED only when the linked post is RETURNED or CLOSED.
     */
    override suspend fun closeConversation(conversationId: String): Result<Unit> {
        return try {
            if (conversationId.isBlank()) {
                return Result.failure(IllegalArgumentException("conversationId cannot be blank"))
            }
            val updates = mapOf<String, Any?>(
                "status" to ConversationStatus.CLOSED.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            conversationsCollection.document(conversationId).update(updates).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        /**
         * Builds a deterministic 1:1 conversation ID scoped to ([postId], [initiatorUid]).
         */
        fun deterministicConversationId(postId: String, initiatorUid: String): String {
            return "${postId.trim()}_${initiatorUid.trim()}"
        }
    }
}
