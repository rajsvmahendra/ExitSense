package com.rajsv.exitsense.ui.screens.recovery

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseOutQuart
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rajsv.exitsense.ui.components.AmbientHeaderGlow
import com.rajsv.exitsense.ui.components.ExitSenseTopBar
import com.rajsv.exitsense.ui.components.PremiumChip
import com.rajsv.exitsense.ui.components.PremiumFAB
import com.rajsv.exitsense.ui.components.SearchBar
import com.rajsv.exitsense.ui.components.rememberPrefersReducedMotion
import com.rajsv.exitsense.ui.components.rememberSignalPalette
import com.rajsv.exitsense.ui.theme.ExitSenseTypography

@Composable
fun RecoveryFeedScreen(
    onNavigateBack: () -> Unit,
    onCreatePost: () -> Unit,
    onOpenPostDetail: (String) -> Unit,
    onOpenConversations: () -> Unit,
    feedViewModel: RecoveryFeedViewModel = viewModel(),
    identityViewModel: RecoveryIdentityViewModel = viewModel()
) {
    val colorScheme = MaterialTheme.colorScheme
    val palette = rememberSignalPalette()
    val reducedMotion = rememberPrefersReducedMotion()
    val uiState by feedViewModel.uiState.collectAsState()
    val identityState by identityViewModel.uiState.collectAsState()

    val currentIdentity = (identityState as? RecoveryIdentityUiState.Ready)?.identity

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            ExitSenseTopBar(
                eyebrow = "Community Recovery",
                title = "Recovery Network",
                subtitle = if (currentIdentity != null) {
                    "Your ID: ${currentIdentity.maskedPublicId}"
                } else {
                    "Privacy-preserving Lost & Found"
                },
                onBack = onNavigateBack,
                trailing = {
                    if (currentIdentity != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = palette.surface,
                            border = BorderStroke(1.dp, palette.border)
                        ) {
                            IconButton(
                                onClick = onOpenConversations,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ChatBubbleOutline,
                                    contentDescription = "Conversations",
                                    tint = palette.signalBlue,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (currentIdentity != null) {
                PremiumFAB(
                    onClick = onCreatePost,
                    icon = Icons.Rounded.Add,
                    size = 56.dp,
                    iconSize = 26.dp
                )
            }
        },
        floatingActionButtonPosition = FabPosition.End,
        containerColor = colorScheme.background
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            AmbientHeaderGlow(
                palette = palette,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
            )

            RecoveryAuthGate(
                onNavigateBack = onNavigateBack,
                identityViewModel = identityViewModel
            ) { identity ->
                var showContent by remember(reducedMotion) { mutableStateOf(reducedMotion) }

                LaunchedEffect(identity.uid) {
                    feedViewModel.startObserving(identity.uid)
                    showContent = true
                }

                val categories = remember { listOf(RecoveryCategories.ALL) + RecoveryCategories.items }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 88.dp)
                ) {
                    item {
                        SearchBar(
                            query = uiState.searchQuery,
                            onQueryChange = feedViewModel::onSearchQueryChanged,
                            placeholder = "Search items, areas, categories...",
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                        )
                    }

                    // Filter tabs with clean right-edge fade
                    item {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            LazyRow(
                                contentPadding = PaddingValues(start = 20.dp, end = 32.dp, top = 4.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(RecoveryFeedTab.entries) { tab ->
                                    val label = if (tab == RecoveryFeedTab.MY_POSTS && uiState.userPosts.isNotEmpty()) {
                                        "${tab.label} (${uiState.userPosts.size})"
                                    } else {
                                        tab.label
                                    }
                                    PremiumChip(
                                        text = label,
                                        isSelected = uiState.selectedTab == tab,
                                        onClick = { feedViewModel.onTabSelected(tab) }
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .width(20.dp)
                                    .height(42.dp)
                                    .background(Brush.horizontalGradient(listOf(Color.Transparent, palette.background)))
                            )
                        }
                    }

                    // Categories with clean right-edge fade
                    item {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            LazyRow(
                                contentPadding = PaddingValues(start = 20.dp, end = 32.dp, top = 6.dp, bottom = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(categories) { category ->
                                    PremiumChip(
                                        text = category,
                                        isSelected = uiState.selectedCategory == category,
                                        onClick = { feedViewModel.onCategorySelected(category) }
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .width(20.dp)
                                    .height(42.dp)
                                    .background(Brush.horizontalGradient(listOf(Color.Transparent, palette.background)))
                            )
                        }
                    }

                    if (!uiState.errorMessage.isNullOrBlank()) {
                        item {
                            RecoveryErrorBanner(
                                message = uiState.errorMessage!!,
                                isOffline = uiState.isOfflineError,
                                onRetry = { feedViewModel.retry(identity.uid) },
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                            )
                        }
                    }

                    if (!uiState.isLoading) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${uiState.filteredPosts.size} post${if (uiState.filteredPosts.size == 1) "" else "s"}",
                                    style = ExitSenseTypography.labelMedium,
                                    color = palette.textSecondary
                                )
                                Text(
                                    text = "Approximate locations only",
                                    style = ExitSenseTypography.caption,
                                    color = palette.signalTeal
                                )
                            }
                        }
                    }

                    when {
                        uiState.isLoading && uiState.filteredPosts.isEmpty() -> {
                            item {
                                Spacer(modifier = Modifier.height(48.dp))
                                RecoveryLoadingState(message = "Loading Lost & Found posts...")
                            }
                        }

                        uiState.filteredPosts.isEmpty() -> {
                            item {
                                val hasActiveFilters = uiState.searchQuery.isNotBlank() ||
                                    uiState.selectedCategory != RecoveryCategories.ALL ||
                                    uiState.selectedTab != RecoveryFeedTab.ALL
                                RecoveryEmptyState(
                                    title = when {
                                        uiState.selectedTab == RecoveryFeedTab.MY_POSTS -> "No posts created yet"
                                        hasActiveFilters -> "No matching posts found"
                                        else -> "No community posts yet"
                                    },
                                    subtitle = when {
                                        uiState.selectedTab == RecoveryFeedTab.MY_POSTS ->
                                            "Report a lost or found item so other ExitSense users can help reconnect it."
                                        hasActiveFilters ->
                                            "Try clearing your search or category filter, or report an item directly."
                                        else ->
                                            "Be the first to report a lost or found item in your area."
                                    },
                                    actionLabel = if (hasActiveFilters && uiState.selectedTab != RecoveryFeedTab.MY_POSTS) {
                                        "Clear Filters"
                                    } else {
                                        "Report Lost / Found"
                                    },
                                    onAction = if (hasActiveFilters && uiState.selectedTab != RecoveryFeedTab.MY_POSTS) {
                                        feedViewModel::clearFilters
                                    } else {
                                        onCreatePost
                                    },
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)
                                )
                            }
                        }

                        else -> {
                            itemsIndexed(
                                items = uiState.filteredPosts,
                                key = { _, post -> post.id }
                            ) { index, post ->
                                val cardContent: @Composable () -> Unit = {
                                    RecoveryPostCard(
                                        post = post,
                                        isOwnedByCaller = post.isOwner(identity.uid),
                                        onClick = { onOpenPostDetail(post.id) },
                                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                                    )
                                }

                                if (reducedMotion) {
                                    Box(modifier = Modifier.animateItem()) { cardContent() }
                                } else {
                                    AnimatedVisibility(
                                        visible = showContent,
                                        modifier = Modifier.animateItem(),
                                        enter = fadeIn(
                                            tween(320, delayMillis = (index.coerceAtMost(6) * 35), easing = EaseOutQuart)
                                        ) + slideInVertically(
                                            tween(320, delayMillis = (index.coerceAtMost(6) * 35), easing = EaseOutQuart)
                                        ) { 16 }
                                    ) {
                                        cardContent()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
