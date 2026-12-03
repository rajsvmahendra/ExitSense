package com.rajsv.exitsense.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.rajsv.exitsense.MainActivity
import com.rajsv.exitsense.R
import com.rajsv.exitsense.data.model.SettingsDataStore
import kotlinx.coroutines.flow.first

data class NotificationChannelInfo(
    val id: String,
    val expectedName: String,
    val actualName: String,
    val importanceLabel: String,
    val isBlocked: Boolean,
    val soundEnabled: Boolean,
    val vibrationEnabled: Boolean
)

data class NotificationDispatchFeedback(
    val delivered: Boolean,
    val title: String,
    val message: String,
    val channelId: String,
    val reason: String
)

object NotificationHelper {

    const val CHANNEL_ID = "exitsense_reminders"
    const val CHANNEL_NAME = "Exit Reminders"
    const val CHANNEL_DESCRIPTION = "Alerts when you leave a saved place so you bring essential items."

    const val WELCOME_CHANNEL_ID = "exitsense_welcome"
    const val WELCOME_CHANNEL_NAME = "Account & Welcome"
    const val WELCOME_CHANNEL_DESCRIPTION = "Sign-in confirmations and general account updates."

    private const val NOTIFICATION_ACCENT_COLOR = 0xFF009688.toInt()
    private val REMINDER_VIBRATION_PATTERN = longArrayOf(0, 220, 140, 220)

