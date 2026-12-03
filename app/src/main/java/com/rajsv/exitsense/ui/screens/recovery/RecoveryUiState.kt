package com.rajsv.exitsense.ui.screens.recovery

import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.recovery.Conversation
import com.rajsv.exitsense.data.model.recovery.ConversationStatus
import com.rajsv.exitsense.data.model.recovery.LostAndFoundPost
import com.rajsv.exitsense.data.model.recovery.Message
import com.rajsv.exitsense.data.model.recovery.PostStatus
import com.rajsv.exitsense.data.model.recovery.PostType
import com.rajsv.exitsense.data.model.recovery.ReturnRecord
import com.rajsv.exitsense.data.repository.recovery.RecoveryIdentity

/**
 * UI state representing Firebase Authentication and Public ID provisioning status
 * inside the Recovery Network flow.
 */
sealed class RecoveryIdentityUiState {
    object Idle : RecoveryIdentityUiState()
    object Loading : RecoveryIdentityUiState()
    object UnauthenticatedGuest : RecoveryIdentityUiState()
    data class Ready(val identity: RecoveryIdentity) : RecoveryIdentityUiState()
    data class Error(val message: String) : RecoveryIdentityUiState()
}

/**
 * Tabs available in [RecoveryFeedScreen].
 */
enum class RecoveryFeedTab(val label: String) {
    ALL("All"),
    LOST("Lost"),
    FOUND("Found"),
    RETURNED("Returned"),
    MY_POSTS("My Posts")
}

/**
 * Standard categories matching Firestore max-50-char validation rules.
 */
object RecoveryCategories {
    const val ALL = "All"

    val items = listOf(
        "Electronics",
        "Wallet & ID",
        "Keys",
        "Bags",
        "Documents",
        "Clothing",
        "Accessories",
        "Other"
    )
}

/**
 * UI state for [RecoveryFeedScreen].
 */
data class RecoveryFeedUiState(
    val isLoading: Boolean = true,
    val feedPosts: List<LostAndFoundPost> = emptyList(),
    val userPosts: List<LostAndFoundPost> = emptyList(),
    val filteredPosts: List<LostAndFoundPost> = emptyList(),
    val selectedTab: RecoveryFeedTab = RecoveryFeedTab.ALL,
    val searchQuery: String = "",
    val selectedCategory: String = RecoveryCategories.ALL,
    val errorMessage: String? = null,
    val isOfflineError: Boolean = false
)

/**
 * UI state for [CreateRecoveryPostScreen] (create or edit mode).
 */
data class CreatePostUiState(
    val isLoadingInitial: Boolean = false,
    val isSaving: Boolean = false,
    val isEditMode: Boolean = false,
    val editingPostId: String? = null,
    val editingOriginalPost: LostAndFoundPost? = null,
    val postType: PostType = PostType.LOST,
    val title: String = "",
    val description: String = "",
    val category: String = RecoveryCategories.items.first(),
    val locationDisplayName: String = "",
    val approximateLatitude: Double = 0.0,
    val approximateLongitude: Double = 0.0,
    val eventTimeMs: Long = System.currentTimeMillis() - 60_000L,
    val savedPlaces: List<Location> = emptyList(),
    val isDetectingArea: Boolean = false,
    val titleError: String? = null,
    val categoryError: String? = null,
    val locationError: String? = null,
    val eventTimeError: String? = null,
    val errorMessage: String? = null,
    val isOfflineError: Boolean = false,
    val savedPostId: String? = null
)

/**
 * UI state for [RecoveryPostDetailScreen].
 */
data class PostDetailUiState(
    val isLoading: Boolean = true,
    val isActionInProgress: Boolean = false,
    val post: LostAndFoundPost? = null,
    val isOwner: Boolean = false,
    val errorMessage: String? = null,
    val isOfflineError: Boolean = false,
    val actionSuccessMessage: String? = null,
    val navigatedConversationId: String? = null,
    val isDeleted: Boolean = false
)

/**
 * Inbox row combining a private [Conversation], masked peer Public ID, and linked [LostAndFoundPost] summary.
 */
data class ConversationSummaryItem(
    val conversation: Conversation,
    val peerPublicIdMasked: String,
    val postTitle: String? = null,
    val postType: PostType? = null,
    val postStatus: PostStatus? = null,
    val isCurrentUserOwner: Boolean = false
)

/**
 * UI state for [RecoveryConversationsScreen].
 */
data class ConversationsUiState(
    val isLoading: Boolean = true,
    val conversations: List<ConversationSummaryItem> = emptyList(),
    val errorMessage: String? = null,
    val isOfflineError: Boolean = false
)

/**
 * Role mapping for two-party item handover derived strictly from the linked post type and owner.
 */
enum class HandoverRole(val label: String) {
    REPORTER("Owner / Reporter"),
    FINDER("Finder"),
    NONE("Participant")
}

/**
 * UI state for [RecoveryChatScreen] and its integrated two-party handover workflow.
 */
data class RecoveryChatUiState(
    val isLoading: Boolean = true,
    val isAccessDenied: Boolean = false,
    val conversation: Conversation? = null,
    val linkedPost: LostAndFoundPost? = null,
    val messages: List<Message> = emptyList(),
    val returnRecords: List<ReturnRecord> = emptyList(),
    val activeReturnRecord: ReturnRecord? = null,
    val peerPublicIdMasked: String = "ExitSense ID ••••",
    val currentUserRole: HandoverRole = HandoverRole.NONE,
    val hasCurrentUserConfirmed: Boolean = false,
    val hasPeerConfirmed: Boolean = false,
    val composerText: String = "",
    val isSendingMessage: Boolean = false,
    val isHandoverActionInProgress: Boolean = false,
    val isClosingConversation: Boolean = false,
    val errorMessage: String? = null,
    val isOfflineError: Boolean = false,
    val statusBannerMessage: String? = null
) {
    val canSendMessages: Boolean
        get() = !isAccessDenied &&
            conversation?.status == ConversationStatus.ACTIVE &&
            !isSendingMessage
}
