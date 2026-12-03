package com.rajsv.exitsense.ui.screens.recovery

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rajsv.exitsense.data.model.recovery.ConversationStatus
import com.rajsv.exitsense.data.model.recovery.Message
import com.rajsv.exitsense.data.model.recovery.PostStatus
import com.rajsv.exitsense.data.model.recovery.ReturnRecord
import com.rajsv.exitsense.data.model.recovery.ReturnStatus
import com.rajsv.exitsense.data.repository.recovery.RecoveryIdentityRepository
import com.rajsv.exitsense.ui.components.ExitSenseTopBar
import com.rajsv.exitsense.ui.components.PremiumButton
import com.rajsv.exitsense.ui.components.PremiumCard
import com.rajsv.exitsense.ui.components.SecondaryButton
import com.rajsv.exitsense.ui.components.SignalPalette
import com.rajsv.exitsense.ui.components.rememberPrefersReducedMotion
import com.rajsv.exitsense.ui.components.rememberSignalPalette
import com.rajsv.exitsense.ui.theme.AccentPrimary
import com.rajsv.exitsense.ui.theme.AccentSecondary
import com.rajsv.exitsense.ui.theme.ExitSenseTheme
import com.rajsv.exitsense.ui.theme.ExitSenseTypography
import com.rajsv.exitsense.ui.theme.GradientEnd
import com.rajsv.exitsense.ui.theme.GradientStart

