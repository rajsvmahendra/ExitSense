package com.rajsv.exitsense.ui.screens.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rajsv.exitsense.data.model.ImportanceLevel
import com.rajsv.exitsense.data.model.ReminderCondition
import com.rajsv.exitsense.data.model.ReminderItem
import com.rajsv.exitsense.data.model.safety.SafetyScoreResult
import com.rajsv.exitsense.data.model.safety.SafetyZone
import com.rajsv.exitsense.ui.components.ExitSenseDivider
import com.rajsv.exitsense.ui.components.SignalPalette
import com.rajsv.exitsense.ui.theme.AccentPrimary
import com.rajsv.exitsense.ui.theme.ExitSenseTheme
import com.rajsv.exitsense.ui.theme.ExitSenseTypography
import com.rajsv.exitsense.ui.theme.GradientEnd
import com.rajsv.exitsense.ui.theme.GradientMiddle
import com.rajsv.exitsense.ui.theme.GradientStart

@Composable
internal fun HomeEditorialHeader(
    greeting: String,
    currentDate: String,
    streak: Int,
    palette: SignalPalette
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(top = 8.dp, bottom = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = currentDate,
                    style = ExitSenseTypography.bodySmall,
                    color = palette.textSecondary,
                    fontWeight = FontWeight.Medium
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = greeting,
                    style = ExitSenseTypography.displaySmall.copy(fontSize = 28.sp, lineHeight = 34.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    letterSpacing = (-0.6).sp
                )
            }

            if (streak > 0) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = palette.surface.copy(alpha = if (palette.isDark) 0.72f else 0.90f),
                    border = BorderStroke(0.8.dp, palette.border.copy(alpha = 0.8f)),
                    shadowElevation = if (palette.isDark) 0.dp else 1.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "🔥", fontSize = 13.sp)
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "$streak",
                            style = ExitSenseTypography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun TodayEssentialsSignalPanel(
    items: List<ReminderItem>,
    palette: SignalPalette,
    onViewAll: () -> Unit,
    onItemClick: (ReminderItem) -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.985f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "essentials_panel_scale"
    )
    val shape = RoundedCornerShape(22.dp)
    val errorColor = MaterialTheme.colorScheme.error
    val warningColor = ExitSenseTheme.customColors.statusWarning
    val nodeAccents = remember(items, palette, errorColor, warningColor) {
        items.map { importanceAccent(it.importance, palette, errorColor, warningColor) }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = if (palette.isDark) 0.dp else 3.dp,
                shape = shape,
                ambientColor = palette.signalBlue.copy(alpha = 0.08f),
                spotColor = palette.signalTeal.copy(alpha = 0.08f)
            )
            .clip(shape)
            .background(palette.surface)
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(
                        palette.signalBlue.copy(alpha = if (palette.isDark) 0.28f else 0.18f),
                        palette.border,
                        palette.signalTeal.copy(alpha = if (palette.isDark) 0.28f else 0.18f)
                    )
                ),
                shape = shape
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Today's Essentials",
                        style = ExitSenseTypography.headlineMedium.copy(fontSize = 19.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (items.size == 1) "1 priority item to carry" else "${items.size} priority items to carry",
                        style = ExitSenseTypography.bodySmall,
                        color = palette.textSecondary
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.surfaceSubtle)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = onViewAll
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "Items",
                        style = ExitSenseTypography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.signalBlue
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = "View All",
                        tint = palette.signalBlue,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            ExitSenseDivider(modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))

            items.forEachIndexed { index, item ->
                SignalEssentialRow(
                    item = item,
                    accent = nodeAccents.getOrElse(index) { palette.signalBlue },
                    palette = palette,
                    onClick = { onItemClick(item) }
                )
                if (index < items.lastIndex) {
                    ExitSenseDivider(modifier = Modifier.padding(vertical = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun SignalEssentialRow(
    item: ReminderItem,
    accent: Color,
    palette: SignalPalette,
    onClick: () -> Unit
) {
    val metadata = remember(item) { formatHomeItemMeta(item) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(accent.copy(alpha = if (palette.isDark) 0.16f else 0.10f))
                .border(1.dp, accent.copy(alpha = 0.22f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = item.icon.icon,
                contentDescription = item.name,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.name,
                    style = ExitSenseTypography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (item.isPinned) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = "Pinned",
                        tint = palette.signalTeal,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = metadata,
                style = ExitSenseTypography.bodySmall,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        // Meaningful priority label rather than an unexplained red dot
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(accent.copy(alpha = if (palette.isDark) 0.16f else 0.10f))
                .border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Text(
                text = item.importance.label,
                style = ExitSenseTypography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = accent
            )
        }
    }
}

@Composable
internal fun EmptyItemsSignalPanel(
    palette: SignalPalette,
    onAddItem: () -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .shadow(
                elevation = if (palette.isDark) 0.dp else 3.dp,
                shape = shape,
                ambientColor = palette.signalBlue.copy(alpha = 0.08f)
            )
            .clip(shape)
            .background(palette.surface)
            .border(1.dp, palette.signalBlue.copy(alpha = 0.22f), shape)
            .clickable(onClick = onAddItem)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Text(
                text = "Start Your Journey",
                style = ExitSenseTypography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Add items to get smart reminders when you leave a place.",
                style = ExitSenseTypography.bodyMedium,
                color = palette.textSecondary,
                lineHeight = 20.sp
            )
            Spacer(modifier = Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(13.dp))
                    .background(Brush.horizontalGradient(listOf(GradientStart, GradientEnd)))
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Add First Item",
                        style = ExitSenseTypography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
internal fun NoPriorityEssentialsPanel(
    palette: SignalPalette,
    onManageItems: () -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .clip(shape)
            .background(palette.surface)
            .border(1.dp, palette.border, shape)
            .clickable(onClick = onManageItems)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Today's Essentials",
                    style = ExitSenseTypography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary
                )
                Text(
                    text = "Items >",
                    style = ExitSenseTypography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.signalBlue
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Mark an item Critical or High in Items to pin it here.",
                style = ExitSenseTypography.bodySmall,
                color = palette.textSecondary
            )
        }
    }
}

@Composable
internal fun FeatureAccessBento(
    palette: SignalPalette,
    reducedMotion: Boolean,
    scoreResult: SafetyScoreResult?,
    activeZone: SafetyZone?,
    onOpenAssistant: () -> Unit,
    onOpenSafety: () -> Unit,
    onOpenRecovery: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HomeAssistantBanner(
            palette = palette,
            reducedMotion = reducedMotion,
            onClick = onOpenAssistant
        )

        val hasSafetyData = scoreResult?.hasSufficientData == true && scoreResult.score != null
        val safetySubtitle = if (hasSafetyData) {
            "${activeZone?.name ?: scoreResult?.zoneName ?: "Area"} • ${scoreResult?.score}/100"
        } else {
            "Safety info unavailable"
        }

        // Unified split companion strip with vertical hairline divider instead of two separate boxed cards
        val stripShape = RoundedCornerShape(18.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .clip(stripShape)
                .background(palette.surfaceSubtle.copy(alpha = if (palette.isDark) 0.55f else 0.72f))
                .border(0.8.dp, palette.border.copy(alpha = 0.7f), stripShape)
        ) {
            CompanionStripCell(
                title = "Tourist Safety",
                subtitle = safetySubtitle,
                icon = Icons.Outlined.Shield,
                accentColor = palette.signalTeal,
                palette = palette,
                modifier = Modifier.weight(1f),
                onClick = onOpenSafety
            )

            Box(
                modifier = Modifier
                    .width(0.8.dp)
                    .fillMaxHeight()
                    .padding(vertical = 12.dp)
                    .background(palette.border.copy(alpha = 0.75f))
            )

            CompanionStripCell(
                title = "Recovery Network",
                subtitle = "Lost & Found items",
                icon = Icons.Outlined.Explore,
                accentColor = palette.signalBlue,
                palette = palette,
                modifier = Modifier.weight(1f),
                onClick = onOpenRecovery
            )
        }
    }
}

@Composable
private fun HomeAssistantBanner(
    palette: SignalPalette,
    reducedMotion: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.985f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "assistant_banner_scale"
    )
    val shape = RoundedCornerShape(20.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = if (palette.isDark) 0.dp else 2.dp,
                shape = shape,
                ambientColor = palette.signalBlue.copy(alpha = 0.08f)
            )
            .clip(shape)
            .background(
                brush = Brush.horizontalGradient(
                    listOf(
                        palette.surface,
                        if (palette.isDark) Color(0xFF1A283F) else Color(0xFFF6F9FF)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    listOf(
                        palette.signalBlue.copy(alpha = 0.35f),
                        palette.signalTeal.copy(alpha = 0.25f)
                    )
                ),
                shape = shape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                RestrainedAiOrb(reducedMotion = reducedMotion)
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "ExitSense Assistant",
                        style = ExitSenseTypography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Ask me about your essentials",
                        style = ExitSenseTypography.bodySmall,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(palette.surfaceSubtle)
                    .border(1.dp, palette.border, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = "Open Assistant",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun RestrainedAiOrb(reducedMotion: Boolean) {
    val angle = if (!reducedMotion) {
        val transition = rememberInfiniteTransition(label = "assistant_orb_spin")
        val rot by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 12000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "rot"
        )
        rot
    } else {
        0f
    }

    Box(
        modifier = Modifier.size(38.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(AccentPrimary.copy(alpha = 0.12f))
        )
        Box(
            modifier = Modifier
                .size(26.dp)
                .rotate(angle)
                .clip(CircleShape)
                .background(
                    Brush.sweepGradient(
                        listOf(GradientStart, GradientMiddle, GradientEnd, GradientStart)
                    )
                )
        )
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.94f))
        )
    }
}

@Composable
private fun CompanionStripCell(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    palette: SignalPalette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = title,
                    style = ExitSenseTypography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = "Open $title",
                tint = palette.textMuted,
                modifier = Modifier.size(16.dp)
            )
        }

        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = subtitle,
            style = ExitSenseTypography.bodySmall,
            color = palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun QuickAddSection(
    suggestions: List<String>,
    palette: SignalPalette,
    onItemClick: (String) -> Unit
) {
    if (suggestions.isEmpty()) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 6.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 24.dp)) {
            Text(
                text = "Usually take these with you?",
                style = ExitSenseTypography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Tap to create a quick reminder",
                style = ExitSenseTypography.bodySmall,
                color = palette.textSecondary
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Box(modifier = Modifier.fillMaxWidth()) {
            LazyRow(
                contentPadding = PaddingValues(start = 24.dp, end = 36.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(suggestions) { name ->
                    val itemIcon = com.rajsv.exitsense.data.assistant.AssistantTools.resolveItemIcon(name)
                    val interactionSource = remember { MutableInteractionSource() }
                    val isPressed by interactionSource.collectIsPressedAsState()
                    val scale by animateFloatAsState(
                        targetValue = if (isPressed) 0.95f else 1f,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "chip_scale"
                    )

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isPressed) palette.signalBlue.copy(alpha = 0.08f) else palette.surface,
                        border = BorderStroke(
                            0.8.dp,
                            if (isPressed) palette.signalBlue.copy(alpha = 0.45f) else palette.border.copy(alpha = 0.8f)
                        ),
                        modifier = Modifier
                            .scale(scale)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = { onItemClick(name) }
                            )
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

            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(28.dp)
                    .height(40.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, palette.background)
                        )
                    )
            )
        }
    }
}

