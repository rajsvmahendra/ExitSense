package com.rajsv.exitsense.ui.screens.recovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rajsv.exitsense.data.model.recovery.Conversation
import com.rajsv.exitsense.data.model.recovery.ConversationStatus
import com.rajsv.exitsense.data.model.recovery.LostAndFoundPost
import com.rajsv.exitsense.data.model.recovery.Message
import com.rajsv.exitsense.data.model.recovery.PostStatus
import com.rajsv.exitsense.data.model.recovery.PostType
import com.rajsv.exitsense.data.model.recovery.ReturnRecord
import com.rajsv.exitsense.data.model.recovery.ReturnStatus
import com.rajsv.exitsense.data.repository.recovery.ConversationGateway
import com.rajsv.exitsense.data.repository.recovery.ConversationRepository
import com.rajsv.exitsense.data.repository.recovery.LostAndFoundGateway
import com.rajsv.exitsense.data.repository.recovery.LostAndFoundRepository
import com.rajsv.exitsense.data.repository.recovery.MessageGateway
import com.rajsv.exitsense.data.repository.recovery.MessageRepository
import com.rajsv.exitsense.data.repository.recovery.RecoveryIdentity
import com.rajsv.exitsense.data.repository.recovery.RecoveryIdentityRepository
import com.rajsv.exitsense.data.repository.recovery.ReturnRecordGateway
import com.rajsv.exitsense.data.repository.recovery.ReturnRecordRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel for [RecoveryChatScreen], handling strict participant authorization,
 * real-time messaging, and concurrency-safe two-party handover confirmation.
 */
