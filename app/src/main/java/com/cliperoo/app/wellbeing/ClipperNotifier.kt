package com.cliperoo.app.wellbeing

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import com.cliperoo.app.MainActivity
import com.cliperoo.app.core.ClipperMood
import androidx.core.app.NotificationCompat
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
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
        val options = AlertOptions.effective(appContext)
        if (ClipperWorker.visible || !options.permits(
                BuildConfig.USAGE_MODE == "LIVE", true, LocalTime.now().hour) ||
            NotificationResponses.snoozed(appContext) ||
            appContext.getSystemService(android.os.PowerManager::class.java)?.isInteractive != true ||
            appContext.getSystemService(android.app.KeyguardManager::class.java)?.isDeviceLocked == true) return false
        val allowed = when (message.category) {
            AlertCategory.INTENTION -> options.intentionality
            AlertCategory.WELLBEING -> options.wellbeing
            AlertCategory.COMPANION -> options.companion
        }
        return allowed && post(message, NotificationResponses.PRODUCTION_ID)
    }

    fun test(): Boolean = testDialogue(Dialogue.POSITIVE)

    internal fun testDialogue(topic: Dialogue): Boolean {
        if (!BuildConfig.DEBUG) return false
        val category = when (topic) {
            Dialogue.INTENTION -> AlertCategory.INTENTION
            Dialogue.GENTLE, Dialogue.STRONG, Dialogue.RESTLESS, Dialogue.FRUSTRATED, Dialogue.EXHAUSTED ->
                AlertCategory.WELLBEING
            else -> AlertCategory.COMPANION
        }
        val mood = when (topic) {
            Dialogue.RESTLESS -> ClipperMood.RESTLESS
            Dialogue.FRUSTRATED -> ClipperMood.FRUSTRATED
            Dialogue.EXHAUSTED -> ClipperMood.EXHAUSTED
            else -> ClipperMood.HAPPY
        }
        val message = ClipperNotificationPolicy().message(topic, mood, category)
        return post(message.copy(title = "Test · ${message.title}"), NotificationResponses.TEST_ID)
    }

    fun channelEnabled(): Boolean {
        val manager = appContext.getSystemService(NotificationManager::class.java) ?: return false
        ensureChannel(manager)
        return manager.getNotificationChannel(CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    private fun post(message: ClipperNotificationMessage, id: Int): Boolean {
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return false

        if (!manager.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = appContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }

        if (!channelEnabled()) return false

        val question = message.category == AlertCategory.INTENTION
        val companion = message.category == AlertCategory.COMPANION
        val choices = when {
            question -> listOf(ClipperChoice.SPECIFIC, ClipperChoice.BREAK, ClipperChoice.UNSURE)
            companion -> emptyList()
            else -> listOf(ClipperChoice.BREAK, ClipperChoice.LATER)
        }
        val timeout = if (companion) 30 * 60_000L else 10 * 60_000L
        val token = java.util.UUID.randomUUID().toString()
        val pending = if (choices.isEmpty()) null else PendingClipperAlert(token, System.currentTimeMillis() + timeout,
            message.app, question)
        val title = if (question && message.app != null) {
            val label = runCatching {
                val pm = appContext.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(message.app, 0)).toString().take(40)
            }.getOrNull()
            label?.let { "Back on $it?" } ?: message.title
        } else message.title
        val open = Intent(appContext, MainActivity::class.java).setAction("com.cliperoo.app.HOME")
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val builder = card(title, message.body).setTimeoutAfter(timeout).setContentIntent(
            PendingIntent.getActivity(appContext, id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        )
        if (question && message.app != null) {
            builder.setPublicVersion(card("Clipper", "A note from Clipper").build())
        }
        if (companion && id == NotificationResponses.PRODUCTION_ID) builder.setSilent(true)
        choices.forEach { choice ->
            builder.addAction(0, choice.label, NotificationResponses.action(appContext, id, token, choice))
        }
        return NotificationResponses.post(appContext, id, pending) { manager.notify(id, builder.build()) }
    }

    internal fun reply(manager: NotificationManager, id: Int, body: String) {
        manager.notify(id, card("Clipper", body).setSilent(true).setOnlyAlertOnce(true)
            .setTimeoutAfter(2 * 60_000L).build())
    }

    private fun card(title: String, body: String) = NotificationCompat.Builder(appContext, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_clipper)
        .setContentTitle(title)
        .setContentText(body)
        .setStyle(NotificationCompat.BigTextStyle().bigText(body))
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setAutoCancel(true)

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
    }
}
