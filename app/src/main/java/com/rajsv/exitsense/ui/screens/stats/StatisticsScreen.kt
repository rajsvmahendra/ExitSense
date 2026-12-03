package com.rajsv.exitsense.ui.screens.stats

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseOutQuart
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.rajsv.exitsense.data.model.HistoryStatus
import com.rajsv.exitsense.data.model.ImportanceLevel
import com.rajsv.exitsense.data.model.ReminderItem
import com.rajsv.exitsense.data.repository.HistoryRepository
import com.rajsv.exitsense.data.repository.ItemsRepository
import com.rajsv.exitsense.data.repository.LocationsRepository
import com.rajsv.exitsense.ui.components.AmbientHeaderGlow
import com.rajsv.exitsense.ui.components.BottomNavBar
import com.rajsv.exitsense.ui.components.ExitSenseDivider
import com.rajsv.exitsense.ui.components.ExitSenseSectionLabel
import com.rajsv.exitsense.ui.components.SignalPalette
import com.rajsv.exitsense.ui.components.rememberPrefersReducedMotion
import com.rajsv.exitsense.ui.components.rememberSignalPalette
import com.rajsv.exitsense.ui.theme.AccentPrimary
import com.rajsv.exitsense.ui.theme.AccentSecondary
import com.rajsv.exitsense.ui.theme.ExitSenseTheme
import com.rajsv.exitsense.ui.theme.ExitSenseTypography
import kotlinx.coroutines.delay

