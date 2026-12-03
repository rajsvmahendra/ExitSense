package com.rajsv.exitsense.ui.screens.safety

import androidx.compose.animation.core.EaseOutQuart
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.Warning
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rajsv.exitsense.data.model.safety.RiskLevel
import com.rajsv.exitsense.data.model.safety.SafetyScoreResult
import com.rajsv.exitsense.data.model.safety.SafetyZone
import com.rajsv.exitsense.data.model.safety.ZoneType
import com.rajsv.exitsense.ui.components.ExitSenseDivider
import com.rajsv.exitsense.ui.components.GeofenceSignalGraphic
import com.rajsv.exitsense.ui.components.rememberPrefersReducedMotion
import com.rajsv.exitsense.ui.components.rememberSignalPalette
import com.rajsv.exitsense.ui.theme.AccentPrimary
import com.rajsv.exitsense.ui.theme.AccentTertiary
import com.rajsv.exitsense.ui.theme.ExitSenseTypography
import com.rajsv.exitsense.ui.theme.GradientMiddle
import com.rajsv.exitsense.ui.theme.StatusError
import com.rajsv.exitsense.ui.theme.StatusSuccess
import com.rajsv.exitsense.ui.theme.StatusWarning

fun ZoneType.toDisplayName(): String {
    return displayName
}

@Composable
fun RiskLevelBadge(
    riskLevel: RiskLevel?,
    modifier: Modifier = Modifier
) {
    if (riskLevel == null) return

    val (label, color, icon) = when (riskLevel) {
        RiskLevel.SAFE -> Triple("SAFE", StatusSuccess, Icons.Rounded.GppGood)
        RiskLevel.LOW -> Triple("LOW", AccentPrimary, Icons.Outlined.Shield)
        RiskLevel.MEDIUM -> Triple("MEDIUM", StatusWarning, Icons.Rounded.GppMaybe)
        RiskLevel.HIGH -> Triple("HIGH", Color(0xFFF97316), Icons.Rounded.Warning)
        RiskLevel.CRITICAL -> Triple("CRITICAL", StatusError, Icons.Rounded.ErrorOutline)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = ExitSenseTypography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = color,
                letterSpacing = 0.5.sp
            )
        }
    }
}

@Composable
fun SafetyMeter(
    score: Int?,
    riskLevel: RiskLevel?,
    modifier: Modifier = Modifier
) {
    val palette = rememberSignalPalette()
    val reducedMotion = rememberPrefersReducedMotion()
    val isAvailable = score != null
    val targetFraction = if (isAvailable) (score.coerceIn(0, 100) / 100f) else 0f

    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 700, easing = EaseOutQuart),
        label = "meter_progress"
    )

    val meterEndColor = when (riskLevel) {
        RiskLevel.SAFE -> StatusSuccess
        RiskLevel.LOW -> AccentTertiary
        RiskLevel.MEDIUM -> StatusWarning
        RiskLevel.HIGH -> Color(0xFFF97316)
        RiskLevel.CRITICAL -> StatusError
        null -> palette.textMuted
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.surfaceSubtle)
            ) {
                if (isAvailable && animatedFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction = animatedFraction)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(4.dp))
                            .background(
                                Brush.horizontalGradient(listOf(AccentPrimary, GradientMiddle, meterEndColor))
                            )
                    )
                }
            }

            if (isAvailable && animatedFraction > 0f) {
                Box(
                    modifier = Modifier.fillMaxWidth(fraction = animatedFraction),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(meterEndColor.copy(alpha = 0.25f))
                    )
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .border(2.dp, meterEndColor, CircleShape)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("0", "20", "40", "60", "80", "100").forEach { label ->
                Text(
                    text = label,
                    style = ExitSenseTypography.labelSmall.copy(fontSize = 11.sp),
                    color = palette.textMuted,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
fun SafetyScoreDisplayCard(
    scoreResult: SafetyScoreResult?,
    zone: SafetyZone?,
    modifier: Modifier = Modifier,
    hasConfiguredZones: Boolean = zone != null
) {
    val palette = rememberSignalPalette()
    val hasData = scoreResult?.hasSufficientData == true
    val statusBadgeLabel = when {
        hasData -> "ACTIVE"
        hasConfiguredZones -> "INACTIVE"
        else -> "UNAVAILABLE"
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(palette.surface)
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    listOf(
                        palette.signalBlue.copy(alpha = if (hasData) 0.34f else 0.18f),
                        palette.signalTeal.copy(alpha = if (hasData) 0.34f else 0.18f)
                    )
                ),
                shape = RoundedCornerShape(24.dp)
            )
            .padding(20.dp)
    ) {
        if (!hasData) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(palette.signalBlue.copy(alpha = if (palette.isDark) 0.16f else 0.10f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = palette.signalBlue,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Safety Status",
                            style = ExitSenseTypography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.surfaceSubtle)
                            .border(1.dp, palette.border, RoundedCornerShape(8.dp))
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = statusBadgeLabel,
                            style = ExitSenseTypography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textSecondary,
                            letterSpacing = 0.6.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = if (hasConfiguredZones) "Safety zone monitoring is inactive." else "Safety information unavailable.",
                    style = ExitSenseTypography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = if (hasConfiguredZones) {
                        "Select or enter an active safety zone below to view its local safety indicator and advisory."
                    } else {
                        "No local safety zones are configured on this device yet."
                    },
                    style = ExitSenseTypography.bodyMedium,
                    color = palette.textSecondary,
                    lineHeight = 20.sp
                )

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surfaceSubtle)
                        .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Safety score",
                        style = ExitSenseTypography.bodyMedium,
                        color = palette.textSecondary
                    )
                    Text(
                        text = "— / 100",
                        style = ExitSenseTypography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                SafetyMeter(score = null, riskLevel = null)
            }
        } else {
            val score = scoreResult?.score ?: 0
            val riskLevel = scoreResult?.riskLevel
            val zoneName = zone?.name ?: scoreResult?.zoneName ?: "Active Zone"
            val advisory = scoreResult?.advisory ?: ""

            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(palette.signalTeal.copy(alpha = if (palette.isDark) 0.16f else 0.10f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GppGood,
                                contentDescription = null,
                                tint = palette.signalTeal,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Active Safety Zone",
                            style = ExitSenseTypography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
                        )
                    }

                    RiskLevelBadge(riskLevel = riskLevel)
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = "$score",
                            style = ExitSenseTypography.displayMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
                        )
                        Text(
                            text = " / 100",
                            style = ExitSenseTypography.titleLarge,
                            color = palette.textSecondary,
                            modifier = Modifier.padding(bottom = 6.dp, start = 4.dp)
                        )
                    }

                    if (zone != null) {
                        GeofenceSignalGraphic(
                            radiusMeters = zone.radiusInMeters.toFloat(),
                            isActive = zone.isActive,
                            modifier = Modifier.size(52.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                SafetyMeter(score = score, riskLevel = riskLevel)
                ExitSenseDivider(modifier = Modifier.padding(vertical = 16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = zoneName,
                        style = ExitSenseTypography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (zone != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.surfaceSubtle)
                                .border(1.dp, palette.border, RoundedCornerShape(8.dp))
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.LocationOn,
                                    contentDescription = null,
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "${zone.radiusInMeters}m radius",
                                    style = ExitSenseTypography.labelSmall,
                                    color = palette.textSecondary
                                )
                            }
                        }
                    }
                }

                if (advisory.isNotBlank()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.surfaceSubtle)
                            .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                            .padding(14.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = palette.signalBlue,
                            modifier = Modifier
                                .size(18.dp)
                                .padding(top = 2.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = advisory,
                            style = ExitSenseTypography.bodyMedium,
                            color = palette.textPrimary,
                            lineHeight = 20.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Indicator derived from configured local safety-zone data on this device.",
                    style = ExitSenseTypography.labelSmall,
                    color = palette.textMuted
                )
            }
        }
    }
}

