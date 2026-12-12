package com.cliperoo.app.wellbeing

import android.Manifest
import com.cliperoo.app.core.ClipperMood
import androidx.core.app.NotificationCompat
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.cliperoo.app.MainActivity
import com.cliperoo.app.R
import com.cliperoo.app.BuildConfig
import java.time.LocalTime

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
        if (ClipperWorker.visible || !AlertOptions.effective(appContext).permits(
                BuildConfig.USAGE_MODE == "LIVE", true, LocalTime.now().hour) ||
            NotificationResponses.snoozed(appContext)) return false
        return post(message.title, message.body, NOTIFICATION_ID)
    }

    fun test(): Boolean = BuildConfig.DEBUG && post(
        "Clipper • test", "Paperclip reporting for duty. This is a test notification.", NOTIFICATION_ID + 1
    )

    internal fun testQuestion(mood: ClipperMood): Boolean {
        if (!BuildConfig.DEBUG) return false
        val message = if (mood == ClipperMood.HAPPY) "How is this moment feeling?"
            else ClipperNotificationPolicy().messageFor(mood, emptySet()).body
        return post("Clipper · ${mood.name.lowercase()} test", message, NOTIFICATION_ID + 1)
    }

    fun channelEnabled(): Boolean {
        val manager = appContext.getSystemService(NotificationManager::class.java) ?: return false
        ensureChannel(manager)
        return manager.getNotificationChannel(CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    private fun post(title: String, body: String, id: Int): Boolean {
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return false

        if (!manager.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = appContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }

        if (!channelEnabled()) return false

        val openIntent = Intent(appContext, MainActivity::class.java).apply {
            action = "com.cliperoo.app.HOME"
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            appContext,
            NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_clipper)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(contentPendingIntent)
            .setAutoCancel(true)
            .setTimeoutAfter(60 * 60_000L)
            .addAction(0, "I’ll take a break", NotificationResponses.action(appContext, id, NotificationResponses.BREAK))
            .addAction(0, "Not now", NotificationResponses.action(appContext, id, NotificationResponses.DISMISS))
            .build()

        return try {
            manager.notify(id, notification)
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