@Composable
fun StatisticsScreen(navController: NavController) {
    val context = LocalContext.current
    val reducedMotion = rememberPrefersReducedMotion()
    val palette = rememberSignalPalette()

    val historyEntries by HistoryRepository.getHistoryEntries(context).collectAsState(initial = emptyList())
    val allItems by ItemsRepository.getItems(context).collectAsState(initial = emptyList())
    val allLocations by LocationsRepository.getLocations(context).collectAsState(initial = emptyList())
    val stats by HistoryRepository.getHistoryStats(context).collectAsState(initial = null)

    val topEssentials = remember(allItems) {
        allItems.filter { it.importance == ImportanceLevel.CRITICAL || it.importance == ImportanceLevel.HIGH }.take(3)
    }

    val mostForgotten = remember(historyEntries) {
        historyEntries.filter { it.status == HistoryStatus.FORGOT }
            .groupBy { it.itemName }
            .maxByOrNull { it.value.size }?.key ?: "None"
    }

    val topLocation = remember(historyEntries, allLocations) {
        val mostUsedInHistory = historyEntries.filter { it.locationName != null }
            .groupBy { it.locationName }
            .maxByOrNull { it.value.size }?.key

        mostUsedInHistory ?: allLocations.firstOrNull()?.name ?: "No place yet"
    }

    var showContent by remember(reducedMotion) { mutableStateOf(reducedMotion) }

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
            bottomBar = { BottomNavBar(navController = navController) }
        ) { paddingValues ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp)
            ) {
                item {
                    StatsAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 0, fromTop = true) {
                        Column(
                            modifier = Modifier
                                .padding(horizontal = 24.dp)
                                .padding(top = 10.dp, bottom = 10.dp)
                        ) {
                            Text(
                                text = "Smart Stats",
                                style = ExitSenseTypography.displaySmall.copy(fontSize = 28.sp),
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary,
                                letterSpacing = (-0.5).sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Personal habits and reminder outcomes",
                                style = ExitSenseTypography.bodyMedium,
                                color = palette.textSecondary
                            )
                        }
                    }
                }

                val isAppEmpty = historyEntries.isEmpty() && allItems.isEmpty() && allLocations.isEmpty()

                if (isAppEmpty) {
                    item {
                        StatsAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 80) {
                            EmptyStatsState(palette = palette)
                        }
                    }
                } else {
                    item {
                        StatsAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 80) {
                            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                                // Hero Card combining Total Success, Streak, and real Completion Ring
                                SuccessHeroCard(
                                    acknowledged = stats?.acknowledged ?: 0,
                                    totalReminders = stats?.totalReminders ?: 0,
                                    streak = stats?.streak ?: 0,
                                    completionRate = stats?.successRate ?: 0,
                                    palette = palette
                                )

                                Spacer(modifier = Modifier.height(12.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    StatMiniCard(
                                        title = "Saved items",
                                        value = allItems.size.toString(),
                                        icon = Icons.Outlined.Inventory2,
                                        palette = palette,
                                        color = AccentPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    StatMiniCard(
                                        title = "Saved places",
                                        value = allLocations.size.toString(),
                                        icon = Icons.Outlined.Place,
                                        palette = palette,
                                        color = AccentSecondary,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    StatMiniCard(
                                        title = "Most forgotten",
                                        value = mostForgotten,
                                        icon = Icons.Outlined.History,
                                        palette = palette,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.weight(1.05f)
                                    )
                                    StatMiniCard(
                                        title = "Top place",
                                        value = topLocation,
                                        icon = Icons.Outlined.LocationOn,
                                        palette = palette,
                                        color = palette.signalTeal,
                                        modifier = Modifier.weight(0.95f)
                                    )
                                }
                            }
                        }
                    }

                    if (topEssentials.isNotEmpty()) {
                        item {
                            StatsAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 130) {
                                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                                    ExitSenseSectionLabel(text = "Quick insights", accent = palette.signalBlue)
                                    Spacer(modifier = Modifier.height(10.dp))
                                    InsightsCard(items = topEssentials, palette = palette)
                                }
                            }
                        }
                    }

                    item {
                        StatsAnimatedBlock(visible = showContent, reducedMotion = reducedMotion, delayMs = 170) {
                            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                                ExitSenseSectionLabel(text = "Activity breakdown", accent = palette.signalTeal)
                                Spacer(modifier = Modifier.height(10.dp))
                                val s = stats
                                if (s == null || s.totalReminders == 0) {
                                    InsufficientActivityCard(palette = palette)
                                } else {
                                    ActivityBreakdown(
                                        acknowledged = s.acknowledged,
                                        forgotten = s.forgotten,
                                        dismissed = s.dismissed,
                                        total = s.totalReminders,
                                        palette = palette
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsAnimatedBlock(
    visible: Boolean,
    reducedMotion: Boolean,
    delayMs: Int,
    fromTop: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    if (reducedMotion) {
        Column(modifier = Modifier.fillMaxWidth()) { content() }
    } else {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(420, delayMillis = delayMs, easing = EaseOutQuart)) +
                slideInVertically(tween(420, delayMillis = delayMs, easing = EaseOutQuart)) { if (fromTop) -18 else 22 }
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun SuccessHeroCard(
    acknowledged: Int,
    totalReminders: Int,
    streak: Int,
    completionRate: Int,
    palette: SignalPalette
) {
    val shape = RoundedCornerShape(24.dp)
    val sweepFraction = if (totalReminders > 0) (completionRate.coerceIn(0, 100) / 100f) else 0f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.surface)
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    listOf(palette.signalBlue.copy(alpha = 0.34f), palette.signalTeal.copy(alpha = 0.34f))
                ),
                shape = shape
            )
            .padding(20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Total success",
                    style = ExitSenseTypography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = palette.signalTeal
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = acknowledged.toString(),
                    style = ExitSenseTypography.displayMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (totalReminders > 0) {
                        "Out of $totalReminders recorded reminders"
                    } else {
                        "No completed reminders yet"
                    },
                    style = ExitSenseTypography.bodySmall,
                    color = palette.textSecondary
                )

                if (streak > 0) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(palette.surfaceSubtle)
                            .border(1.dp, palette.border, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "🔥 $streak Day Streak",
                            style = ExitSenseTypography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Completion Signal Ring driven by real completionRate
            Box(
                modifier = Modifier.size(90.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidth = 8.dp.toPx()
                    drawCircle(
                        color = palette.border,
                        style = Stroke(width = strokeWidth)
                    )
                    if (sweepFraction > 0f) {
                        drawArc(
                            brush = Brush.sweepGradient(listOf(palette.signalBlue, palette.signalTeal)),
                            startAngle = -90f,
                            sweepAngle = 360f * sweepFraction,
                            useCenter = false,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (totalReminders > 0) "$completionRate%" else "—",
                        style = ExitSenseTypography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    Text(
                        text = "Rate",
                        style = ExitSenseTypography.labelSmall,
                        color = palette.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun InsightsCard(items: List<ReminderItem>, palette: SignalPalette) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.surfaceSubtle.copy(alpha = if (palette.isDark) 0.55f else 0.72f))
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = palette.signalBlue,
                modifier = Modifier.size(17.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "High priority items",
                style = ExitSenseTypography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        items.forEachIndexed { index, item ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = palette.signalTeal,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = item.name,
                        style = ExitSenseTypography.bodyMedium,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = item.importance.label,
                    style = ExitSenseTypography.labelSmall,
                    color = palette.textSecondary
                )
            }
            if (index < items.lastIndex) {
                ExitSenseDivider()
            }
        }
    }
}

@Composable
private fun EmptyStatsState(palette: SignalPalette) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 24.dp)
            .clip(shape)
            .background(palette.surface)
            .border(1.dp, palette.border, shape)
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(AccentPrimary.copy(alpha = if (palette.isDark) 0.16f else 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Analytics,
                contentDescription = null,
                tint = AccentPrimary,
                modifier = Modifier.size(30.dp)
            )
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = "No stats yet",
            style = ExitSenseTypography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Add items or places and respond to reminders to see real habit analytics here.",
            style = ExitSenseTypography.bodyMedium,
            color = palette.textSecondary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun InsufficientActivityCard(palette: SignalPalette) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.surface)
            .border(1.dp, palette.border, shape)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "No reminder activity recorded yet",
            style = ExitSenseTypography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Breakdown bars appear once ExitSense logs reminded, acknowledged, or forgotten events.",
            style = ExitSenseTypography.bodySmall,
            color = palette.textSecondary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ActivityBreakdown(
    acknowledged: Int,
    forgotten: Int,
    dismissed: Int,
    total: Int,
    palette: SignalPalette
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.surfaceSubtle.copy(alpha = if (palette.isDark) 0.55f else 0.72f))
            .padding(18.dp)
    ) {
        BreakdownRow("Acknowledged", acknowledged, total, ExitSenseTheme.customColors.statusSuccess, palette)
        Spacer(modifier = Modifier.height(16.dp))
        BreakdownRow("Forgotten", forgotten, total, MaterialTheme.colorScheme.error, palette)
        Spacer(modifier = Modifier.height(16.dp))
        BreakdownRow("Dismissed", dismissed, total, ExitSenseTheme.customColors.statusWarning, palette)
    }
}

@Composable
private fun BreakdownRow(
    label: String,
    count: Int,
    total: Int,
    color: Color,
    palette: SignalPalette
) {
    val progress = if (total > 0) count.toFloat() / total else 0f
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = ExitSenseTypography.bodyMedium, color = palette.textPrimary)
            Text(
                text = "$count",
                style = ExitSenseTypography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = color,
            trackColor = palette.surfaceSubtle,
            gapSize = 0.dp,
            drawStopIndicator = {}
        )
    }
}

@Composable
private fun StatMiniCard(
    title: String,
    value: String,
    icon: ImageVector,
    palette: SignalPalette,
    modifier: Modifier = Modifier,
    color: Color = AccentPrimary
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(palette.surfaceSubtle.copy(alpha = if (palette.isDark) 0.55f else 0.72f))
            .padding(14.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(19.dp))
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = title,
            style = ExitSenseTypography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = palette.textSecondary
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = ExitSenseTypography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