/**
 * Section heading whose "View All" action is placed beside the title rather than in the bottom-right
 * gutter, ensuring the floating Add FAB never overlaps or obscures the control.
 */
@Composable
internal fun HomeSectionHeader(
    title: String,
    palette: SignalPalette,
    onViewAll: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(top = 16.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = ExitSenseTypography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary
        )

        Spacer(modifier = Modifier.width(12.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(palette.signalBlue.copy(alpha = if (palette.isDark) 0.14f else 0.08f))
                .clickable(onClick = onViewAll)
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(
                text = "View all",
                style = ExitSenseTypography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.signalBlue
            )
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = "View All",
                tint = palette.signalBlue,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

/**
 * Open full-width Quick Reminders list with hairline dividers and inline status so
 * reminder status text is never anchored behind the floating Add button.
 */
@Composable
internal fun QuickRemindersGroup(
    items: List<ReminderItem>,
    palette: SignalPalette,
    onItemClick: (ReminderItem) -> Unit
) {
    val errorColor = MaterialTheme.colorScheme.error
    val warningColor = ExitSenseTheme.customColors.statusWarning
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
    ) {
        items.forEachIndexed { index, item ->
            val accent = importanceAccent(item.importance, palette, errorColor, warningColor)
            val meta = remember(item) { formatHomeItemMeta(item) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = { onItemClick(item) })
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = if (palette.isDark) 0.16f else 0.10f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = item.icon.icon,
                        contentDescription = item.name,
                        tint = accent,
                        modifier = Modifier.size(19.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = item.name,
                            style = ExitSenseTypography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    (if (item.isActive) palette.signalTeal else palette.textMuted)
                                        .copy(alpha = if (palette.isDark) 0.16f else 0.11f)
                                )
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (item.isActive) "Active" else "Paused",
                                style = ExitSenseTypography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (item.isActive) palette.signalTeal else palette.textSecondary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = meta,
                        style = ExitSenseTypography.bodySmall,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = palette.textMuted,
                    modifier = Modifier.size(18.dp)
                )
            }

            if (index < items.lastIndex) {
                ExitSenseDivider()
            }
        }
    }
}