@Composable
fun RecoveryChatScreen(
    conversationId: String,
    onNavigateBack: () -> Unit,
    onOpenPostDetail: (String) -> Unit,
    chatViewModel: RecoveryChatViewModel = viewModel(),
    identityViewModel: RecoveryIdentityViewModel = viewModel()
) {
    val colorScheme = MaterialTheme.colorScheme
    val uiState by chatViewModel.uiState.collectAsState()

    var showConfirmHandoverDialog by remember { mutableStateOf(false) }
    var showCancelHandoverDialog by remember { mutableStateOf(false) }
    var showCloseThreadDialog by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            ExitSenseTopBar(
                eyebrow = "Private Handover",
                title = uiState.peerPublicIdMasked,
                subtitle = uiState.linkedPost?.title ?: "Masked ID participant",
                onBack = onNavigateBack
            )
        },
        containerColor = colorScheme.background
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .consumeWindowInsets(paddingValues)
                .imePadding()
        ) {
            RecoveryAuthGate(
                onNavigateBack = onNavigateBack,
                identityViewModel = identityViewModel
            ) { identity ->
                LaunchedEffect(conversationId, identity.uid) {
                    chatViewModel.startObserving(conversationId, identity)
                }

                RecoveryChatContent(
                    uiState = uiState,
                    currentUid = identity.uid,
                    onRetry = { chatViewModel.retry(conversationId, identity) },
                    onOpenPostDetail = onOpenPostDetail,
                    onComposerTextChanged = chatViewModel::onComposerTextChanged,
                    onSendMessage = { chatViewModel.sendMessage(identity) },
                    onInitiateHandover = { chatViewModel.initiateHandover(identity) },
                    onRequestConfirmHandover = { showConfirmHandoverDialog = true },
                    onRequestCancelHandover = { showCancelHandoverDialog = true },
                    onRequestCloseConversation = { showCloseThreadDialog = true }
                )

                if (showConfirmHandoverDialog) {
                    val confirmActionText = when (uiState.currentUserRole) {
                        HandoverRole.FINDER -> "Yes, I Handed Over the Item"
                        HandoverRole.REPORTER -> "Yes, I Received the Item"
                        HandoverRole.NONE -> "Confirm Handover"
                    }
                    AlertDialog(
                        onDismissRequest = { showConfirmHandoverDialog = false },
                        shape = RoundedCornerShape(24.dp),
                        containerColor = colorScheme.surface,
                        title = { Text("Confirm Handover?", fontWeight = FontWeight.SemiBold) },
                        text = {
                            Text(
                                "Confirm only after you have physically ${
                                    if (uiState.currentUserRole == HandoverRole.FINDER) "handed over" else "received"
                                } the item. The item will be marked Returned once both parties confirm."
                            )
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    showConfirmHandoverDialog = false
                                    chatViewModel.confirmHandover(identity)
                                }
                            ) {
                                Text(confirmActionText, color = AccentPrimary, fontWeight = FontWeight.SemiBold)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showConfirmHandoverDialog = false }) {
                                Text("Not Yet")
                            }
                        }
                    )
                }

                if (showCancelHandoverDialog) {
                    AlertDialog(
                        onDismissRequest = { showCancelHandoverDialog = false },
                        shape = RoundedCornerShape(24.dp),
                        containerColor = colorScheme.surface,
                        title = { Text("Cancel Handover?", fontWeight = FontWeight.SemiBold) },
                        text = {
                            Text("This cancels the current pending return confirmation. You can start a new handover request later if needed.")
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    showCancelHandoverDialog = false
                                    chatViewModel.cancelHandover(identity)
                                }
                            ) {
                                Text("Cancel Handover", color = colorScheme.error, fontWeight = FontWeight.SemiBold)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showCancelHandoverDialog = false }) {
                                Text("Keep Active")
                            }
                        }
                    )
                }

                if (showCloseThreadDialog) {
                    AlertDialog(
                        onDismissRequest = { showCloseThreadDialog = false },
                        shape = RoundedCornerShape(24.dp),
                        containerColor = colorScheme.surface,
                        title = { Text("Close Conversation?", fontWeight = FontWeight.SemiBold) },
                        text = {
                            Text("Neither participant will be able to send new messages once this thread is closed.")
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    showCloseThreadDialog = false
                                    chatViewModel.closeConversation(identity)
                                }
                            ) {
                                Text("Close Thread", color = colorScheme.error, fontWeight = FontWeight.SemiBold)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showCloseThreadDialog = false }) {
                                Text("Cancel")
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun RecoveryChatContent(
    uiState: RecoveryChatUiState,
    currentUid: String,
    onRetry: () -> Unit,
    onOpenPostDetail: (String) -> Unit,
    onComposerTextChanged: (String) -> Unit,
    onSendMessage: () -> Unit,
    onInitiateHandover: () -> Unit,
    onRequestConfirmHandover: () -> Unit,
    onRequestCancelHandover: () -> Unit,
    onRequestCloseConversation: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = rememberSignalPalette()
    val customColors = ExitSenseTheme.customColors
    val listState = rememberLazyListState()

    LaunchedEffect(uiState.messages.size) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    when {
        uiState.isLoading && uiState.conversation == null -> {
            RecoveryLoadingState(message = "Opening private conversation...")
        }

        uiState.isAccessDenied -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                RecoveryEmptyState(
                    title = "Conversation Restricted",
                    subtitle = uiState.errorMessage
                        ?: "Only the two participants linked to this Recovery conversation can access its messages."
                )
            }
        }

        else -> {
            Column(modifier = modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (uiState.errorMessage != null) {
                        RecoveryErrorBanner(
                            message = uiState.errorMessage,
                            isOffline = uiState.isOfflineError,
                            onRetry = onRetry
                        )
                    }

                    if (uiState.statusBannerMessage != null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = customColors.statusSuccess.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, customColors.statusSuccess.copy(alpha = 0.30f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = customColors.statusSuccess,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = uiState.statusBannerMessage,
                                    style = ExitSenseTypography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.textPrimary
                                )
                            }
                        }
                    }

                    uiState.linkedPost?.let { post ->
                        PremiumCard(
                            onClick = { onOpenPostDetail(post.id) },
                            cornerRadius = 16.dp,
                            contentPadding = 12.dp
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        PostTypeBadge(type = post.type)
                                        PostStatusBadge(status = post.status)
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = post.title,
                                        style = ExitSenseTypography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Outlined.Place,
                                            contentDescription = null,
                                            tint = palette.signalBlue,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = post.location.formattedDisplayName()
                                                .ifBlank { "Approximate Area" },
                                            style = ExitSenseTypography.caption,
                                            color = palette.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "View Post",
                                    style = ExitSenseTypography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.signalBlue
                                )
                            }
                        }
                    }

                    TwoPartyHandoverCard(
                        uiState = uiState,
                        palette = palette,
                        onInitiateHandover = onInitiateHandover,
                        onConfirmHandover = onRequestConfirmHandover,
                        onCancelHandover = onRequestCancelHandover,
                        onCloseConversation = onRequestCloseConversation
                    )
                }

                // Messages thread
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (uiState.messages.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 28.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = palette.signalBlue,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Private Handover Thread",
                                style = ExitSenseTypography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Coordinate a safe public handover spot. Your real name, email, and phone remain private.",
                                style = ExitSenseTypography.bodySmall,
                                color = palette.textSecondary
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(
                                items = uiState.messages,
                                key = { it.messageId.ifBlank { "${it.senderUid}_${it.createdAt}_${it.text.hashCode()}" } }
                            ) { message ->
                                ChatMessageBubble(
                                    message = message,
                                    isFromCurrentUser = message.senderUid == currentUid,
                                    palette = palette
                                )
                            }
                        }
                    }
                }

                val convStatus = uiState.conversation?.status ?: ConversationStatus.ACTIVE
                Surface(
                    color = palette.background,
                    border = BorderStroke(0.dp, Color.Transparent)
                ) {
                    Column {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(palette.border.copy(alpha = 0.7f))
                        )
                        if (convStatus == ConversationStatus.ACTIVE) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedTextField(
                                    value = uiState.composerText,
                                    onValueChange = onComposerTextChanged,
                                    modifier = Modifier.weight(1f),
                                    placeholder = {
                                        Text(
                                            text = "Message ${uiState.peerPublicIdMasked}...",
                                            style = ExitSenseTypography.bodyMedium
                                        )
                                    },
                                    maxLines = 4,
                                    shape = RoundedCornerShape(16.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = palette.signalBlue,
                                        unfocusedBorderColor = palette.border
                                    )
                                )

                                val canSend = uiState.composerText.isNotBlank() && !uiState.isSendingMessage
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (canSend) {
                                                Brush.linearGradient(listOf(GradientStart, GradientEnd))
                                            } else {
                                                Brush.linearGradient(listOf(palette.surfaceSubtle, palette.surfaceSubtle))
                                            }
                                        )
                                        .border(
                                            1.dp,
                                            if (canSend) Color.Transparent else palette.border,
                                            RoundedCornerShape(14.dp)
                                        )
                                        .clickable(enabled = canSend, onClick = onSendMessage),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (uiState.isSendingMessage) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp,
                                            color = Color.White
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Send,
                                            contentDescription = "Send message",
                                            tint = if (canSend) Color.White else palette.textMuted,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Lock,
                                    contentDescription = null,
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "This conversation is ${convStatus.name.lowercase()} and read-only.",
                                    style = ExitSenseTypography.bodySmall,
                                    color = palette.textSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Signature ExitSense Signal convergence graphic rendered ONLY after real mutual confirmation
 * (`isReturned == true`), gently drawing two separate participant points together into one verified link.
 */
