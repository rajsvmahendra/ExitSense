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
import com.rajsv.exitsense.data.repository.recovery.MessageRepository
import com.rajsv.exitsense.data.repository.recovery.RecoveryIdentity
import com.rajsv.exitsense.data.repository.recovery.ReturnRecordGateway
import com.rajsv.exitsense.ui.screens.recovery.ConversationsViewModel
import com.rajsv.exitsense.ui.screens.recovery.HandoverRole
import com.rajsv.exitsense.ui.screens.recovery.RecoveryChatViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class RecoveryPhase3DViewModelTest {

    private val alice = RecoveryIdentity(
        uid = "uid-alice",
        publicId = "EXT-2026-ALIC1",
        maskedPublicId = "EXT-••LIC1",
        displayName = "Alice"
    )

    private val bob = RecoveryIdentity(
        uid = "uid-bob",
        publicId = "EXT-2026-BOB22",
        maskedPublicId = "EXT-••OB22",
        displayName = "Bob"
    )

    private val eve = RecoveryIdentity(
        uid = "uid-eve",
        publicId = "EXT-2026-EVEX9",
        maskedPublicId = "EXT-••VEX9",
        displayName = "Eve"
    )

    private val sampleLostPost = LostAndFoundPost(
        id = "post-lost-1",
        type = PostType.LOST,
        title = "Black Leather Wallet",
        description = "Lost near concourse",
        category = "Wallet & ID",
        location = PostLocation(37.77, -122.42, "Central Station"),
        eventTime = 1790856000000L,
        createdByUid = alice.uid,
        creatorPublicId = alice.publicId,
        posterDisplayName = alice.displayName,
        status = PostStatus.IN_CONTACT
    )

    private val sampleFoundPost = LostAndFoundPost(
        id = "post-found-2",
        type = PostType.FOUND,
        title = "Silver Keychain",
        description = "Found on fountain bench",
        category = "Keys",
        location = PostLocation(37.78, -122.41, "Union Square"),
        eventTime = 1790860000000L,
        createdByUid = bob.uid,
        creatorPublicId = bob.publicId,
        posterDisplayName = bob.displayName,
        status = PostStatus.ACTIVE
    )

    private val sampleConversation = Conversation(
        conversationId = "conv-1",
        postId = sampleLostPost.id,
        participantUids = listOf(alice.uid, bob.uid),
        participantPublicIds = listOf(alice.publicId, bob.publicId),
        status = ConversationStatus.ACTIVE,
        lastMessage = "Meet at info desk?",
        lastMessageTimestamp = 1790862000000L,
        lastMessageSenderUid = bob.uid
    )

    private class FakePostsGateway(initial: List<LostAndFoundPost>) : LostAndFoundGateway {
        val postsFlow = MutableStateFlow(initial)
        override suspend fun createPost(post: LostAndFoundPost) = Result.success("new-post")
        override suspend fun getPost(postId: String) = Result.success(postsFlow.value.firstOrNull { it.id == postId })
        override fun observePost(postId: String): Flow<LostAndFoundPost?> =
            postsFlow.map { list -> list.firstOrNull { it.id == postId } }
        override fun observeFeedPosts(): Flow<List<LostAndFoundPost>> = postsFlow
        override fun observeUserPosts(userId: String): Flow<List<LostAndFoundPost>> =
            postsFlow.map { list -> list.filter { it.createdByUid == userId } }
        override suspend fun updatePost(post: LostAndFoundPost) = Result.success(Unit)
        override suspend fun updatePostStatus(postId: String, status: PostStatus): Result<Unit> {
            postsFlow.value = postsFlow.value.map { if (it.id == postId) it.copy(status = status) else it }
            return Result.success(Unit)
        }
        override suspend fun closePost(postId: String) = updatePostStatus(postId, PostStatus.CLOSED)
        override suspend fun deletePost(postId: String) = Result.success(Unit)
    }

    private class FakeConversationGateway(
        initial: List<Conversation>,
        var shouldFailStream: Boolean = false,
        var shouldFailClose: Boolean = false
    ) : ConversationGateway {
        val convFlow = MutableStateFlow(initial)
        var closeCallCount = 0

        override suspend fun getConversation(conversationId: String) =
            Result.success(convFlow.value.firstOrNull { it.conversationId == conversationId })

        override fun observeConversation(conversationId: String): Flow<Conversation?> {
            if (shouldFailStream) return flow { throw RuntimeException("network offline") }
            return convFlow.map { list -> list.firstOrNull { it.conversationId == conversationId } }
        }

        override fun observeUserConversations(userId: String): Flow<List<Conversation>> {
            if (shouldFailStream) return flow { throw RuntimeException("network offline") }
            return convFlow.map { list -> list.filter { it.isParticipant(userId) } }
        }

        override suspend fun findConversationForPost(postId: String, currentUid: String) =
            Result.success(convFlow.value.firstOrNull { it.postId == postId && it.isParticipant(currentUid) })

        override suspend fun getOrCreateConversation(
            post: LostAndFoundPost,
            currentUid: String,
            currentPublicId: String
        ) = Result.success("${post.id}_$currentUid")

        override suspend fun closeConversation(conversationId: String): Result<Unit> {
            closeCallCount++
            if (shouldFailClose) return Result.failure(RuntimeException("Network unavailable"))
            convFlow.value = convFlow.value.map {
                if (it.conversationId == conversationId) it.copy(status = ConversationStatus.CLOSED) else it
            }
            return Result.success(Unit)
        }
    }

    private class FakeMessageGateway(
        initial: List<Message> = emptyList(),
        var shouldFailSend: Boolean = false
    ) : MessageGateway {
        val messagesFlow = MutableStateFlow(initial)
        val sentMessages = mutableListOf<Message>()

        override suspend fun sendMessage(conversationId: String, message: Message): Result<String> {
            if (shouldFailSend) return Result.failure(RuntimeException("Network offline"))
            val id = "msg-${sentMessages.size + 1}"
            val stored = message.copy(messageId = id, conversationId = conversationId)
            sentMessages.add(stored)
            messagesFlow.value = messagesFlow.value + stored
            return Result.success(id)
        }

        override fun observeMessages(conversationId: String): Flow<List<Message>> =
            messagesFlow.map { list -> list.filter { it.conversationId == conversationId } }
    }

    private class FakeReturnRecordGateway(
        private val postsGateway: FakePostsGateway,
        initial: List<ReturnRecord> = emptyList(),
        var shouldFailMutation: Boolean = false
    ) : ReturnRecordGateway {
        val recordsFlow = MutableStateFlow(initial)
        var createCount = 0
        var confirmCount = 0
        var cancelCount = 0

        override suspend fun createReturnRecord(record: ReturnRecord): Result<String> {
            createCount++
            if (shouldFailMutation) return Result.failure(RuntimeException("Network offline"))
            val id = record.returnId.ifBlank { "ret-$createCount" }
            val stored = record.copy(returnId = id, status = ReturnStatus.PENDING)
            recordsFlow.value = listOf(stored) + recordsFlow.value
            return Result.success(id)
        }

        override suspend fun getReturnRecord(returnId: String) =
            Result.success(recordsFlow.value.firstOrNull { it.returnId == returnId })

        override fun observeReturnRecord(returnId: String): Flow<ReturnRecord?> =
            recordsFlow.map { list -> list.firstOrNull { it.returnId == returnId } }

        override fun observeReturnRecordsForPost(postId: String, currentUid: String): Flow<List<ReturnRecord>> =
            recordsFlow.map { list ->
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
            confirmCount++
            if (shouldFailMutation) return Result.failure(RuntimeException("Network unavailable"))
            val existing = recordsFlow.value.firstOrNull { it.returnId == returnId }
                ?: return Result.failure(NoSuchElementException("Not found"))
            if (!existing.isParticipant(callerUid)) {
                return Result.failure(SecurityException("Not participant"))
            }
            if (existing.status == ReturnStatus.CONFIRMED) return Result.success(existing)

            val newReporter = existing.reporterConfirmed || (callerUid == existing.reporterUid)
            val newFinder = existing.finderConfirmed || (callerUid == existing.finderUid)
            val both = newReporter && newFinder
            val updated = existing.copy(
                reporterConfirmed = newReporter,
                finderConfirmed = newFinder,
                status = if (both) ReturnStatus.CONFIRMED else ReturnStatus.PENDING
            )
            recordsFlow.value = recordsFlow.value.map { if (it.returnId == returnId) updated else it }
            if (both) {
                postsGateway.updatePostStatus(existing.postId, PostStatus.RETURNED)
            }
            return Result.success(updated)
        }

        override suspend fun cancelReturn(returnId: String, callerUid: String): Result<Unit> {
            cancelCount++
            if (shouldFailMutation) return Result.failure(RuntimeException("Network unavailable"))
            val existing = recordsFlow.value.firstOrNull { it.returnId == returnId }
                ?: return Result.failure(NoSuchElementException("Not found"))
            if (existing.status != ReturnStatus.PENDING) {
                return Result.failure(IllegalStateException("Not pending"))
            }
            recordsFlow.value = recordsFlow.value.map {
                if (it.returnId == returnId) it.copy(status = ReturnStatus.CANCELLED) else it
            }
            return Result.success(Unit)
        }
    }

    @Test
    fun conversationsInbox_loadsAuthorizedThreads_masksPeerPublicIds_andRetriesAfterOffline() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val unrelatedConv = Conversation(
                conversationId = "conv-unrelated",
                postId = sampleFoundPost.id,
                participantUids = listOf(bob.uid, eve.uid),
                participantPublicIds = listOf(bob.publicId, eve.publicId)
            )
            val convGateway = FakeConversationGateway(
                initial = listOf(sampleConversation, unrelatedConv),
                shouldFailStream = true
            )
            val postsGateway = FakePostsGateway(listOf(sampleLostPost, sampleFoundPost))
            val vm = ConversationsViewModel(convGateway, postsGateway, customScope = scope)

            vm.startObserving(alice.uid)
            yield()

            assertTrue(vm.uiState.value.isOfflineError)
            assertNotNull(vm.uiState.value.errorMessage)

            convGateway.shouldFailStream = false
            vm.retry(alice.uid)
            yield()

            val state = vm.uiState.value
            assertFalse(state.isLoading)
            assertNull(state.errorMessage)
            assertEquals(1, state.conversations.size)

            val row = state.conversations.first()
            assertEquals("conv-1", row.conversation.conversationId)
            assertEquals("Black Leather Wallet", row.postTitle)
            assertEquals(PostType.LOST, row.postType)
            assertEquals("EXT-••OB22", row.peerPublicIdMasked)
            assertFalse(row.peerPublicIdMasked.contains("EXT-2026-"))
            assertTrue(row.isCurrentUserOwner)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun chatAccess_deniesNonParticipant_andPreventsMessageLeakage() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val convGateway = FakeConversationGateway(listOf(sampleConversation))
            val postsGateway = FakePostsGateway(listOf(sampleLostPost))
            val msgGateway = FakeMessageGateway(
                listOf(Message("m1", "conv-1", bob.uid, bob.publicId, "Private message"))
            )
            val retGateway = FakeReturnRecordGateway(postsGateway)
            val vm = RecoveryChatViewModel(convGateway, msgGateway, postsGateway, retGateway, scope)

            vm.startObserving("conv-1", eve)
            yield()

            val state = vm.uiState.value
            assertTrue(state.isAccessDenied)
            assertTrue(state.messages.isEmpty())
            assertFalse(state.canSendMessages)
            assertTrue(state.errorMessage?.contains("Access denied", ignoreCase = true) == true)

            vm.onComposerTextChanged("Should not send")
            vm.sendMessage(eve)
            yield()
            assertTrue(msgGateway.sentMessages.isEmpty())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun chatMessaging_trimsText_enforcesMaxLength_andBlocksClosedConversation() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val convGateway = FakeConversationGateway(listOf(sampleConversation))
            val postsGateway = FakePostsGateway(listOf(sampleLostPost))
            val msgGateway = FakeMessageGateway()
            val retGateway = FakeReturnRecordGateway(postsGateway)
            val vm = RecoveryChatViewModel(convGateway, msgGateway, postsGateway, retGateway, scope)

            vm.startObserving("conv-1", bob)
            yield()

            val oversized = "x".repeat(MessageRepository.MAX_MESSAGE_LENGTH + 50)
            vm.onComposerTextChanged(oversized)
            assertEquals(MessageRepository.MAX_MESSAGE_LENGTH, vm.uiState.value.composerText.length)

            vm.onComposerTextChanged("  Found your wallet at Gate 4  ")
            vm.sendMessage(bob)
            yield()

            assertEquals(1, msgGateway.sentMessages.size)
            assertEquals("Found your wallet at Gate 4", msgGateway.sentMessages.first().text)
            assertEquals("", vm.uiState.value.composerText)

            // Close conversation on stream and ensure sending is rejected
            convGateway.convFlow.value = listOf(sampleConversation.copy(status = ConversationStatus.CLOSED))
            yield()

            vm.onComposerTextChanged("Hello after close")
            vm.sendMessage(bob)
            yield()
            assertEquals(1, msgGateway.sentMessages.size)
            assertFalse(vm.uiState.value.canSendMessages)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun chatHandover_resolvesRolesAccurately_forLostAndFoundPosts() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            // 1. LOST post created by Alice; Bob responds -> Alice = REPORTER, Bob = FINDER
            val postsGateway = FakePostsGateway(listOf(sampleLostPost, sampleFoundPost))
            val convGateway = FakeConversationGateway(
                listOf(
                    sampleConversation,
                    Conversation(
                        conversationId = "conv-found",
                        postId = sampleFoundPost.id,
                        participantUids = listOf(bob.uid, alice.uid),
                        participantPublicIds = listOf(bob.publicId, alice.publicId)
                    )
                )
            )

            val vmLostAlice = RecoveryChatViewModel(
                convGateway, FakeMessageGateway(), postsGateway, FakeReturnRecordGateway(postsGateway), scope
            )
            vmLostAlice.startObserving("conv-1", alice)
            yield()
            assertEquals(HandoverRole.REPORTER, vmLostAlice.uiState.value.currentUserRole)

            // 2. FOUND post created by Bob; Alice responds -> Bob = FINDER, Alice = REPORTER
            val retGatewayFound = FakeReturnRecordGateway(postsGateway)
            val vmFoundAlice = RecoveryChatViewModel(
                convGateway, FakeMessageGateway(), postsGateway, retGatewayFound, scope
            )
            vmFoundAlice.startObserving("conv-found", alice)
            yield()
            assertEquals(HandoverRole.REPORTER, vmFoundAlice.uiState.value.currentUserRole)

            vmFoundAlice.initiateHandover(alice)
            yield()
            val created = retGatewayFound.recordsFlow.value.first()
            assertEquals(alice.uid, created.reporterUid)
            assertEquals(bob.uid, created.finderUid)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun chatHandover_twoPartyConfirmation_staysPendingOnFirst_preventsDuplicateTap_andConfirmsOnSecond() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val postsGateway = FakePostsGateway(listOf(sampleLostPost))
            val convGateway = FakeConversationGateway(listOf(sampleConversation))
            val retGateway = FakeReturnRecordGateway(postsGateway)

            val vmAlice = RecoveryChatViewModel(convGateway, FakeMessageGateway(), postsGateway, retGateway, scope)
            val vmBob = RecoveryChatViewModel(convGateway, FakeMessageGateway(), postsGateway, retGateway, scope)

            vmAlice.startObserving("conv-1", alice)
            vmBob.startObserving("conv-1", bob)
            yield()

            // Bob initiates handover
            vmBob.initiateHandover(bob)
            yield()
            assertEquals(1, retGateway.createCount)
            assertEquals(ReturnStatus.PENDING, vmBob.uiState.value.activeReturnRecord?.status)

            // Bob (Finder) confirms first -> stays PENDING, post still IN_CONTACT
            vmBob.confirmHandover(bob)
            yield()
            assertEquals(1, retGateway.confirmCount)
            assertEquals(ReturnStatus.PENDING, vmBob.uiState.value.activeReturnRecord?.status)
            assertTrue(vmBob.uiState.value.hasCurrentUserConfirmed)
            assertFalse(vmBob.uiState.value.hasPeerConfirmed)
            assertEquals(PostStatus.IN_CONTACT, vmAlice.uiState.value.linkedPost?.status)

            // Duplicate confirmation tap by Bob does not invoke gateway again
            vmBob.confirmHandover(bob)
            yield()
            assertEquals(1, retGateway.confirmCount)

            // Alice (Reporter) sees Bob's confirmation and confirms second -> CONFIRMED + RETURNED
            assertTrue(vmAlice.uiState.value.hasPeerConfirmed)
            assertFalse(vmAlice.uiState.value.hasCurrentUserConfirmed)
            vmAlice.confirmHandover(alice)
            yield()

            assertEquals(2, retGateway.confirmCount)
            assertEquals(ReturnStatus.CONFIRMED, vmAlice.uiState.value.activeReturnRecord?.status)
            assertEquals(PostStatus.RETURNED, vmAlice.uiState.value.linkedPost?.status)
            assertTrue(vmAlice.uiState.value.hasCurrentUserConfirmed)
            assertTrue(vmAlice.uiState.value.hasPeerConfirmed)

            // Closing conversation succeeds now that post is RETURNED
            vmAlice.closeConversation(alice)
            yield()
            assertEquals(1, convGateway.closeCallCount)
            assertEquals(ConversationStatus.CLOSED, vmAlice.uiState.value.conversation?.status)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun chatHandover_cancelWhilePending_transitionsCancelled_andAllowsNewHandover() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val postsGateway = FakePostsGateway(listOf(sampleLostPost))
            val convGateway = FakeConversationGateway(listOf(sampleConversation))
            val retGateway = FakeReturnRecordGateway(postsGateway)
            val vm = RecoveryChatViewModel(convGateway, FakeMessageGateway(), postsGateway, retGateway, scope)

            vm.startObserving("conv-1", bob)
            yield()

            vm.initiateHandover(bob)
            yield()
            assertEquals(ReturnStatus.PENDING, vm.uiState.value.activeReturnRecord?.status)

            vm.cancelHandover(bob)
            yield()
            assertEquals(1, retGateway.cancelCount)
            assertEquals(ReturnStatus.CANCELLED, vm.uiState.value.activeReturnRecord?.status)

            // Can initiate a fresh handover after previous one was cancelled
            vm.initiateHandover(bob)
            yield()
            assertEquals(2, retGateway.createCount)
            assertEquals(ReturnStatus.PENDING, vm.uiState.value.activeReturnRecord?.status)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun chatHandover_offlineErrorPreservesPendingState_andBlocksClosingActivePostThread() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val postsGateway = FakePostsGateway(listOf(sampleLostPost))
            val convGateway = FakeConversationGateway(listOf(sampleConversation))
            val retGateway = FakeReturnRecordGateway(
                postsGateway,
                initial = listOf(
                    ReturnRecord(
                        returnId = "ret-1",
                        postId = sampleLostPost.id,
                        reporterUid = alice.uid,
                        finderUid = bob.uid,
                        reporterPublicId = alice.publicId,
                        finderPublicId = bob.publicId,
                        status = ReturnStatus.PENDING
                    )
                ),
                shouldFailMutation = true
            )
            val vm = RecoveryChatViewModel(convGateway, FakeMessageGateway(), postsGateway, retGateway, scope)
            vm.startObserving("conv-1", alice)
            yield()

            vm.confirmHandover(alice)
            yield()
            assertTrue(vm.uiState.value.isOfflineError)
            assertEquals(ReturnStatus.PENDING, vm.uiState.value.activeReturnRecord?.status)
            assertFalse(vm.uiState.value.hasCurrentUserConfirmed)

            // Cannot close conversation while post is IN_CONTACT
            vm.closeConversation(alice)
            yield()
            assertEquals(0, convGateway.closeCallCount)
            assertNotNull(vm.uiState.value.errorMessage)
        } finally {
            scope.cancel()
        }
    }
}
