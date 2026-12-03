package com.rajsv.exitsense.ui.theme

import android.app.Activity
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

// Custom colors that aren't part of Material 3's default colorScheme
data class CustomColors(
    val glassBackground: Color,
    val glassBorder: Color,
    val cardBackgroundElevated: Color,
    val cardBorder: Color,
    val textMuted: Color,
    val overlay: Color,
    val statusWarning: Color,
    val statusSuccess: Color,
    val onGradient: Color,
    val shadow: Color
)

val LocalCustomColors = staticCompositionLocalOf {
    CustomColors(
        glassBackground = Color.Unspecified,
        glassBorder = Color.Unspecified,
        cardBackgroundElevated = Color.Unspecified,
        cardBorder = Color.Unspecified,
        textMuted = Color.Unspecified,
        overlay = Color.Unspecified,
        statusWarning = Color.Unspecified,
        statusSuccess = Color.Unspecified,
        onGradient = Color.Unspecified,
        shadow = Color.Unspecified
    )
}

private val DarkCustomColors = CustomColors(
    glassBackground = GlassBackgroundDark,
    glassBorder = GlassBorderDark,
    cardBackgroundElevated = CardBackgroundElevated,
    cardBorder = CardBorder,
    textMuted = TextMuted,
    overlay = OverlayDark,
    statusWarning = StatusWarning,
    statusSuccess = StatusSuccess,
    onGradient = Color.White,
    shadow = Color.Black.copy(alpha = 0.35f)
)

private val LightCustomColors = CustomColors(
    glassBackground = GlassBackgroundLight,
    glassBorder = GlassBorderLight,
    cardBackgroundElevated = LightThemeColors.CardBackgroundElevated,
    cardBorder = LightThemeColors.CardBorder,
    textMuted = LightThemeColors.TextMuted,
    overlay = OverlayLight,
    statusWarning = Color(0xFFD97706),
    statusSuccess = Color(0xFF15803D),
    onGradient = Color.White,
    shadow = Color(0xFF0F172A).copy(alpha = 0.08f)
)

private val ExitSenseDarkColorScheme = darkColorScheme(
    primary = AccentPrimary,
    onPrimary = TextPrimary,
    primaryContainer = CardBackground,
    onPrimaryContainer = TextPrimary,
    secondary = AccentSecondary,
    onSecondary = TextPrimary,
    secondaryContainer = CardBackgroundElevated,
    onSecondaryContainer = TextPrimary,
    tertiary = AccentTertiary,
    onTertiary = TextPrimary,
    background = BackgroundPrimary,
    onBackground = TextPrimary,
    surface = BackgroundSecondary,
    onSurface = TextPrimary,
    surfaceVariant = BackgroundTertiary,
    onSurfaceVariant = TextSecondary,
    outline = DividerDark,
    error = StatusError,
    onError = TextPrimary
)

private val ExitSenseLightColorScheme = lightColorScheme(
    primary = AccentPrimary,
    onPrimary = Color.White,
    primaryContainer = LightThemeColors.CardBackground,
    onPrimaryContainer = LightThemeColors.TextPrimary,
    secondary = AccentSecondary,
    onSecondary = Color.White,
    secondaryContainer = LightThemeColors.BackgroundTertiary,
    onSecondaryContainer = LightThemeColors.TextPrimary,
    tertiary = AccentTertiary,
    onTertiary = Color.White,
    background = LightThemeColors.BackgroundPrimary,
    onBackground = LightThemeColors.TextPrimary,
    surface = LightThemeColors.BackgroundSecondary,
    onSurface = LightThemeColors.TextPrimary,
    surfaceVariant = LightThemeColors.BackgroundTertiary,
    onSurfaceVariant = LightThemeColors.TextSecondary,
    outline = DividerLight,
    error = Color(0xFFB3261E),
    onError = Color.White
)

object ExitSenseTheme {
    val customColors: CustomColors
        @Composable
        @ReadOnlyComposable
        get() = LocalCustomColors.current
}

@Composable
fun ExitSenseTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val prefersReducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }

    val targetScheme = if (darkTheme) ExitSenseDarkColorScheme else ExitSenseLightColorScheme
    val targetCustom = if (darkTheme) DarkCustomColors else LightCustomColors
    val colorScheme = animateExitSenseColorScheme(targetScheme, prefersReducedMotion)
    val customColors = animateExitSenseCustomColors(targetCustom, prefersReducedMotion)
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val statusBarColor = colorScheme.background
            window.statusBarColor = statusBarColor.toArgb()
            window.navigationBarColor = statusBarColor.toArgb()

            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalCustomColors provides customColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}

@Composable
private fun animateExitSenseColorScheme(
    target: ColorScheme,
    reducedMotion: Boolean
): ColorScheme {
    if (reducedMotion) return target
    val spec = tween<Color>(durationMillis = 360)
    val background by animateColorAsState(target.background, spec, label = "theme_bg")
    val onBackground by animateColorAsState(target.onBackground, spec, label = "theme_on_bg")
    val surface by animateColorAsState(target.surface, spec, label = "theme_surface")
    val onSurface by animateColorAsState(target.onSurface, spec, label = "theme_on_surface")
    val primaryContainer by animateColorAsState(target.primaryContainer, spec, label = "theme_card")
    val secondaryContainer by animateColorAsState(target.secondaryContainer, spec, label = "theme_card_elev")
    val surfaceVariant by animateColorAsState(target.surfaceVariant, spec, label = "theme_surf_var")
    val onSurfaceVariant by animateColorAsState(target.onSurfaceVariant, spec, label = "theme_on_surf_var")
    val outline by animateColorAsState(target.outline, spec, label = "theme_outline")

    return target.copy(
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        primaryContainer = primaryContainer,
        secondaryContainer = secondaryContainer,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        outline = outline
    )
}

@Composable
private fun animateExitSenseCustomColors(
    target: CustomColors,
    reducedMotion: Boolean
): CustomColors {
    if (reducedMotion) return target
    val spec = tween<Color>(durationMillis = 360)
    val glassBg by animateColorAsState(target.glassBackground, spec, label = "theme_glass_bg")
    val glassBorder by animateColorAsState(target.glassBorder, spec, label = "theme_glass_border")
    val cardElevated by animateColorAsState(target.cardBackgroundElevated, spec, label = "theme_elev")
    val cardBorder by animateColorAsState(target.cardBorder, spec, label = "theme_card_border")
    val textMuted by animateColorAsState(target.textMuted, spec, label = "theme_muted")

    return target.copy(
        glassBackground = glassBg,
        glassBorder = glassBorder,
        cardBackgroundElevated = cardElevated,
        cardBorder = cardBorder,
        textMuted = textMuted
    )
}