@Composable
fun SafetyZoneListItem(
    zone: SafetyZone,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = rememberSignalPalette()
    val borderColor = if (isSelected) palette.signalBlue else palette.border
    val backgroundColor = if (isSelected) palette.signalBlue.copy(alpha = if (palette.isDark) 0.10f else 0.05f) else palette.surface

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = backgroundColor,
        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (zone.isActive) palette.signalBlue.copy(alpha = if (palette.isDark) 0.16f else 0.10f)
                        else palette.surfaceSubtle
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (zone.isActive) Icons.Outlined.Radar else Icons.Outlined.LocationOn,
                    contentDescription = null,
                    tint = if (zone.isActive) palette.signalBlue else palette.textSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = zone.name,
                    style = ExitSenseTypography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(3.dp))

                Text(
                    text = "${zone.zoneType.displayName} · ${zone.riskLevel.displayName} · ${zone.radiusInMeters}m",
                    style = ExitSenseTypography.bodySmall,
                    color = palette.textSecondary
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            RiskLevelBadge(riskLevel = zone.riskLevel)
        }
    }
}

@Composable
fun TouristSafetyHomeCard(
    scoreResult: SafetyScoreResult?,
    activeZone: SafetyZone?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = rememberSignalPalette()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.985f else 1f,
        animationSpec = tween(140),
        label = "safety_scale"
    )

    val hasData = scoreResult?.hasSufficientData == true
    val score = scoreResult?.score
    val riskName = scoreResult?.riskLevel?.name ?: "SAFE"
    val zoneName = activeZone?.name ?: scoreResult?.zoneName ?: "Tourist Area"

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(20.dp))
            .background(palette.surface)
            .border(1.dp, palette.border, RoundedCornerShape(20.dp))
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
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(AccentTertiary.copy(alpha = if (palette.isDark) 0.16f else 0.10f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GppGood,
                        contentDescription = "Tourist Safety",
                        tint = AccentTertiary,
                        modifier = Modifier.size(19.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column {
                    Text(
                        text = "Tourist Safety",
                        style = ExitSenseTypography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    if (hasData && score != null) {
                        Text(
                            text = "$score / 100 · $riskName · $zoneName",
                            style = ExitSenseTypography.bodySmall,
                            color = palette.signalTeal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Text(
                            text = "Safety information unavailable",
                            style = ExitSenseTypography.bodySmall,
                            color = palette.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = "Open Tourist Safety",
                tint = palette.textMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
