package com.rajsv.exitsense.ui.screens.assistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rajsv.exitsense.data.assistant.AssistantActionExecutor
import com.rajsv.exitsense.data.assistant.AssistantDataProvider
import com.rajsv.exitsense.data.assistant.PendingAction
import com.rajsv.exitsense.data.assistant.SessionState
import com.rajsv.exitsense.data.repository.AssistantRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

class AssistantViewModel(
    private var dataProvider: AssistantDataProvider? = null,
    private var actionExecutor: AssistantActionExecutor? = null,
    private val assistantRepository: AssistantRepository = AssistantRepository,
    private val customScope: CoroutineScope? = null,
    private val simulatedDelayMs: Long = 0L
) : ViewModel() {

    private val scope: CoroutineScope
        get() = customScope ?: viewModelScope

    private val _uiState = MutableStateFlow(AssistantUiState())
    val uiState: StateFlow<AssistantUiState> = _uiState.asStateFlow()

    fun setDataProvider(provider: AssistantDataProvider) {
        this.dataProvider = provider
        refreshContextualQuickActions()
    }

    fun setActionExecutor(executor: AssistantActionExecutor) {
        this.actionExecutor = executor
    }

    fun refreshContextualQuickActions() {
        scope.launch {
            val provider = dataProvider ?: return@launch
            val items = provider.getItems()
            val locations = provider.getLocations()
            val suggestions = generateContextualQuickActions(items, locations)
            _uiState.update { it.copy(quickActions = suggestions) }
        }
    }

    fun generateContextualQuickActions(
        items: List<com.rajsv.exitsense.data.model.ReminderItem>,
        locations: List<com.rajsv.exitsense.data.model.Location>
    ): List<QuickAction> {
        val lastMsg = _uiState.value.messages.lastOrNull { it.sender == MessageSender.ASSISTANT }?.text?.lowercase(Locale.getDefault()) ?: ""
        val actions = mutableListOf<QuickAction>()

        if (items.isEmpty()) {
            actions.add(QuickAction("add_first_item", "Add my first item", "Add an item to my checklist", "add"))
            actions.add(QuickAction("add_place", "Add a place", "Add a place", "location"))
            actions.add(QuickAction("first_checklist", "Set up my first checklist", "How do I set up my checklist?", "checklist"))
        } else {
            val primaryLoc = locations.firstOrNull()
            if (primaryLoc != null) {
                val locItems = items.filter { it.locationId == primaryLoc.id || it.locationName.equals(primaryLoc.name, ignoreCase = true) }
                if (locItems.isNotEmpty()) {
                    actions.add(QuickAction("what_to_take", "What should I take for ${primaryLoc.name}?", "What should I take for ${primaryLoc.name}?", "check"))
                    actions.add(QuickAction("check_leaving", "Check before leaving ${primaryLoc.name}", "What should I take before leaving ${primaryLoc.name}?", "bolt"))
                    actions.add(QuickAction("add_to_loc", "Add something to ${primaryLoc.name}", "Add an item for ${primaryLoc.name}", "add"))
                } else {
                    actions.add(QuickAction("add_to_loc", "Add something to ${primaryLoc.name}", "Add an item for ${primaryLoc.name}", "add"))
                    actions.add(QuickAction("show_items", "Show my items", "Show my items", "inventory"))
                }
            } else {
                actions.add(QuickAction("show_items", "Show my items", "Show my items", "inventory"))
                actions.add(QuickAction("add_item", "Add an item", "Add an item to my checklist", "add"))
                actions.add(QuickAction("add_place", "Add a place", "Add a place", "location"))
            }

            if (lastMsg.contains("added") || lastMsg.contains("saved") || lastMsg.contains("done")) {
                actions.add(0, QuickAction("add_another", "Add another item", "Add another item", "add"))
            }
            if (!actions.any { it.id == "show_items" }) {
                actions.add(QuickAction("show_items", "Show my items", "Show my items", "inventory"))
            }
        }
        return actions.distinctBy { it.title }.take(4)
    }

    fun onInputTextChanged(text: String) {
        _uiState.update { it.copy(inputText = text) }
    }

    fun setVoiceMode(enabled: Boolean) {
        _uiState.update { it.copy(isVoiceMode = enabled) }
    }

    fun startVoiceMode() {
        _uiState.update {
            it.copy(
                isVoiceMode = true,
                status = AssistantStatus.LISTENING,
                errorMessage = null
            )
        }
    }

    fun stopVoiceMode() {
        _uiState.update {
            it.copy(
                isVoiceMode = false,
                status = if (it.status == AssistantStatus.LISTENING || it.status == AssistantStatus.RESPONDING) AssistantStatus.READY else it.status
            )
        }
    }

    fun sendMessage(
        customText: String? = null,
        isVoiceInput: Boolean = false,
        onVoiceSpoken: ((String, Boolean) -> Unit)? = null
    ) {
        val textToSend = (customText ?: _uiState.value.inputText).trim()
        if (textToSend.isBlank()) return

        // Check for voice termination commands
        if (isVoiceInput && isVoiceStopCommand(textToSend)) {
            val stopReply = "Voice mode stopped."
            _uiState.update {
                it.copy(
                    inputText = "",
                    isVoiceMode = false,
                    status = AssistantStatus.READY,
                    messages = it.messages + ChatMessage(sender = MessageSender.USER, text = textToSend) +
                            ChatMessage(sender = MessageSender.ASSISTANT, text = stopReply)
                )
            }
            onVoiceSpoken?.invoke(stopReply, false)
            return
        }

        val userMessage = ChatMessage(
            sender = MessageSender.USER,
            text = textToSend
        )

        val currentSessionState = _uiState.value.sessionState

        // Clear input, add user message, transition status to THINKING
        _uiState.update { current ->
            current.copy(
                inputText = "",
                messages = current.messages + userMessage,
                status = AssistantStatus.THINKING,
                errorMessage = null
            )
        }

        scope.launch {
            try {
                if (simulatedDelayMs > 0) {
                    delay(simulatedDelayMs)
                }

                val provider = dataProvider
                if (provider == null) {
                    val fallbackMsg = "ExitSense Assistant is ready. Connect data to query your checklist."
                    _uiState.update {
                        it.copy(
                            status = AssistantStatus.READY,
                            messages = it.messages + ChatMessage(sender = MessageSender.ASSISTANT, text = fallbackMsg)
                        )
                    }
                    if (isVoiceInput) {
                        onVoiceSpoken?.invoke(fallbackMsg, false)
                    }
                    return@launch
                }

                val response = assistantRepository.processQuery(provider, textToSend, currentSessionState)

                if (!response.errorMessage.isNullOrBlank()) {
                    _uiState.update {
                        it.copy(
                            status = AssistantStatus.ERROR,
                            isVoiceMode = false,
                            pendingAction = null,
                            errorMessage = response.errorMessage
                        )
                    }
                    if (isVoiceInput) {
                        onVoiceSpoken?.invoke(response.errorMessage, false)
                    }
                    return@launch
                }

                if (response.autoExecute && response.pendingAction != null) {
                    val executor = actionExecutor
                    val executionResult = executor?.execute(response.pendingAction)

                    val replyText = if (executionResult != null && executionResult.success) {
                        response.answer.ifBlank { executionResult.message }
                    } else {
                        "Failed to complete action: ${executionResult?.message ?: "Unknown error"}"
                    }

                    _uiState.update {
                        it.copy(
                            status = if (isVoiceInput) AssistantStatus.RESPONDING else AssistantStatus.READY,
                            pendingAction = null,
                            sessionState = SessionState.Idle,
                            messages = it.messages + ChatMessage(
                                sender = MessageSender.ASSISTANT,
                                text = replyText
                            )
                        )
                    }

                    if (isVoiceInput) {
                        onVoiceSpoken?.invoke(replyText, false)
                    }
                } else if (response.pendingAction != null) {
                    _uiState.update {
                        it.copy(
                            status = if (isVoiceInput) AssistantStatus.RESPONDING else AssistantStatus.READY,
                            pendingAction = response.pendingAction,
                            sessionState = response.newSessionState,
                            messages = it.messages + ChatMessage(
                                sender = MessageSender.ASSISTANT,
                                text = response.answer
                            )
                        )
                    }

                    if (isVoiceInput) {
                        onVoiceSpoken?.invoke(response.answer, true)
                    }
                } else {
                    val shouldContinue = response.newSessionState !is SessionState.Idle
                    _uiState.update {
                        it.copy(
                            status = if (isVoiceInput) AssistantStatus.RESPONDING else AssistantStatus.READY,
                            pendingAction = null,
                            sessionState = response.newSessionState,
                            messages = it.messages + ChatMessage(
                                sender = MessageSender.ASSISTANT,
                                text = response.answer
                            )
                        )
                    }

                    if (isVoiceInput) {
                        onVoiceSpoken?.invoke(response.answer, shouldContinue)
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        status = AssistantStatus.ERROR,
                        isVoiceMode = false,
                        errorMessage = e.message ?: "Failed to process request"
                    )
                }
            }
        }
    }

    private fun isVoiceStopCommand(text: String): Boolean {
        val clean = text.trim().lowercase(Locale.getDefault()).trim('?', '.', '!')
        val stopPhrases = listOf(
            "stop", "stop listening", "stop voice", "cancel voice", "exit voice",
            "shut up", "bye", "goodbye", "quit", "exit"
        )
        return stopPhrases.contains(clean)
    }

    fun confirmPendingAction(onVoiceSpoken: ((String, Boolean) -> Unit)? = null) {
        val action = _uiState.value.pendingAction ?: return
        val isVoice = _uiState.value.isVoiceMode

        _uiState.update { it.copy(status = AssistantStatus.THINKING) }

        scope.launch {
            try {
                val executor = actionExecutor
                val result = executor?.execute(action)

                val replyText = if (result != null && result.success) {
                    when (action) {
                        is PendingAction.AddItem -> "Done. Your ${action.item.name} is saved."
                        is PendingAction.AddMultipleItems -> {
                            val names = action.items.joinToString(" and ") { it.name }
                            val loc = if (!action.items.first().locationName.isNullOrBlank()) " for ${action.items.first().locationName}" else ""
                            "Done. Saved $names$loc."
                        }
                        is PendingAction.EditItem -> "Done. Updated ${action.item.name}."
                        is PendingAction.DeleteItem -> "Done. Your ${action.item.name} has been deleted."
                        is PendingAction.DeleteMultipleItems -> {
                            val names = action.items.joinToString(", ") { it.name }
                            "Done. Removed ${action.items.size} items ($names)."
                        }
                        is PendingAction.AddLocation -> "Done. ${action.location.name} has been added to your places."
                        is PendingAction.EditLocation -> "Done. Updated place ${action.location.name}."
                        is PendingAction.DeleteLocation -> "Done. Place ${action.location.name} has been removed."
                        is PendingAction.ClearHistory -> "Done. Reminder history has been cleared."
                        else -> result.message
                    }
                } else {
                    "Failed to execute ${action.targetName}: ${result?.message ?: "Unknown error"}"
                }

                _uiState.update {
                    it.copy(
                        status = if (isVoice) AssistantStatus.RESPONDING else AssistantStatus.READY,
                        pendingAction = null,
                        sessionState = SessionState.Idle,
                        messages = it.messages + ChatMessage(
                            sender = MessageSender.ASSISTANT,
                            text = replyText
                        )
                    )
                }

                refreshContextualQuickActions()

                if (isVoice) {
                    onVoiceSpoken?.invoke(replyText, false)
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        status = AssistantStatus.ERROR,
                        pendingAction = null,
                        sessionState = SessionState.Idle,
                        errorMessage = "Execution failed: ${e.message}"
                    )
                }
            }
        }
    }

    fun cancelPendingAction(onVoiceSpoken: ((String, Boolean) -> Unit)? = null) {
        val currentAction = _uiState.value.pendingAction
        val cancelMsg = when {
            currentAction is PendingAction.DeleteMultipleItems -> "Okay, I won't delete them."
            currentAction?.isDestructive == true -> "Okay, I won't delete it."
            else -> "No problem. I won't save that."
        }
        val isVoice = _uiState.value.isVoiceMode

        _uiState.update {
            it.copy(
                pendingAction = null,
                sessionState = SessionState.Idle,
                status = if (isVoice) AssistantStatus.RESPONDING else AssistantStatus.READY,
                messages = it.messages + ChatMessage(
                    sender = MessageSender.ASSISTANT,
                    text = cancelMsg
                )
            )
        }

        refreshContextualQuickActions()

        if (isVoice) {
            onVoiceSpoken?.invoke(cancelMsg, false)
        }
    }

    fun handleQuickAction(action: QuickAction) {
        sendMessage(action.prompt)
    }

    fun startListening() {
        _uiState.update { it.copy(status = AssistantStatus.LISTENING, errorMessage = null) }
    }

    fun stopListening() {
        _uiState.update { current ->
            if (current.status == AssistantStatus.LISTENING) {
                current.copy(status = AssistantStatus.READY)
            } else {
                current
            }
        }
    }

    fun toggleListening() {
        if (_uiState.value.status == AssistantStatus.LISTENING) {
            stopListening()
        } else {
            startListening()
        }
    }

    fun onSpeechRecognized(
        recognizedText: String,
        candidates: List<String> = listOf(recognizedText),
        onVoiceSpoken: ((String, Boolean) -> Unit)? = null
    ) {
        scope.launch {
            val provider = dataProvider
            val knownLocations = provider?.getLocations() ?: emptyList()
            val knownItems = provider?.getItems() ?: emptyList()
            val currentSessionState = _uiState.value.sessionState

            // 1. Contextually select best candidate among alternatives
            val bestCandidate = com.rajsv.exitsense.data.assistant.SpeechTextNormalizer.selectBestCandidate(
                candidates = candidates.ifEmpty { listOf(recognizedText) },
                sessionState = currentSessionState,
                knownLocations = knownLocations,
                knownItems = knownItems
            )

            // 2. Normalize spoken numbers, phonetic artifacts, and affirmation tokens
            val normalizedText = com.rajsv.exitsense.data.assistant.SpeechTextNormalizer.normalizeUtterance(
                rawText = bestCandidate,
                sessionState = currentSessionState,
                knownLocations = knownLocations,
                knownItems = knownItems
            )

            _uiState.update { it.copy(inputText = normalizedText) }

            if (normalizedText.isNotBlank()) {
                sendMessage(
                    customText = normalizedText,
                    isVoiceInput = true,
                    onVoiceSpoken = onVoiceSpoken
                )
            } else {
                _uiState.update { it.copy(status = AssistantStatus.READY) }
            }
        }
    }

    fun onSpeechPartialResult(partialText: String) {
        _uiState.update { it.copy(inputText = partialText, status = AssistantStatus.LISTENING) }
    }

    fun onSpeechRecovering() {
        _uiState.update {
            it.copy(status = AssistantStatus.RECOVERING, errorMessage = null)
        }
    }

    fun onSpeechError(errorMessage: String, isFatal: Boolean = false) {
        _uiState.update {
            it.copy(
                status = if (isFatal) AssistantStatus.ERROR else (if (it.isVoiceMode) AssistantStatus.RECOVERING else AssistantStatus.READY),
                isVoiceMode = if (isFatal) false else it.isVoiceMode,
                errorMessage = if (isFatal) errorMessage else null
            )
        }
    }

    fun clearConversation() {
        _uiState.update {
            it.copy(
                messages = emptyList(),
                status = AssistantStatus.READY,
                errorMessage = null,
                inputText = "",
                isVoiceMode = false,
                pendingAction = null,
                sessionState = SessionState.Idle
            )
        }
    }

    fun dismissError() {
        _uiState.update {
            it.copy(
                errorMessage = null,
                status = if (it.status == AssistantStatus.ERROR) AssistantStatus.READY else it.status
            )
        }
    }

    fun setError(message: String) {
        _uiState.update {
            it.copy(
                errorMessage = message,
                status = AssistantStatus.ERROR,
                isVoiceMode = false
            )
        }
    }
}
