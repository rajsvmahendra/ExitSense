package com.rajsv.exitsense.data.repository.recovery

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.rajsv.exitsense.data.model.recovery.Message
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Interface abstracting recovery chat message operations for testability.
 */
interface MessageGateway {
    suspend fun sendMessage(conversationId: String, message: Message): Result<String>
    fun observeMessages(conversationId: String): Flow<List<Message>>
}

/**
 * Production Cloud Firestore repository for in-app recovery messages.
 *
 * Interacts with subcollection: conversations/{conversationId}/messages/{messageId}
 */
class MessageRepository(
    private val firestoreInstance: FirebaseFirestore? = null
) : MessageGateway {
    private val firestore: FirebaseFirestore
        get() = firestoreInstance ?: FirebaseFirestore.getInstance()

    private val conversationsCollection
        get() = firestore.collection("conversations")

    /**
     * Sends an individual message within a conversation.
     * Persists the message to the subcollection and updates parent conversation metadata.
     * Enforces atomic batch consistency with server-authoritative FieldValue.serverTimestamp().
     */
    override suspend fun sendMessage(conversationId: String, message: Message): Result<String> {
        return try {
            if (conversationId.isBlank()) {
                return Result.failure(IllegalArgumentException("conversationId cannot be blank"))
            }
            if (message.senderUid.isBlank()) {
                return Result.failure(IllegalArgumentException("senderUid cannot be blank"))
            }
            if (message.text.isBlank()) {
                return Result.failure(IllegalArgumentException("message text cannot be blank"))
            }
            val trimmedText = message.text.trim()
            if (trimmedText.length > MAX_MESSAGE_LENGTH) {
                return Result.failure(IllegalArgumentException("message text cannot exceed $MAX_MESSAGE_LENGTH characters"))
            }

            val messagesSubcollection = conversationsCollection
                .document(conversationId)
                .collection("messages")

            val docRef = if (message.messageId.isNotBlank()) {
                messagesSubcollection.document(message.messageId)
            } else {
                messagesSubcollection.document()
            }
            val messageId = docRef.id

            // Atomic WriteBatch: Create immutable message document and update parent conversation metadata consistently
            val batch = firestore.batch()
            val messageMap = mapOf<String, Any?>(
                "messageId" to messageId,
                "conversationId" to conversationId,
                "senderUid" to message.senderUid,
                "senderPublicId" to message.senderPublicId,
                "text" to trimmedText,
                "createdAt" to FieldValue.serverTimestamp()
            )
            batch.set(docRef, messageMap)

            val parentUpdates = mapOf<String, Any?>(
                "lastMessageId" to messageId,
                "lastMessage" to trimmedText,
                "lastMessageTimestamp" to FieldValue.serverTimestamp(),
                "lastMessageSenderUid" to message.senderUid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            batch.update(conversationsCollection.document(conversationId), parentUpdates)
            batch.commit().await()

            Result.success(messageId)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Real-time observation of messages within a conversation.
     * Emitted list is ordered chronologically by createdAt ascending.
     */
    override fun observeMessages(conversationId: String): Flow<List<Message>> = callbackFlow {
        if (conversationId.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val registration = conversationsCollection
            .document(conversationId)
            .collection("messages")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val messages = snapshot?.documents?.mapNotNull { doc ->
                    val data = doc.data
                    if (data != null) Message.fromDocument(doc.id, data) else null
                }?.sortedBy { it.createdAt } ?: emptyList()

                trySend(messages)
            }

        awaitClose { registration.remove() }
    }

    companion object {
        const val MAX_MESSAGE_LENGTH = 2000
    }
}
