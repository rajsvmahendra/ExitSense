package com.rajsv.exitsense.ui.screens.recovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rajsv.exitsense.data.model.recovery.PostStatus
import com.rajsv.exitsense.data.repository.recovery.ConversationGateway
import com.rajsv.exitsense.data.repository.recovery.ConversationRepository
import com.rajsv.exitsense.data.repository.recovery.LostAndFoundGateway
import com.rajsv.exitsense.data.repository.recovery.LostAndFoundRepository
import com.rajsv.exitsense.data.repository.recovery.RecoveryIdentity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel for [RecoveryPostDetailScreen], managing real-time post observation,
 * owner lifecycle actions (close/reopen/delete), and duplicate-safe conversation initiation.
 */
class PostDetailViewModel(
    private val lostAndFoundGateway: LostAndFoundGateway = LostAndFoundRepository(),
    private val conversationGateway: ConversationGateway = ConversationRepository(),
    private val customScope: CoroutineScope? = null
) : ViewModel() {

    private val scope: CoroutineScope
        get() = customScope ?: viewModelScope

    private val _uiState = MutableStateFlow(PostDetailUiState())
    val uiState: StateFlow<PostDetailUiState> = _uiState.asStateFlow()

    private var observeJob: Job? = null
    private var observedPostId: String? = null

    fun observePost(postId: String, currentUid: String) {
        if (postId.isBlank()) {
            _uiState.update { it.copy(isLoading = false, errorMessage = "Invalid post identifier.") }
            return
        }
        if (observeJob?.isActive == true && observedPostId == postId) return

        observedPostId = postId
        observeJob?.cancel()
        _uiState.update { it.copy(isLoading = true, errorMessage = null, isOfflineError = false) }

        observeJob = scope.launch {
            lostAndFoundGateway.observePost(postId)
                .catch { throwable ->
                    val (msg, offline) = mapRecoveryError(throwable, "Failed to load post details.")
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = msg, isOfflineError = offline)
                    }
                }
                .collect { post ->
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            post = post,
                            isOwner = post?.isOwner(currentUid) == true,
                            errorMessage = if (post == null && !current.isDeleted) {
                                "This post is no longer available."
                            } else {
                                null
                            }
                        )
                    }
                }
        }
    }

    fun closePost() {
        val post = _uiState.value.post ?: return
        if (!_uiState.value.isOwner) return
        if (post.status != PostStatus.ACTIVE && post.status != PostStatus.IN_CONTACT) return

        scope.launch {
            _uiState.update { it.copy(isActionInProgress = true, errorMessage = null) }
            lostAndFoundGateway.closePost(post.id).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(isActionInProgress = false, actionSuccessMessage = "Post closed.")
                    }
                },
                onFailure = { throwable ->
                    val (msg, offline) = mapRecoveryError(throwable, "Unable to close post.")
                    _uiState.update {
                        it.copy(isActionInProgress = false, errorMessage = msg, isOfflineError = offline)
                    }
                }
            )
        }
    }

    fun reopenPost() {
        val post = _uiState.value.post ?: return
        if (!_uiState.value.isOwner || post.status != PostStatus.CLOSED) return

        scope.launch {
            _uiState.update { it.copy(isActionInProgress = true, errorMessage = null) }
            lostAndFoundGateway.updatePostStatus(post.id, PostStatus.ACTIVE).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(isActionInProgress = false, actionSuccessMessage = "Post reopened.")
                    }
                },
                onFailure = { throwable ->
                    val (msg, offline) = mapRecoveryError(throwable, "Unable to reopen post.")
                    _uiState.update {
                        it.copy(isActionInProgress = false, errorMessage = msg, isOfflineError = offline)
                    }
                }
            )
        }
    }

    fun deletePost() {
        val post = _uiState.value.post ?: return
        if (!_uiState.value.isOwner) return
        if (post.status != PostStatus.ACTIVE && post.status != PostStatus.CLOSED) {
            _uiState.update {
                it.copy(errorMessage = "Posts in active contact or returned status cannot be deleted.")
            }
            return
        }

        scope.launch {
            _uiState.update { it.copy(isActionInProgress = true, errorMessage = null) }
            lostAndFoundGateway.deletePost(post.id).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            isActionInProgress = false,
                            isDeleted = true,
                            actionSuccessMessage = "Post deleted."
                        )
                    }
                },
                onFailure = { throwable ->
                    val (msg, offline) = mapRecoveryError(throwable, "Unable to delete post.")
                    _uiState.update {
                        it.copy(isActionInProgress = false, errorMessage = msg, isOfflineError = offline)
                    }
                }
            )
        }
    }

    /**
     * Initiates or opens an existing 1:1 conversation for this post.
     * Prevents self-contact and duplicate conversations.
     */
    fun contactPoster(identity: RecoveryIdentity) {
        val post = _uiState.value.post ?: return
        if (post.isOwner(identity.uid)) {
            _uiState.update { it.copy(errorMessage = "You cannot start a conversation on your own post.") }
            return
        }
        if (post.status != PostStatus.ACTIVE && post.status != PostStatus.IN_CONTACT) {
            _uiState.update {
                it.copy(errorMessage = "This post is ${post.status.name} and cannot start new conversations.")
            }
            return
        }

        scope.launch {
            _uiState.update { it.copy(isActionInProgress = true, errorMessage = null) }
            conversationGateway.getOrCreateConversation(
                post = post,
                currentUid = identity.uid,
                currentPublicId = identity.publicId
            ).fold(
                onSuccess = { conversationId ->
                    _uiState.update {
                        it.copy(
                            isActionInProgress = false,
                            navigatedConversationId = conversationId
                        )
                    }
                },
                onFailure = { throwable ->
                    val (msg, offline) = mapRecoveryError(throwable, "Could not start conversation.")
                    _uiState.update {
                        it.copy(isActionInProgress = false, errorMessage = msg, isOfflineError = offline)
                    }
                }
            )
        }
    }

    fun consumeNavigation() {
        _uiState.update { it.copy(navigatedConversationId = null) }
    }

    fun consumeActionMessage() {
        _uiState.update { it.copy(actionSuccessMessage = null) }
    }
}
