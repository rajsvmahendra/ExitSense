package com.rajsv.exitsense

import com.rajsv.exitsense.data.model.recovery.Conversation
import com.rajsv.exitsense.data.model.recovery.ConversationStatus
import com.rajsv.exitsense.data.model.recovery.LostAndFoundPost
import com.rajsv.exitsense.data.model.recovery.Message
import com.rajsv.exitsense.data.model.recovery.PostLocation
import com.rajsv.exitsense.data.model.recovery.PostStatus
import com.rajsv.exitsense.data.model.recovery.PostType
import com.rajsv.exitsense.data.model.recovery.ReturnRecord
import com.rajsv.exitsense.data.model.recovery.ReturnStatus
import com.rajsv.exitsense.data.repository.recovery.ConversationGateway
import com.rajsv.exitsense.data.repository.recovery.LostAndFoundGateway
import com.rajsv.exitsense.data.repository.recovery.MessageGateway
import com.rajsv.exitsense.data.repository.recovery.RecoveryIdentity
import com.rajsv.exitsense.data.repository.recovery.ReturnRecordGateway
import com.rajsv.exitsense.ui.screens.recovery.ConversationsViewModel
import com.rajsv.exitsense.ui.screens.recovery.CreatePostViewModel
import com.rajsv.exitsense.ui.screens.recovery.HandoverRole
import com.rajsv.exitsense.ui.screens.recovery.PostDetailViewModel
import com.rajsv.exitsense.ui.screens.recovery.RecoveryChatViewModel
import com.rajsv.exitsense.ui.screens.recovery.RecoveryFeedViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

/**
 * End-to-End Two-Account Recovery Network Integration Test (Phase 3E):
 * Simulates complete multi-user workflows across Create -> Feed -> Detail -> Inbox -> Chat -> Handover.
 */
class RecoveryPhase3EE2ETest {

    private val userA = RecoveryIdentity(
        uid = "uid-user-a",
        publicId = "EXT-2026-AAAA1",
        maskedPublicId = "EXT-••AAA1",
        displayName = "Alex"
    )

    private val userB = RecoveryIdentity(
        uid = "uid-user-b",
        publicId = "EXT-2026-BBBB2",
        maskedPublicId = "EXT-••BBB2",
        displayName = "Blake"
    )

    private val userC = RecoveryIdentity(
        uid = "uid-user-c",
        publicId = "EXT-2026-CCCC3",
        maskedPublicId = "EXT-••CCC3",
        displayName = "Charlie"
    )

    private class InMemoryRecoveryBackend {
        val posts = MutableStateFlow<List<LostAndFoundPost>>(emptyList())
        val conversations = MutableStateFlow<List<Conversation>>(emptyList())
        val messages = MutableStateFlow<List<Message>>(emptyList())
        val returns = MutableStateFlow<List<ReturnRecord>>(emptyList())

        var simulateOffline = false

        val postsGateway = object : LostAndFoundGateway {
            override suspend fun createPost(post: LostAndFoundPost): Result<String> {
                if (simulateOffline) return Result.failure(RuntimeException("network offline"))
                val id = "post-${posts.value.size + 1}"
                val saved = post.copy(id = id, status = PostStatus.ACTIVE)
                posts.value = listOf(saved) + posts.value
                return Result.success(id)
            }

            override suspend fun getPost(postId: String) =
                Result.success(posts.value.firstOrNull { it.id == postId })

            override fun observePost(postId: String): Flow<LostAndFoundPost?> =
                posts.map { list -> list.firstOrNull { it.id == postId } }

            override fun observeFeedPosts(): Flow<List<LostAndFoundPost>> =
                posts.map { list ->
                    list.filter {
                        it.status == PostStatus.ACTIVE ||
                            it.status == PostStatus.IN_CONTACT ||
                            it.status == PostStatus.RETURNED
                    }
                }

            override fun observeUserPosts(userId: String): Flow<List<LostAndFoundPost>> =
                posts.map { list -> list.filter { it.createdByUid == userId } }

            override suspend fun updatePost(post: LostAndFoundPost): Result<Unit> {
                posts.value = posts.value.map { if (it.id == post.id) post else it }
                return Result.success(Unit)
            }

            override suspend fun updatePostStatus(postId: String, status: PostStatus): Result<Unit> {
                posts.value = posts.value.map { if (it.id == postId) it.copy(status = status) else it }
                return Result.success(Unit)
            }

            override suspend fun closePost(postId: String) = updatePostStatus(postId, PostStatus.CLOSED)

            override suspend fun deletePost(postId: String): Result<Unit> {
                posts.value = posts.value.filterNot { it.id == postId }
                return Result.success(Unit)
            }
        }

