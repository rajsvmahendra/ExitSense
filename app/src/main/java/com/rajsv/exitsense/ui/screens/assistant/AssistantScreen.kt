package com.rajsv.exitsense.ui.screens.assistant

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.rajsv.exitsense.data.assistant.RepositoryActionExecutor
import com.rajsv.exitsense.data.assistant.RepositoryAssistantDataProvider
import com.rajsv.exitsense.data.assistant.SpeechRecognitionHelper
import com.rajsv.exitsense.data.assistant.SpeechRecognitionState
import com.rajsv.exitsense.data.assistant.ai.AiApiConfig
import com.rajsv.exitsense.data.model.SettingsDataStore
import com.rajsv.exitsense.service.VoiceHelper
import com.rajsv.exitsense.ui.components.AmbientHeaderGlow
import com.rajsv.exitsense.ui.components.rememberPrefersReducedMotion
import com.rajsv.exitsense.ui.components.rememberSignalPalette

@Composable
fun AssistantScreen(
    navController: NavController? = null,
    onNavigateBack: (() -> Unit)? = { navController?.popBackStack() },
    viewModel: AssistantViewModel? = null
) {
    val context = LocalContext.current
    val owner = (context as? androidx.lifecycle.ViewModelStoreOwner)
    val assistantViewModel: AssistantViewModel = viewModel ?: if (owner != null) {
        viewModel(viewModelStoreOwner = owner)
    } else {
        viewModel()
    }
    val uiState by assistantViewModel.uiState.collectAsState()
    val aiConfig by SettingsDataStore.getAiConfig(context).collectAsState(initial = AiApiConfig())
    val listState = rememberLazyListState()
    val reducedMotion = rememberPrefersReducedMotion()
    val palette = rememberSignalPalette()

    LaunchedEffect(aiConfig) {
        com.rajsv.exitsense.data.assistant.ai.AiConfigManager.updateConfig(aiConfig)
    }

    val speechHelper = remember {
        lateinit var helper: SpeechRecognitionHelper
        helper = SpeechRecognitionHelper(context) { state ->
            when (state) {
                is SpeechRecognitionState.ReadyForSpeech,
                is SpeechRecognitionState.Listening -> {
                    assistantViewModel.startListening()
                }
                is SpeechRecognitionState.PartialResult -> {
                    assistantViewModel.onSpeechPartialResult(state.text)
                }
                is SpeechRecognitionState.Success -> {
                    assistantViewModel.onSpeechRecognized(state.text, state.candidates) { spokenResponse, shouldContinueListening ->
                        VoiceHelper.speak(context, spokenResponse) {
                            if (assistantViewModel.uiState.value.isVoiceMode && shouldContinueListening) {
                                helper.startListening()
                            } else {
                                assistantViewModel.stopVoiceMode()
                                helper.stopListening()
                            }
                        }
                    }
                }
                is SpeechRecognitionState.Recovering -> {
                    assistantViewModel.onSpeechRecovering()
                }
                is SpeechRecognitionState.Error -> {
                    assistantViewModel.onSpeechError(state.message, isFatal = !state.isRecoverable)
                }
                is SpeechRecognitionState.Idle -> {
                    if (!assistantViewModel.uiState.value.isVoiceMode) {
                        assistantViewModel.stopListening()
                    }
                }
            }
        }
        helper
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            assistantViewModel.startVoiceMode()
            speechHelper.startListening()
        } else {
            assistantViewModel.setError("Microphone permission is required for voice input.")
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            VoiceHelper.stop()
            speechHelper.stopListening()
            assistantViewModel.stopVoiceMode()
        }
    }

    LaunchedEffect(context) {
        val appContext = context.applicationContext
        VoiceHelper.init(appContext)
        assistantViewModel.setDataProvider(RepositoryAssistantDataProvider(appContext))
        assistantViewModel.setActionExecutor(RepositoryActionExecutor(appContext))
    }

    LaunchedEffect(uiState.messages.size, uiState.status, uiState.pendingAction) {
        val totalItems = uiState.messages.size + if (uiState.status == AssistantStatus.THINKING) 1 else 0
        if (totalItems > 0) {
            listState.animateScrollToItem(totalItems - 1)
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
            ),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AssistantHeader(
                status = uiState.status,
                gatewayEnabled = aiConfig.enabled,
                onNavigateBack = onNavigateBack,
                onClearConversation = {
                    VoiceHelper.stop()
                    speechHelper.stopListening()
                    assistantViewModel.clearConversation()
                }
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                if (uiState.pendingAction != null) {
                    ActionConfirmationCard(
                        action = uiState.pendingAction!!,
                        onConfirm = {
                            assistantViewModel.confirmPendingAction { spoken, _ ->
                                VoiceHelper.speak(context, spoken) {
                                    assistantViewModel.stopVoiceMode()
                                    speechHelper.stopListening()
                                }
                            }
                        },
                        onCancel = {
                            assistantViewModel.cancelPendingAction { spoken, _ ->
                                VoiceHelper.speak(context, spoken) {
                                    assistantViewModel.stopVoiceMode()
                                    speechHelper.stopListening()
                                }
                            }
                        }
                    )
                }

                if (uiState.errorMessage != null) {
                    ErrorBanner(
                        errorMessage = uiState.errorMessage ?: "",
                        onDismiss = { assistantViewModel.dismissError() }
                    )
                }

                if (uiState.status == AssistantStatus.LISTENING) {
                    ListeningBar(
                        onStopListening = {
                            VoiceHelper.stop()
                            speechHelper.stopListening()
                            assistantViewModel.stopVoiceMode()
                        }
                    )
                }

                if (uiState.messages.isNotEmpty() && uiState.pendingAction == null && uiState.status != AssistantStatus.LISTENING && uiState.quickActions.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(uiState.quickActions, key = { it.id }) { action ->
                            SuggestionChip(
                                onClick = {
                                    VoiceHelper.stop()
                                    speechHelper.stopListening()
                                    assistantViewModel.stopVoiceMode()
                                    assistantViewModel.handleQuickAction(action)
                                },
                                label = {
                                    Text(
                                        text = action.title,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                colors = SuggestionChipDefaults.suggestionChipColors(
                                    containerColor = palette.surface,
                                    labelColor = palette.textPrimary
                                ),
                                border = SuggestionChipDefaults.suggestionChipBorder(
                                    enabled = true,
                                    borderColor = palette.border
                                ),
                                shape = RoundedCornerShape(14.dp)
                            )
                        }
                    }
                }

                MessageComposer(
                    inputText = uiState.inputText,
                    onInputTextChanged = { assistantViewModel.onInputTextChanged(it) },
                    onSendMessage = {
                        VoiceHelper.stop()
                        speechHelper.stopListening()
                        assistantViewModel.stopVoiceMode()
                        assistantViewModel.sendMessage()
                    },
                    onMicClick = {
                        if (uiState.isVoiceMode || uiState.status == AssistantStatus.LISTENING || uiState.status == AssistantStatus.RESPONDING) {
                            VoiceHelper.stop()
                            speechHelper.stopListening()
                            assistantViewModel.stopVoiceMode()
                        } else {
                            val hasPermission = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED

                            if (hasPermission) {
                                VoiceHelper.stop()
                                assistantViewModel.startVoiceMode()
                                speechHelper.startListening()
                            } else {
                                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                    isListening = uiState.isVoiceMode || uiState.status == AssistantStatus.LISTENING,
                    isThinking = uiState.status == AssistantStatus.THINKING
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            AmbientHeaderGlow(
                palette = palette,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
            )

            if (uiState.messages.isEmpty()) {
                WelcomeStateView(
                    quickActions = uiState.quickActions,
                    status = uiState.status,
                    gatewayEnabled = aiConfig.enabled,
                    onQuickActionClick = { action ->
                        VoiceHelper.stop()
                        speechHelper.stopListening()
                        assistantViewModel.stopVoiceMode()
                        assistantViewModel.handleQuickAction(action)
                    }
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp)
                ) {
                    items(
                        items = uiState.messages,
                        key = { it.id }
                    ) { message ->
                        if (reducedMotion) {
                            when (message.sender) {
                                MessageSender.USER -> UserMessageBubble(message = message)
                                MessageSender.ASSISTANT -> AssistantMessageBubble(message = message)
                            }
                        } else {
                            AnimatedVisibility(
                                visible = true,
                                enter = fadeIn(tween(260)) + slideInVertically(tween(260)) { 18 }
                            ) {
                                when (message.sender) {
                                    MessageSender.USER -> UserMessageBubble(message = message)
                                    MessageSender.ASSISTANT -> AssistantMessageBubble(message = message)
                                }
                            }
                        }
                    }

                    if (uiState.status == AssistantStatus.THINKING) {
                        item(key = "thinking_indicator") {
                            ThinkingBubble()
                        }
                    }
                }
            }
        }
    }
}
