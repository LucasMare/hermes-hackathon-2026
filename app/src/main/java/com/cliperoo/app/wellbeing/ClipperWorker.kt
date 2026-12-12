package com.cliperoo.app.wellbeing

import android.content.Context
import androidx.work.*
import com.cliperoo.app.BuildConfig
import com.cliperoo.app.data.LocalJsonStore
import java.time.LocalTime
import java.util.concurrent.TimeUnit

data class AlertOptions(
    val enabled: Boolean,
    val quietNights: Boolean,
    val intentionality: Boolean = true,
    val wellbeing: Boolean = true,
    val companion: Boolean = true,
    val nativeReminders: Boolean = true,
) {
    fun permits(live: Boolean, granted: Boolean, hour: Int) =
        live && enabled && granted && !(quietNights && (hour >= 22 || hour < 8))

    fun save(context: Context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", enabled).putBoolean("quiet", quietNights)
            .putBoolean("intention", intentionality).putBoolean("wellbeing", wellbeing)
            .putBoolean("companion", companion).putBoolean("nativeReminders", nativeReminders).apply()
        schedule(context)
    }

    fun schedule(context: Context) {
        val work = WorkManager.getInstance(context)
        if (!enabled || BuildConfig.USAGE_MODE != "LIVE") {
            work.cancelUniqueWork(WORK)
            return
        }
        work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ClipperWorker>(15, TimeUnit.MINUTES).build())
    }

    companion object {
        fun effective(context: Context): AlertOptions {
            val current = read(context)
            val until = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getLong("debugQuietBypass", 0)
            return if (BuildConfig.DEBUG && until > System.currentTimeMillis()) current.copy(quietNights = false) else current
        }
        fun setQuietBypass(context: Context, enable: Boolean) {
            check(BuildConfig.DEBUG)
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
                .putLong("debugQuietBypass", if (enable) System.currentTimeMillis() + 30 * 60_000 else 0).apply()
        }

        private const val FILE = "clipper_alerts"
        internal const val WORK = "cliperoo.contextual"
        fun read(context: Context): AlertOptions {
            val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            return AlertOptions(prefs.getBoolean("enabled", false), prefs.getBoolean("quiet", true),
                prefs.getBoolean("intention", true), prefs.getBoolean("wellbeing", true),
                prefs.getBoolean("companion", !prefs.contains("enabled")), prefs.getBoolean("nativeReminders", true))
        }
    }
}

class ClipperWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val context = applicationContext
        val monitorHandlingInterventions = HabitMonitorService.running &&
            context.getSystemService(android.os.PowerManager::class.java)?.isInteractive == true &&
            context.getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == false
        if (!AlertOptions.effective(context).permits(BuildConfig.USAGE_MODE == "LIVE",
                AndroidUsageAccessChecker(context).isNotificationPermissionGranted(), LocalTime.now().hour)
            || visible || isStopped || monitorHandlingInterventions) return Result.success()
        val apps = LocalJsonStore(context).load().selectedApps
        if (apps.isNotEmpty()) {
            val evaluated = AndroidWellbeingGateway(context).evaluateFromBackground(apps)
            if (!HabitMonitorService.running) HabitMonitorService.lastEvaluation = evaluated
        }
        return Result.success()
    }

    companion object {
        // Process importance alone also reports a running worker as foreground on some devices.
        @Volatile internal var visible = false
    }
}
