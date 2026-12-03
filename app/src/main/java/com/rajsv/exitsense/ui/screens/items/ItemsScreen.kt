package com.rajsv.exitsense.ui.screens.items

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.rajsv.exitsense.data.model.ImportanceLevel
import com.rajsv.exitsense.data.model.ReminderItem
import com.rajsv.exitsense.data.repository.ItemsRepository
import com.rajsv.exitsense.navigation.Screen
import com.rajsv.exitsense.ui.components.AmbientHeaderGlow
import com.rajsv.exitsense.ui.components.BottomNavBar
import com.rajsv.exitsense.ui.components.ExitSenseBadgePill
import com.rajsv.exitsense.ui.components.ExitSenseSectionLabel
import com.rajsv.exitsense.ui.components.ItemCard
import com.rajsv.exitsense.ui.components.PremiumChip
import com.rajsv.exitsense.ui.components.PremiumFAB
import com.rajsv.exitsense.ui.components.SearchBar
import com.rajsv.exitsense.ui.components.SignalPalette
import com.rajsv.exitsense.ui.components.rememberPrefersReducedMotion
import com.rajsv.exitsense.ui.components.rememberSignalPalette
import com.rajsv.exitsense.ui.theme.AccentPrimary
import com.rajsv.exitsense.ui.theme.AccentSecondary
import com.rajsv.exitsense.ui.theme.ExitSenseTypography
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ItemsScreen(
    navController: NavController
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberPrefersReducedMotion()
    val palette = rememberSignalPalette()

    var showContent by remember(reducedMotion) { mutableStateOf(reducedMotion) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableIntStateOf(0) }

    val filters = listOf("All", "Critical", "High", "Medium", "Low")

    // Get real items from repository
    val allItems by ItemsRepository.getItems(context).collectAsState(initial = emptyList())

    val filteredItems = remember(searchQuery, selectedFilter, allItems) {
        allItems.filter { item ->
            val matchesSearch = item.name.contains(searchQuery, ignoreCase = true) ||
                (item.locationName?.contains(searchQuery, ignoreCase = true) ?: false)

            val matchesFilter = when (selectedFilter) {
                0 -> true // All
                1 -> item.importance == ImportanceLevel.CRITICAL
                2 -> item.importance == ImportanceLevel.HIGH
                3 -> item.importance == ImportanceLevel.MEDIUM
                4 -> item.importance == ImportanceLevel.LOW
                else -> true
            }

            matchesSearch && matchesFilter
        }.sortedWith(compareByDescending<ReminderItem> { it.isPinned }.thenByDescending { it.createdAt })
    }

    val priorityCount = remember(allItems) {
        allItems.count { it.importance == ImportanceLevel.CRITICAL || it.importance == ImportanceLevel.HIGH }
    }
    val activeCount = remember(allItems) {
        allItems.count { it.isActive }
    }
    val unaddedSuggestions = remember(allItems) {
        val activeNames = allItems.map {
            com.rajsv.exitsense.data.assistant.AssistantTools.normalizeCanonicalItem(it.name).first.lowercase()
        }.toSet()
        listOf("College ID", "Laptop", "Phone", "Keys", "Wallet")
            .map { com.rajsv.exitsense.data.assistant.AssistantTools.normalizeCanonicalItem(it).first }
            .distinctBy { it.lowercase() }
            .filter { it.lowercase() !in activeNames }
    }

    LaunchedEffect(reducedMotion) {
        if (!reducedMotion) {
            delay(60)
            showContent = true
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        AmbientHeaderGlow(
            palette = palette,
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
        )

        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                BottomNavBar(navController = navController)
            },
            floatingActionButton = {
                PremiumFAB(
                    onClick = { navController.navigate(Screen.AddItem.route) },
                    icon = Icons.Rounded.Add,
                    size = 56.dp,
                    iconSize = 26.dp
                )
            },
            floatingActionButtonPosition = FabPosition.End
        ) { paddingValues ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentPadding = PaddingValues(top = 4.dp, bottom = 88.dp)
            ) {
                // Header
                item {
                    ItemsAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 0, fromTop = true) {
                        ItemsHeader(
                            itemCount = allItems.size,
                            priorityCount = priorityCount,
                            palette = palette
                        )
                    }
                }

                if (allItems.isNotEmpty()) {
                    item {
                        ItemsAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 40) {
                            ItemsOverviewStrip(
                                totalCount = allItems.size,
                                priorityCount = priorityCount,
                                activeCount = activeCount,
                                palette = palette
                            )
                        }
                    }
                }

                // Search Bar
                item {
                    ItemsAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 60) {
                        SearchBar(
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            placeholder = "Search items or places...",
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                        )
                    }
                }

                // Filter Chips with subtle right-edge fade
                item {
                    ItemsAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 100) {
                        FilterChipsRow(
                            filters = filters,
                            selectedIndex = selectedFilter,
                            palette = palette,
                            onFilterSelected = { selectedFilter = it }
                        )
                    }
                }

                // Items Count Info
                item {
                    ItemsAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 130) {
                        ItemsCountInfo(
                            totalCount = allItems.size,
                            filteredCount = filteredItems.size,
                            palette = palette,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp)
                        )
                    }
                }

                // Empty State
                if (allItems.isEmpty()) {
                    item {
                        ItemsAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 160) {
                            EmptyItemsState(
                                palette = palette,
                                onAddItem = { navController.navigate(Screen.AddItem.route) }
                            )
                        }
                    }
                } else if (filteredItems.isEmpty()) {
                    item {
                        ItemsAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 160) {
                            NoMatchingItemsState(palette = palette)
                        }
                    }
                }

                itemsIndexed(
                    items = filteredItems,
                    key = { _, item -> item.id }
                ) { index, item ->
                    ItemsAnimatedBlock(
                        visible = showContent,
                        reducedMotion = reducedMotion,
                        delayMs = 160 + (index.coerceAtMost(8) * 35),
                        modifier = Modifier.animateItem()
                    ) {
                        ItemCard(
                            item = item,
                            onClick = {
                                navController.navigate(Screen.EditItem.createRoute(item.id))
                            },
                            onDelete = {
                                scope.launch {
                                    ItemsRepository.deleteItem(context, item.id)
                                    Toast.makeText(context, "${item.name} deleted", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onEdit = {
                                navController.navigate(Screen.EditItem.createRoute(item.id))
                            },
                            onPin = {
                                scope.launch {
                                    ItemsRepository.updateItem(context, item.copy(isPinned = !item.isPinned))
                                    val message = if (item.isPinned) "${item.name} unpinned" else "${item.name} pinned"
                                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                }
                            },
                            enableSwipe = true,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                        )
                    }
                }

                if (allItems.size in 1..3 && selectedFilter == 0 && searchQuery.isBlank() && unaddedSuggestions.isNotEmpty()) {
                    item {
                        ItemsAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 220) {
                            ItemsQuickSuggestions(
                                suggestions = unaddedSuggestions,
                                palette = palette,
                                onSuggestionClick = { name ->
                                    navController.navigate(Screen.AddItem.createRoute(name))
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ItemsAnimatedBlock(
    visible: Boolean,
    reducedMotion: Boolean,
    delayMs: Int,
    fromTop: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    if (reducedMotion) {
        Column(modifier = modifier.fillMaxWidth()) { content() }
    } else {
        AnimatedVisibility(
            visible = visible,
            modifier = modifier,
            enter = fadeIn(tween(380, delayMillis = delayMs)) +
                slideInVertically(tween(380, delayMillis = delayMs)) { if (fromTop) -20 else 20 }
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun ItemsOverviewStrip(
    totalCount: Int,
    priorityCount: Int,
    activeCount: Int,
    palette: SignalPalette
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .height(IntrinsicSize.Min)
            .clip(shape)
            .background(palette.surfaceSubtle.copy(alpha = if (palette.isDark) 0.55f else 0.72f))
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OverviewMetricCell(
            value = totalCount.toString(),
            label = "Tracked",
            color = palette.signalBlue,
            palette = palette,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .width(0.8.dp)
                .fillMaxHeight()
                .background(palette.border)
        )
        OverviewMetricCell(
            value = priorityCount.toString(),
            label = "Priority",
            color = MaterialTheme.colorScheme.error,
            palette = palette,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .width(0.8.dp)
                .fillMaxHeight()
                .background(palette.border)
        )
        OverviewMetricCell(
            value = activeCount.toString(),
            label = "Active",
            color = palette.signalTeal,
            palette = palette,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun OverviewMetricCell(
    value: String,
    label: String,
    color: Color,
    palette: SignalPalette,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = ExitSenseTypography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = color
        )
        Text(
            text = label,
            style = ExitSenseTypography.labelSmall,
            color = palette.textSecondary
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemsQuickSuggestions(
    suggestions: List<String>,
    palette: SignalPalette,
    onSuggestionClick: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 18.dp)
    ) {
        Text(
            text = "Suggested essentials",
            style = ExitSenseTypography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Common items you can track with one tap",
            style = ExitSenseTypography.bodySmall,
            color = palette.textSecondary
        )
        Spacer(modifier = Modifier.height(12.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            suggestions.forEach { name ->
                val itemIcon = com.rajsv.exitsense.data.assistant.AssistantTools.resolveItemIcon(name)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.surface,
                    border = BorderStroke(0.8.dp, palette.border.copy(alpha = 0.8f)),
                    modifier = Modifier.clickable { onSuggestionClick(name) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = itemIcon.icon,
                            contentDescription = null,
                            tint = palette.signalBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = name,
                            style = ExitSenseTypography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Add $name",
                            tint = palette.signalBlue,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ItemsHeader(
    itemCount: Int,
    priorityCount: Int,
    palette: SignalPalette
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(top = 10.dp, bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "My Items",
                    style = ExitSenseTypography.displaySmall.copy(fontSize = 28.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    letterSpacing = (-0.5).sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = when (itemCount) {
                        0 -> "Build your personal checklist"
                        1 -> "1 item tracked"
                        else -> "$itemCount items tracked"
                    },
                    style = ExitSenseTypography.bodyMedium,
                    color = palette.textSecondary
                )
            }

            if (priorityCount > 0) {
                ExitSenseBadgePill(
                    text = "$priorityCount Priority",
                    color = palette.signalTeal
                )
            }
        }
    }
}

@Composable
private fun FilterChipsRow(
    filters: List<String>,
    selectedIndex: Int,
    palette: SignalPalette,
    onFilterSelected: (Int) -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        LazyRow(
            contentPadding = PaddingValues(start = 20.dp, end = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(vertical = 6.dp)
        ) {
            itemsIndexed(filters, key = { _, filter -> filter }) { index, filter ->
                PremiumChip(
                    text = filter,
                    isSelected = selectedIndex == index,
                    onClick = { onFilterSelected(index) },
                    modifier = Modifier.animateItem()
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(22.dp)
                .height(44.dp)
                .background(Brush.horizontalGradient(listOf(Color.Transparent, palette.background)))
        )
    }
}

@Composable
private fun ItemsCountInfo(
    totalCount: Int,
    filteredCount: Int,
    palette: SignalPalette,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val label = when {
            totalCount == 0 -> "Add your first item"
            filteredCount == totalCount && totalCount == 1 -> "Showing 1 item"
            filteredCount == totalCount -> "Showing all $totalCount items"
            filteredCount == 1 -> "Showing 1 of $totalCount items"
            else -> "Showing $filteredCount of $totalCount items"
        }
        Text(
            text = label,
            style = ExitSenseTypography.labelMedium,
            color = palette.textSecondary
        )
        if (totalCount > 0) {
            Text(
                text = "Swipe left for actions",
                style = ExitSenseTypography.labelSmall,
                color = palette.textMuted
            )
        }
    }
}

@Composable
private fun EmptyItemsState(
    palette: SignalPalette,
    onAddItem: () -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 20.dp)
            .clip(shape)
            .background(palette.surface)
            .border(1.dp, palette.border, shape)
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(AccentSecondary.copy(alpha = if (palette.isDark) 0.16f else 0.10f))
                .border(1.dp, AccentSecondary.copy(alpha = 0.25f), RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Inventory2,
                contentDescription = null,
                tint = AccentSecondary,
                modifier = Modifier.size(30.dp)
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        Text(
            text = "No items yet",
            style = ExitSenseTypography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "Add items you want to be reminded about before leaving a place.",
            style = ExitSenseTypography.bodyMedium,
            color = palette.textSecondary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(20.dp))

        PremiumChip(
            text = "Add New Item",
            isSelected = true,
            onClick = onAddItem,
            icon = Icons.Rounded.Add
        )
    }
}

@Composable
private fun NoMatchingItemsState(palette: SignalPalette) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 20.dp)
            .clip(shape)
            .background(palette.surface)
            .border(1.dp, palette.border, shape)
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(AccentPrimary.copy(alpha = if (palette.isDark) 0.16f else 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = AccentPrimary,
                modifier = Modifier.size(28.dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "No matching items",
            style = ExitSenseTypography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "Try adjusting your search query or importance filter.",
            style = ExitSenseTypography.bodyMedium,
            color = palette.textSecondary,
            textAlign = TextAlign.Center
        )
    }
}
