package com.rajsv.exitsense.ui.screens.assistant

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rajsv.exitsense.ui.components.rememberPrefersReducedMotion
import com.rajsv.exitsense.ui.components.rememberSignalPalette
import com.rajsv.exitsense.ui.theme.AccentPrimary
import com.rajsv.exitsense.ui.theme.AccentSecondary
import com.rajsv.exitsense.ui.theme.AccentTertiary
import com.rajsv.exitsense.ui.theme.ExitSenseTheme
import com.rajsv.exitsense.ui.theme.ExitSenseTypography
import com.rajsv.exitsense.ui.theme.GradientEnd
import com.rajsv.exitsense.ui.theme.GradientMiddle
import com.rajsv.exitsense.ui.theme.GradientStart
import com.rajsv.exitsense.ui.theme.StatusError
import com.rajsv.exitsense.ui.theme.StatusSuccess
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * State-responsive ExitSense Signal Orb rendered purely via native Compose Canvas
 * (no opaque white square bitmap background).
 *
 * - READY / ERROR: Completely still & restrained
 * - LISTENING: Expanding signal waveform rings
 * - THINKING: Controlled arc rotation
 * - RESPONDING / RECOVERING: Gentle light & amplitude shift
 */
@Composable
fun ExitSenseSignalOrb(
    status: AssistantStatus,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    isOffline: Boolean = false
) {
    val reducedMotion = rememberPrefersReducedMotion()
    val palette = rememberSignalPalette()

    val isActiveAnimation = !reducedMotion && (
        status == AssistantStatus.LISTENING ||
            status == AssistantStatus.THINKING ||
            status == AssistantStatus.RESPONDING ||
            status == AssistantStatus.RECOVERING
        )

    val phase = if (isActiveAnimation) {
        val transition = rememberInfiniteTransition(label = "signal_orb_state")
        val p by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = when (status) {
                        AssistantStatus.LISTENING -> 1400
                        AssistantStatus.THINKING -> 2200
                        AssistantStatus.RESPONDING -> 1600
                        else -> 2400
                    },
                    easing = if (status == AssistantStatus.THINKING) LinearEasing else FastOutSlowInEasing
                ),
                repeatMode = if (status == AssistantStatus.THINKING) RepeatMode.Restart else RepeatMode.Reverse
            ),
            label = "orb_phase"
        )
        p
    } else {
        0f
    }

    val corePrimary = when {
        status == AssistantStatus.ERROR -> StatusError
        isOffline -> palette.textMuted
        status == AssistantStatus.LISTENING -> AccentTertiary
        else -> AccentPrimary
    }
    val coreSecondary = when {
        status == AssistantStatus.ERROR -> StatusError.copy(alpha = 0.7f)
        isOffline -> palette.textSecondary
        else -> AccentTertiary
    }

    Canvas(modifier = modifier.size(size)) {
        val radius = this.size.minDimension / 2f
        val center = Offset(this.size.width / 2f, this.size.height / 2f)

        // Outer status aura — only expands while listening or responding
        val auraScale = when (status) {
            AssistantStatus.LISTENING -> 0.78f + 0.22f * phase
            AssistantStatus.RESPONDING -> 0.76f + 0.14f * phase
            else -> 0.76f
        }
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    corePrimary.copy(alpha = if (isOffline) 0.12f else 0.22f),
                    Color.Transparent
                ),
                center = center,
                radius = radius * auraScale
            ),
            radius = radius * auraScale,
            center = center
        )

        // Waveform ring in listening state
        if (status == AssistantStatus.LISTENING) {
            drawCircle(
                color = AccentTertiary.copy(alpha = 0.55f - 0.35f * phase),
                radius = radius * (0.64f + 0.30f * phase),
                center = center,
                style = Stroke(width = 1.4.dp.toPx())
            )
        }

        // Orbiting signal arc (rotates only during THINKING / RECOVERING)
        val rotAngle = if (status == AssistantStatus.THINKING || status == AssistantStatus.RECOVERING) {
            phase * 360f
        } else {
            -40f
        }
        rotate(degrees = rotAngle, pivot = center) {
            drawArc(
                brush = Brush.sweepGradient(
                    listOf(corePrimary, coreSecondary, Color.Transparent),
                    center = center
                ),
                startAngle = 0f,
                sweepAngle = 230f,
                useCenter = false,
                topLeft = Offset(center.x - radius * 0.68f, center.y - radius * 0.68f),
                size = androidx.compose.ui.geometry.Size(radius * 1.36f, radius * 1.36f),
                style = Stroke(width = (size.toPx() * 0.06f).coerceAtLeast(1.5.dp.toPx()), cap = StrokeCap.Round)
            )
        }

        // Core ExitSense sphere
        val coreR = radius * if (status == AssistantStatus.RESPONDING) (0.42f + 0.06f * phase) else 0.44f
        drawCircle(
            brush = Brush.linearGradient(listOf(corePrimary, coreSecondary)),
            radius = coreR,
            center = center
        )
        drawCircle(
            color = Color.White.copy(alpha = if (isOffline) 0.55f else 0.90f),
            radius = coreR * 0.36f,
            center = center
        )
    }
}

