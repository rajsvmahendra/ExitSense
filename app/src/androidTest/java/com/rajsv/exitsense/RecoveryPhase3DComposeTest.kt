package com.rajsv.exitsense

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
import com.rajsv.exitsense.data.repository.recovery.RecoveryIdentityGateway
import com.rajsv.exitsense.data.repository.recovery.RecoveryIdentityResult
import com.rajsv.exitsense.data.repository.recovery.ReturnRecordGateway
import com.rajsv.exitsense.ui.screens.recovery.ConversationsViewModel
import com.rajsv.exitsense.ui.screens.recovery.RecoveryChatScreen
import com.rajsv.exitsense.ui.screens.recovery.RecoveryChatViewModel
import com.rajsv.exitsense.ui.screens.recovery.RecoveryConversationsScreen
import com.rajsv.exitsense.ui.screens.recovery.RecoveryIdentityViewModel
import com.rajsv.exitsense.ui.theme.ExitSenseTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class RecoveryPhase3DComposeTest {

    @get:Rule
    val composeRule = createComposeRule()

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

    private val charlie = RecoveryIdentity(
        uid = "uid-charlie",
        publicId = "EXT-2026-CHRL7",
        maskedPublicId = "EXT-••HRL7",
        displayName = "Charlie"
    )

    private val lostWalletPost = LostAndFoundPost(
        id = "post-wallet",
        type = PostType.LOST,
        title = "Black Leather Wallet",
        description = "Lost near Central Station ticket counter.",
        category = "Wallet & ID",
        location = PostLocation(37.77, -122.42, "Central Station Concourse"),
        eventTime = 1790856000000L,
        createdByUid = alice.uid,
        creatorPublicId = alice.publicId,
        posterDisplayName = alice.displayName,
        status = PostStatus.IN_CONTACT
    )

    private val returnedKeysPost = LostAndFoundPost(
        id = "post-keys",
        type = PostType.FOUND,
        title = "Silver Keys with Blue Tag",
        description = "Found on Union Square bench.",
        category = "Keys",
        location = PostLocation(37.78, -122.41, "Union Square North"),
        eventTime = 1790860000000L,
        createdByUid = bob.uid,
        creatorPublicId = bob.publicId,
        posterDisplayName = bob.displayName,
        status = PostStatus.RETURNED
    )

    private val returnedInboxPost = LostAndFoundPost(
        id = "post-keys-inbox",
        type = PostType.FOUND,
        title = "Silver Keys with Blue Tag",
        description = "Found on Union Square bench.",
        category = "Keys",
        location = PostLocation(37.78, -122.41, "Union Square North"),
        eventTime = 1790860000000L,
        createdByUid = charlie.uid,
        creatorPublicId = charlie.publicId,
        posterDisplayName = charlie.displayName,
        status = PostStatus.RETURNED
    )

    private val activeConv = Conversation(
        conversationId = "conv-wallet",
        postId = lostWalletPost.id,
        participantUids = listOf(alice.uid, bob.uid),
        participantPublicIds = listOf(alice.publicId, bob.publicId),
        createdAt = 1790861000000L,
        updatedAt = 1790862500000L,
        status = ConversationStatus.ACTIVE,
        lastMessage = "I can meet at the station help desk at 5:30 PM.",
        lastMessageTimestamp = 1790862500000L,
        lastMessageSenderUid = bob.uid
    )

    private val returnedConv = Conversation(
        conversationId = "conv-keys",
        postId = returnedKeysPost.id,
        participantUids = listOf(bob.uid, alice.uid),
        participantPublicIds = listOf(bob.publicId, alice.publicId),
        createdAt = 1790840000000L,
        updatedAt = 1790850000000L,
        status = ConversationStatus.ACTIVE,
        lastMessage = "Keys handed back safely. Thanks!",
        lastMessageTimestamp = 1790850000000L,
        lastMessageSenderUid = alice.uid
    )

    private val returnedInboxConv = Conversation(
        conversationId = "conv-keys-inbox",
        postId = returnedInboxPost.id,
        participantUids = listOf(charlie.uid, alice.uid),
        participantPublicIds = listOf(charlie.publicId, alice.publicId),
        createdAt = 1790840000000L,
        updatedAt = 1790850000000L,
        status = ConversationStatus.ACTIVE,
        lastMessage = "Keys handed back safely. Thanks!",
        lastMessageTimestamp = 1790850000000L,
        lastMessageSenderUid = alice.uid
    )

    private val sampleMessages = listOf(
        Message(
            messageId = "m1",
            conversationId = activeConv.conversationId,
            senderUid = bob.uid,
            senderPublicId = bob.publicId,
            text = "Hi, I found a black leather wallet matching your description.",
            createdAt = 1790862100000L
        ),
        Message(
            messageId = "m2",
            conversationId = activeConv.conversationId,
            senderUid = alice.uid,
            senderPublicId = alice.publicId,
            text = "Thank you! Are you still near Central Station?",
            createdAt = 1790862300000L
        ),
        Message(
            messageId = "m3",
            conversationId = activeConv.conversationId,
            senderUid = bob.uid,
            senderPublicId = bob.publicId,
            text = "I can meet at the station help desk at 5:30 PM.",
            createdAt = 1790862500000L
        )
    )

    private fun readyIdentityGateway(identity: RecoveryIdentity) = object : RecoveryIdentityGateway {
        override fun isFirebaseSignedIn() = true
        override suspend fun ensureProvisionedIdentity(context: Context?) =
            RecoveryIdentityResult.Ready(identity)
    }

    private fun fakePostsGateway(posts: List<LostAndFoundPost>) = object : LostAndFoundGateway {
        private val flow = MutableStateFlow(posts)
        override suspend fun createPost(post: LostAndFoundPost) = Result.success("new-1")
        override suspend fun getPost(postId: String) = Result.success(flow.value.firstOrNull { it.id == postId })
        override fun observePost(postId: String): Flow<LostAndFoundPost?> =
            flow.map { list -> list.firstOrNull { it.id == postId } }
        override fun observeFeedPosts(): Flow<List<LostAndFoundPost>> = flow
        override fun observeUserPosts(userId: String): Flow<List<LostAndFoundPost>> =
            flow.map { list -> list.filter { it.createdByUid == userId } }
        override suspend fun updatePost(post: LostAndFoundPost) = Result.success(Unit)
        override suspend fun updatePostStatus(postId: String, status: PostStatus) = Result.success(Unit)
        override suspend fun closePost(postId: String) = Result.success(Unit)
        override suspend fun deletePost(postId: String) = Result.success(Unit)
    }

    private fun fakeConversationGateway(convs: List<Conversation>) = object : ConversationGateway {
        private val flow = MutableStateFlow(convs)
        override suspend fun getConversation(conversationId: String) =
            Result.success(flow.value.firstOrNull { it.conversationId == conversationId })
        override fun observeConversation(conversationId: String): Flow<Conversation?> =
            flow.map { list -> list.firstOrNull { it.conversationId == conversationId } }
        override fun observeUserConversations(userId: String): Flow<List<Conversation>> =
            flow.map { list -> list.filter { it.isParticipant(userId) } }
        override suspend fun findConversationForPost(postId: String, currentUid: String) =
            Result.success(flow.value.firstOrNull { it.postId == postId })
        override suspend fun getOrCreateConversation(
            post: LostAndFoundPost,
            currentUid: String,
            currentPublicId: String
        ) = Result.success(activeConv.conversationId)
        override suspend fun closeConversation(conversationId: String) = Result.success(Unit)
    }

    private fun fakeMessageGateway(messages: List<Message>) = object : MessageGateway {
        private val flow = MutableStateFlow(messages)
        override suspend fun sendMessage(conversationId: String, message: Message) = Result.success("m-new")
        override fun observeMessages(conversationId: String): Flow<List<Message>> =
            flow.map { list -> list.filter { it.conversationId == conversationId } }
    }

    private fun fakeReturnGateway(records: List<ReturnRecord>) = object : ReturnRecordGateway {
        private val flow = MutableStateFlow(records)
        override suspend fun createReturnRecord(record: ReturnRecord) = Result.success("ret-new")
        override suspend fun getReturnRecord(returnId: String) =
            Result.success(flow.value.firstOrNull { it.returnId == returnId })
        override fun observeReturnRecord(returnId: String): Flow<ReturnRecord?> =
            flow.map { list -> list.firstOrNull { it.returnId == returnId } }
        override fun observeReturnRecordsForPost(postId: String, currentUid: String): Flow<List<ReturnRecord>> =
            flow.map { list -> list.filter { it.postId == postId && it.isParticipant(currentUid) } }
        override suspend fun confirmReturn(
            returnId: String,
            callerUid: String,
            postId: String?,
            isPostOwner: Boolean
        ) = Result.success(records.first())
        override suspend fun cancelReturn(returnId: String, callerUid: String) = Result.success(Unit)
    }

    private fun saveScreenshot(name: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.filesDir, "phase3d_screenshots").apply { mkdirs() }
        val file = File(dir, "$name.png")
        val bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    @Test
    fun renderConversationsInboxDark() {
        val convVm = ConversationsViewModel(
            fakeConversationGateway(listOf(activeConv, returnedInboxConv)),
            fakePostsGateway(listOf(lostWalletPost, returnedInboxPost))
        )
        val idVm = RecoveryIdentityViewModel(readyIdentityGateway(alice))

        composeRule.setContent {
            ExitSenseTheme(darkTheme = true) {
                RecoveryConversationsScreen(
                    onNavigateBack = {},
                    onOpenConversation = {},
                    onOpenFeed = {},
                    conversationsViewModel = convVm,
                    identityViewModel = idVm
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Black Leather Wallet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Black Leather Wallet").assertIsDisplayed()
        composeRule.onNodeWithText("Silver Keys with Blue Tag").assertIsDisplayed()
        composeRule.onNodeWithText("EXT-••OB22").assertIsDisplayed()
        composeRule.onNodeWithText("EXT-••HRL7").assertIsDisplayed()
        saveScreenshot("recovery_conversations_dark")
    }

    @Test
    fun renderConversationsInboxLight() {
        val convVm = ConversationsViewModel(
            fakeConversationGateway(listOf(activeConv, returnedInboxConv)),
            fakePostsGateway(listOf(lostWalletPost, returnedInboxPost))
        )
        val idVm = RecoveryIdentityViewModel(readyIdentityGateway(alice))

        composeRule.setContent {
            ExitSenseTheme(darkTheme = false) {
                RecoveryConversationsScreen(
                    onNavigateBack = {},
                    onOpenConversation = {},
                    onOpenFeed = {},
                    conversationsViewModel = convVm,
                    identityViewModel = idVm
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Black Leather Wallet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Black Leather Wallet").assertIsDisplayed()
        saveScreenshot("recovery_conversations_light")
    }

    @Test
    fun renderChatPendingHandoverDark() {
        val pendingRecord = ReturnRecord(
            returnId = "ret-pending",
            postId = lostWalletPost.id,
            reporterUid = alice.uid,
            finderUid = bob.uid,
            reporterPublicId = alice.publicId,
            finderPublicId = bob.publicId,
            reporterConfirmed = false,
            finderConfirmed = true,
            status = ReturnStatus.PENDING
        )
        val chatVm = RecoveryChatViewModel(
            fakeConversationGateway(listOf(activeConv)),
            fakeMessageGateway(sampleMessages),
            fakePostsGateway(listOf(lostWalletPost)),
            fakeReturnGateway(listOf(pendingRecord))
        )
        val idVm = RecoveryIdentityViewModel(readyIdentityGateway(alice))

        composeRule.setContent {
            ExitSenseTheme(darkTheme = true) {
                RecoveryChatScreen(
                    conversationId = activeConv.conversationId,
                    onNavigateBack = {},
                    onOpenPostDetail = {},
                    chatViewModel = chatVm,
                    identityViewModel = idVm
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Confirm I Received Item").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1 / 2 Confirmed").assertIsDisplayed()
        composeRule.onNodeWithText("Confirm I Received Item").assertIsDisplayed()
        saveScreenshot("recovery_chat_pending_dark")
    }

    @Test
    fun renderChatPendingHandoverLight() {
        val pendingRecord = ReturnRecord(
            returnId = "ret-pending",
            postId = lostWalletPost.id,
            reporterUid = alice.uid,
            finderUid = bob.uid,
            reporterPublicId = alice.publicId,
            finderPublicId = bob.publicId,
            reporterConfirmed = false,
            finderConfirmed = true,
            status = ReturnStatus.PENDING
        )
        val chatVm = RecoveryChatViewModel(
            fakeConversationGateway(listOf(activeConv)),
            fakeMessageGateway(sampleMessages),
            fakePostsGateway(listOf(lostWalletPost)),
            fakeReturnGateway(listOf(pendingRecord))
        )
        val idVm = RecoveryIdentityViewModel(readyIdentityGateway(alice))

        composeRule.setContent {
            ExitSenseTheme(darkTheme = false) {
                RecoveryChatScreen(
                    conversationId = activeConv.conversationId,
                    onNavigateBack = {},
                    onOpenPostDetail = {},
                    chatViewModel = chatVm,
                    identityViewModel = idVm
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Confirm I Received Item").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1 / 2 Confirmed").assertIsDisplayed()
        saveScreenshot("recovery_chat_pending_light")
    }

    @Test
    fun renderChatConfirmedHandoverDark() {
        val confirmedRecord = ReturnRecord(
            returnId = "ret-confirmed",
            postId = returnedKeysPost.id,
            reporterUid = alice.uid,
            finderUid = bob.uid,
            reporterPublicId = alice.publicId,
            finderPublicId = bob.publicId,
            reporterConfirmed = true,
            finderConfirmed = true,
            status = ReturnStatus.CONFIRMED,
            returnedAt = 1790850500000L
        )
        val chatVm = RecoveryChatViewModel(
            fakeConversationGateway(listOf(returnedConv)),
            fakeMessageGateway(
                listOf(
                    Message(
                        messageId = "mk1",
                        conversationId = returnedConv.conversationId,
                        senderUid = bob.uid,
                        senderPublicId = bob.publicId,
                        text = "Handed the keys back outside the main entrance.",
                        createdAt = 1790849500000L
                    ),
                    Message(
                        messageId = "mk2",
                        conversationId = returnedConv.conversationId,
                        senderUid = alice.uid,
                        senderPublicId = alice.publicId,
                        text = "Keys handed back safely. Thanks!",
                        createdAt = 1790850000000L
                    )
                )
            ),
            fakePostsGateway(listOf(returnedKeysPost)),
            fakeReturnGateway(listOf(confirmedRecord))
        )
        val idVm = RecoveryIdentityViewModel(readyIdentityGateway(alice))

        composeRule.setContent {
            ExitSenseTheme(darkTheme = true) {
                RecoveryChatScreen(
                    conversationId = returnedConv.conversationId,
                    onNavigateBack = {},
                    onOpenPostDetail = {},
                    chatViewModel = chatVm,
                    identityViewModel = idVm
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Handover Verified").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Handover Verified").assertIsDisplayed()
        composeRule.onNodeWithText("Close Conversation").assertIsDisplayed()
        saveScreenshot("recovery_chat_confirmed_dark")
    }

    @Test
    fun renderChatConfirmedHandoverLight() {
        val confirmedRecord = ReturnRecord(
            returnId = "ret-confirmed",
            postId = returnedKeysPost.id,
            reporterUid = alice.uid,
            finderUid = bob.uid,
            reporterPublicId = alice.publicId,
            finderPublicId = bob.publicId,
            reporterConfirmed = true,
            finderConfirmed = true,
            status = ReturnStatus.CONFIRMED,
            returnedAt = 1790850500000L
        )
        val chatVm = RecoveryChatViewModel(
            fakeConversationGateway(listOf(returnedConv)),
            fakeMessageGateway(
                listOf(
                    Message(
                        messageId = "mk1",
                        conversationId = returnedConv.conversationId,
                        senderUid = bob.uid,
                        senderPublicId = bob.publicId,
                        text = "Handed the keys back outside the main entrance.",
                        createdAt = 1790849500000L
                    ),
                    Message(
                        messageId = "mk2",
                        conversationId = returnedConv.conversationId,
                        senderUid = alice.uid,
                        senderPublicId = alice.publicId,
                        text = "Keys handed back safely. Thanks!",
                        createdAt = 1790850000000L
                    )
                )
            ),
            fakePostsGateway(listOf(returnedKeysPost)),
            fakeReturnGateway(listOf(confirmedRecord))
        )
        val idVm = RecoveryIdentityViewModel(readyIdentityGateway(alice))

        composeRule.setContent {
            ExitSenseTheme(darkTheme = false) {
                RecoveryChatScreen(
                    conversationId = returnedConv.conversationId,
                    onNavigateBack = {},
                    onOpenPostDetail = {},
                    chatViewModel = chatVm,
                    identityViewModel = idVm
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Handover Verified").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Handover Verified").assertIsDisplayed()
        saveScreenshot("recovery_chat_confirmed_light")
    }
}
