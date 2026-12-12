package com.cliperoo.app.wellbeing

import android.content.Context
import com.cliperoo.app.core.ClipperMood
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local persistence boundary for behavioral checkpoints and notification cooldown timestamps.
 * Must never upload raw usage metrics or package lists externally.
 */
interface CheckpointStore {
    fun load(): BehavioralCheckpoint
    fun save(checkpoint: BehavioralCheckpoint)
    fun clear()
    fun forEvaluation(): CheckpointStore = this
}

/**
 * In-memory checkpoint store for pure JVM unit tests.
 */
class InMemoryCheckpointStore(
    initial: BehavioralCheckpoint = BehavioralCheckpoint(),
) : CheckpointStore {
    private var current: BehavioralCheckpoint = initial

    @Synchronized
    override fun load(): BehavioralCheckpoint = current

    @Synchronized
    override fun save(checkpoint: BehavioralCheckpoint) {
        current = checkpoint
    }

    @Synchronized
    override fun clear() {
        current = BehavioralCheckpoint()
    }
}

/**
 * Private SharedPreferences JSON store (`cliperoo_wellbeing_v1`) for persisting checkpoints across
 * app kills and device restarts.
 */
class SharedPreferencesCheckpointStore(private val context: Context) : CheckpointStore {
    override fun forEvaluation(): CheckpointStore {
        val prefs = wellbeingPrefs(context, "cliperoo_wellbeing_v1")
        return object : CheckpointStore {
            override fun load() = prefs.getString("checkpoint_json", null)?.let(CheckpointJson::decode)
                ?: BehavioralCheckpoint()

            override fun save(checkpoint: BehavioralCheckpoint) {
                prefs.edit().putString("checkpoint_json", CheckpointJson.encode(checkpoint)).apply()
            }

            override fun clear() {
                prefs.edit().remove("checkpoint_json").apply()
            }
        }
    }

    override fun load() = forEvaluation().load()
    override fun save(checkpoint: BehavioralCheckpoint) = forEvaluation().save(checkpoint)
    override fun clear() = forEvaluation().clear()
}

internal object CheckpointJson {
    fun decode(raw: String): BehavioralCheckpoint {
        return try {
            val o = JSONObject(raw)
            val openingsArray = o.optJSONArray("recentOpenings") ?: JSONArray()
            val openings = buildList(openingsArray.length()) {
                for (i in 0 until openingsArray.length()) {
                    add(openingsArray.getLong(i))
                }
            }
            val lastOpeningObj = o.optJSONObject("lastOpeningByPackage") ?: JSONObject()
            val lastOpeningMap = buildMap {
                val keys = lastOpeningObj.keys()
                while (keys.hasNext()) {
                    val pkg = keys.next()
                    put(pkg, lastOpeningObj.getLong(pkg))
                }
            }
            val trackedAppsArray = o.optJSONArray("trackedApps") ?: JSONArray()
            val trackedApps = buildSet {
                for (i in 0 until trackedAppsArray.length()) {
                    add(trackedAppsArray.getString(i))
                }
            }
            val moodName = o.optString("lastNotifiedMood", "")
            val cooldowns = o.optJSONObject("lastNotifiedByPackage") ?: JSONObject()
            val byPackage = cooldowns.keys().asSequence().associateWith { cooldowns.getLong(it) }
            val parsedMood = ClipperMood.entries.firstOrNull { it.name == moodName }

            val alerts = o.optJSONArray("alerts") ?: JSONArray()
            BehavioralCheckpoint(
                alertDeliveries = (0 until alerts.length()).mapNotNull { index ->
                    runCatching {
                        val item = alerts.getJSONObject(index)
                        AlertDelivery(item.getLong("at"), AlertCategory.valueOf(item.getString("category")),
                            item.optNullableString("app"), item.getString("opportunity"), item.getString("line"),
                            item.optNullableLong("elapsed"), item.optNullableInt("boot"))
                    }.getOrNull()
                }.takeLast(32),
                firstQuestionDelivered = o.optBoolean("firstQuestionDelivered"),
                alertEpisode = o.optLong("alertEpisode"),
                alertBudgetResetAt = o.optLong("alertBudgetResetAt"),
                alertCooldownResetAt = o.optLong("alertCooldownResetAt"),
                manualTestStrain = o.optNullableInt("manualTestStrain")?.coerceIn(0, 100),
                rawStrain = o.optDouble("rawStrain", 0.0).coerceIn(0.0, 100.0),
                lastProcessedAtMs = o.optNullableLong("lastProcessedAtMs"),
                lastElapsedRealtimeMs = o.optNullableLong("lastElapsedRealtimeMs"),
                lastBootCount = o.optNullableInt("lastBootCount"),
                continuousSelectedMinutes = o.optDouble("continuousSelectedMinutes", 0.0).coerceAtLeast(0.0),
                awayStreakMinutes = o.optDouble("awayStreakMinutes", 0.0).coerceAtLeast(0.0),
                activeSessionPackage = o.optNullableString("activeSessionPackage"),
                activeSessionStartMs = o.optNullableLong("activeSessionStartMs"),
                lastSelectedPackage = o.optNullableString("lastSelectedPackage"),
                lastSelectedEndedAtMs = o.optNullableLong("lastSelectedEndedAtMs"),
                recentOpeningTimestampsMs = openings,
                lastOpeningByPackageMs = lastOpeningMap,
                lastTrackedSelectedApps = trackedApps,
                lastNotifiedAtMs = o.optNullableLong("lastNotifiedAtMs"),
                lastNotifiedMood = parsedMood,
                lastNotifiedByPackage = byPackage,
                dailySelectedMs = o.optLong("dailySelectedMs", 0L).coerceAtLeast(0L),
                dailySelectedDateKey = o.optNullableString("dailySelectedDateKey"),
            )
        } catch (_: Exception) {
            BehavioralCheckpoint()
        }
    }

