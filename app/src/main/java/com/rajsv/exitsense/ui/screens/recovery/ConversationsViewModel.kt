package com.rajsv.exitsense.ui.screens.recovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rajsv.exitsense.data.model.recovery.Conversation
import com.rajsv.exitsense.data.model.recovery.LostAndFoundPost
import com.rajsv.exitsense.data.repository.recovery.ConversationGateway
import com.rajsv.exitsense.data.repository.recovery.ConversationRepository
import com.rajsv.exitsense.data.repository.recovery.LostAndFoundGateway
import com.rajsv.exitsense.data.repository.recovery.LostAndFoundRepository
import com.rajsv.exitsense.data.repository.recovery.RecoveryIdentityRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel for [RecoveryConversationsScreen].
 *
 * Streams all conversations where the authenticated user is an authorized participant,
 * enriches each thread with linked post summary metadata, and strictly masks peer IDs.
 */
class ConversationsViewModel(
    private val conversationGateway: ConversationGateway = ConversationRepository(),
    private val lostAndFoundGateway: LostAndFoundGateway = LostAndFoundRepository(),
    private val customScope: CoroutineScope? = null
) : ViewModel() {

    private val scope: CoroutineScope
        get() = customScope ?: viewModelScope

    private val _uiState = MutableStateFlow(ConversationsUiState())
    val uiState: StateFlow<ConversationsUiState> = _uiState.asStateFlow()

    private val postCache = mutableMapOf<String, LostAndFoundPost?>()
    private var observeJob: Job? = null
    private var observedUid: String? = null

    fun startObserving(currentUid: String) {
        if (currentUid.isBlank()) {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    errorMessage = "Sign in to view your Recovery Network conversations.",
                    isOfflineError = false
                )
            }
            return
        }
        if (observeJob?.isActive == true && observedUid == currentUid) return

        observedUid = currentUid
        observeJob?.cancel()
        _uiState.update { it.copy(isLoading = true, errorMessage = null, isOfflineError = false) }

        observeJob = scope.launch {
            conversationGateway.observeUserConversations(currentUid)
                .catch { throwable ->
                    val (msg, offline) = mapRecoveryError(throwable, "Unable to load your conversations.")
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = msg,
                            isOfflineError = offline
                        )
                    }
                }
                .collect { conversations ->
                    // Refresh linked post metadata for status/title accuracy
                    conversations.forEach { conv ->
                        if (conv.postId.isNotBlank()) {
                            lostAndFoundGateway.getPost(conv.postId).onSuccess { post ->
                                postCache[conv.postId] = post
                            }
                        }
                    }

                    val summaryItems = conversations
                        .filter { it.isParticipant(currentUid) }
                        .map { conv ->
                            val linkedPost = postCache[conv.postId]
                            toSummaryItem(
                                conversation = conv,
                                linkedPost = linkedPost,
                                currentUid = currentUid
                            )
                        }

                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            conversations = summaryItems,
                            errorMessage = null,
                            isOfflineError = false
                        )
                    }
                }
        }
    }

    fun retry(currentUid: String) {
        observedUid = null
        observeJob?.cancel()
        observeJob = null
        postCache.clear()
        startObserving(currentUid)
    }

    private fun toSummaryItem(
        conversation: Conversation,
        linkedPost: LostAndFoundPost?,
        currentUid: String
    ): ConversationSummaryItem {
        val peerIdx = conversation.participantUids.indexOfFirst { it != currentUid }
        val rawPeerPublicId = when {
            peerIdx >= 0 && peerIdx < conversation.participantPublicIds.size ->
                conversation.participantPublicIds[peerIdx]
            linkedPost != null && linkedPost.createdByUid != currentUid ->
                linkedPost.creatorPublicId
            else -> ""
        }
        val maskedPeer = if (rawPeerPublicId.isBlank()) {
            "ExitSense ID ••••"
        } else {
            RecoveryIdentityRepository.maskPublicId(rawPeerPublicId)
        }

        return ConversationSummaryItem(
            conversation = conversation,
            peerPublicIdMasked = maskedPeer,
            postTitle = linkedPost?.title,
            postType = linkedPost?.type,
            postStatus = linkedPost?.status,
            isCurrentUserOwner = linkedPost?.isOwner(currentUid) == true
        )
    }
}