    // Create notification channels (call this in MainActivity or Application class)
    fun createNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val defaultSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val soundAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            // Exit reminder channel (high importance so exit alerts appear promptly)
            val reminderChannel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = CHANNEL_DESCRIPTION
                enableVibration(true)
                vibrationPattern = REMINDER_VIBRATION_PATTERN
                enableLights(true)
                setSound(defaultSoundUri, soundAttributes)
                setShowBadge(true)
            }
            notificationManager.createNotificationChannel(reminderChannel)

            // Account & welcome channel (calm low-importance updates without intrusive chime)
            val welcomeChannel = NotificationChannel(
                WELCOME_CHANNEL_ID,
                WELCOME_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = WELCOME_CHANNEL_DESCRIPTION
                enableVibration(false)
                setSound(null, null)
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(welcomeChannel)
        }
    }

    // Show welcome notification
    @SuppressLint("MissingPermission")
    suspend fun showWelcomeNotification(context: Context, userName: String) {
        if (!isNotificationToggleEnabled(context)) return
        if (!hasNotificationPermission(context)) return

        createNotificationChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val cleanName = userName.trim()
        val isGuest = cleanName.isBlank() || cleanName.equals("Guest", ignoreCase = true)
        val title = if (isGuest) {
            "ExitSense guest session ready"
        } else {
            "Welcome, $cleanName"
        }
        val body = if (isGuest) {
            "Add items and places on this device to get reminders before you leave."
        } else {
            "ExitSense is ready. Add items and places to get reminders when you head out."
        }

        val notification = NotificationCompat.Builder(context, WELCOME_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_reminder)
            .setColor(NOTIFICATION_ACCENT_COLOR)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(context).notify(1001, notification)
    }

    /**
     * Builds a short, natural notification title from the actual items and optional place name.
     */
    fun buildReminderTitle(locationName: String, items: List<String>): String {
        val cleanLocation = locationName.trim()
        val cleanItems = items.map { it.trim() }.filter { it.isNotEmpty() }

        return when {
            cleanItems.size == 1 && cleanLocation.isNotEmpty() -> {
                val withLocation = "Leaving $cleanLocation: ${cleanItems[0]}"
                if (withLocation.length <= 44) withLocation else "Remember ${cleanItems[0]}"
            }
            cleanItems.size > 1 && cleanLocation.isNotEmpty() -> {
                "Leaving $cleanLocation: ${cleanItems.size} items"
            }
            cleanItems.size == 1 -> {
                "Remember your ${cleanItems[0]}"
            }
            cleanItems.size > 1 -> {
                "Check ${cleanItems.size} items before leaving"
            }
            cleanLocation.isNotEmpty() -> {
                "Leaving $cleanLocation"
            }
            else -> {
                "ExitSense reminder"
            }
        }
    }

    private fun formatNaturalItemList(items: List<String>): String {
        return when (items.size) {
            0 -> ""
            1 -> items[0]
            2 -> "${items[0]} and ${items[1]}"
            else -> {
                val allButLast = items.dropLast(1).joinToString(", ")
                "$allButLast, and ${items.last()}"
            }
        }
    }

    /**
     * Builds a single source of truth reminder message for both notification and voice.
     * Uses only the actual location name and actual item names provided without fabricating location events.
     */
    fun buildReminderMessage(locationName: String, items: List<String>): String {
        val cleanLocation = locationName.trim()
        val cleanItems = items.map { it.trim() }.filter { it.isNotEmpty() }
        val hasLocation = cleanLocation.isNotEmpty()

        if (cleanItems.isEmpty()) {
            return if (hasLocation) {
                "You're leaving $cleanLocation. Take a moment to check your essentials."
            } else {
                "Take a quick moment to check your essentials before heading out."
            }
        }

        val itemsSpoken = formatNaturalItemList(cleanItems)

        return if (hasLocation) {
            when (cleanItems.size) {
                1 -> "Before you leave $cleanLocation, make sure you have your $itemsSpoken."
                2 -> "Heading out from $cleanLocation? Check for your $itemsSpoken."
                else -> "Before leaving $cleanLocation, make sure you have $itemsSpoken."
            }
        } else {
            when (cleanItems.size) {
                1 -> "Quick check: make sure your $itemsSpoken is with you."
                2 -> "Quick check before heading out: $itemsSpoken."
                else -> "Quick check before you go: $itemsSpoken."
            }
        }
    }

    // Show reminder notification
    @SuppressLint("MissingPermission")
    suspend fun showReminderNotification(
        context: Context,
        notificationId: Int,
        title: String,
        message: String,
        items: List<String> = emptyList(),
        showToastIfDisabled: Boolean = false,
        speakVoice: Boolean = false,
        voiceText: String? = null
    ) {
        if (!isNotificationToggleEnabled(context)) {
            if (showToastIfDisabled) {
                Toast.makeText(context, "Enable notifications in Settings", Toast.LENGTH_SHORT).show()
            }
            return
        }
        if (!hasNotificationPermission(context)) {
            if (showToastIfDisabled) {
                Toast.makeText(context, "Grant notification permission in system settings", Toast.LENGTH_SHORT).show()
            }
            return
        }

        createNotificationChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val cleanItems = items.map { it.trim() }.filter { it.isNotEmpty() }

        val notificationBuilder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_reminder)
            .setColor(NOTIFICATION_ACCENT_COLOR)
            .setContentTitle(title)
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setVibrate(REMINDER_VIBRATION_PATTERN)

        // Use InboxStyle for multiple items; keep single-item reminders crisp with BigTextStyle
        if (cleanItems.size > 1) {
            val inboxStyle = NotificationCompat.InboxStyle()
                .setBigContentTitle(title)
                .setSummaryText(message)

            cleanItems.forEach { item ->
                inboxStyle.addLine(item)
            }

            notificationBuilder.setStyle(inboxStyle)
        } else {
            notificationBuilder.setStyle(NotificationCompat.BigTextStyle().bigText(message))
        }

        NotificationManagerCompat.from(context).notify(notificationId, notificationBuilder.build())

        // Safe voice output enhancement
        if (speakVoice) {
            try {
                VoiceHelper.speak(context, voiceText ?: message)
            } catch (e: Exception) {
                // Fallback gracefully so notifications/history are never impacted
            }
        }
    }

    // Show location-based reminder
    suspend fun showLocationReminderNotification(
        context: Context,
        locationName: String,
        items: List<String>
    ) {
        val title = buildReminderTitle(locationName, items)
        val reminderMessage = buildReminderMessage(locationName, items)

        showReminderNotification(
            context = context,
            notificationId = if (locationName.isNotBlank()) locationName.hashCode() else 1003,
            title = title,
            message = reminderMessage,
            items = items,
            speakVoice = true,
            voiceText = reminderMessage
        )
    }

    /**
     * Dispatches a channel diagnostic notification to verify delivery on an existing channel ID
     * (reminders, welcome, or safety alerts) and returns detailed status feedback.
     */
    @SuppressLint("MissingPermission")
    suspend fun sendTestChannelNotification(
        context: Context,
        channelId: String
    ): NotificationDispatchFeedback {
        createNotificationChannels(context)
        com.rajsv.exitsense.service.safety.SafetyNotificationHelper.createSafetyNotificationChannel(context)

        val toggleEnabled = isNotificationToggleEnabled(context)
        if (!toggleEnabled && channelId != com.rajsv.exitsense.service.safety.SafetyNotificationHelper.SAFETY_CHANNEL_ID) {
            return NotificationDispatchFeedback(
                delivered = false,
                title = "Notifications disabled",
                message = "In-app notifications toggle is turned off in Settings.",
                channelId = channelId,
                reason = "Blocked by in-app notification toggle."
            )
        }

        if (!hasNotificationPermission(context)) {
            return NotificationDispatchFeedback(
                delivered = false,
                title = "Permission required",
                message = "Notification permission or system notification access is disabled.",
                channelId = channelId,
                reason = "POST_NOTIFICATIONS permission or app notifications disabled at OS level."
            )
        }

        val (title, body, iconRes, priority) = when (channelId) {
            WELCOME_CHANNEL_ID -> ChannelTestSpec(
                title = "Account & Welcome check",
                body = "Verification alert for the quiet account updates channel.",
                iconRes = R.drawable.ic_notification_reminder,
                priority = NotificationCompat.PRIORITY_LOW
            )
            com.rajsv.exitsense.service.safety.SafetyNotificationHelper.SAFETY_CHANNEL_ID -> ChannelTestSpec(
                title = "Tourist Safety check",
                body = "Verification alert for high-priority tourist safety zone notifications.",
                iconRes = R.drawable.ic_notification_safety,
                priority = NotificationCompat.PRIORITY_HIGH
            )
            else -> ChannelTestSpec(
                title = "Exit Reminders check",
                body = "Verification alert for high-priority exit reminder notifications.",
                iconRes = R.drawable.ic_notification_reminder,
                priority = NotificationCompat.PRIORITY_HIGH
            )
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val notificationId = ("channel_test_$channelId").hashCode()
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(iconRes)
            .setColor(NOTIFICATION_ACCENT_COLOR)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(priority)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(context).notify(notificationId, notification)

        val channelInfo = inspectNotificationChannels(context).firstOrNull { it.id == channelId }
        val statusNote = if (channelInfo?.isBlocked == true) {
            "Dispatched to OS, but this channel is currently muted/blocked in Android settings."
        } else {
            "Dispatched on ${channelInfo?.actualName ?: channelId} (${channelInfo?.importanceLabel ?: "Active"})."
        }

        return NotificationDispatchFeedback(
            delivered = channelInfo?.isBlocked != true,
            title = title,
            message = body,
            channelId = channelId,
            reason = statusNote
        )
    }

    fun inspectNotificationChannels(context: Context): List<NotificationChannelInfo> {
        createNotificationChannels(context)
        com.rajsv.exitsense.service.safety.SafetyNotificationHelper.createSafetyNotificationChannel(context)

        val expected = listOf(
            CHANNEL_ID to CHANNEL_NAME,
            WELCOME_CHANNEL_ID to WELCOME_CHANNEL_NAME,
            com.rajsv.exitsense.service.safety.SafetyNotificationHelper.SAFETY_CHANNEL_ID to
                com.rajsv.exitsense.service.safety.SafetyNotificationHelper.SAFETY_CHANNEL_NAME
        )

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return expected.map { (id, name) ->
                NotificationChannelInfo(
                    id = id,
                    expectedName = name,
                    actualName = name,
                    importanceLabel = "Pre-Oreo (no OS channels)",
                    isBlocked = !NotificationManagerCompat.from(context).areNotificationsEnabled(),
                    soundEnabled = true,
                    vibrationEnabled = true
                )
            }
        }

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return expected.map { (id, expectedName) ->
            val channel = manager.getNotificationChannel(id)
            if (channel == null) {
                NotificationChannelInfo(
                    id = id,
                    expectedName = expectedName,
                    actualName = expectedName,
                    importanceLabel = "Not created",
                    isBlocked = true,
                    soundEnabled = false,
                    vibrationEnabled = false
                )
            } else {
                NotificationChannelInfo(
                    id = id,
                    expectedName = expectedName,
                    actualName = channel.name?.toString().orEmpty().ifBlank { expectedName },
                    importanceLabel = importanceLabel(channel.importance),
                    isBlocked = channel.importance == NotificationManager.IMPORTANCE_NONE,
                    soundEnabled = channel.sound != null,
                    vibrationEnabled = channel.shouldVibrate()
                )
            }
        }
    }

    private fun importanceLabel(importance: Int): String {
        return when (importance) {
            NotificationManager.IMPORTANCE_NONE -> "Blocked"
            NotificationManager.IMPORTANCE_MIN -> "Min (silent, collapsed)"
            NotificationManager.IMPORTANCE_LOW -> "Low (no sound/heads-up)"
            NotificationManager.IMPORTANCE_DEFAULT -> "Default (sound, no heads-up)"
            NotificationManager.IMPORTANCE_HIGH -> "High (sound + heads-up)"
            else -> "Importance $importance"
        }
    }

    private data class ChannelTestSpec(
        val title: String,
        val body: String,
        val iconRes: Int,
        val priority: Int
    )

    suspend fun isNotificationToggleEnabled(context: Context): Boolean {
        return SettingsDataStore.getNotifications(context).first()
    }

    // Check notification permission
    fun hasNotificationPermission(context: Context): Boolean {
        val hasRuntimePermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return hasRuntimePermission && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    // Cancel specific notification
    fun cancelNotification(context: Context, notificationId: Int) {
        NotificationManagerCompat.from(context).cancel(notificationId)
    }

    // Cancel all notifications
    fun cancelAllNotifications(context: Context) {
        NotificationManagerCompat.from(context).cancelAll()
    }
}