@Composable
internal fun HomeItemRow(
    item: ReminderItem,
    palette: SignalPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = importanceAccent(
        level = item.importance,
        palette = palette,
        errorColor = MaterialTheme.colorScheme.error,
        warningColor = ExitSenseTheme.customColors.statusWarning
    )
    val daysLabel = remember(item.daysNeeded) {
        if (item.daysNeeded.isEmpty() || item.daysNeeded.size == 7) {
            "Every day"
        } else {
            item.daysNeeded.joinToString(", ") { it.shortName }
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(accent.copy(alpha = if (palette.isDark) 0.16f else 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = item.icon.icon,
                contentDescription = item.name,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.name,
                    style = ExitSenseTypography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (item.isPinned) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = "Pinned",
                        tint = palette.signalTeal,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(3.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!item.locationName.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Place,
                            contentDescription = null,
                            tint = palette.signalTeal,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = item.locationName,
                            style = ExitSenseTypography.bodySmall,
                            color = palette.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Schedule,
                        contentDescription = null,
                        tint = palette.textMuted,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = item.reminderTime ?: daysLabel,
                        style = ExitSenseTypography.bodySmall,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Text(
            text = item.importance.label,
            style = ExitSenseTypography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = accent
        )
    }
}

private fun importanceAccent(
    level: ImportanceLevel,
    palette: SignalPalette,
    errorColor: Color,
    warningColor: Color
): Color {
    return when (level) {
        ImportanceLevel.CRITICAL -> errorColor
        ImportanceLevel.HIGH -> warningColor
        ImportanceLevel.MEDIUM -> palette.signalBlue
        ImportanceLevel.LOW -> palette.signalTeal
    }
}

private fun formatHomeItemMeta(item: ReminderItem): String {
    val parts = mutableListOf<String>()
    if (!item.locationName.isNullOrBlank()) {
        parts.add(item.locationName)
    }
    when (item.condition) {
        ReminderCondition.LEAVING_LOCATION -> parts.add("When leaving")
        ReminderCondition.TIME_BASED -> parts.add(item.reminderTime ?: "Scheduled")
        ReminderCondition.WEATHER_BASED -> parts.add("Weather alert")
        ReminderCondition.LOW_BATTERY -> parts.add("Low battery")
        ReminderCondition.ALWAYS -> parts.add("Always remind")
    }
    return parts.joinToString(" · ")
}
