package com.rajsv.exitsense.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rajsv.exitsense.data.model.ImportanceLevel
import com.rajsv.exitsense.data.model.ReminderCondition
import com.rajsv.exitsense.data.model.SettingsDataStore
import com.rajsv.exitsense.data.repository.AIRepository
import com.rajsv.exitsense.data.repository.ItemsRepository
import com.rajsv.exitsense.data.repository.LocationsRepository
import com.rajsv.exitsense.service.NotificationChannelInfo
import com.rajsv.exitsense.service.NotificationHelper
import com.rajsv.exitsense.ui.components.AmbientHeaderGlow
import com.rajsv.exitsense.ui.components.ExitSenseTopBar
import com.rajsv.exitsense.ui.components.PremiumButton
import com.rajsv.exitsense.ui.components.SecondaryButton
import com.rajsv.exitsense.ui.components.SignalPalette
import com.rajsv.exitsense.ui.components.rememberSignalPalette
import com.rajsv.exitsense.ui.theme.ExitSenseTypography
import kotlinx.coroutines.launch

private data class DiagnosticFeedback(
    val success: Boolean,
    val heading: String,
    val detail: String
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeveloperToolsScreen(
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = rememberSignalPalette()

    val savedItems by ItemsRepository.getItems(context).collectAsState(initial = emptyList())
    val savedLocations by LocationsRepository.getLocations(context).collectAsState(initial = emptyList())
    val notificationsToggleOn by SettingsDataStore.getNotifications(context).collectAsState(initial = true)

    val activeItems = remember(savedItems) { savedItems.filter { it.isActive } }
    val activePlaces = remember(savedLocations) { savedLocations.filter { it.isActive } }

    var selectedItemId by remember { mutableStateOf<String?>(null) }
    var selectedPlaceId by remember { mutableStateOf<String?>(null) }
    var channelInfos by remember { mutableStateOf<List<NotificationChannelInfo>>(emptyList()) }
    var feedback by remember { mutableStateOf<DiagnosticFeedback?>(null) }
    var isSimulatingExit by remember { mutableStateOf(false) }

    val hasSystemPermission = NotificationHelper.hasNotificationPermission(context)

    LaunchedEffect(Unit) {
        channelInfos = NotificationHelper.inspectNotificationChannels(context)
    }

    LaunchedEffect(activeItems) {
        if (selectedItemId == null || activeItems.none { it.id == selectedItemId }) {
            selectedItemId = activeItems
                .sortedByDescending { itemPriorityRank(it.importance) }
                .firstOrNull()?.id
        }
    }

    LaunchedEffect(activePlaces) {
        if (selectedPlaceId == null || activePlaces.none { it.id == selectedPlaceId }) {
            selectedPlaceId = activePlaces.firstOrNull()?.id
        }
    }

    val selectedItem = remember(activeItems, selectedItemId) {
        activeItems.firstOrNull { it.id == selectedItemId }
    }
    val selectedPlace = remember(activePlaces, selectedPlaceId) {
        activePlaces.firstOrNull { it.id == selectedPlaceId }
    }
    val matchingPlaceItems = remember(activeItems, selectedPlace) {
        if (selectedPlace == null) {
            emptyList()
        } else {
            activeItems.filter { item ->
                (item.condition == ReminderCondition.LEAVING_LOCATION ||
                    item.condition == ReminderCondition.ALWAYS) &&
                    (item.locationId == selectedPlace.id ||
                        item.locationName.equals(selectedPlace.name, ignoreCase = true))
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            ExitSenseTopBar(
                eyebrow = "Debug Build Only",
                title = "Developer tools",
                subtitle = "Notification & exit reminder pipeline testing",
                onBack = onNavigateBack
            )
        },
        containerColor = MaterialTheme.colorScheme.background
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
                    .height(220.dp)
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Live Feedback Banner
                if (feedback != null) {
                    item {
                        DiagnosticFeedbackBanner(
                            feedback = feedback!!,
                            palette = palette
                        )
                    }
                }

                // Readiness Summary
                item {
                    DevToolsCard(palette = palette) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.BugReport,
                                    contentDescription = null,
                                    tint = palette.signalTeal,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Pipeline readiness",
                                    style = ExitSenseTypography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary
                                )
                            }
                            TextButton(onClick = { openAppNotificationSettings(context) }) {
                                Text("OS settings", color = palette.signalBlue)
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        StatusLine(
                            label = "System permission",
                            value = if (hasSystemPermission) "Granted & enabled" else "Missing or blocked",
                            ok = hasSystemPermission,
                            palette = palette
                        )
                        StatusLine(
                            label = "Settings toggle",
                            value = if (notificationsToggleOn) "Enabled" else "Turned off in Settings",
                            ok = notificationsToggleOn,
                            palette = palette
                        )
                        StatusLine(
                            label = "Account data",
                            value = "${activeItems.size} active items · ${activePlaces.size} active places",
                            ok = activeItems.isNotEmpty(),
                            palette = palette
                        )
                    }
                }

                // 1. Test Reminder
                item {
                    DevToolsCard(palette = palette) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.NotificationsActive,
                                contentDescription = null,
                                tint = palette.signalBlue,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Test reminder",
                                style = ExitSenseTypography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (selectedItem != null) {
                                "Dispatches a reminder via NotificationHelper using your saved item without altering history or locations."
                            } else {
                                "No saved active items in this session. Dispatches a non-destructive sample reminder ('Keys') without fabricating a location."
                            },
                            style = ExitSenseTypography.bodySmall,
                            color = palette.textSecondary
                        )

                        if (activeItems.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                activeItems.take(6).forEach { item ->
                                    SelectableDevChip(
                                        label = item.name,
                                        selected = item.id == selectedItemId,
                                        palette = palette,
                                        onClick = { selectedItemId = item.id }
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        PremiumButton(
                            text = "Test Reminder",
                            onClick = {
                                scope.launch {
                                    if (!notificationsToggleOn || !hasSystemPermission) {
                                        NotificationHelper.showReminderNotification(
                                            context = context,
                                            notificationId = 2001,
                                            title = "Test blocked",
                                            message = "Notifications are disabled.",
                                            showToastIfDisabled = true
                                        )
                                        feedback = DiagnosticFeedback(
                                            success = false,
                                            heading = "Reminder not sent",
                                            detail = if (!notificationsToggleOn) {
                                                "In-app notifications toggle is off in Settings."
                                            } else {
                                                "Android notification permission or system notifications are disabled."
                                            }
                                        )
                                        return@launch
                                    }

                                    val itemNames = if (selectedItem != null) listOf(selectedItem.name) else listOf("Keys")
                                    val locationContext = selectedItem?.locationName.orEmpty().trim()
                                    val title = NotificationHelper.buildReminderTitle(locationContext, itemNames)
                                    val body = NotificationHelper.buildReminderMessage(locationContext, itemNames)

                                    NotificationHelper.showReminderNotification(
                                        context = context,
                                        notificationId = 2001,
                                        title = title,
                                        message = body,
                                        items = itemNames,
                                        showToastIfDisabled = true,
                                        speakVoice = false
                                    )
                                    channelInfos = NotificationHelper.inspectNotificationChannels(context)
                                    feedback = DiagnosticFeedback(
                                        success = true,
                                        heading = "Test Reminder sent",
                                        detail = "Title: \"$title\"\nBody: \"$body\"\nChannel: ${NotificationHelper.CHANNEL_ID}"
                                    )
                                }
                            }
                        )
                    }
                }

                // 2. Simulate Exit Reminder
                item {
                    DevToolsCard(palette = palette) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.LocationOn,
                                contentDescription = null,
                                tint = palette.signalTeal,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Simulate exit reminder",
                                style = ExitSenseTypography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Runs AIRepository.processExitReminder (prioritization, personalized notification, TTS voice, and History log) for a real saved place.",
                            style = ExitSenseTypography.bodySmall,
                            color = palette.textSecondary
                        )

                        if (activePlaces.isEmpty()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "No saved active places found. Add a place in Places and link items to test exit simulation without fabricating location data.",
                                style = ExitSenseTypography.bodySmall,
                                color = palette.textMuted
                            )
                        } else {
                            Spacer(modifier = Modifier.height(12.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                activePlaces.take(6).forEach { place ->
                                    SelectableDevChip(
                                        label = place.name,
                                        selected = place.id == selectedPlaceId,
                                        palette = palette,
                                        onClick = { selectedPlaceId = place.id }
                                    )
                                }
                            }
                            if (selectedPlace != null) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = if (matchingPlaceItems.isNotEmpty()) {
                                        "Matched exit items: ${matchingPlaceItems.joinToString(", ") { it.name }}"
                                    } else {
                                        "No active items linked to ${selectedPlace.name} for leaving reminders."
                                    },
                                    style = ExitSenseTypography.bodySmall,
                                    color = palette.textSecondary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        SecondaryButton(
                            text = if (isSimulatingExit) "Running exit pipeline..." else "Simulate Exit Reminder",
                            enabled = !isSimulatingExit && selectedPlace != null && matchingPlaceItems.isNotEmpty(),
                            onClick = {
                                val place = selectedPlace ?: return@SecondaryButton
                                val itemsForPlace = matchingPlaceItems
                                if (itemsForPlace.isEmpty()) return@SecondaryButton

                                scope.launch {
                                    isSimulatingExit = true
                                    try {
                                        val result = AIRepository.processExitReminder(
                                            context = context,
                                            location = place,
                                            items = itemsForPlace
                                        )
                                        val deliveredTitle = NotificationHelper.buildReminderTitle(
                                            locationName = place.name,
                                            items = result.selectedItems.map { it.name }.ifEmpty { itemsForPlace.map { it.name } }
                                        )
                                        val blockedReason = when {
                                            !notificationsToggleOn -> "Note: Notifications toggle is off in Settings, so visual/voice dispatch was skipped."
                                            !hasSystemPermission -> "Note: System notification permission is missing, so notification could not be posted."
                                            else -> null
                                        }
                                        val mode = if (result.isAiGenerated) "AI prioritized" else "Deterministic local rule"
                                        feedback = DiagnosticFeedback(
                                            success = blockedReason == null,
                                            heading = if (blockedReason == null) "Exit pipeline executed" else "Pipeline ran (notification blocked)",
                                            detail = buildString {
                                                append("Place: ${place.name} ($mode, priority ${result.priority.name})\n")
                                                append("Title: \"$deliveredTitle\"\n")
                                                append("Body: \"${result.message}\"")
                                                if (blockedReason != null) {
                                                    append("\n$blockedReason")
                                                }
                                            }
                                        )
                                        channelInfos = NotificationHelper.inspectNotificationChannels(context)
                                    } finally {
                                        isSimulatingExit = false
                                    }
                                }
                            }
                        )
                    }
                }

                // 3. Test Notification Channel
                item {
                    DevToolsCard(palette = palette) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.Tune,
                                    contentDescription = null,
                                    tint = palette.signalBlue,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Test notification channel",
                                    style = ExitSenseTypography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary
                                )
                            }
                            TextButton(onClick = {
                                channelInfos = NotificationHelper.inspectNotificationChannels(context)
                            }) {
                                Text("Refresh", color = palette.signalBlue)
                            }
                        }

                        Text(
                            text = "Android locks channel importance, sound, and vibration after first creation. Use Channel settings if an already-created channel differs from defaults.",
                            style = ExitSenseTypography.bodySmall,
                            color = palette.textSecondary
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        channelInfos.forEachIndexed { index, channel ->
                            if (index > 0) {
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(palette.surfaceSubtle)
                                    .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                                    .padding(12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = channel.actualName,
                                            style = ExitSenseTypography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.textPrimary
                                        )
                                        Text(
                                            text = "ID: ${channel.id}",
                                            style = ExitSenseTypography.labelSmall,
                                            color = palette.textMuted
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Outlined.Settings,
                                        contentDescription = "Channel settings",
                                        tint = palette.signalBlue,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clickable { openChannelNotificationSettings(context, channel.id) }
                                    )
                                }

                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "${channel.importanceLabel} · Sound: ${if (channel.soundEnabled) "On" else "Silent"} · Vibration: ${if (channel.vibrationEnabled) "On" else "Off"}",
                                    style = ExitSenseTypography.bodySmall,
                                    color = if (channel.isBlocked) MaterialTheme.colorScheme.error else palette.textSecondary
                                )

                                Spacer(modifier = Modifier.height(10.dp))
                                SecondaryButton(
                                    text = "Test ${channel.actualName}",
                                    height = 44.dp,
                                    onClick = {
                                        scope.launch {
                                            val result = NotificationHelper.sendTestChannelNotification(context, channel.id)
                                            channelInfos = NotificationHelper.inspectNotificationChannels(context)
                                            feedback = DiagnosticFeedback(
                                                success = result.delivered,
                                                heading = if (result.delivered) "Channel test sent" else "Channel test blocked",
                                                detail = "${result.reason}\nChannel ID: ${result.channelId}"
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DevToolsCard(
    palette: SignalPalette,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(palette.surface)
            .border(1.dp, palette.border, RoundedCornerShape(20.dp))
            .padding(18.dp)
    ) {
        content()
    }
}

@Composable
private fun StatusLine(
    label: String,
    value: String,
    ok: Boolean,
    palette: SignalPalette
) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
    ) {
        Text(
            text = label,
            style = ExitSenseTypography.bodySmall,
            color = palette.textSecondary
        )
        Text(
            text = value,
            style = ExitSenseTypography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = if (ok) palette.signalTeal else palette.textMuted
        )
    }
}

@Composable
private fun SelectableDevChip(
    label: String,
    selected: Boolean,
    palette: SignalPalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) palette.signalBlue.copy(alpha = 0.16f) else palette.surfaceSubtle
            )
            .border(
                width = 1.dp,
                color = if (selected) palette.signalBlue else palette.border,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = ExitSenseTypography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) palette.signalBlue else palette.textPrimary
        )
    }
}

@Composable
private fun DiagnosticFeedbackBanner(
    feedback: DiagnosticFeedback,
    palette: SignalPalette
) {
    val accent = if (feedback.success) palette.signalTeal else Color(0xFFD97706)
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(accent.copy(alpha = if (palette.isDark) 0.14f else 0.08f))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Icon(
            imageVector = if (feedback.success) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
            contentDescription = null,
            tint = accent,
            modifier = Modifier
                .size(20.dp)
                .padding(top = 2.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = feedback.heading,
                style = ExitSenseTypography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = feedback.detail,
                style = ExitSenseTypography.bodySmall,
                color = palette.textSecondary
            )
        }
    }
}

private fun itemPriorityRank(level: ImportanceLevel): Int {
    return when (level) {
        ImportanceLevel.CRITICAL -> 4
        ImportanceLevel.HIGH -> 3
        ImportanceLevel.MEDIUM -> 2
        ImportanceLevel.LOW -> 1
    }
}

private fun openAppNotificationSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = android.net.Uri.fromParts("package", context.packageName, null)
        }
    }
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private fun openChannelNotificationSettings(context: Context, channelId: String) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
        }
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = android.net.Uri.fromParts("package", context.packageName, null)
        }
    }
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}