        val conversationsGateway = object : ConversationGateway {
            override suspend fun getConversation(conversationId: String) =
                Result.success(conversations.value.firstOrNull { it.conversationId == conversationId })

            override fun observeConversation(conversationId: String): Flow<Conversation?> =
                conversations.map { list -> list.firstOrNull { it.conversationId == conversationId } }

            override fun observeUserConversations(userId: String): Flow<List<Conversation>> =
                conversations.map { list -> list.filter { it.isParticipant(userId) } }

            override suspend fun findConversationForPost(postId: String, currentUid: String) =
                Result.success(conversations.value.firstOrNull { it.postId == postId && it.isParticipant(currentUid) })

            override suspend fun getOrCreateConversation(
                post: LostAndFoundPost,
                currentUid: String,
                currentPublicId: String
            ): Result<String> {
                if (simulateOffline) return Result.failure(RuntimeException("network offline"))
                val existing = conversations.value.firstOrNull { it.postId == post.id && it.isParticipant(currentUid) }
                if (existing != null) return Result.success(existing.conversationId)

                val convId = "${post.id}_$currentUid"
                val created = Conversation(
                    conversationId = convId,
                    postId = post.id,
                    participantUids = listOf(post.createdByUid, currentUid),
                    participantPublicIds = listOf(post.creatorPublicId, currentPublicId),
                    status = ConversationStatus.ACTIVE
                )
                conversations.value = listOf(created) + conversations.value
                posts.value = posts.value.map {
                    if (it.id == post.id && it.status == PostStatus.ACTIVE) it.copy(status = PostStatus.IN_CONTACT) else it
                }
                return Result.success(convId)
            }

            override suspend fun closeConversation(conversationId: String): Result<Unit> {
                if (simulateOffline) return Result.failure(RuntimeException("network offline"))
                conversations.value = conversations.value.map {
                    if (it.conversationId == conversationId) it.copy(status = ConversationStatus.CLOSED) else it
                }
                return Result.success(Unit)
            }
        }

        val messageGateway = object : MessageGateway {
            override suspend fun sendMessage(conversationId: String, message: Message): Result<String> {
                if (simulateOffline) return Result.failure(RuntimeException("network offline"))
                val conv = conversations.value.firstOrNull { it.conversationId == conversationId }
                    ?: return Result.failure(NoSuchElementException("Conversation missing"))
                if (!conv.isParticipant(message.senderUid)) {
                    return Result.failure(SecurityException("Unauthorized sender"))
                }
                if (conv.status != ConversationStatus.ACTIVE) {
                    return Result.failure(IllegalStateException("Conversation closed"))
                }
                val id = "msg-${messages.value.size + 1}"
                val stored = message.copy(messageId = id, conversationId = conversationId)
                messages.value = messages.value + stored
                conversations.value = conversations.value.map {
                    if (it.conversationId == conversationId) {
                        it.copy(
                            lastMessageId = id,
                            lastMessage = stored.text,
                            lastMessageSenderUid = stored.senderUid,
                            lastMessageTimestamp = stored.createdAt
                        )
                    } else it
                }
                return Result.success(id)
            }

            override fun observeMessages(conversationId: String): Flow<List<Message>> =
                messages.map { list -> list.filter { it.conversationId == conversationId } }
        }