@Composable
fun AssistantHeader(
    status: AssistantStatus,
    onNavigateBack: (() -> Unit)?,
    onClearConversation: () -> Unit,
    modifier: Modifier = Modifier,
    gatewayEnabled: Boolean = true
) {
    val palette = rememberSignalPalette()
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = palette.background,
        border = BorderStroke(0.dp, Color.Transparent)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    if (onNavigateBack != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = palette.surface,
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onNavigateBack)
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
                        Spacer(modifier = Modifier.width(12.dp))
                    }

                    ExitSenseSignalOrb(
                        status = status,
                        size = 38.dp,
                        isOffline = !gatewayEnabled && status == AssistantStatus.ERROR
                    )

                    Spacer(modifier = Modifier.width(10.dp))

                    Column {
                        Text(
                            text = "ExitSense Assistant",
                            style = ExitSenseTypography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
                        )
                        StatusBadge(status = status, gatewayEnabled = gatewayEnabled)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.border)
                ) {
                    IconButton(
                        onClick = onClearConversation,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Clear conversation",
                            tint = palette.textSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.border.copy(alpha = 0.7f))
            )
        }
    }
}

@Composable
fun StatusBadge(
    status: AssistantStatus,
    modifier: Modifier = Modifier,
    gatewayEnabled: Boolean = true
) {
    val palette = rememberSignalPalette()
    val (statusText, statusColor) = when (status) {
        AssistantStatus.READY -> if (gatewayEnabled) "Ready" to StatusSuccess else "On-Device Mode (Offline Gateway)" to palette.textSecondary
        AssistantStatus.LISTENING -> "Listening..." to AccentSecondary
        AssistantStatus.THINKING -> "Thinking..." to AccentPrimary
        AssistantStatus.RESPONDING -> "Responding..." to AccentTertiary
        AssistantStatus.RECOVERING -> "Reconnecting..." to AccentSecondary
        AssistantStatus.ERROR -> "Offline · Attention Needed" to StatusError
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(statusColor)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = statusText,
            style = ExitSenseTypography.labelSmall,
            color = palette.textSecondary
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WelcomeStateView(
    quickActions: List<QuickAction>,
    onQuickActionClick: (QuickAction) -> Unit,
    modifier: Modifier = Modifier,
    status: AssistantStatus = AssistantStatus.READY,
    gatewayEnabled: Boolean = true
) {
    val palette = rememberSignalPalette()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(12.dp))

        ExitSenseSignalOrb(
            status = status,
            size = 84.dp,
            isOffline = !gatewayEnabled && status == AssistantStatus.ERROR
        )

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "ExitSense Assistant",
            style = ExitSenseTypography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = if (gatewayEnabled) {
                "Ask about your essentials, linked places, or manage reminders with text or voice."
            } else {
                "AI gateway is disabled; operating with local on-device reminder commands."
            },
            style = ExitSenseTypography.bodyMedium,
            color = palette.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp)
        )

        Spacer(modifier = Modifier.height(28.dp))

        Text(
            text = "Quick suggestions",
            style = ExitSenseTypography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = palette.textSecondary
        )

        Spacer(modifier = Modifier.height(14.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            quickActions.forEach { action ->
                QuickActionChip(
                    action = action,
                    onClick = { onQuickActionClick(action) },
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}

@Composable
fun QuickActionChip(
    action: QuickAction,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = rememberSignalPalette()
    val interactionSource = remember { MutableInteractionSource() }

    val icon = when (action.iconName) {
        "add" -> Icons.Rounded.Add
        "location" -> Icons.Rounded.Place
        "check" -> Icons.Rounded.CheckCircle
        "inventory" -> Icons.Rounded.Inventory2
        "search" -> Icons.Rounded.Search
        else -> Icons.Rounded.Bolt
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surface)
            .border(1.dp, palette.border, RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.signalBlue,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = action.title,
                style = ExitSenseTypography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = palette.textPrimary
            )
        }
    }
}

@Composable
fun UserMessageBubble(
    message: ChatMessage,
    modifier: Modifier = Modifier
) {
    val palette = rememberSignalPalette()
    val formattedTime = remember(message.timestamp) {
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(message.timestamp))
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 52.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        horizontalAlignment = Alignment.End
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 4.dp, bottomStart = 18.dp, bottomEnd = 18.dp))
                .background(Brush.horizontalGradient(listOf(GradientStart, GradientMiddle)))
                .padding(horizontal = 15.dp, vertical = 11.dp)
        ) {
            Text(
                text = message.text,
                style = ExitSenseTypography.bodyMedium,
                color = Color.White,
                lineHeight = 20.sp
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = formattedTime,
            style = ExitSenseTypography.caption,
            color = palette.textMuted
        )
    }
}

