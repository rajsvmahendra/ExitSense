package com.rajsv.exitsense.ui.screens.recovery

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rajsv.exitsense.data.model.recovery.ConversationStatus
import com.rajsv.exitsense.data.model.recovery.PostStatus
import com.rajsv.exitsense.ui.components.ExitSenseTopBar
import com.rajsv.exitsense.ui.components.PremiumCard
import com.rajsv.exitsense.ui.components.rememberSignalPalette
import com.rajsv.exitsense.ui.theme.AccentPrimary
import com.rajsv.exitsense.ui.theme.AccentSecondary
import com.rajsv.exitsense.ui.theme.ExitSenseTheme
import com.rajsv.exitsense.ui.theme.ExitSenseTypography

@Composable
fun RecoveryConversationsScreen(
    onNavigateBack: () -> Unit,
    onOpenConversation: (String) -> Unit,
    onOpenFeed: () -> Unit,
    conversationsViewModel: ConversationsViewModel = viewModel(),
    identityViewModel: RecoveryIdentityViewModel = viewModel()
) {
    val colorScheme = MaterialTheme.colorScheme
    val uiState by conversationsViewModel.uiState.collectAsState()
    val identityState by identityViewModel.uiState.collectAsState()
    val currentIdentity = (identityState as? RecoveryIdentityUiState.Ready)?.identity

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            ExitSenseTopBar(
                eyebrow = "Private Threads",
                title = "Recovery Inbox",
                subtitle = if (currentIdentity != null) {
                    "Your ID: ${currentIdentity.maskedPublicId}"
                } else {
                    "Private 1-on-1 handover threads"
                },
                onBack = onNavigateBack
            )
        },
        containerColor = colorScheme.background
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            RecoveryAuthGate(
                onNavigateBack = onNavigateBack,
                identityViewModel = identityViewModel
            ) { identity ->
                LaunchedEffect(identity.uid) {
                    conversationsViewModel.startObserving(identity.uid)
                }

                RecoveryConversationsContent(
                    uiState = uiState,
                    onRetry = { conversationsViewModel.retry(identity.uid) },
                    onOpenConversation = onOpenConversation,
                    onOpenFeed = onOpenFeed
                )
            }
        }
    }
}

@Composable
fun RecoveryConversationsContent(
    uiState: ConversationsUiState,
    onRetry: () -> Unit,
    onOpenConversation: (String) -> Unit,
    onOpenFeed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = rememberSignalPalette()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
    ) {
        if (uiState.errorMessage != null) {
            Spacer(modifier = Modifier.height(8.dp))
            RecoveryErrorBanner(
                message = uiState.errorMessage,
                isOffline = uiState.isOfflineError,
                onRetry = onRetry
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        when {
            uiState.isLoading && uiState.conversations.isEmpty() -> {
                RecoveryLoadingState(message = "Loading your recovery conversations...")
            }

            uiState.conversations.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    RecoveryEmptyState(
                        title = "No Recovery Conversations Yet",
                        subtitle = "Open any Lost or Found post and tap \"Message to Coordinate Return\" to start a private conversation using masked ExitSense IDs.",
                        actionLabel = "Browse Recovery Feed",
                        onAction = onOpenFeed
                    )
                }
            }

            else -> {
                LazyColumn(
                    contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "privacy_notice") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.signalBlue.copy(alpha = if (palette.isDark) 0.12f else 0.08f))
                                .border(1.dp, palette.signalBlue.copy(alpha = 0.24f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = palette.signalBlue,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Private two-participant threads. Only masked ExitSense IDs are shown.",
                                style = ExitSenseTypography.caption,
                                color = palette.textSecondary
                            )
                        }
                    }

                    items(
                        items = uiState.conversations,
                        key = { it.conversation.conversationId }
                    ) { item ->
                        ConversationInboxCard(
                            item = item,
                            onClick = { onOpenConversation(item.conversation.conversationId) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationInboxCard(
    item: ConversationSummaryItem,
    onClick: () -> Unit
) {
    val palette = rememberSignalPalette()
    val customColors = ExitSenseTheme.customColors
    val conv = item.conversation
    val activityTime = conv.lastMessageTimestamp ?: conv.updatedAt

    PremiumCard(
        onClick = onClick,
        cornerRadius = 20.dp,
        contentPadding = 16.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (item.postType != null) {
                        PostTypeBadge(type = item.postType)
                    }

                    when {
                        item.postStatus == PostStatus.RETURNED -> {
                            PostStatusBadge(status = PostStatus.RETURNED)
                        }
                        conv.status == ConversationStatus.CLOSED -> {
                            InboxThreadBadge(
                                label = "Thread Closed",
                                color = palette.textSecondary
                            )
                        }
                        conv.status == ConversationStatus.ARCHIVED -> {
                            InboxThreadBadge(
                                label = "Archived",
                                color = customColors.statusWarning
                            )
                        }
                        else -> {
                            InboxThreadBadge(
                                label = "Active",
                                color = AccentPrimary
                            )
                        }
                    }
                }

                Text(
                    text = formatRecoveryTimestamp(activityTime),
                    style = ExitSenseTypography.caption,
                    color = palette.textMuted
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = item.postTitle ?: "Lost & Found Recovery Thread",
                style = ExitSenseTypography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = null,
                        tint = palette.signalTeal,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = item.peerPublicIdMasked,
                        style = ExitSenseTypography.caption,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.signalTeal
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(AccentSecondary.copy(alpha = 0.12f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (item.isCurrentUserOwner) "Your Post" else "Coordinating",
                        style = ExitSenseTypography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = AccentSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.surfaceSubtle)
                    .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.ChatBubbleOutline,
                    contentDescription = null,
                    tint = palette.textSecondary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                val hasPreview = !conv.lastMessage.isNullOrBlank()
                Text(
                    text = conv.lastMessage?.takeIf { it.isNotBlank() }
                        ?: "No messages yet. Tap to coordinate handover.",
                    style = ExitSenseTypography.bodySmall,
                    fontStyle = if (hasPreview) FontStyle.Normal else FontStyle.Italic,
                    color = if (hasPreview) palette.textPrimary else palette.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun InboxThreadBadge(
    label: String,
    color: Color
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            style = ExitSenseTypography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = color
        )
    }
}
