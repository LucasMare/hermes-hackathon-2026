package com.cliperoo.app.wellbeing

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONObject

internal enum class ClipperChoice(val label: String, val reply: String, val pauseMinutes: Int) {
    SPECIFIC("Something specific", "Fair enough. I'll leave you to it.", InterventionTiming.SPECIFIC_PAUSE_MINUTES),
    BREAK("Taking a break", "Enjoy it. Just make sure it's a break you actually want.", InterventionTiming.GENERAL_PAUSE_MINUTES),
    UNSURE("No idea", "Maybe this is a good moment to put the phone down.", InterventionTiming.GENERAL_PAUSE_MINUTES),
    LATER("Not now", "Fair enough. I'll give you some room.", InterventionTiming.GENERAL_PAUSE_MINUTES),
}

class ClipperResponseReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val choice = ClipperChoice.entries.firstOrNull { it.name == intent.action } ?: return
        val id = intent.getIntExtra("notification", -1)
        val token = intent.data?.lastPathSegment ?: return
        NotificationResponses.respond(context, id, token, choice)
    }
}

internal data class PendingClipperAlert(val token: String, val expiresAt: Long, val app: String?, val question: Boolean) {
    fun accepts(choice: ClipperChoice, suppliedToken: String, now: Long) =
        token == suppliedToken && now < expiresAt && if (question) choice != ClipperChoice.LATER
        else choice == ClipperChoice.BREAK || choice == ClipperChoice.LATER
}

internal object NotificationResponses {
    const val PRODUCTION_ID = 3001
    const val TEST_ID = 3002
    private const val FILE = "clipper_responses"
    private val lock = Any()

    fun action(context: Context, id: Int, token: String, choice: ClipperChoice): PendingIntent = PendingIntent.getBroadcast(
        context, id, Intent(context, ClipperResponseReceiver::class.java)
            .setAction(choice.name).setData(Uri.parse("cliperoo-alert://reply/$token")).putExtra("notification", id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT
    )

    private fun prefs(context: Context) = wellbeingPrefs(context, FILE)

    fun post(context: Context, id: Int, pending: PendingClipperAlert?, post: () -> Unit): Boolean = synchronized(lock) {
        val store = prefs(context)
        val key = "active:$id"
        val editor = store.edit()
        if (pending == null) editor.remove(key)
        else editor.putString(key, JSONObject().put("token", pending.token).put("expiry", pending.expiresAt)
            .put("app", pending.app).put("question", pending.question).toString())
        editor.apply()
        try {
            post()
            true
        } catch (_: RuntimeException) {
            store.edit().remove(key).apply()
            false
        }
    }

    fun respond(context: Context, id: Int, token: String, choice: ClipperChoice) = synchronized(lock) {
        if (id != PRODUCTION_ID && id != TEST_ID) return@synchronized
        val store = prefs(context)
        val key = "active:$id"
        val pending = runCatching {
            val item = JSONObject(store.getString(key, null) ?: return@synchronized)
            PendingClipperAlert(item.getString("token"), item.getLong("expiry"),
                item.optString("app").ifBlank { null }, item.getBoolean("question"))
        }.getOrNull() ?: return@synchronized
        val now = System.currentTimeMillis()
        if (!pending.accepts(choice, token, now)) return@synchronized
        val live = id == PRODUCTION_ID
        if (!saveResponse(context, store.edit().remove(key), pending.app, choice, live, now)) return@synchronized
        val manager = context.getSystemService(NotificationManager::class.java) ?: return@synchronized
        runCatching { AndroidClipperNotifier(context).reply(manager, id, choice.reply) }
        Unit
    }

    /** The owning window consumes its active question before invoking this persistence path. */
    fun answerOverlay(context: Context, app: String, choice: ClipperChoice, live: Boolean): String? = synchronized(lock) {
        if (choice == ClipperChoice.LATER ||
            !saveResponse(context, prefs(context).edit(), app, choice, live, System.currentTimeMillis())
        ) return@synchronized null
        when (choice) {
            ClipperChoice.SPECIFIC -> choice.reply
            ClipperChoice.BREAK -> "Enjoy it. See you later."
            ClipperChoice.UNSURE -> "Maybe this is a good moment for a little break."
            ClipperChoice.LATER -> null
        }
    }

    private fun saveResponse(
        context: Context, editor: android.content.SharedPreferences.Editor,
        app: String?, choice: ClipperChoice, live: Boolean, now: Long
    ): Boolean {
        editor.putString("last", choice.label + if (live) "" else " (test)")
        val until = now + choice.pauseMinutes * MINUTE_MS
        if (live && choice == ClipperChoice.SPECIFIC && app != null) {
            val current = questions(context, now).toMutableMap()
            current[app] = until
            editor.putString("questionPauses", JSONObject(current).toString())
        } else if (live) editor.putLong("snoozeUntil", until)
        return editor.commit()
    }

    private fun questions(context: Context, now: Long): Map<String, Long> = runCatching {
        val data = JSONObject(prefs(context).getString("questionPauses", "{}") ?: "{}")
        data.keys().asSequence().associateWith { data.optLong(it) }.filterValues { it in (now + 1)..(now + InterventionTiming.SPECIFIC_PAUSE_MINUTES * MINUTE_MS) }
    }.getOrDefault(emptyMap())

    fun enrich(context: Context, evidence: AlertContext): AlertContext = synchronized(lock) {
        evidence.copy(cooldownUntil = snoozeUntil(context, evidence.now),
            appQuestionUntil = questions(context, evidence.now),
            clipAt = prefs(context).getLong("recentClip", 0).takeIf { it > 0 })
    }

    fun noteRealClip(context: Context, at: Long) = synchronized(lock) {
        val store = prefs(context)
        if (at > store.getLong("recentClip", 0)) store.edit().putLong("recentClip", at).apply()
    }

    private fun snoozeUntil(context: Context, now: Long) = prefs(context).getLong("snoozeUntil", 0)
        .takeIf { it in (now + 1)..(now + InterventionTiming.GENERAL_PAUSE_MINUTES * MINUTE_MS) } ?: 0L
    fun snoozed(context: Context) = snoozeUntil(context, System.currentTimeMillis()) > 0
    fun last(context: Context) = prefs(context).getString("last", null)
    fun resetCooldowns(context: Context) = synchronized(lock) {
        prefs(context).edit().remove("questionPauses").remove("snoozeUntil").apply()
    }
    fun clear(context: Context) = synchronized(lock) { prefs(context).edit().clear().apply() }
}
