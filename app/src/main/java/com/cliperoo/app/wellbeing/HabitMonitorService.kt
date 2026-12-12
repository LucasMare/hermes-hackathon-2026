package com.cliperoo.app.wellbeing

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.cliperoo.app.BuildConfig
import com.cliperoo.app.R
import com.cliperoo.app.data.LocalJsonStore
import kotlinx.coroutines.*

/** User-started observation while the screen is active. Periodic WorkManager remains the fallback. */
class HabitMonitorService : Service() {
    private val job = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP || BuildConfig.USAGE_MODE != "LIVE") {
            stopSelf()
            return START_NOT_STICKY
        }
        if (running) return START_NOT_STICKY
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Habit observation",
            NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 1, Intent(this, HabitMonitorService::class.java).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        try {
            startForeground(3010, NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_clipper)
                .setContentTitle("Clipper is observing selected apps")
                .setOngoing(true).addAction(0, "Stop monitoring", stop).build())
        } catch (_: RuntimeException) {
            lastError = "Android rejected foreground monitoring"
            stopSelf()
            return START_NOT_STICKY
        }
        running = true
        job.launch {
            val store = LocalJsonStore(applicationContext)
            val gateway = AndroidWellbeingGateway(applicationContext)
            val source = AndroidUsageStatsSource(applicationContext)
            val power = getSystemService(PowerManager::class.java)
            var cursor = System.currentTimeMillis()
            var lastSample = 0L
            while (isActive) {
                val now = System.currentTimeMillis()
                if (gateway.checkUsageAccess() != UsageAccessStatus.GRANTED) {
                    lastError = "Usage Access unavailable"
                    stopSelf()
                    break
                }
                if (power.isInteractive && !ClipperWorker.visible &&
                    (!BuildConfig.DEBUG || gateway.checkpoint().manualTestStrain == null)) {
                    val apps = store.load().selectedApps
                    val events = source.queryEvents((now - 20_000).coerceAtLeast(0L), now)
                    val opening = events.events.filter {
                        it.timestampMs > cursor && it.packageName in apps && it.type == UsageTransitionType.FOREGROUND_RESUMED
                    }.maxByOrNull { it.timestampMs }
                    lastError = if (events.queryFailed) "Android usage event query failed" else null
                    opening?.let { cursor = it.timestampMs; lastOpening = it.timestampMs }
                    if (apps.isNotEmpty() && (opening != null || now - lastSample >= 15_000)) {
                        lastEvaluation = gateway.evaluateFromBackground(apps)
                        lastSample = now
                    }
                }
                delay(5_000)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        job.cancel()
        super.onDestroy()
    }

    companion object {
        private const val STOP = "com.cliperoo.app.STOP_HABIT_MONITOR"
        private const val CHANNEL = "cliperoo_habit_monitor"
        @Volatile internal var running = false
        @Volatile internal var lastOpening: Long? = null
        @Volatile internal var lastEvaluation: BehavioralSnapshot? = null
        @Volatile internal var lastError: String? = null
    }
}