class RecoveryChatViewModel(
    private val conversationGateway: ConversationGateway = ConversationRepository(),
    private val messageGateway: MessageGateway = MessageRepository(),
    private val lostAndFoundGateway: LostAndFoundGateway = LostAndFoundRepository(),
    private val returnRecordGateway: ReturnRecordGateway = ReturnRecordRepository(),
    private val customScope: CoroutineScope? = null
) : ViewModel() {

    private val scope: CoroutineScope
        get() = customScope ?: viewModelScope

    private val _uiState = MutableStateFlow(RecoveryChatUiState())
    val uiState: StateFlow<RecoveryChatUiState> = _uiState.asStateFlow()

    private var conversationJob: Job? = null
    private var messagesJob: Job? = null
    private var postJob: Job? = null
    private var returnsJob: Job? = null

    private var activeConversationId: String? = null
    private var activeUid: String? = null
    private var activePostId: String? = null

    fun startObserving(conversationId: String, currentIdentity: RecoveryIdentity) {
        if (conversationId.isBlank() || currentIdentity.uid.isBlank()) {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isAccessDenied = true,
                    errorMessage = "Invalid conversation or unauthenticated session."
                )
            }
            return
        }
        if (conversationJob?.isActive == true &&
            activeConversationId == conversationId &&
            activeUid == currentIdentity.uid
        ) {
            return
        }

        cancelAllListeners()
        activeConversationId = conversationId
        activeUid = currentIdentity.uid
        activePostId = null

        _uiState.update {
            it.copy(
                isLoading = true,
                isAccessDenied = false,
                errorMessage = null,
                isOfflineError = false
            )
        }

        conversationJob = scope.launch {
            conversationGateway.observeConversation(conversationId)
                .catch { throwable ->
                    val (msg, offline) = mapRecoveryError(throwable, "Unable to open conversation.")
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = msg,
                            isOfflineError = offline
                        )
                    }
                }
                .collect { conversation ->
                    if (conversation == null || !conversation.isParticipant(currentIdentity.uid)) {
                        cancelSecondaryListeners()
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                isAccessDenied = true,
                                conversation = null,
                                messages = emptyList(),
                                activeReturnRecord = null,
                                errorMessage = if (conversation == null) {
                                    "Conversation not found or no longer accessible."
                                } else {
                                    "Access denied: only the two conversation participants can open this thread."
                                }
                            )
                        }
                        return@collect
                    }

                    val peerMasked = resolvePeerMaskedPublicId(
                        conversation = conversation,
                        linkedPost = _uiState.value.linkedPost,
                        currentUid = currentIdentity.uid
                    )

                    _uiState.update { current ->
                        val updated = current.copy(
                            isLoading = false,
                            isAccessDenied = false,
                            conversation = conversation,
                            peerPublicIdMasked = peerMasked
                        )
                        recomputeHandoverDerivedFields(updated, currentIdentity.uid)
                    }

                    ensureMessagesListener(conversationId)
                    if (conversation.postId.isNotBlank() && activePostId != conversation.postId) {
                        activePostId = conversation.postId
                        ensurePostAndReturnsListeners(conversation.postId, currentIdentity.uid)
                    }
                }
        }
    }

    private fun ensureMessagesListener(conversationId: String) {
        if (messagesJob?.isActive == true) return
        messagesJob = scope.launch {
            messageGateway.observeMessages(conversationId)
                .catch { throwable ->
                    val (msg, offline) = mapRecoveryError(throwable, "Unable to stream messages.")
                    _uiState.update { it.copy(errorMessage = msg, isOfflineError = offline) }
                }
                .collect { messages ->
                    _uiState.update { it.copy(messages = messages) }
                }
        }
    }

    private fun ensurePostAndReturnsListeners(postId: String, currentUid: String) {
        postJob?.cancel()
        returnsJob?.cancel()

        postJob = scope.launch {
            lostAndFoundGateway.observePost(postId)
                .catch { throwable ->
                    val (msg, offline) = mapRecoveryError(throwable, "Unable to load linked post.")
                    _uiState.update { it.copy(errorMessage = msg, isOfflineError = offline) }
                }
                .collect { post ->
                    _uiState.update { current ->
                        val peerMasked = current.conversation?.let { conv ->
                            resolvePeerMaskedPublicId(conv, post, currentUid)
                        } ?: current.peerPublicIdMasked
                        val updated = current.copy(
                            linkedPost = post,
                            peerPublicIdMasked = peerMasked
                        )
                        recomputeHandoverDerivedFields(updated, currentUid)
                    }
                }
        }

        returnsJob = scope.launch {
            returnRecordGateway.observeReturnRecordsForPost(postId, currentUid)
                .catch { throwable ->
                    val (msg, offline) = mapRecoveryError(throwable, "Unable to observe handover status.")
                    _uiState.update { it.copy(errorMessage = msg, isOfflineError = offline) }
                }
                .collect { records ->
                    _uiState.update { current ->
                        val updated = current.copy(returnRecords = records)
                        recomputeHandoverDerivedFields(updated, currentUid)
                    }
                }
        }
    }

    fun onComposerTextChanged(text: String) {
        _uiState.update {
            it.copy(
                composerText = text.take(MessageRepository.MAX_MESSAGE_LENGTH),
                errorMessage = null
            )
        }
    }

    fun sendMessage(currentIdentity: RecoveryIdentity) {
        val state = _uiState.value
        val conversation = state.conversation ?: return
        if (state.isAccessDenied || state.isSendingMessage) return
        if (!conversation.isParticipant(currentIdentity.uid)) {
            _uiState.update {
                it.copy(
                    isAccessDenied = true,
                    errorMessage = "Only authorized participants can send messages."
                )
            }
            return
        }
        if (conversation.status != ConversationStatus.ACTIVE) {
            _uiState.update {
                it.copy(errorMessage = "This conversation is closed and cannot receive new messages.")
            }
            return
        }

        val trimmed = state.composerText.trim()
        if (trimmed.isBlank()) return

        scope.launch {
            _uiState.update { it.copy(isSendingMessage = true, errorMessage = null, isOfflineError = false) }
            val message = Message(
                conversationId = conversation.conversationId,
                senderUid = currentIdentity.uid,
                senderPublicId = currentIdentity.publicId,
                text = trimmed
            )
            messageGateway.sendMessage(conversation.conversationId, message).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            composerText = "",
                            isSendingMessage = false
                        )
                    }
                },
                onFailure = { throwable ->
                    val (msg, offline) = mapRecoveryError(throwable, "Failed to send message.")
                    _uiState.update {
                        it.copy(
                            isSendingMessage = false,
                            errorMessage = msg,
                            isOfflineError = offline
                        )
                    }
                }
            )
        }
    }

    fun initiateHandover(currentIdentity: RecoveryIdentity) {
        val state = _uiState.value
        val conversation = state.conversation ?: return
        val post = state.linkedPost ?: return

        if (state.isAccessDenied || state.isHandoverActionInProgress) return
        if (!conversation.isParticipant(currentIdentity.uid)) {
            _uiState.update { it.copy(errorMessage = "Only conversation participants can initiate handover.") }
            return
        }
        if (post.status != PostStatus.ACTIVE && post.status != PostStatus.IN_CONTACT) {
            _uiState.update {
                it.copy(errorMessage = "Handover cannot be started when the post is ${post.status.name.lowercase()}.")
            }
            return
        }

        val conversationRecords = filterRecordsForConversation(state.returnRecords, conversation)
        val existingActive = conversationRecords.firstOrNull {
            it.status == ReturnStatus.PENDING || it.status == ReturnStatus.CONFIRMED
        }
        if (existingActive != null) {
            _uiState.update {
                it.copy(
                    statusBannerMessage = "A handover workflow is already in progress for this item."
                )
            }
            return
        }

        val parties = resolveReturnParties(post, conversation, currentIdentity)
        if (parties == null) {
            _uiState.update {
                it.copy(errorMessage = "Unable to map Reporter and Finder roles for this conversation.")
            }
            return
        }

        val record = ReturnRecord(
            returnId = "",
            postId = post.id,
            reporterUid = parties.reporterUid,
            finderUid = parties.finderUid,
            reporterPublicId = parties.reporterPublicId,
            finderPublicId = parties.finderPublicId,
            reporterConfirmed = false,
            finderConfirmed = false,
            status = ReturnStatus.PENDING
        )

        scope.launch {
            _uiState.update {
                it.copy(
                    isHandoverActionInProgress = true,
                    errorMessage = null,
                    isOfflineError = false
                )
            }
            returnRecordGateway.createReturnRecord(record).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            isHandoverActionInProgress = false,
                            statusBannerMessage = "Handover started. Both participants must independently confirm."
                        )
                    }
                },
                onFailure = { throwable ->
                    val (msg, offline) = mapRecoveryError(throwable, "Unable to initiate handover.")
                    _uiState.update {
                        it.copy(
                            isHandoverActionInProgress = false,
                            errorMessage = msg,
                            isOfflineError = offline
                        )
                    }
                }
            )
        }
    }

    fun confirmHandover(currentIdentity: RecoveryIdentity) {
        val state = _uiState.value
        val record = state.activeReturnRecord ?: return
        val post = state.linkedPost
        if (state.isAccessDenied || state.isHandoverActionInProgress) return
        if (record.status != ReturnStatus.PENDING) return
        if (!record.isParticipant(currentIdentity.uid)) {
            _uiState.update { it.copy(errorMessage = "You are not authorized to confirm this handover.") }
            return
        }

        if (state.hasCurrentUserConfirmed) {
            _uiState.update {
                it.copy(statusBannerMessage = "You have already confirmed. Waiting for the other participant.")
            }
            return
        }

        scope.launch {
            _uiState.update {
                it.copy(
                    isHandoverActionInProgress = true,
                    errorMessage = null,
                    isOfflineError = false
                )
            }
            returnRecordGateway.confirmReturn(
                returnId = record.returnId,
                callerUid = currentIdentity.uid,
                postId = record.postId,
                isPostOwner = post?.isOwner(currentIdentity.uid) == true
            ).fold(
                onSuccess = { updatedRecord ->
                    val banner = if (updatedRecord.status == ReturnStatus.CONFIRMED) {
                        "Both confirmations recorded! Item is now marked Returned."
                    } else {
                        "Your confirmation is saved. Waiting for the other participant to confirm."
                    }
                    _uiState.update { current ->
                        val updatedList = replaceOrInsertRecord(current.returnRecords, updatedRecord)
                        val updatedState = current.copy(
                            isHandoverActionInProgress = false,
                            returnRecords = updatedList,
                            statusBannerMessage = banner
                        )
                        recomputeHandoverDerivedFields(updatedState, currentIdentity.uid)
                    }
                },
                onFailure = { throwable ->
                    val (msg, offline) = mapRecoveryError(throwable, "Could not save handover confirmation.")
                    _uiState.update {
                        it.copy(
                            isHandoverActionInProgress = false,
                            errorMessage = msg,
                            isOfflineError = offline
                        )
                    }
                }
            )
        }
    }

    fun cancelHandover(currentIdentity: RecoveryIdentity) {
        val state = _uiState.value
        val record = state.activeReturnRecord ?: return
        if (state.isAccessDenied || state.isHandoverActionInProgress) return
        if (record.status != ReturnStatus.PENDING) return
        if (!record.isParticipant(currentIdentity.uid)) {
            _uiState.update { it.copy(errorMessage = "You are not authorized to cancel this handover.") }
            return
        }

        scope.launch {
            _uiState.update {
                it.copy(
                    isHandoverActionInProgress = true,
                    errorMessage = null,
                    isOfflineError = false
                )
            }
            returnRecordGateway.cancelReturn(record.returnId, currentIdentity.uid).fold(
                onSuccess = {
                    val cancelledRecord = record.copy(status = ReturnStatus.CANCELLED)
                    _uiState.update { current ->
                        val updatedList = replaceOrInsertRecord(current.returnRecords, cancelledRecord)
                        val updatedState = current.copy(
                            isHandoverActionInProgress = false,
                            returnRecords = updatedList,
                            statusBannerMessage = "Handover request cancelled."
                        )
                        recomputeHandoverDerivedFields(updatedState, currentIdentity.uid)
                    }
                },
                onFailure = { throwable ->
                    val (msg, offline) = mapRecoveryError(throwable, "Unable to cancel handover.")
                    _uiState.update {
                        it.copy(
                            isHandoverActionInProgress = false,
                            errorMessage = msg,
                            isOfflineError = offline
                        )
                    }
                }
            )
        }
    }

    fun closeConversation(currentIdentity: RecoveryIdentity) {
        val state = _uiState.value
        val conversation = state.conversation ?: return
        val post = state.linkedPost ?: return
        if (state.isAccessDenied || state.isClosingConversation) return
        if (!conversation.isParticipant(currentIdentity.uid)) return
        if (conversation.status != ConversationStatus.ACTIVE) return
        if (post.status != PostStatus.RETURNED && post.status != PostStatus.CLOSED) {
            _uiState.update {
                it.copy(errorMessage = "Conversations can only be closed after the item is Returned or Closed.")
            }
            return
        }

        scope.launch {
            _uiState.update { it.copy(isClosingConversation = true, errorMessage = null, isOfflineError = false) }
            conversationGateway.closeConversation(conversation.conversationId).fold(
                onSuccess = {
                    _uiState.update { current ->
                        current.copy(
                            isClosingConversation = false,
                            conversation = current.conversation?.copy(status = ConversationStatus.CLOSED),
                            statusBannerMessage = "Conversation closed."
                        )
                    }
                },
                onFailure = { throwable ->
                    val (msg, offline) = mapRecoveryError(throwable, "Unable to close conversation.")
                    _uiState.update {
                        it.copy(
                            isClosingConversation = false,
                            errorMessage = msg,
                            isOfflineError = offline
                        )
                    }
                }
            )
        }
    }

    fun retry(conversationId: String, currentIdentity: RecoveryIdentity) {
        activeConversationId = null
        activeUid = null
        activePostId = null
        cancelAllListeners()
        startObserving(conversationId, currentIdentity)
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null, isOfflineError = false) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(statusBannerMessage = null) }
    }

    private fun recomputeHandoverDerivedFields(
        state: RecoveryChatUiState,
        currentUid: String
    ): RecoveryChatUiState {
        val conversation = state.conversation
        val post = state.linkedPost
        val role = resolveCurrentUserRole(post, conversation, currentUid)

        val scopedRecords = if (conversation != null) {
            filterRecordsForConversation(state.returnRecords, conversation)
        } else {
            state.returnRecords
        }

        val activeRecord = scopedRecords.firstOrNull { it.status == ReturnStatus.PENDING }
            ?: scopedRecords.firstOrNull { it.status == ReturnStatus.CONFIRMED }
            ?: scopedRecords.firstOrNull()

        val (currentConfirmed, peerConfirmed) = when {
            activeRecord == null -> false to false
            currentUid == activeRecord.reporterUid ->
                activeRecord.reporterConfirmed to activeRecord.finderConfirmed
            currentUid == activeRecord.finderUid ->
                activeRecord.finderConfirmed to activeRecord.reporterConfirmed
            else -> false to false
        }

        return state.copy(
            activeReturnRecord = activeRecord,
            currentUserRole = role,
            hasCurrentUserConfirmed = currentConfirmed,
            hasPeerConfirmed = peerConfirmed
        )
    }

    private fun resolveCurrentUserRole(
        post: LostAndFoundPost?,
        conversation: Conversation?,
        currentUid: String
    ): HandoverRole {
        if (post == null || conversation == null || !conversation.isParticipant(currentUid)) {
            return HandoverRole.NONE
        }
        return when (post.type) {
            PostType.LOST -> if (currentUid == post.createdByUid) HandoverRole.REPORTER else HandoverRole.FINDER
            PostType.FOUND -> if (currentUid == post.createdByUid) HandoverRole.FINDER else HandoverRole.REPORTER
        }
    }

    private data class ReturnParties(
        val reporterUid: String,
        val finderUid: String,
        val reporterPublicId: String,
        val finderPublicId: String
    )

    private fun resolveReturnParties(
        post: LostAndFoundPost,
        conversation: Conversation,
        currentIdentity: RecoveryIdentity
    ): ReturnParties? {
        val peerFromOwnerUid = conversation.participantUids.firstOrNull { it != post.createdByUid }
            ?: return null
        if (peerFromOwnerUid == post.createdByUid) return null

        val ownerPublicId = post.creatorPublicId.ifBlank {
            publicIdForUid(conversation, post.createdByUid, currentIdentity)
        }
        val otherPublicId = publicIdForUid(conversation, peerFromOwnerUid, currentIdentity)

        return when (post.type) {
            PostType.LOST -> ReturnParties(
                reporterUid = post.createdByUid,
                finderUid = peerFromOwnerUid,
                reporterPublicId = ownerPublicId,
                finderPublicId = otherPublicId
            )
            PostType.FOUND -> ReturnParties(
                reporterUid = peerFromOwnerUid,
                finderUid = post.createdByUid,
                reporterPublicId = otherPublicId,
                finderPublicId = ownerPublicId
            )
        }
    }

    private fun publicIdForUid(
        conversation: Conversation,
        uid: String,
        currentIdentity: RecoveryIdentity
    ): String {
        val idx = conversation.participantUids.indexOf(uid)
        val fromConv = if (idx >= 0 && idx < conversation.participantPublicIds.size) {
            conversation.participantPublicIds[idx]
        } else {
            ""
        }
        return fromConv.ifBlank {
            if (uid == currentIdentity.uid) currentIdentity.publicId else ""
        }
    }

    private fun resolvePeerMaskedPublicId(
        conversation: Conversation,
        linkedPost: LostAndFoundPost?,
        currentUid: String
    ): String {
        val peerIdx = conversation.participantUids.indexOfFirst { it != currentUid }
        val rawPeerPublicId = when {
            peerIdx >= 0 && peerIdx < conversation.participantPublicIds.size ->
                conversation.participantPublicIds[peerIdx]
            linkedPost != null && linkedPost.createdByUid != currentUid ->
                linkedPost.creatorPublicId
            else -> ""
        }
        return if (rawPeerPublicId.isBlank()) {
            "ExitSense ID ••••"
        } else {
            RecoveryIdentityRepository.maskPublicId(rawPeerPublicId)
        }
    }

    private fun filterRecordsForConversation(
        records: List<ReturnRecord>,
        conversation: Conversation
    ): List<ReturnRecord> = records.filter { rec ->
        conversation.isParticipant(rec.reporterUid) && conversation.isParticipant(rec.finderUid)
    }

    private fun replaceOrInsertRecord(
        records: List<ReturnRecord>,
        updated: ReturnRecord
    ): List<ReturnRecord> {
        val idx = records.indexOfFirst { it.returnId == updated.returnId && updated.returnId.isNotBlank() }
        return if (idx >= 0) {
            records.toMutableList().apply { set(idx, updated) }
        } else {
            listOf(updated) + records
        }
    }

    private fun cancelSecondaryListeners() {
        messagesJob?.cancel()
        postJob?.cancel()
        returnsJob?.cancel()
        messagesJob = null
        postJob = null
        returnsJob = null
    }

    private fun cancelAllListeners() {
        conversationJob?.cancel()
        conversationJob = null
        cancelSecondaryListeners()
    }

    override fun onCleared() {
        super.onCleared()
        cancelAllListeners()
    }
}