        val returnGateway = object : ReturnRecordGateway {
            override suspend fun createReturnRecord(record: ReturnRecord): Result<String> {
                if (simulateOffline) return Result.failure(RuntimeException("network offline"))
                val id = "ret-${returns.value.size + 1}"
                val stored = record.copy(returnId = id, status = ReturnStatus.PENDING)
                returns.value = listOf(stored) + returns.value
                return Result.success(id)
            }

            override suspend fun getReturnRecord(returnId: String) =
                Result.success(returns.value.firstOrNull { it.returnId == returnId })

            override fun observeReturnRecord(returnId: String): Flow<ReturnRecord?> =
                returns.map { list -> list.firstOrNull { it.returnId == returnId } }

            override fun observeReturnRecordsForPost(postId: String, currentUid: String): Flow<List<ReturnRecord>> =
                returns.map { list ->
                    list.filter { it.postId == postId && it.isParticipant(currentUid) }
                        .sortedWith(
                            compareBy<ReturnRecord> {
                                when (it.status) {
                                    ReturnStatus.PENDING -> 0
                                    ReturnStatus.CONFIRMED -> 1
                                    ReturnStatus.CANCELLED -> 2
                                }
                            }.thenByDescending { it.updatedAt }
                        )
                }

            override suspend fun confirmReturn(
                returnId: String,
                callerUid: String,
                postId: String?,
                isPostOwner: Boolean
            ): Result<ReturnRecord> {
                if (simulateOffline) return Result.failure(RuntimeException("network offline"))
                val existing = returns.value.firstOrNull { it.returnId == returnId }
                    ?: return Result.failure(NoSuchElementException("Return record not found"))
                if (!existing.isParticipant(callerUid)) {
                    return Result.failure(SecurityException("Not participant"))
                }
                if (existing.status == ReturnStatus.CONFIRMED) return Result.success(existing)

                val repConf = existing.reporterConfirmed || callerUid == existing.reporterUid
                val findConf = existing.finderConfirmed || callerUid == existing.finderUid
                val both = repConf && findConf
                val updated = existing.copy(
                    reporterConfirmed = repConf,
                    finderConfirmed = findConf,
                    status = if (both) ReturnStatus.CONFIRMED else ReturnStatus.PENDING,
                    returnedAt = if (both) System.currentTimeMillis() else null
                )
                returns.value = returns.value.map { if (it.returnId == returnId) updated else it }
                if (both) {
                    posts.value = posts.value.map {
                        if (it.id == existing.postId) it.copy(status = PostStatus.RETURNED) else it
                    }
                }
                return Result.success(updated)
            }

            override suspend fun cancelReturn(returnId: String, callerUid: String): Result<Unit> {
                if (simulateOffline) return Result.failure(RuntimeException("network offline"))
                val existing = returns.value.firstOrNull { it.returnId == returnId }
                    ?: return Result.failure(NoSuchElementException("Return record not found"))
                if (existing.status != ReturnStatus.PENDING) {
                    return Result.failure(IllegalStateException("Not pending"))
                }
                returns.value = returns.value.map {
                    if (it.returnId == returnId) it.copy(status = ReturnStatus.CANCELLED) else it
                }
                return Result.success(Unit)
            }
        }
    }

    @Test
    fun fullLostPostEndToEndTwoAccountWorkflow_createFeedChatConfirmReturned() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val backend = InMemoryRecoveryBackend()

            // Step 1: User A creates a LOST post (photo optional)
            val createVmA = CreatePostViewModel(backend.postsGateway, scope)
            createVmA.onPostTypeSelected(PostType.LOST)
            createVmA.onTitleChanged("Blue Sony Headphones")
            createVmA.onDescriptionChanged("Left at university library desk.")
            createVmA.onCategorySelected("Electronics")
            createVmA.onAreaDetected(37.7749, -122.4194, "University Library")
            createVmA.submitPost(userA)
            yield()

            val postId = createVmA.uiState.value.savedPostId
            assertNotNull(postId)

            // Step 2: User B sees it in community feed
            val feedVmB = RecoveryFeedViewModel(backend.postsGateway, scope)
            feedVmB.startObserving(userB.uid)
            yield()
            assertEquals(1, feedVmB.uiState.value.filteredPosts.size)
            assertEquals("Blue Sony Headphones", feedVmB.uiState.value.filteredPosts.first().title)

            // Step 3: User B opens post detail & initiates contact
            val detailVmB = PostDetailViewModel(backend.postsGateway, backend.conversationsGateway, scope)
            detailVmB.observePost(postId!!, userB.uid)
            yield()
            assertFalse(detailVmB.uiState.value.isOwner)
            detailVmB.contactPoster(userB)
            yield()

            val convId = detailVmB.uiState.value.navigatedConversationId
            assertNotNull(convId)

            // Step 4: Both User A and User B see the conversation in their inboxes & open Chat
            val inboxVmA = ConversationsViewModel(backend.conversationsGateway, backend.postsGateway, scope)
            inboxVmA.startObserving(userA.uid)
            yield()
            assertEquals(1, inboxVmA.uiState.value.conversations.size)
            assertEquals(userB.maskedPublicId, inboxVmA.uiState.value.conversations.first().peerPublicIdMasked)

            val chatVmA = RecoveryChatViewModel(
                backend.conversationsGateway, backend.messageGateway, backend.postsGateway, backend.returnGateway, scope
            )
            val chatVmB = RecoveryChatViewModel(
                backend.conversationsGateway, backend.messageGateway, backend.postsGateway, backend.returnGateway, scope
            )
            chatVmA.startObserving(convId!!, userA)
            chatVmB.startObserving(convId, userB)
            yield()

            assertEquals(HandoverRole.REPORTER, chatVmA.uiState.value.currentUserRole)
            assertEquals(HandoverRole.FINDER, chatVmB.uiState.value.currentUserRole)

            // Step 5: Exchange 1:1 messages
            chatVmB.onComposerTextChanged("Found your headphones by the study tables.")
            chatVmB.sendMessage(userB)
            yield()
            chatVmA.onComposerTextChanged("Thank you! Meeting you at the help desk now.")
            chatVmA.sendMessage(userA)
            yield()

