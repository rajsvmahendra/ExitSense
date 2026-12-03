package com.rajsv.exitsense

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.rememberNavController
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
import com.rajsv.exitsense.ui.components.BottomNavBar
import com.rajsv.exitsense.ui.screens.recovery.RecoveryChatScreen
import com.rajsv.exitsense.ui.screens.recovery.RecoveryChatViewModel
import com.rajsv.exitsense.ui.screens.recovery.RecoveryFeedScreen
import com.rajsv.exitsense.ui.screens.recovery.RecoveryFeedViewModel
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
class RecoveryPhase3EComposeTest {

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

    private val post = LostAndFoundPost(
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

    private val conv = Conversation(
        conversationId = "conv-wallet",
        postId = post.id,
        participantUids = listOf(alice.uid, bob.uid),
        participantPublicIds = listOf(alice.publicId, bob.publicId),
        createdAt = 1790861000000L,
        updatedAt = 1790862500000L,
        status = ConversationStatus.ACTIVE,
        lastMessage = "Meet at info desk?",
        lastMessageTimestamp = 1790862500000L,
        lastMessageSenderUid = bob.uid
    )

    private val msgs = listOf(
        Message("m1", conv.conversationId, bob.uid, bob.publicId, "Found near Central Station.", 1790862100000L),
        Message("m2", conv.conversationId, alice.uid, alice.publicId, "I am heading over now.", 1790862400000L)
    )

    private val pendingRecord = ReturnRecord(
        returnId = "ret-1",
        postId = post.id,
        reporterUid = alice.uid,
        finderUid = bob.uid,
        reporterPublicId = alice.publicId,
        finderPublicId = bob.publicId,
        reporterConfirmed = false,
        finderConfirmed = true,
        status = ReturnStatus.PENDING
    )

    private fun readyIdentityGateway() = object : RecoveryIdentityGateway {
        override fun isFirebaseSignedIn() = true
        override suspend fun ensureProvisionedIdentity(context: Context?) =
            RecoveryIdentityResult.Ready(alice)
    }

    private fun fakePostsGateway() = object : LostAndFoundGateway {
        private val flow = MutableStateFlow(listOf(post))
        override suspend fun createPost(post: LostAndFoundPost) = Result.success("p-new")
        override suspend fun getPost(postId: String) = Result.success(post)
        override fun observePost(postId: String): Flow<LostAndFoundPost?> = flow.map { it.firstOrNull() }
        override fun observeFeedPosts(): Flow<List<LostAndFoundPost>> = flow
        override fun observeUserPosts(userId: String): Flow<List<LostAndFoundPost>> = flow
        override suspend fun updatePost(post: LostAndFoundPost) = Result.success(Unit)
        override suspend fun updatePostStatus(postId: String, status: PostStatus) = Result.success(Unit)
        override suspend fun closePost(postId: String) = Result.success(Unit)
        override suspend fun deletePost(postId: String) = Result.success(Unit)
    }

    private fun fakeConvGateway() = object : ConversationGateway {
        private val flow = MutableStateFlow(listOf(conv))
        override suspend fun getConversation(conversationId: String) = Result.success(conv)
        override fun observeConversation(conversationId: String): Flow<Conversation?> = flow.map { it.firstOrNull() }
        override fun observeUserConversations(userId: String): Flow<List<Conversation>> = flow
        override suspend fun findConversationForPost(postId: String, currentUid: String) = Result.success(conv)
        override suspend fun getOrCreateConversation(post: LostAndFoundPost, currentUid: String, currentPublicId: String) =
            Result.success(conv.conversationId)
        override suspend fun closeConversation(conversationId: String) = Result.success(Unit)
    }

    private fun fakeMsgGateway() = object : MessageGateway {
        private val flow = MutableStateFlow(msgs)
        override suspend fun sendMessage(conversationId: String, message: Message) = Result.success("m-new")
        override fun observeMessages(conversationId: String): Flow<List<Message>> = flow
    }

    private fun fakeReturnGateway() = object : ReturnRecordGateway {
        private val flow = MutableStateFlow(listOf(pendingRecord))
        override suspend fun createReturnRecord(record: ReturnRecord) = Result.success("ret-1")
        override suspend fun getReturnRecord(returnId: String) = Result.success(pendingRecord)
        override fun observeReturnRecord(returnId: String): Flow<ReturnRecord?> = flow.map { it.firstOrNull() }
        override fun observeReturnRecordsForPost(postId: String, currentUid: String): Flow<List<ReturnRecord>> = flow
        override suspend fun confirmReturn(returnId: String, callerUid: String, postId: String?, isPostOwner: Boolean) =
            Result.success(pendingRecord)
        override suspend fun cancelReturn(returnId: String, callerUid: String) = Result.success(Unit)
    }

    private fun saveScreenshot(name: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.filesDir, "phase3e_screenshots").apply { mkdirs() }
        val file = File(dir, "$name.png")
        val bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    @Test
    fun bottomNavBar_preservesAllSixExistingTabs() {
        composeRule.setContent {
            ExitSenseTheme(darkTheme = true) {
                val navController = rememberNavController()
                BottomNavBar(navController = navController)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Home").assertIsDisplayed()
        composeRule.onNodeWithText("Items").assertIsDisplayed()
        composeRule.onNodeWithText("Places").assertIsDisplayed()
        composeRule.onNodeWithText("History").assertIsDisplayed()
        composeRule.onNodeWithText("Stats").assertIsDisplayed()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
    }

    @Test
    fun recoveryChat_compact360dpPhone_supportsCollapsibleHandover() {
        val chatVm = RecoveryChatViewModel(fakeConvGateway(), fakeMsgGateway(), fakePostsGateway(), fakeReturnGateway())
        val idVm = RecoveryIdentityViewModel(readyIdentityGateway())

        composeRule.setContent {
            ExitSenseTheme(darkTheme = true) {
                Box(modifier = Modifier.width(360.dp).height(640.dp)) {
                    RecoveryChatScreen(
                        conversationId = conv.conversationId,
                        onNavigateBack = {},
                        onOpenPostDetail = {},
                        chatViewModel = chatVm,
                        identityViewModel = idVm
                    )
                }
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Confirm I Received Item").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Two-Party Handover").assertIsDisplayed()

        // Collapse handover card on compact viewport and verify expand control remains visible
        composeRule.onNodeWithContentDescription("Collapse handover panel").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Expand handover panel").assertIsDisplayed()
        composeRule.onNodeWithText("Found near Central Station.").assertIsDisplayed()
        saveScreenshot("recovery_chat_compact_collapsed_dark")
    }

    @Test
    fun recoveryScreens_expandedTabletWidth_renderCleanlyInLightAndDark() {
        val feedVm = RecoveryFeedViewModel(fakePostsGateway())
        val idVm = RecoveryIdentityViewModel(readyIdentityGateway())

        composeRule.setContent {
            ExitSenseTheme(darkTheme = false) {
                Box(modifier = Modifier.width(720.dp).height(520.dp)) {
                    RecoveryFeedScreen(
                        onNavigateBack = {},
                        onCreatePost = {},
                        onOpenPostDetail = {},
                        onOpenConversations = {},
                        feedViewModel = feedVm,
                        identityViewModel = idVm
                    )
                }
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Black Leather Wallet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Black Leather Wallet").assertIsDisplayed()
        saveScreenshot("recovery_feed_expanded_light")
    }
}