@Composable
fun AssistantMessageBubble(
    message: ChatMessage,
    modifier: Modifier = Modifier
) {
    val palette = rememberSignalPalette()
    val formattedTime = remember(message.timestamp) {
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(message.timestamp))
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 48.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Top
    ) {
        ExitSenseSignalOrb(
            status = AssistantStatus.READY,
            size = 30.dp
        )

        Spacer(modifier = Modifier.width(10.dp))

        Column(horizontalAlignment = Alignment.Start) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp))
                    .background(palette.surface)
                    .border(
                        width = 1.dp,
                        color = palette.border,
                        shape = RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
                    )
                    .padding(horizontal = 15.dp, vertical = 11.dp)
            ) {
                Text(
                    text = message.text,
                    style = ExitSenseTypography.bodyMedium,
                    color = palette.textPrimary,
                    lineHeight = 20.sp
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = formattedTime,
                style = ExitSenseTypography.caption,
                color = palette.textMuted,
                modifier = Modifier.padding(start = 4.dp)
            )
        }
    }
}

@Composable
fun ThinkingBubble(
    modifier: Modifier = Modifier
) {
    val palette = rememberSignalPalette()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 48.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ExitSenseSignalOrb(
            status = AssistantStatus.THINKING,
            size = 32.dp
        )

        Spacer(modifier = Modifier.width(10.dp))

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(palette.surface)
                .border(1.dp, palette.signalBlue.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 9.dp)
        ) {
            Text(
                text = "Thinking...",
                style = ExitSenseTypography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = palette.textSecondary
            )
        }
    }
}