@Composable
private fun HandoverVerifiedConnectionGraphic(
    animateOnMount: Boolean,
    reducedMotion: Boolean,
    palette: SignalPalette,
    modifier: Modifier = Modifier
) {
    val progress = remember { Animatable(if (!animateOnMount || reducedMotion) 1f else 0f) }

    LaunchedEffect(animateOnMount, reducedMotion) {
        if (animateOnMount && !reducedMotion) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 720, easing = FastOutSlowInEasing)
            )
        } else {
            progress.snapTo(1f)
        }
    }

    val p = progress.value
    val successColor = ExitSenseTheme.customColors.statusSuccess

    Canvas(modifier = modifier) {
        val y = size.height / 2f
        val leftOrigin = size.width * 0.14f
        val rightOrigin = size.width * 0.86f
        val center = size.width * 0.50f

        val leftX = leftOrigin + (center - leftOrigin) * p
        val rightX = rightOrigin - (rightOrigin - center) * p

        drawLine(
            color = palette.border,
            start = Offset(leftOrigin, y),
            end = Offset(rightOrigin, y),
            strokeWidth = 1.4.dp.toPx(),
            cap = StrokeCap.Round
        )

        drawLine(
            brush = Brush.horizontalGradient(listOf(palette.signalBlue, palette.signalTeal)),
            start = Offset(leftOrigin, y),
            end = Offset(leftX, y),
            strokeWidth = 2.4.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            brush = Brush.horizontalGradient(listOf(palette.signalTeal, palette.signalBlue)),
            start = Offset(rightX, y),
            end = Offset(rightOrigin, y),
            strokeWidth = 2.4.dp.toPx(),
            cap = StrokeCap.Round
        )

        drawCircle(color = palette.signalBlue, radius = 4.dp.toPx(), center = Offset(leftOrigin, y))
        drawCircle(color = palette.signalTeal, radius = 4.dp.toPx(), center = Offset(rightOrigin, y))

        if (p >= 0.92f) {
            drawCircle(
                color = successColor.copy(alpha = 0.24f),
                radius = 10.dp.toPx(),
                center = Offset(center, y)
            )
            drawCircle(
                color = successColor,
                radius = 5.dp.toPx(),
                center = Offset(center, y)
            )
        } else {
            drawCircle(color = palette.signalBlue, radius = 4.5.dp.toPx(), center = Offset(leftX, y))
            drawCircle(color = palette.signalTeal, radius = 4.5.dp.toPx(), center = Offset(rightX, y))
        }
    }
}

