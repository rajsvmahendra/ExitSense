package com.rajsv.exitsense

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import com.rajsv.exitsense.ui.components.BackgroundLocationDisclosureDialog
import com.rajsv.exitsense.ui.screens.recovery.PostDetailViewModel
import com.rajsv.exitsense.ui.screens.recovery.RecoveryIdentityViewModel
import com.rajsv.exitsense.ui.screens.recovery.RecoveryPostDetailScreen
import com.rajsv.exitsense.ui.screens.settings.DeleteAccountDialogs
import com.rajsv.exitsense.ui.theme.ExitSenseTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class RecoveryPhase3FComposeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val viewerAlice = RecoveryIdentity(
        uid = "uid-alice",
        publicId = "EXT-2026-ALIC1",
        maskedPublicId = "EXT-••LIC1",
        displayName = "Alice"
    )

    private val postWithStoredGoogleName = LostAndFoundPost(
        id = "post-privacy-check",
        type = PostType.LOST,
        title = "Silver Passport Holder",
        description = "Lost near Terminal 2 baggage claim.",
        category = "Documents",
        location = PostLocation(37.62, -122.38, "Terminal 2"),
        eventTime = 1790856000000L,
        createdByUid = "uid-bob",
        creatorPublicId = "EXT-2026-BOB22",
        posterDisplayName = "SecretRealGoogleName",
        status = PostStatus.ACTIVE
    )

    private fun readyIdentityGateway() = object : RecoveryIdentityGateway {
        override fun isFirebaseSignedIn() = true
        override suspend fun ensureProvisionedIdentity(context: Context?) =
            RecoveryIdentityResult.Ready(viewerAlice)
    }

    private fun fakePostsGateway() = object : LostAndFoundGateway {
        private val flow = MutableStateFlow(listOf(postWithStoredGoogleName))
        override suspend fun createPost(post: LostAndFoundPost) = Result.success("p1")
        override suspend fun getPost(postId: String) = Result.success(postWithStoredGoogleName)
        override fun observePost(postId: String): Flow<LostAndFoundPost?> = flow.map { it.firstOrNull() }
        override fun observeFeedPosts(): Flow<List<LostAndFoundPost>> = flow
        override fun observeUserPosts(userId: String): Flow<List<LostAndFoundPost>> = flow
        override suspend fun updatePost(post: LostAndFoundPost) = Result.success(Unit)
        override suspend fun updatePostStatus(postId: String, status: PostStatus) = Result.success(Unit)
        override suspend fun closePost(postId: String) = Result.success(Unit)
        override suspend fun deletePost(postId: String) = Result.success(Unit)
    }

    private fun fakeConvGateway() = object : ConversationGateway {
        override suspend fun getConversation(conversationId: String): Result<Conversation?> = Result.success(null)
        override fun observeConversation(conversationId: String): Flow<Conversation?> = MutableStateFlow(null)
        override fun observeUserConversations(userId: String): Flow<List<Conversation>> = MutableStateFlow(emptyList())
        override suspend fun findConversationForPost(postId: String, currentUid: String): Result<Conversation?> = Result.success(null)
        override suspend fun getOrCreateConversation(post: LostAndFoundPost, currentUid: String, currentPublicId: String) =
            Result.success("c1")
        override suspend fun closeConversation(conversationId: String) = Result.success(Unit)
    }

    private fun saveScreenshot(name: String, isDialogWindow: Boolean = false) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val dir = File(context.filesDir, "phase3f_screenshots").apply { mkdirs() }
        val file = File(dir, "$name.png")
        val bitmap = if (isDialogWindow) {
            instrumentation.uiAutomation.takeScreenshot()
        } else {
            val roots = composeRule.onAllNodes(isRoot())
            val count = roots.fetchSemanticsNodes().size
            roots[(count - 1).coerceAtLeast(0)].captureToImage().asAndroidBitmap()
        }
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    @Test
    fun postDetail_masksPublicId_andNeverRendersPosterDisplayName_dark() {
        val detailVmDark = PostDetailViewModel(fakePostsGateway(), fakeConvGateway())
        val idVmDark = RecoveryIdentityViewModel(readyIdentityGateway())

        composeRule.setContent {
            ExitSenseTheme(darkTheme = true) {
                RecoveryPostDetailScreen(
                    postId = postWithStoredGoogleName.id,
                    onNavigateBack = {},
                    onEditPost = {},
                    onOpenChat = {},
                    detailViewModel = detailVmDark,
                    identityViewModel = idVmDark
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Silver Passport Holder").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("EXT-••OB22").assertIsDisplayed()
        composeRule.onNodeWithText("SecretRealGoogleName", substring = true).assertDoesNotExist()
        saveScreenshot("phase3f_detail_masked_dark")
    }

    @Test
    fun postDetail_masksPublicId_andNeverRendersPosterDisplayName_light() {
        val detailVmLight = PostDetailViewModel(fakePostsGateway(), fakeConvGateway())
        val idVmLight = RecoveryIdentityViewModel(readyIdentityGateway())
        composeRule.setContent {
            ExitSenseTheme(darkTheme = false) {
                RecoveryPostDetailScreen(
                    postId = postWithStoredGoogleName.id,
                    onNavigateBack = {},
                    onEditPost = {},
                    onOpenChat = {},
                    detailViewModel = detailVmLight,
                    identityViewModel = idVmLight
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Silver Passport Holder").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("EXT-••OB22").assertIsDisplayed()
        composeRule.onNodeWithText("SecretRealGoogleName", substring = true).assertDoesNotExist()
        saveScreenshot("phase3f_detail_masked_light")
    }

    @Test
    fun backgroundLocationDisclosure_showsSavedPlacesPurpose_andSupportsDecline_dark() {
        var declined = false
        composeRule.setContent {
            ExitSenseTheme(darkTheme = true) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    BackgroundLocationDisclosureDialog(
                        onConfirm = {},
                        onDismiss = { declined = true }
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Background Location Access").assertIsDisplayed()
        composeRule.onNodeWithText("Allow in Settings").assertIsDisplayed()
        composeRule.onNodeWithText("Not Now").assertIsDisplayed()
        saveScreenshot("phase3f_bg_disclosure_dark")

        composeRule.onNodeWithText("Not Now").performClick()
        assertTrue(declined)
    }

    @Test
    fun backgroundLocationDisclosure_showsSavedPlacesPurpose_light() {
        composeRule.setContent {
            ExitSenseTheme(darkTheme = false) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    BackgroundLocationDisclosureDialog(
                        onConfirm = {},
                        onDismiss = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Background Location Access").assertIsDisplayed()
        saveScreenshot("phase3f_bg_disclosure_light")
    }

    @Test
    fun deleteAccountDialogs_consequencesState_dark() {
        composeRule.setContent {
            ExitSenseTheme(darkTheme = true) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    DeleteAccountDialogs(
                        hasCloudAccount = true,
                        showConsequencesDialog = true,
                        showFinalConfirmDialog = false,
                        showReauthDialog = false,
                        errorMessage = null,
                        isBusy = false,
                        onDismissConsequences = {},
                        onProceedFromConsequences = {},
                        onClearLocalGuestData = {},
                        onDismissFinalConfirm = {},
                        onConfirmPermanentDelete = {},
                        onDismissReauth = {},
                        onStartReauth = {},
                        onDismissError = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Delete Account & Data?").assertIsDisplayed()
        composeRule.onNodeWithText("Continue").assertIsDisplayed()
        saveScreenshot("phase3f_delete_account_dark")
    }

    @Test
    fun deleteAccountDialogs_failureState_light() {
        composeRule.setContent {
            ExitSenseTheme(darkTheme = false) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    DeleteAccountDialogs(
                        hasCloudAccount = true,
                        showConsequencesDialog = false,
                        showFinalConfirmDialog = false,
                        showReauthDialog = false,
                        errorMessage = "You appear to be offline or unable to reach Firebase. Reconnect and retry; your account has not been deleted.",
                        isBusy = false,
                        onDismissConsequences = {},
                        onProceedFromConsequences = {},
                        onClearLocalGuestData = {},
                        onDismissFinalConfirm = {},
                        onConfirmPermanentDelete = {},
                        onDismissReauth = {},
                        onStartReauth = {},
                        onDismissError = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Account Deletion Incomplete").assertIsDisplayed()
        saveScreenshot("phase3f_delete_account_error_light")
    }
}