@Composable
fun ListeningBar(
    onStopListening: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberPrefersReducedMotion()
    val pulseAlpha = if (!reducedMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "listening_pulse")
        val a by infiniteTransition.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.85f,
            animationSpec = infiniteRepeatable(
                animation = tween(800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulse_alpha"
        )
        a
    } else {
        0.7f
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(16.dp),
        color = AccentTertiary.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, AccentTertiary.copy(alpha = pulseAlpha))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ExitSenseSignalOrb(status = AssistantStatus.LISTENING, size = 24.dp)
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Listening...",
                    style = ExitSenseTypography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            IconButton(
                onClick = onStopListening,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Stop listening",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun ErrorBanner(
    errorMessage: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(14.dp),
        color = StatusError.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, StatusError.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = StatusError,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = errorMessage,
                    style = ExitSenseTypography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dismiss error",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
fun MessageComposer(
    inputText: String,
    onInputTextChanged: (String) -> Unit,
    onSendMessage: () -> Unit,
    onMicClick: () -> Unit,
    isListening: Boolean,
    isThinking: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = rememberSignalPalette()
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = palette.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(0.dp, Color.Transparent)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.border.copy(alpha = 0.7f))
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(palette.surface)
                        .border(1.dp, palette.border, RoundedCornerShape(20.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    if (inputText.isEmpty()) {
                        Text(
                            text = "Ask ExitSense anything...",
                            style = ExitSenseTypography.bodyMedium,
                            color = palette.textMuted
                        )
                    }

                    BasicTextField(
                        value = inputText,
                        onValueChange = onInputTextChanged,
                        textStyle = ExitSenseTypography.bodyMedium.copy(color = palette.textPrimary),
                        cursorBrush = SolidColor(AccentPrimary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (inputText.isNotBlank() && !isThinking) {
                                    onSendMessage()
                                }
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 20.dp, max = 100.dp)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isListening) AccentTertiary else palette.surface)
                        .border(
                            1.dp,
                            if (isListening) AccentTertiary else palette.border,
                            RoundedCornerShape(14.dp)
                        )
                        .clickable(onClick = onMicClick),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        contentDescription = "Voice input",
                        tint = if (isListening) Color.White else palette.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                val canSend = inputText.isNotBlank() && !isThinking
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (canSend) {
                                Brush.linearGradient(listOf(GradientStart, GradientEnd))
                            } else {
                                SolidColor(palette.surfaceSubtle)
                            }
                        )
                        .border(
                            width = 1.dp,
                            color = if (canSend) Color.Transparent else palette.border,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable(enabled = canSend, onClick = onSendMessage),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send message",
                        tint = if (canSend) Color.White else palette.textMuted,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ActionConfirmationCard(
    action: com.rajsv.exitsense.data.assistant.PendingAction,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = rememberSignalPalette()
    val isDestructive = action.isDestructive
    val borderColor = if (isDestructive) StatusError.copy(alpha = 0.30f) else palette.border

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isDestructive) StatusError.copy(alpha = 0.12f) else AccentPrimary.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isDestructive) Icons.Outlined.DeleteOutline else Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = if (isDestructive) StatusError else AccentPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                val titleText = when (action) {
                    is com.rajsv.exitsense.data.assistant.PendingAction.DeleteItem -> "Delete ${action.item.name}?"
                    is com.rajsv.exitsense.data.assistant.PendingAction.DeleteMultipleItems -> "Delete ${action.items.size} items?"
                    is com.rajsv.exitsense.data.assistant.PendingAction.DeleteLocation -> "Delete place ${action.location.name}?"
                    is com.rajsv.exitsense.data.assistant.PendingAction.AddItem -> "Save ${action.item.name}?"
                    is com.rajsv.exitsense.data.assistant.PendingAction.AddMultipleItems -> "Save ${action.items.size} items?"
                    else -> if (isDestructive) "Confirm deletion?" else "Confirm action?"
                }

                Text(
                    text = titleText,
                    style = ExitSenseTypography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            when (action) {
                is com.rajsv.exitsense.data.assistant.PendingAction.DeleteItem -> {
                    Text(
                        text = "Are you sure you want to permanently delete \"${action.item.name}\" from your checklist?",
                        style = ExitSenseTypography.bodySmall,
                        color = palette.textSecondary
                    )
                }
                is com.rajsv.exitsense.data.assistant.PendingAction.DeleteMultipleItems -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        action.items.take(4).forEach { item ->
                            Text(
                                text = "• ${item.name}",
                                style = ExitSenseTypography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = palette.textPrimary
                            )
                        }
                        if (action.items.size > 4) {
                            Text(
                                text = "• ...and ${action.items.size - 4} more",
                                style = ExitSenseTypography.bodySmall,
                                color = palette.textSecondary
                            )
                        }
                    }
                }
                else -> {
                    Text(
                        text = action.description,
                        style = ExitSenseTypography.bodySmall,
                        color = palette.textSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.surfaceSubtle)
                        .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                        .clickable(
                            onClick = onCancel,
                            role = Role.Button,
                            onClickLabel = "Cancel action"
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Cancel",
                        style = ExitSenseTypography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary
                    )
                }

                val confirmLabel = when {
                    action is com.rajsv.exitsense.data.assistant.PendingAction.DeleteMultipleItems -> "Delete all"
                    isDestructive -> "Delete"
                    else -> "Confirm"
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (isDestructive) SolidColor(StatusError)
                            else Brush.linearGradient(listOf(GradientStart, GradientEnd))
                        )
                        .clickable(
                            onClick = onConfirm,
                            role = Role.Button,
                            onClickLabel = confirmLabel
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = confirmLabel,
                        style = ExitSenseTypography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
    }
}
