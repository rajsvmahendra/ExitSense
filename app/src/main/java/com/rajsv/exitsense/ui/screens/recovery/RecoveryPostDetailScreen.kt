package com.rajsv.exitsense.ui.screens.recovery

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.rajsv.exitsense.data.model.recovery.PostStatus
import com.rajsv.exitsense.data.model.recovery.PostType
import com.rajsv.exitsense.data.repository.recovery.RecoveryIdentityRepository
import com.rajsv.exitsense.ui.components.ExitSenseDivider
import com.rajsv.exitsense.ui.components.ExitSenseTopBar
import com.rajsv.exitsense.ui.components.PremiumButton
import com.rajsv.exitsense.ui.components.PremiumCard
import com.rajsv.exitsense.ui.components.SecondaryButton
import com.rajsv.exitsense.ui.components.rememberSignalPalette
import com.rajsv.exitsense.ui.theme.AccentPrimary
import com.rajsv.exitsense.ui.theme.AccentTertiary
import com.rajsv.exitsense.ui.theme.ExitSenseTheme
import com.rajsv.exitsense.ui.theme.ExitSenseTypography

@Composable
fun RecoveryPostDetailScreen(
    postId: String,
    onNavigateBack: () -> Unit,
    onEditPost: (String) -> Unit,
    onOpenChat: (String) -> Unit,
    detailViewModel: PostDetailViewModel = viewModel(),
    identityViewModel: RecoveryIdentityViewModel = viewModel()
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val customColors = ExitSenseTheme.customColors
    val palette = rememberSignalPalette()
    val uiState by detailViewModel.uiState.collectAsState()

    var showCloseDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.navigatedConversationId) {
        val convId = uiState.navigatedConversationId
        if (!convId.isNullOrBlank()) {
            detailViewModel.consumeNavigation()
            onOpenChat(convId)
        }
    }

    LaunchedEffect(uiState.actionSuccessMessage) {
        val msg = uiState.actionSuccessMessage
        if (!msg.isNullOrBlank()) {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            detailViewModel.consumeActionMessage()
        }
    }

    LaunchedEffect(uiState.isDeleted) {
        if (uiState.isDeleted) {
            onNavigateBack()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            ExitSenseTopBar(
                eyebrow = "Listing Details",
                title = "Item Details",
                subtitle = uiState.post?.category ?: "Recovery Network",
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
                LaunchedEffect(postId, identity.uid) {
                    detailViewModel.observePost(postId, identity.uid)
                }

                when {
                    uiState.isLoading -> {
                        RecoveryLoadingState(message = "Loading post details...")
                    }

                    uiState.post == null -> {
                        RecoveryEmptyState(
                            title = "Post Unavailable",
                            subtitle = uiState.errorMessage ?: "This post may have been closed or deleted.",
                            actionLabel = "Go Back",
                            onAction = onNavigateBack,
                            modifier = Modifier.padding(20.dp)
                        )
                    }

                    else -> {
                        val post = uiState.post!!
                        val maskedPosterId = RecoveryIdentityRepository.maskPublicId(post.creatorPublicId)

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            if (!uiState.errorMessage.isNullOrBlank()) {
                                RecoveryErrorBanner(
                                    message = uiState.errorMessage!!,
                                    isOffline = uiState.isOfflineError
                                )
                            }

                            if (post.imageUrls.isNotEmpty()) {
                                PremiumCard(contentPadding = 0.dp) {
                                    AsyncImage(
                                        model = post.imageUrls.first(),
                                        contentDescription = post.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(220.dp)
                                            .clip(RoundedCornerShape(24.dp))
                                    )
                                }
                            }

                            // Core details card
                            PremiumCard(contentPadding = 20.dp) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            PostTypeBadge(type = post.type)
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(palette.surfaceSubtle)
                                                    .border(1.dp, palette.border, RoundedCornerShape(8.dp))
                                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                                            ) {
                                                Text(
                                                    text = post.category,
                                                    style = ExitSenseTypography.labelSmall,
                                                    fontWeight = FontWeight.Medium,
                                                    color = palette.textSecondary
                                                )
                                            }
                                        }
                                        PostStatusBadge(status = post.status)
                                    }

                                    Spacer(modifier = Modifier.height(14.dp))

                                    Text(
                                        text = post.title,
                                        style = ExitSenseTypography.headlineMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.textPrimary
                                    )

                                    Spacer(modifier = Modifier.height(10.dp))

                                    Text(
                                        text = if (post.description.isNotBlank()) {
                                            post.description
                                        } else {
                                            "No additional description provided."
                                        },
                                        style = ExitSenseTypography.bodyLarge,
                                        color = if (post.description.isNotBlank()) {
                                            palette.textPrimary
                                        } else {
                                            palette.textSecondary
                                        }
                                    )
                                }
                            }

                            // Location, Timestamp & Masked Identity
                            PremiumCard(contentPadding = 18.dp) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    DetailInfoRow(
                                        icon = Icons.Outlined.Place,
                                        iconTint = AccentPrimary,
                                        label = "Approximate Area",
                                        value = post.location.formattedDisplayName()
                                            .ifBlank { "Approximate Area" }
                                    )
                                    ExitSenseDivider(modifier = Modifier.padding(vertical = 12.dp))
                                    DetailInfoRow(
                                        icon = Icons.Outlined.Schedule,
                                        iconTint = AccentTertiary,
                                        label = if (post.type == PostType.LOST) "Reported Lost" else "Reported Found",
                                        value = formatRecoveryTimestamp(post.eventTime)
                                    )
                                    ExitSenseDivider(modifier = Modifier.padding(vertical = 12.dp))
                                    DetailInfoRow(
                                        icon = Icons.Outlined.VerifiedUser,
                                        iconTint = AccentTertiary,
                                        label = if (uiState.isOwner) "Posted By (You)" else "Posted By",
                                        value = maskedPosterId
                                    )
                                }
                            }

                            if (post.status == PostStatus.RETURNED) {
                                val returnedBy = post.returnedByPublicId?.let {
                                    RecoveryIdentityRepository.maskPublicId(it)
                                } ?: "Finder"
                                val returnedTo = post.returnedToPublicId?.let {
                                    RecoveryIdentityRepository.maskPublicId(it)
                                } ?: "Reporter"
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(customColors.statusSuccess.copy(alpha = 0.12f))
                                        .border(
                                            1.dp,
                                            customColors.statusSuccess.copy(alpha = 0.30f),
                                            RoundedCornerShape(18.dp)
                                        )
                                        .padding(16.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = customColors.statusSuccess,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column {
                                            Text(
                                                text = "Mutual Return Confirmed",
                                                style = ExitSenseTypography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = customColors.statusSuccess
                                            )
                                            Text(
                                                text = "Returned by $returnedBy to $returnedTo" +
                                                    (post.returnedAt?.let {
                                                        " on ${formatRecoveryTimestamp(it)}"
                                                    } ?: ""),
                                                style = ExitSenseTypography.bodySmall,
                                                color = palette.textPrimary
                                            )
                                        }
                                    }
                                }
                            }

                            if (uiState.isOwner) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (post.status == PostStatus.ACTIVE || post.status == PostStatus.IN_CONTACT) {
                                        PremiumButton(
                                            text = "Edit Post",
                                            icon = Icons.Outlined.Edit,
                                            enabled = !uiState.isActionInProgress,
                                            onClick = { onEditPost(post.id) }
                                        )

                                        SecondaryButton(
                                            text = "Close Listing",
                                            icon = Icons.Outlined.Close,
                                            enabled = !uiState.isActionInProgress,
                                            onClick = { showCloseDialog = true }
                                        )
                                    } else if (post.status == PostStatus.CLOSED) {
                                        PremiumButton(
                                            text = "Reopen Listing",
                                            icon = Icons.Outlined.Refresh,
                                            isLoading = uiState.isActionInProgress,
                                            enabled = !uiState.isActionInProgress,
                                            onClick = detailViewModel::reopenPost
                                        )
                                    }

                                    if (post.status == PostStatus.ACTIVE || post.status == PostStatus.CLOSED) {
                                        // Error-tinted destructive delete action visually separated from Close/Reopen
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = colorScheme.error.copy(alpha = 0.08f),
                                            border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.28f)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(50.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable(enabled = !uiState.isActionInProgress) {
                                                    showDeleteDialog = true
                                                }
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.DeleteOutline,
                                                    contentDescription = null,
                                                    tint = colorScheme.error,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = "Delete Post",
                                                    style = ExitSenseTypography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                if (post.status == PostStatus.ACTIVE || post.status == PostStatus.IN_CONTACT) {
                                    PremiumButton(
                                        text = if (post.type == PostType.LOST) {
                                            "I Found This · Contact Owner"
                                        } else {
                                            "This Is Mine · Contact Finder"
                                        },
                                        icon = Icons.Outlined.ChatBubbleOutline,
                                        isLoading = uiState.isActionInProgress,
                                        enabled = !uiState.isActionInProgress,
                                        onClick = { detailViewModel.contactPoster(identity) }
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(palette.surfaceSubtle)
                                            .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                                            .padding(14.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Outlined.Shield,
                                                contentDescription = null,
                                                tint = palette.textSecondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = "This post is ${post.status.name.lowercase()} and no longer accepts new inquiries.",
                                                style = ExitSenseTypography.bodySmall,
                                                color = palette.textSecondary
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(24.dp))
                        }
                    }
                }
            }
        }
    }

    if (showCloseDialog) {
        AlertDialog(
            onDismissRequest = { showCloseDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = colorScheme.surface,
            title = {
                Text(
                    text = "Close this post?",
                    style = ExitSenseTypography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = "Closing hides this listing from the active community feed. You can reopen it later if needed.",
                    style = ExitSenseTypography.bodyMedium,
                    color = colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showCloseDialog = false
                    detailViewModel.closePost()
                }) {
                    Text("Close Post", color = colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCloseDialog = false }) {
                    Text("Cancel", color = colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = colorScheme.surface,
            title = {
                Text(
                    text = "Delete post permanently?",
                    style = ExitSenseTypography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = "This removes the post permanently and cannot be undone.",
                    style = ExitSenseTypography.bodyMedium,
                    color = colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    detailViewModel.deletePost()
                }) {
                    Text("Delete", color = colorScheme.error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel", color = colorScheme.onSurfaceVariant)
                }
            }
        )
    }
}

@Composable
private fun DetailInfoRow(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    value: String
) {
    val palette = rememberSignalPalette()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconTint.copy(alpha = if (palette.isDark) 0.16f else 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = ExitSenseTypography.caption,
                color = palette.textSecondary
            )
            Text(
                text = value,
                style = ExitSenseTypography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary
            )
        }
    }
}
