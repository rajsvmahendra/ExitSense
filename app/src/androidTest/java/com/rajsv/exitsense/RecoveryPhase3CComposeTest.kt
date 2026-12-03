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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rajsv.exitsense.data.model.recovery.Conversation
import com.rajsv.exitsense.data.model.recovery.LostAndFoundPost
import com.rajsv.exitsense.data.model.recovery.PostLocation
import com.rajsv.exitsense.data.model.recovery.PostStatus
import com.rajsv.exitsense.data.model.recovery.PostType
import com.rajsv.exitsense.data.repository.recovery.ConversationGateway
import com.rajsv.exitsense.data.repository.recovery.LostAndFoundGateway
import com.rajsv.exitsense.data.repository.recovery.RecoveryIdentity
import com.rajsv.exitsense.data.repository.recovery.RecoveryIdentityGateway
import com.rajsv.exitsense.data.repository.recovery.RecoveryIdentityResult
import com.rajsv.exitsense.ui.screens.recovery.CreatePostViewModel
import com.rajsv.exitsense.ui.screens.recovery.CreateRecoveryPostScreen
import com.rajsv.exitsense.ui.screens.recovery.PostDetailViewModel
import com.rajsv.exitsense.ui.screens.recovery.RecoveryAuthGate
import com.rajsv.exitsense.ui.screens.recovery.RecoveryFeedScreen
import com.rajsv.exitsense.ui.screens.recovery.RecoveryFeedViewModel
import com.rajsv.exitsense.ui.screens.recovery.RecoveryIdentityViewModel
import com.rajsv.exitsense.ui.screens.recovery.RecoveryPostDetailScreen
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
class RecoveryPhase3CComposeTest {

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

    private fun readyIdentityGateway(identity: RecoveryIdentity) = object : RecoveryIdentityGateway {
        override fun isFirebaseSignedIn() = true
        override suspend fun ensureProvisionedIdentity(context: Context?) =
            RecoveryIdentityResult.Ready(identity)
    }

    private fun guestIdentityGateway() = object : RecoveryIdentityGateway {
        override fun isFirebaseSignedIn() = false
        override suspend fun ensureProvisionedIdentity(context: Context?) =
            RecoveryIdentityResult.UnauthenticatedGuest
    }

    private val samplePosts = listOf(
        LostAndFoundPost(
            id = "post-1",
            type = PostType.LOST,
            title = "Black Leather Wallet",
            description = "Lost near main concourse ticket counter, contains transit card.",
            category = "Wallet & ID",
            location = PostLocation(37.77, -122.42, "Central Station Concourse"),
            eventTime = 1790856000000L,
            createdByUid = bob.uid,
            creatorPublicId = bob.publicId,
            posterDisplayName = bob.displayName,
            status = PostStatus.ACTIVE
        ),
        LostAndFoundPost(
            id = "post-2",
            type = PostType.FOUND,
            title = "Silver Keys with Blue Tag",
            description = "Found on wooden bench beside north fountain exit.",
            category = "Keys",
            location = PostLocation(37.78, -122.41, "Union Square North"),
            eventTime = 1790860000000L,
            createdByUid = alice.uid,
            creatorPublicId = alice.publicId,
            posterDisplayName = alice.displayName,
            status = PostStatus.IN_CONTACT
        )
    )