            assertEquals(2, chatVmA.uiState.value.messages.size)
            assertEquals(2, chatVmB.uiState.value.messages.size)

            // Step 6: Initiate handover, test unauthorized User C access, then mutually confirm
            val chatVmC = RecoveryChatViewModel(
                backend.conversationsGateway, backend.messageGateway, backend.postsGateway, backend.returnGateway, scope
            )
            chatVmC.startObserving(convId, userC)
            yield()
            assertTrue(chatVmC.uiState.value.isAccessDenied)
            assertTrue(chatVmC.uiState.value.messages.isEmpty())

            chatVmB.initiateHandover(userB)
            yield()
            assertEquals(ReturnStatus.PENDING, chatVmB.uiState.value.activeReturnRecord?.status)

            // Offline guard mid-confirmation preserves PENDING status
            backend.simulateOffline = true
            chatVmB.confirmHandover(userB)
            yield()
            assertTrue(chatVmB.uiState.value.isOfflineError)
            assertFalse(chatVmB.uiState.value.hasCurrentUserConfirmed)

            backend.simulateOffline = false
            chatVmB.confirmHandover(userB)
            yield()
            assertEquals(ReturnStatus.PENDING, chatVmB.uiState.value.activeReturnRecord?.status)
            assertTrue(chatVmA.uiState.value.hasPeerConfirmed)

            // User A confirms second -> CONFIRMED + RETURNED
            chatVmA.confirmHandover(userA)
            yield()
            assertEquals(ReturnStatus.CONFIRMED, chatVmA.uiState.value.activeReturnRecord?.status)
            assertEquals(PostStatus.RETURNED, chatVmA.uiState.value.linkedPost?.status)

            // Close conversation cleanly
            chatVmA.closeConversation(userA)
            yield()
            assertEquals(ConversationStatus.CLOSED, chatVmA.uiState.value.conversation?.status)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun fullFoundPostEndToEndTwoAccountWorkflow_swappedRolesAndCancelRestart() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val backend = InMemoryRecoveryBackend()

            // User B creates FOUND post
            val createVmB = CreatePostViewModel(backend.postsGateway, scope)
            createVmB.onPostTypeSelected(PostType.FOUND)
            createVmB.onTitleChanged("Transit Commuter Card")
            createVmB.onDescriptionChanged("Found near east platform turnstile.")
            createVmB.onCategorySelected("Documents")
            createVmB.onAreaDetected(37.78, -122.41, "East Platform")
            createVmB.submitPost(userB)
            yield()

            val postId = createVmB.uiState.value.savedPostId!!

            // User A discovers and contacts User B
            val detailVmA = PostDetailViewModel(backend.postsGateway, backend.conversationsGateway, scope)
            detailVmA.observePost(postId, userA.uid)
            yield()
            detailVmA.contactPoster(userA)
            yield()
            val convId = detailVmA.uiState.value.navigatedConversationId!!

            val chatVmA = RecoveryChatViewModel(
                backend.conversationsGateway, backend.messageGateway, backend.postsGateway, backend.returnGateway, scope
            )
            val chatVmB = RecoveryChatViewModel(
                backend.conversationsGateway, backend.messageGateway, backend.postsGateway, backend.returnGateway, scope
            )
            chatVmA.startObserving(convId, userA)
            chatVmB.startObserving(convId, userB)
            yield()

            // Verify FOUND post roles: User B (owner) = FINDER, User A (claimant) = REPORTER
            assertEquals(HandoverRole.REPORTER, chatVmA.uiState.value.currentUserRole)
            assertEquals(HandoverRole.FINDER, chatVmB.uiState.value.currentUserRole)

            // Initiate -> Cancel -> Restart -> Confirm by both parties
            chatVmA.initiateHandover(userA)
            yield()
            assertEquals(ReturnStatus.PENDING, chatVmA.uiState.value.activeReturnRecord?.status)

            chatVmB.cancelHandover(userB)
            yield()
            assertEquals(ReturnStatus.CANCELLED, chatVmB.uiState.value.activeReturnRecord?.status)

            chatVmB.initiateHandover(userB)
            yield()
            assertEquals(ReturnStatus.PENDING, chatVmB.uiState.value.activeReturnRecord?.status)

            chatVmA.confirmHandover(userA)
            yield()
            assertEquals(ReturnStatus.PENDING, chatVmA.uiState.value.activeReturnRecord?.status)

            chatVmB.confirmHandover(userB)
            yield()
            assertEquals(ReturnStatus.CONFIRMED, chatVmB.uiState.value.activeReturnRecord?.status)
            assertEquals(PostStatus.RETURNED, chatVmA.uiState.value.linkedPost?.status)
        } finally {
            scope.cancel()
        }
    }
}
