package com.cliperoo.app.wellbeing

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.cliperoo.app.MainActivity
import com.cliperoo.app.R
import com.cliperoo.app.core.ClipperMood

/**
 * Abstraction for dispatching contextual Clipper notifications where permitted.
 */
interface ClipperNotifier {
    fun notify(message: ClipperNotificationMessage): Boolean
}

/**
 * No-op notifier for contexts or configurations where notifications are disabled.
 */
object NoOpClipperNotifier : ClipperNotifier {
    override fun notify(message: ClipperNotificationMessage): Boolean = false
}

/**
 * Standard Android SDK notification dispatcher (API 28+). Safely checks `POST_NOTIFICATIONS` on
 * API 33+ and `areNotificationsEnabled()`, never throwing on missing permission.
 */
class AndroidClipperNotifier(
    context: Context,
) : ClipperNotifier {

    private val appContext = context.applicationContext

    override fun notify(message: ClipperNotificationMessage): Boolean {
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return false

        if (!manager.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = appContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }

        ensureChannel(manager)

        val openIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            appContext,
            NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val smallIconRes = when (message.mood) {
            ClipperMood.HAPPY -> R.drawable.clipper_happy
            ClipperMood.RESTLESS -> R.drawable.clipper_restless
            ClipperMood.FRUSTRATED -> R.drawable.clipper_frustrated
            ClipperMood.EXHAUSTED -> R.drawable.clipper_exhausted
        }

        val notification = Notification.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(smallIconRes)
            .setContentTitle(message.title)
            .setContentText(message.body)
            .setStyle(Notification.BigTextStyle().bigText(message.body))
            .setContentIntent(contentPendingIntent)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()

        return try {
            manager.notify(NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun ensureChannel(manager: NotificationManager) {
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Gentle, rate-limited Clipper mood updates based on your selected apps."
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "cliperoo_clipper_context"
        private const val CHANNEL_NAME = "Clipper Wellbeing Updates"
        private const val NOTIFICATION_ID = 3001
    }
}