    fun encode(checkpoint: BehavioralCheckpoint): String {
        val lastOpeningObj = JSONObject().apply {
            checkpoint.lastOpeningByPackageMs.forEach { (pkg, ts) -> put(pkg, ts) }
        }
        val o = JSONObject()
            .put("alerts", JSONArray(checkpoint.alertDeliveries.map { item ->
                JSONObject().put("at", item.at).put("category", item.category.name)
                    .put("app", item.app ?: JSONObject.NULL).put("opportunity", item.opportunity).put("line", item.lineId)
                    .put("elapsed", item.elapsed).put("boot", item.boot)
            }))
            .put("firstQuestionDelivered", checkpoint.firstQuestionDelivered)
            .put("alertEpisode", checkpoint.alertEpisode)
            .put("alertBudgetResetAt", checkpoint.alertBudgetResetAt)
            .put("alertCooldownResetAt", checkpoint.alertCooldownResetAt)
            .put("manualTestStrain", checkpoint.manualTestStrain ?: JSONObject.NULL)
            .put("rawStrain", checkpoint.rawStrain.coerceIn(0.0, 100.0))
            .put("lastProcessedAtMs", checkpoint.lastProcessedAtMs ?: JSONObject.NULL)
            .put("lastElapsedRealtimeMs", checkpoint.lastElapsedRealtimeMs ?: JSONObject.NULL)
            .put("lastBootCount", checkpoint.lastBootCount ?: JSONObject.NULL)
            .put("continuousSelectedMinutes", checkpoint.continuousSelectedMinutes.coerceAtLeast(0.0))
            .put("awayStreakMinutes", checkpoint.awayStreakMinutes.coerceAtLeast(0.0))
            .put("activeSessionPackage", checkpoint.activeSessionPackage ?: JSONObject.NULL)
            .put("activeSessionStartMs", checkpoint.activeSessionStartMs ?: JSONObject.NULL)
            .put("lastSelectedPackage", checkpoint.lastSelectedPackage ?: JSONObject.NULL)
            .put("lastSelectedEndedAtMs", checkpoint.lastSelectedEndedAtMs ?: JSONObject.NULL)
            .put("recentOpenings", JSONArray(checkpoint.recentOpeningTimestampsMs))
            .put("lastOpeningByPackage", lastOpeningObj)
            .put("trackedApps", JSONArray(checkpoint.lastTrackedSelectedApps.toList()))
            .put("lastNotifiedAtMs", checkpoint.lastNotifiedAtMs ?: JSONObject.NULL)
            .put("lastNotifiedByPackage", JSONObject(checkpoint.lastNotifiedByPackage))
            .put("lastNotifiedMood", checkpoint.lastNotifiedMood?.name ?: JSONObject.NULL)
            .put("dailySelectedMs", checkpoint.dailySelectedMs.coerceAtLeast(0L))
            .put("dailySelectedDateKey", checkpoint.dailySelectedDateKey ?: JSONObject.NULL)

        return o.toString()
    }

    private fun JSONObject.optNullableLong(key: String): Long? =
        if (has(key) && !isNull(key)) optLong(key) else null

    private fun JSONObject.optNullableInt(key: String): Int? =
        if (has(key) && !isNull(key)) optInt(key) else null

    private fun JSONObject.optNullableString(key: String): String? =
        if (has(key) && !isNull(key)) optString(key).takeIf { it.isNotEmpty() } else null
}