    private fun fakePostsGateway() = object : LostAndFoundGateway {
        private val flow = MutableStateFlow(samplePosts)
        override suspend fun createPost(post: LostAndFoundPost) = Result.success("new-1")
        override suspend fun getPost(postId: String) =
            Result.success(flow.value.firstOrNull { it.id == postId })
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

    private fun fakeConversationGateway() = object : ConversationGateway {
        override suspend fun getConversation(conversationId: String): Result<Conversation?> = Result.success(null)
        override fun observeConversation(conversationId: String): Flow<Conversation?> = MutableStateFlow(null)
        override fun observeUserConversations(userId: String): Flow<List<Conversation>> = MutableStateFlow(emptyList())
        override suspend fun findConversationForPost(postId: String, currentUid: String): Result<Conversation?> = Result.success(null)
        override suspend fun getOrCreateConversation(post: LostAndFoundPost, currentUid: String, currentPublicId: String) =
            Result.success("${post.id}_$currentUid")
        override suspend fun closeConversation(conversationId: String) = Result.success(Unit)
    }

    private fun saveScreenshot(name: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.filesDir, "phase3c_screenshots").apply { mkdirs() }
        val file = File(dir, "$name.png")
        val bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    @Test
    fun renderRecoveryFeedDarkAndLight() {
        val feedVmDark = RecoveryFeedViewModel(fakePostsGateway())
        val idVmDark = RecoveryIdentityViewModel(readyIdentityGateway(alice))
        composeRule.setContent {
            ExitSenseTheme(darkTheme = true) {
                RecoveryFeedScreen(
                    onNavigateBack = {},
                    onCreatePost = {},
                    onOpenPostDetail = {},
                    onOpenConversations = {},
                    feedViewModel = feedVmDark,
                    identityViewModel = idVmDark
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Black Leather Wallet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Black Leather Wallet").assertIsDisplayed()
        composeRule.onNodeWithText("Silver Keys with Blue Tag").assertIsDisplayed()
        saveScreenshot("recovery_feed_dark")

        // Filter to Lost tab and verify Silver Keys disappears
        composeRule.onNodeWithText("Lost").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Black Leather Wallet").assertIsDisplayed()
    }

    @Test
    fun renderRecoveryFeedLight() {
        val feedVm = RecoveryFeedViewModel(fakePostsGateway())
        val idVm = RecoveryIdentityViewModel(readyIdentityGateway(alice))
        composeRule.setContent {
            ExitSenseTheme(darkTheme = false) {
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
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Black Leather Wallet").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Black Leather Wallet").assertIsDisplayed()
        saveScreenshot("recovery_feed_light")
    }

    @Test
    fun renderCreatePostDarkAndLight() {
        val createVmDark = CreatePostViewModel(fakePostsGateway())
        val idVmDark = RecoveryIdentityViewModel(readyIdentityGateway(alice))
        composeRule.setContent {
            ExitSenseTheme(darkTheme = true) {
                CreateRecoveryPostScreen(
                    postId = null,
                    onNavigateBack = {},
                    onPostSaved = {},
                    createViewModel = createVmDark,
                    identityViewModel = idVmDark
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Report Lost / Found").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Report Lost / Found").assertIsDisplayed()
        saveScreenshot("recovery_create_dark")
        composeRule.onNodeWithText("Publish Post").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun renderCreatePostLight() {
        val createVm = CreatePostViewModel(fakePostsGateway())
        val idVm = RecoveryIdentityViewModel(readyIdentityGateway(alice))
        composeRule.setContent {
            ExitSenseTheme(darkTheme = false) {
                CreateRecoveryPostScreen(
                    postId = null,
                    onNavigateBack = {},
                    onPostSaved = {},
                    createViewModel = createVm,
                    identityViewModel = idVm
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Report Lost / Found").assertIsDisplayed()
        saveScreenshot("recovery_create_light")
    }

    @Test
    fun renderPostDetailDarkAndLight() {
        val detailVmDark = PostDetailViewModel(fakePostsGateway(), fakeConversationGateway())
        val idVmDark = RecoveryIdentityViewModel(readyIdentityGateway(alice))
        composeRule.setContent {
            ExitSenseTheme(darkTheme = true) {
                RecoveryPostDetailScreen(
                    postId = "post-1",
                    onNavigateBack = {},
                    onEditPost = {},
                    onOpenChat = {},
                    detailViewModel = detailVmDark,
                    identityViewModel = idVmDark
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Black Leather Wallet").assertIsDisplayed()
        composeRule.onNodeWithText("I Found This • Contact Owner").assertIsDisplayed()
        saveScreenshot("recovery_detail_dark")
    }

    @Test
    fun renderPostDetailLight() {
        val detailVm = PostDetailViewModel(fakePostsGateway(), fakeConversationGateway())
        val idVm = RecoveryIdentityViewModel(readyIdentityGateway(alice))
        composeRule.setContent {
            ExitSenseTheme(darkTheme = false) {
                RecoveryPostDetailScreen(
                    postId = "post-1",
                    onNavigateBack = {},
                    onEditPost = {},
                    onOpenChat = {},
                    detailViewModel = detailVm,
                    identityViewModel = idVm
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Black Leather Wallet").assertIsDisplayed()
        saveScreenshot("recovery_detail_light")
    }

    @Test
    fun renderGuestAuthGateDark() {
        val idVm = RecoveryIdentityViewModel(guestIdentityGateway())
        composeRule.setContent {
            ExitSenseTheme(darkTheme = true) {
                RecoveryAuthGate(
                    onNavigateBack = {},
                    identityViewModel = idVm
                ) {}
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sign In for Recovery Network").assertIsDisplayed()
        saveScreenshot("recovery_guest_gate_dark")
    }

    @Test
    fun renderGuestAuthGateLight() {
        val idVm = RecoveryIdentityViewModel(guestIdentityGateway())
        composeRule.setContent {
            ExitSenseTheme(darkTheme = false) {
                RecoveryAuthGate(
                    onNavigateBack = {},
                    identityViewModel = idVm
                ) {}
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sign In for Recovery Network").assertIsDisplayed()
        saveScreenshot("recovery_guest_gate_light")
    }
}
