package com.rajsv.exitsense.ui.components

import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rajsv.exitsense.ui.theme.AccentPrimary
import com.rajsv.exitsense.ui.theme.AccentTertiary
import com.rajsv.exitsense.ui.theme.ExitSenseTheme
import com.rajsv.exitsense.ui.theme.ExitSenseTypography

@Immutable
data class SignalPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceSubtle: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val signalBlue: Color,
    val signalTeal: Color
)

@Composable
fun rememberSignalPalette(): SignalPalette {
    val scheme = MaterialTheme.colorScheme
    val custom = ExitSenseTheme.customColors
    val isDark = scheme.background.luminance() < 0.5f
    return remember(
        isDark,
        scheme.background,
        scheme.surface,
        scheme.primaryContainer,
        scheme.surfaceVariant,
        scheme.onBackground,
        scheme.onSurfaceVariant,
        custom.cardBorder,
        custom.cardBackgroundElevated,
        custom.textMuted
    ) {
        SignalPalette(
            isDark = isDark,
            background = scheme.background,
            surface = scheme.primaryContainer,
            surfaceElevated = custom.cardBackgroundElevated,
            surfaceSubtle = scheme.surfaceVariant,
            border = custom.cardBorder,
            textPrimary = scheme.onBackground,
            textSecondary = scheme.onSurfaceVariant,
            textMuted = custom.textMuted,
            signalBlue = AccentPrimary,
            signalTeal = AccentTertiary
        )
    }
}

@Composable
fun rememberPrefersReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }
}

/**
 * Soft layered radial atmospheric haze behind headers without blurring foreground typography.
 */
@Composable
fun AmbientHeaderGlow(
    palette: SignalPalette,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val primaryAlpha = if (palette.isDark) 0.22f else 0.11f
        val secondaryAlpha = if (palette.isDark) 0.16f else 0.08f
        val softEdgeAlpha = if (palette.isDark) 0.07f else 0.03f

        // Broad primary cool-indigo atmospheric bloom behind greeting
        drawCircle(
            brush = Brush.radialGradient(
                0.0f to palette.signalBlue.copy(alpha = primaryAlpha),
                0.48f to palette.signalBlue.copy(alpha = softEdgeAlpha),
                1.0f to Color.Transparent,
                center = Offset(size.width * 0.18f, size.height * 0.24f),
                radius = size.width * 0.85f
            ),
            radius = size.width * 0.85f,
            center = Offset(size.width * 0.18f, size.height * 0.24f)
        )

        // Subtle upper-right teal diffusion for natural ambient depth
        drawCircle(
            brush = Brush.radialGradient(
                0.0f to palette.signalTeal.copy(alpha = secondaryAlpha),
                0.55f to palette.signalTeal.copy(alpha = softEdgeAlpha * 0.8f),
                1.0f to Color.Transparent,
                center = Offset(size.width * 0.82f, size.height * 0.18f),
                radius = size.width * 0.65f
            ),
            radius = size.width * 0.65f,
            center = Offset(size.width * 0.82f, size.height * 0.18f)
        )
    }
}

/**
 * Shared sub-screen header with safe status-bar & display-cutout insets,
 * high-contrast back action in both Light and Dark Mode, and optional trailing actions.
 */
@Composable
fun ExitSenseTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    val palette = rememberSignalPalette()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.background)
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.surfaceSubtle,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onBack)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = palette.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(14.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                if (!eyebrow.isNullOrBlank()) {
                    Text(
                        text = eyebrow,
                        style = ExitSenseTypography.labelSmall,
                        color = palette.textSecondary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(1.dp))
                }
                Text(
                    text = title,
                    style = ExitSenseTypography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = ExitSenseTypography.bodySmall,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (trailing != null) {
                Spacer(modifier = Modifier.width(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    content = trailing
                )
            }
        }
        ExitSenseDivider(thickness = 0.6.dp)
    }
}

@Composable
fun ExitSenseSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") accent: Color = AccentTertiary
) {
    val palette = rememberSignalPalette()
    Text(
        text = text,
        style = ExitSenseTypography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = palette.textPrimary,
        modifier = modifier
    )
}

@Composable
fun ExitSenseBadgePill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val palette = rememberSignalPalette()
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = if (palette.isDark) 0.16f else 0.10f))
            .border(1.dp, color.copy(alpha = 0.25f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(12.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Text(
            text = text,
            style = ExitSenseTypography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = color
        )
    }
}

@Composable
fun ExitSenseDivider(
    modifier: Modifier = Modifier,
    thickness: Dp = 0.8.dp
) {
    val palette = rememberSignalPalette()
    HorizontalDivider(
        modifier = modifier,
        thickness = thickness,
        color = palette.border.copy(alpha = 0.75f)
    )
}

/**
 * Spatial concentric geofence radar visual parameterized by actual radius (meters).
 */
@Composable
fun GeofenceSignalGraphic(
    radiusMeters: Float,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = rememberSignalPalette()
    val normalized = ((radiusMeters - 50f) / 450f).coerceIn(0f, 1f)
    val accent = if (isActive) palette.signalTeal else palette.textMuted

    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val maxR = size.minDimension * 0.44f
        val activeR = maxR * (0.48f + 0.52f * normalized)

        drawCircle(
            color = accent.copy(alpha = if (palette.isDark) 0.12f else 0.08f),
            radius = activeR,
            center = center
        )
        drawCircle(
            color = accent.copy(alpha = if (isActive) 0.45f else 0.25f),
            radius = activeR,
            center = center,
            style = Stroke(width = 1.4.dp.toPx())
        )
        drawCircle(
            color = accent.copy(alpha = 0.22f),
            radius = activeR * 0.62f,
            center = center,
            style = Stroke(width = 1.dp.toPx())
        )
        drawCircle(
            color = if (isActive) palette.signalBlue else palette.textMuted,
            radius = 4.dp.toPx(),
            center = center
        )
    }
}

/**
 * Subtle signal arc used sparingly across secondary hero headers or connection cards.
 */
@Composable
fun ExitSenseConnectionArc(
    leftColor: Color,
    rightColor: Color,
    connected: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = rememberSignalPalette()
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val yMid = h / 2f
        val leftNode = Offset(w * 0.14f, yMid)
        val rightNode = Offset(w * 0.86f, yMid)
        val centerNode = Offset(w * 0.5f, yMid)

        if (connected) {
            val path = Path().apply {
                moveTo(leftNode.x, leftNode.y)
                cubicTo(w * 0.35f, h * 0.18f, w * 0.65f, h * 0.82f, rightNode.x, rightNode.y)
            }
            drawPath(
                path = path,
                brush = Brush.horizontalGradient(listOf(leftColor, rightColor)),
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            )
            drawCircle(color = rightColor.copy(alpha = 0.20f), radius = 8.dp.toPx(), center = centerNode)
            drawCircle(color = rightColor, radius = 4.dp.toPx(), center = centerNode)
        } else {
            val lineAlpha = if (palette.isDark) 0.35f else 0.25f
            drawLine(
                color = palette.textMuted.copy(alpha = lineAlpha),
                start = leftNode,
                end = Offset(w * 0.42f, yMid),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = palette.textMuted.copy(alpha = lineAlpha),
                start = Offset(w * 0.58f, yMid),
                end = rightNode,
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
        drawCircle(color = leftColor, radius = 4.5.dp.toPx(), center = leftNode)
        drawCircle(color = rightColor, radius = 4.5.dp.toPx(), center = rightNode)
    }
}