@Composable
private fun TwoPartyHandoverCard(
    uiState: RecoveryChatUiState,
    palette: SignalPalette,
    onInitiateHandover: () -> Unit,
    onConfirmHandover: () -> Unit,
    onCancelHandover: () -> Unit,
    onCloseConversation: () -> Unit
) {
    val customColors = ExitSenseTheme.customColors
    val haptics = LocalHapticFeedback.current
    val reducedMotion = rememberPrefersReducedMotion()
    val post = uiState.linkedPost ?: return
    val record = uiState.activeReturnRecord
    val convStatus = uiState.conversation?.status ?: ConversationStatus.ACTIVE

    val isReturned = post.status == PostStatus.RETURNED || record?.status == ReturnStatus.CONFIRMED
    val isPending = !isReturned && record?.status == ReturnStatus.PENDING
    var isExpanded by rememberSaveable { mutableStateOf(true) }

    // Trigger convergence animation + subtle haptic ONLY when transitioning from non-returned to confirmed RETURNED
    var sawUnreturnedState by rememberSaveable(uiState.conversation?.conversationId) {
        mutableStateOf(false)
    }
    var triggerCelebration by remember { mutableStateOf(false) }

    LaunchedEffect(isReturned) {
        if (!isReturned) {
            sawUnreturnedState = true
            triggerCelebration = false
        } else if (sawUnreturnedState && !triggerCelebration) {
            triggerCelebration = true
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    val borderColor = when {
        isReturned -> customColors.statusSuccess.copy(alpha = 0.45f)
        isPending -> customColors.statusWarning.copy(alpha = 0.45f)
        else -> palette.border
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isExpanded = !isExpanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (isReturned) Icons.Rounded.CheckCircle else Icons.Outlined.Handshake,
                        contentDescription = null,
                        tint = if (isReturned) customColors.statusSuccess else AccentPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isReturned) "Handover Verified" else "Two-Party Handover",
                        style = ExitSenseTypography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(AccentSecondary.copy(alpha = 0.14f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "Your role: ${uiState.currentUserRole.label}",
                            style = ExitSenseTypography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = AccentSecondary
                        )
                    }
                    Icon(
                        imageVector = if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (isExpanded) "Collapse handover panel" else "Expand handover panel",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (isExpanded) when {
                isReturned -> {
                    HandoverVerifiedConnectionGraphic(
                        animateOnMount = triggerCelebration,
                        reducedMotion = reducedMotion,
                        palette = palette,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp)
                    )

                    Text(
                        text = "Both participants independently confirmed the handover. This item is now marked Returned.",
                        style = ExitSenseTypography.bodySmall,
                        color = palette.textSecondary
                    )

                    if (record != null) {
                        HandoverChecklist(record = record, palette = palette)
                    }

                    if (convStatus == ConversationStatus.ACTIVE) {
                        SecondaryButton(
                            text = if (uiState.isClosingConversation) "Closing Thread..." else "Close Conversation",
                            enabled = !uiState.isClosingConversation,
                            onClick = onCloseConversation,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                isPending -> {
                    val count = (if (record.reporterConfirmed) 1 else 0) +
                        (if (record.finderConfirmed) 1 else 0)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Both parties must confirm after handoff.",
                            style = ExitSenseTypography.bodySmall,
                            color = palette.textSecondary
                        )
                        Text(
                            text = "$count / 2 Confirmed",
                            style = ExitSenseTypography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = customColors.statusWarning
                        )
                    }

                    HandoverChecklist(record = record, palette = palette)

                    if (!uiState.hasCurrentUserConfirmed) {
                        val buttonText = when (uiState.currentUserRole) {
                            HandoverRole.FINDER -> "Confirm I Handed Over Item"
                            HandoverRole.REPORTER -> "Confirm I Received Item"
                            HandoverRole.NONE -> "Confirm Handover"
                        }
                        PremiumButton(
                            text = buttonText,
                            isLoading = uiState.isHandoverActionInProgress,
                            onClick = onConfirmHandover,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(AccentPrimary.copy(alpha = 0.10f))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "Your confirmation is saved. Waiting for the other participant to confirm.",
                                style = ExitSenseTypography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = AccentPrimary
                            )
                        }
                    }

                    TextButton(
                        onClick = onCancelHandover,
                        enabled = !uiState.isHandoverActionInProgress,
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Cancel,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Cancel Pending Handover",
                            style = ExitSenseTypography.labelMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                post.status == PostStatus.CLOSED -> {
                    Text(
                        text = "This post is closed and is no longer eligible for return confirmation.",
                        style = ExitSenseTypography.bodySmall,
                        color = palette.textSecondary
                    )
                }

                else -> {
                    Text(
                        text = "Ready to hand off the item? Start verification so both Finder and Reporter can independently confirm.",
                        style = ExitSenseTypography.bodySmall,
                        color = palette.textSecondary
                    )
                    PremiumButton(
                        text = "Initiate Return Handover",
                        icon = Icons.Outlined.Handshake,
                        isLoading = uiState.isHandoverActionInProgress,
                        onClick = onInitiateHandover,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun HandoverChecklist(record: ReturnRecord, palette: SignalPalette) {
    val reporterMask = RecoveryIdentityRepository.maskPublicId(record.reporterPublicId)
    val finderMask = RecoveryIdentityRepository.maskPublicId(record.finderPublicId)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        HandoverChecklistRow(
            label = "Owner / Reporter ($reporterMask)",
            confirmed = record.reporterConfirmed,
            palette = palette
        )
        HandoverChecklistRow(
            label = "Finder ($finderMask)",
            confirmed = record.finderConfirmed,
            palette = palette
        )
    }
}

@Composable
private fun HandoverChecklistRow(
    label: String,
    confirmed: Boolean,
    palette: SignalPalette
) {
    val customColors = ExitSenseTheme.customColors
    val tint = if (confirmed) customColors.statusSuccess else customColors.statusWarning

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(palette.surfaceSubtle)
            .border(1.dp, palette.border, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = ExitSenseTypography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (confirmed) Icons.Rounded.CheckCircle else Icons.Outlined.Schedule,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = if (confirmed) "Confirmed" else "Pending",
                style = ExitSenseTypography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = tint
            )
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: Message,
    isFromCurrentUser: Boolean,
    palette: SignalPalette
) {
    val bubbleShape = if (isFromCurrentUser) {
        RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp)
    } else {
        RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isFromCurrentUser) Arrangement.End else Arrangement.Start
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 290.dp)
                .clip(bubbleShape)
                .then(
                    if (isFromCurrentUser) {
                        Modifier.background(Brush.linearGradient(listOf(GradientStart, GradientEnd)))
                    } else {
                        Modifier
                            .background(palette.surface)
                            .border(1.dp, palette.border, bubbleShape)
                    }
                )
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            if (!isFromCurrentUser) {
                Text(
                    text = RecoveryIdentityRepository.maskPublicId(message.senderPublicId),
                    style = ExitSenseTypography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.signalTeal
                )
                Spacer(modifier = Modifier.height(2.dp))
            }

            Text(
                text = message.text,
                style = ExitSenseTypography.bodyMedium,
                color = if (isFromCurrentUser) Color.White else palette.textPrimary
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = formatRecoveryTimestamp(message.createdAt),
                style = ExitSenseTypography.labelSmall,
                color = if (isFromCurrentUser) Color.White.copy(alpha = 0.80f) else palette.textMuted
            )
        }
    }
}
