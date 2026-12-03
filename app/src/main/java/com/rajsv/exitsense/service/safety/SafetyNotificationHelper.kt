package com.rajsv.exitsense.service.safety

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
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.rajsv.exitsense.MainActivity
import com.rajsv.exitsense.R
import com.rajsv.exitsense.data.model.safety.RiskLevel
import com.rajsv.exitsense.data.model.safety.SafetyEvent
import com.rajsv.exitsense.data.model.safety.SafetyTransition

data class SafetyAlertContent(
    val title: String,
    val message: String,
    val priority: Int,
    val isUrgent: Boolean
)

object SafetyNotificationHelper {

    const val SAFETY_CHANNEL_ID = "tourist_safety_alerts"
    const val SAFETY_CHANNEL_NAME = "Tourist Safety Alerts"
    const val SAFETY_CHANNEL_DESC = "Alerts when entering or leaving configured safety zones."
    private val SAFETY_VIBRATION_PATTERN = longArrayOf(0, 260, 160, 260)

    /**
     * Initializes the dedicated tourist safety alert notification channel.
     */
    fun createSafetyNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val defaultSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val soundAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val channel = NotificationChannel(
                SAFETY_CHANNEL_ID,
                SAFETY_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = SAFETY_CHANNEL_DESC
                enableVibration(true)
                vibrationPattern = SAFETY_VIBRATION_PATTERN
                enableLights(true)
                setSound(defaultSoundUri, soundAttributes)
                setShowBadge(true)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    /**
     * Deterministically builds title, message, and priority strictly from the [SafetyEvent] data.
     * Returns null for SAFE zones where urgent notifications should be suppressed.
     */
    fun buildAlertContent(event: SafetyEvent): SafetyAlertContent? {
        if (event.transition == SafetyTransition.EXIT) {
            return SafetyAlertContent(
                title = "Area Update",
                message = "You're leaving ${event.zoneName}.",
                priority = NotificationCompat.PRIORITY_DEFAULT,
                isUrgent = false
            )
        }

        return when (event.riskLevel) {
            RiskLevel.SAFE -> {
                // SAFE zones do not produce urgent notification
                null
            }
            RiskLevel.LOW -> {
                SafetyAlertContent(
                    title = "Safety Info",
                    message = "You entered ${event.zoneName}. Normal tourist advisory applies.",
                    priority = NotificationCompat.PRIORITY_DEFAULT,
                    isUrgent = false
                )
            }
            RiskLevel.MEDIUM -> {
                val detail = if (event.advisoryNotes.isNotBlank()) " ${event.advisoryNotes}" else " Stay aware of your surroundings."
                SafetyAlertContent(
                    title = "Safety Advisory",
                    message = "You entered ${event.zoneName}.$detail",
                    priority = NotificationCompat.PRIORITY_HIGH,
                    isUrgent = true
                )
            }
            RiskLevel.HIGH -> {
                val detail = if (event.advisoryNotes.isNotBlank()) " ${event.advisoryNotes}" else " Exercise increased caution."
                SafetyAlertContent(
                    title = "High-Risk Area",
                    message = "You entered ${event.zoneName}.$detail",
                    priority = NotificationCompat.PRIORITY_HIGH,
                    isUrgent = true
                )
            }
            RiskLevel.CRITICAL -> {
                val detail = if (event.advisoryNotes.isNotBlank()) " ${event.advisoryNotes}" else " Please move toward a safer area if possible."
                SafetyAlertContent(
                    title = "Critical Safety Alert",
                    message = "You entered ${event.zoneName}.$detail",
                    priority = NotificationCompat.PRIORITY_MAX,
                    isUrgent = true
                )
            }
        }
    }

    /**
     * Dispatches a high-priority safety notification if appropriate.
     */
    @SuppressLint("MissingPermission")
    fun showSafetyAlert(context: Context, event: SafetyEvent) {
        val alertContent = buildAlertContent(event) ?: return

        if (!hasNotificationPermission(context)) return

        createSafetyNotificationChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }

        val notificationId = ("safety_" + event.zoneId).hashCode()

        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = NotificationCompat.Builder(context, SAFETY_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_safety)
            .setColor(if (alertContent.isUrgent) 0xFFDC2626.toInt() else 0xFF0EA5E9.toInt())
            .setContentTitle(alertContent.title)
            .setContentText(alertContent.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(alertContent.message))
            .setPriority(alertContent.priority)
            .setCategory(if (alertContent.isUrgent) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        if (alertContent.isUrgent) {
            builder.setVibrate(SAFETY_VIBRATION_PATTERN)
        }

        NotificationManagerCompat.from(context).notify(notificationId, builder.build())
    }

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
}
