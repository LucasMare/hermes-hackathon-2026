package com.cliperoo.app.wellbeing

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Notification actions record a local choice and dismiss the notification without an Activity. */
class ClipperResponseReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val choice = intent.action ?: return
        if (choice != NotificationResponses.BREAK && choice != NotificationResponses.DISMISS) return
        val id = intent.getIntExtra("notification", -1)
        if (id !in 3001..3002) return
        NotificationResponses.record(context, choice, id == 3001)
        context.getSystemService(NotificationManager::class.java)?.cancel(id)
    }
}

internal object NotificationResponses {
    const val BREAK = "com.cliperoo.app.BREAK"
    const val DISMISS = "com.cliperoo.app.DISMISS"
    private const val FILE = "clipper_responses"

    fun action(context: Context, id: Int, choice: String): PendingIntent = PendingIntent.getBroadcast(
        context, id, Intent(context, ClipperResponseReceiver::class.java)
            .setAction(choice).putExtra("notification", id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun record(context: Context, choice: String, live: Boolean) {
        val editor = prefs(context).edit().putString("last",
            (if (choice == BREAK) "Taking a break" else "Not now") + if (live) "" else " (test)")
        if (live) editor.putLong("snoozeUntil", System.currentTimeMillis() + 30 * 60_000L)
        editor.apply()
    }

    fun snoozed(context: Context) = prefs(context).getLong("snoozeUntil", 0) > System.currentTimeMillis()
    fun last(context: Context) = prefs(context).getString("last", null)
    fun clear(context: Context) = prefs(context).edit().clear().apply()
}
