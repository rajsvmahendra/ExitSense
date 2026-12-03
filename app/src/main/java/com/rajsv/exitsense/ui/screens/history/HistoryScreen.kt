package com.rajsv.exitsense.ui.screens.history

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.rajsv.exitsense.data.model.HistoryStatus
import com.rajsv.exitsense.data.repository.HistoryRepository
import com.rajsv.exitsense.data.repository.HistoryStats
import com.rajsv.exitsense.ui.components.AmbientHeaderGlow
import com.rajsv.exitsense.ui.components.BottomNavBar
import com.rajsv.exitsense.ui.components.ExitSenseDivider
import com.rajsv.exitsense.ui.components.ExitSenseSectionLabel
import com.rajsv.exitsense.ui.components.HistoryCard
import com.rajsv.exitsense.ui.components.HistoryDateHeader
import com.rajsv.exitsense.ui.components.PremiumChip
import com.rajsv.exitsense.ui.components.SignalPalette
import com.rajsv.exitsense.ui.components.rememberPrefersReducedMotion
import com.rajsv.exitsense.ui.components.rememberSignalPalette
import com.rajsv.exitsense.ui.theme.AccentPrimary
import com.rajsv.exitsense.ui.theme.AccentSecondary
import com.rajsv.exitsense.ui.theme.ExitSenseTheme
import com.rajsv.exitsense.ui.theme.ExitSenseTypography
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun HistoryScreen(
    navController: NavController
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberPrefersReducedMotion()
    val palette = rememberSignalPalette()

    var showContent by remember(reducedMotion) { mutableStateOf(reducedMotion) }
    var selectedFilter by remember { mutableIntStateOf(0) }
    var showClearConfirmDialog by remember { mutableStateOf(false) }

    val filters = listOf("All", "Done", "Forgot", "Reminded", "Skipped")

    val allEntries by HistoryRepository.getHistoryEntries(context).collectAsState(initial = emptyList())
    val stats by HistoryRepository.getHistoryStats(context).collectAsState(
        initial = HistoryStats(0, 0, 0, 0)
    )

    val filteredEntries = remember(selectedFilter, allEntries) {
        when (selectedFilter) {
            0 -> allEntries
            1 -> allEntries.filter { it.status == HistoryStatus.ACKNOWLEDGED }
            2 -> allEntries.filter { it.status == HistoryStatus.FORGOT }
            3 -> allEntries.filter { it.status == HistoryStatus.REMINDED }
            4 -> allEntries.filter { it.status == HistoryStatus.DISMISSED }
            else -> allEntries
        }
    }

    val groupedEntries = remember(filteredEntries) {
        filteredEntries.groupBy { it.date }
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = "Clear History",
                    style = ExitSenseTypography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = "This removes all local reminder activity logs. Your saved items and places will stay untouched.",
                    style = ExitSenseTypography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirmDialog = false
                        scope.launch {
                            HistoryRepository.clearHistory(context)
                            Toast.makeText(context, "History cleared", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Text(
                        text = "Clear",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmDialog = false }) {
                    Text("Cancel")
                }
            }
        )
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
            }
        ) { paddingValues ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp)
            ) {
                item {
                    HistoryAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 0, fromTop = true) {
                        HistoryHeader(
                            hasEntries = allEntries.isNotEmpty(),
                            palette = palette,
                            onClearClick = {
                                if (allEntries.isNotEmpty()) {
                                    showClearConfirmDialog = true
                                } else {
                                    Toast.makeText(context, "History is already empty", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                }

                item {
                    HistoryAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 60) {
                        val remindedCount = (stats.totalReminders - stats.acknowledged - stats.forgotten - stats.dismissed).coerceAtLeast(0)
                        HistorySummaryPanel(
                            total = stats.totalReminders,
                            acknowledged = stats.acknowledged,
                            forgot = stats.forgotten,
                            reminded = remindedCount,
                            dismissed = stats.dismissed,
                            palette = palette
                        )
                    }
                }

                item {
                    HistoryAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 100) {
                        FilterChipsRow(
                            filters = filters,
                            selectedIndex = selectedFilter,
                            palette = palette,
                            onFilterSelected = { selectedFilter = it }
                        )
                    }
                }

                if (filteredEntries.isEmpty()) {
                    item {
                        HistoryAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 140) {
                            EmptyHistoryState(
                                isFiltered = selectedFilter != 0 && allEntries.isNotEmpty(),
                                palette = palette
                            )
                        }
                    }
                }

                groupedEntries.forEach { (date, entries) ->
                    item(key = "header_$date") {
                        HistoryAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 140) {
                            HistoryDateHeader(
                                date = date,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                            )
                        }
                    }

                    itemsIndexed(
                        items = entries,
                        key = { _, entry -> entry.id }
                    ) { index, entry ->
                        val isLastInGroup = index == entries.lastIndex

                        HistoryAnimatedBlock(
                            visible = showContent,
                            reducedMotion = reducedMotion,
                            delayMs = 160 + (index.coerceAtMost(8) * 35),
                            modifier = Modifier.animateItem()
                        ) {
                            HistoryCard(
                                entry = entry,
                                onClick = { },
                                showTimelineDot = true,
                                modifier = Modifier.padding(
                                    start = 20.dp,
                                    end = 20.dp,
                                    bottom = if (isLastInGroup) 14.dp else 0.dp
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryAnimatedBlock(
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
private fun HistoryHeader(
    hasEntries: Boolean,
    palette: SignalPalette,
    onClearClick: () -> Unit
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
                    text = "History",
                    style = ExitSenseTypography.displaySmall.copy(fontSize = 28.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    letterSpacing = (-0.5).sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Your recent reminder activity",
                    style = ExitSenseTypography.bodyMedium,
                    color = palette.textSecondary
                )
            }

            if (hasEntries) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.surfaceSubtle
                ) {
                    IconButton(
                        onClick = onClearClick,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Clear History",
                            tint = palette.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistorySummaryPanel(
    total: Int,
    acknowledged: Int,
    forgot: Int,
    reminded: Int,
    dismissed: Int,
    palette: SignalPalette
) {
    val shape = RoundedCornerShape(22.dp)
    val successRate = if (total > 0) ((acknowledged.toFloat() / total) * 100).toInt() else 0

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .clip(shape)
            .background(palette.surface)
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    listOf(palette.signalBlue.copy(alpha = 0.28f), palette.signalTeal.copy(alpha = 0.28f))
                ),
                shape = shape
            )
            .padding(18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "All-time summary",
                style = ExitSenseTypography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary
            )
            Text(
                text = if (total > 0) "$successRate% acknowledged" else "No activity recorded",
                style = ExitSenseTypography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (total > 0) palette.signalTeal else palette.textMuted
            )
        }

        if (total > 0) {
            Spacer(modifier = Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { acknowledged.toFloat() / total.coerceAtLeast(1) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = palette.signalTeal,
                trackColor = palette.surfaceSubtle,
                gapSize = 0.dp,
                drawStopIndicator = {}
            )
        }

        ExitSenseDivider(modifier = Modifier.padding(vertical = 14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            SummaryMetric(
                icon = Icons.Rounded.Check,
                value = acknowledged.toString(),
                label = "Done",
                color = ExitSenseTheme.customColors.statusSuccess,
                palette = palette
            )
            SummaryMetric(
                icon = Icons.Rounded.Warning,
                value = forgot.toString(),
                label = "Forgot",
                color = MaterialTheme.colorScheme.error,
                palette = palette
            )
            SummaryMetric(
                icon = Icons.Rounded.NotificationsActive,
                value = reminded.toString(),
                label = "Reminded",
                color = AccentPrimary,
                palette = palette
            )
            SummaryMetric(
                icon = Icons.Rounded.Close,
                value = dismissed.toString(),
                label = "Skipped",
                color = ExitSenseTheme.customColors.statusWarning,
                palette = palette
            )
        }
    }
}

@Composable
private fun SummaryMetric(
    icon: ImageVector,
    value: String,
    label: String,
    color: Color,
    palette: SignalPalette
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(color.copy(alpha = if (palette.isDark) 0.16f else 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = value,
            style = ExitSenseTypography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary
        )
        Text(
            text = label,
            style = ExitSenseTypography.labelSmall,
            color = palette.textSecondary
        )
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
            modifier = Modifier.padding(vertical = 8.dp)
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
private fun EmptyHistoryState(isFiltered: Boolean, palette: SignalPalette) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 18.dp)
            .clip(shape)
            .background(palette.surface)
            .border(1.dp, palette.border, shape)
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(AccentSecondary.copy(alpha = if (palette.isDark) 0.16f else 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.CalendarMonth,
                contentDescription = null,
                tint = AccentSecondary,
                modifier = Modifier.size(30.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = if (isFiltered) "No matching events" else "No history yet",
            style = ExitSenseTypography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (isFiltered) {
                "No reminder events match this status filter."
            } else {
                "Reminder alerts, acknowledgements, and exits will appear along your timeline."
            },
            style = ExitSenseTypography.bodyMedium,
            color = palette.textSecondary,
            textAlign = TextAlign.Center
        )
    }
}
