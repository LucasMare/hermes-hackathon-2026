package com.cliperoo.app.wellbeing

import android.app.AppOpsManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import java.time.LocalTime
import java.util.concurrent.atomic.AtomicReference
import androidx.core.app.NotificationCompat
import com.cliperoo.app.BuildConfig
import com.cliperoo.app.R
import com.cliperoo.app.data.LocalJsonStore
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

/** User-started observation while the screen is active. Periodic WorkManager remains the fallback. */
class HabitMonitorService : Service() {
    private val job = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val overlay by lazy { LivingClipperWindow(this) }
    @Volatile private var stopping = false
    @Volatile private var lastScreenReset = 0L
    private var observingScreen = false
    private var watchingOverlayPermission = false
    private val overlayPermission = AppOpsManager.OnOpChangedListener { _, _ ->
        job.launch(Dispatchers.Main.immediate) { if (!overlay.canShow()) overlay.remove() }
    }
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            lastScreenReset = System.currentTimeMillis()
            overlay.remove()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP || BuildConfig.USAGE_MODE != "LIVE") {
            stopping = true
            overlay.remove()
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
        ContextCompat.registerReceiver(this, screen, IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        observingScreen = true
        watchingOverlayPermission = runCatching {
            getSystemService(AppOpsManager::class.java).startWatchingMode(
                AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, overlayPermission
            )
        }.isSuccess
        job.launch {
            val store = LocalJsonStore(applicationContext)
            val source = AndroidUsageStatsSource(applicationContext)
            val native = AndroidClipperNotifier(applicationContext)
            val power = getSystemService(PowerManager::class.java)
            val foreground = OverlayForeground().apply { reset(System.currentTimeMillis() - 20_000L) }
            var lastSample = -15_000L
            var nextEvaluation = 0L
            var openingCheckAt: Long? = null
            var lastWall = System.currentTimeMillis()
            var lastElapsed = SystemClock.elapsedRealtime()
            var seenScreenReset = lastScreenReset
            var account = wellbeingAccount(applicationContext)
            fun optedIn() = LivingClipperPreference.enabled(applicationContext)
            fun sampleForeground(now: Long, events: UsageQueryResult) {
                foreground.sample(events, now, SystemClock.elapsedRealtime())
                detectedForeground = foreground.packageName
            }
            fun currentTarget(apps: Set<String>) = foreground.packageName?.takeIf {
                overlayPackageAllowed(it, apps, packageName)
            }
            val gateway = AndroidWellbeingGateway(applicationContext, delivery = object : ClipperNotifier {
                override fun notify(message: ClipperNotificationMessage): Boolean {
                    if (stopping || account != wellbeingAccount(applicationContext)) return false
                    val overlayOnly = message.overlayOnly || message.category == AlertCategory.INTENTION
                    if (!optedIn()) return !overlayOnly && native.notify(message)
                    val apps = store.load().selectedApps
                    val expected = message.app
                    if (expected == null) return !overlayOnly && native.notify(message)
                    val now = System.currentTimeMillis()
                    sampleForeground(now, source.queryEvents((now - 20_000).coerceAtLeast(0L), now))
                    if (foreground.packageName != expected) return false
                    val target = currentTarget(apps)
                    if (target == null) return !overlayOnly && native.notify(message)
                    if (!overlay.canShow()) return !overlayOnly && native.notify(message)
                    val delivered = runBlocking {
                        withContext(Dispatchers.Main.immediate) {
                            (!stopping && optedIn() && account == wellbeingAccount(applicationContext) &&
                                overlay.show(message, target)).also {
                                if (it) manualOverlay = false
                            }
                        }
                    }
                    overlayError = overlay.lastError
                    overlayResult = if (delivered) "Shown" else "Rejected"
                    return delivered
                }
            }, passiveOverlay = { optedIn() && overlay.canShow() && currentTarget(store.load().selectedApps) != null },
                overlaySession = { foreground.packageName to foreground.age(SystemClock.elapsedRealtime()) })
            while (isActive) {
                val now = System.currentTimeMillis()
                val elapsed = SystemClock.elapsedRealtime()
                if (gateway.checkUsageAccess() != UsageAccessStatus.GRANTED) {
                    lastError = "Usage Access unavailable"
                    stopSelf()
                    break
                }
                val apps = store.load().selectedApps
                val currentAccount = wellbeingAccount(applicationContext)
                val reset = lastScreenReset
                val changedClock = kotlin.math.abs((now - lastWall) - (elapsed - lastElapsed)) > 2_000L
                val changedAccount = currentAccount != account
                val invalid = changedAccount || reset != seenScreenReset || changedClock
                if (invalid) {
                    account = currentAccount
                    seenScreenReset = reset
                    foreground.reset(if (changedAccount || changedClock) now else reset)
                    lastOpening = null
                    lastSelectedForeground = null
                    lastEvaluation = null
                    openingCheckAt = null
                    nextEvaluation = elapsed
                    overlayTest.set(null)
                    withContext(Dispatchers.Main.immediate) { overlay.remove() }
                }
                lastWall = now
                lastElapsed = elapsed
                val request = if (BuildConfig.DEBUG) overlayTest.get() else null
                val screenAvailable = power.isInteractive &&
                    getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == false
                val interactive = screenAvailable && !ClipperWorker.visible
                val windowActive = overlay.showingAbove != null
                overlayWindowState = overlay.windowState
                overlayWindowError = overlay.lastWindowError
                val previousStart = foreground.startedAt
                val events = if (interactive && (optedIn() || request != null || windowActive ||
                        elapsed - lastSample >= 5_000L)) {
                    source.queryEvents((now - 20_000L).coerceAtLeast(0L), now).also { sampleForeground(now, it) }
                } else null
                if (!screenAvailable) foreground.reset(now)
                if (!interactive || !screenAvailable) detectedForeground = null
                val target = currentTarget(apps).takeIf { interactive }
                sessionDuration = foreground.age(elapsed).takeIf { target != null }
                foregroundSelected = detectedForeground in apps
                if (target != null) lastSelectedForeground = target
                if (target == null) openingCheckAt = null
                else if (foreground.startedAt != previousStart || lastOpening != foreground.startedAt) {
                    lastOpening = foreground.startedAt
                    openingCheckAt = foreground.startedElapsed?.plus(InterventionTiming.active.openingDelay)
                }
                if (!windowActive) manualOverlay = false
                if (windowActive && (!interactive || !overlay.canShow() || currentTarget(apps) != overlay.showingAbove ||
                        overlayRemoval.getAndSet(null) != null ||
                        (!optedIn() && !manualOverlay))) {
                    withContext(Dispatchers.Main.immediate) { overlay.remove() }
                } else if (!windowActive) overlayRemoval.set(null)
                if (request != null && SystemClock.elapsedRealtime() >= request.due &&
                    overlayTest.compareAndSet(request, null)) {
                    overlayError = when {
                        !interactive -> "Cliperoo is visible or the device is locked"
                        target == null -> "Foreground is unknown or outside selected, eligible apps"
                        !overlay.canShow() -> "Display-over-other-apps permission is unavailable"
                        else -> withContext(Dispatchers.Main.immediate) {
                            manualOverlay = !stopping && overlay.show(request.message, target, test = true)
                            overlay.lastError ?: if (!manualOverlay) "An appearance is already active" else null
                        }
                    }
                    overlayResult = if (overlayError == null) "Preview shown" else "Preview rejected"
                }
                if (events != null && request == null && !manualOverlay) {
                    lastError = if (events.queryFailed) "Android usage event query failed" else null
                    val openingDue = openingCheckAt?.let { elapsed >= it } == true
                    if (openingDue) openingCheckAt = null
                    if (apps.isNotEmpty() && (openingDue || elapsed >= nextEvaluation) &&
                        (!BuildConfig.DEBUG || gateway.checkpoint().manualTestStrain == null)) {
                        lastEvaluation = gateway.evaluateFromBackground(apps, account)
                        lastSample = elapsed
                        val retry = lastEvaluation?.intervention == DELIVERY_UNAVAILABLE
                        val policyRetry = lastEvaluation?.interventionRetryAfterMs
                        nextEvaluation = elapsed + when {
                            policyRetry != null -> policyRetry.coerceIn(1L, 5_000L)
                            target == null -> 15_000L
                            retry -> 1_000L
                            else -> 5_000L
                        }
                    }
                }
                val pollInterval = when {
                    overlay.showingAbove != null || overlayTest.get() != null -> 350L
                    optedIn() -> 1_000L
                    else -> 5_000L
                }
                val clock = SystemClock.elapsedRealtime()
                val untilOpening = openingCheckAt?.minus(clock)?.takeIf { it > 0 } ?: pollInterval
                val untilEvaluation = (nextEvaluation - clock).takeIf { interactive && it > 0 } ?: pollInterval
                withTimeoutOrNull(minOf(pollInterval, untilOpening, untilEvaluation)) { wakeMonitor.receive() }
            }
        }
        return START_NOT_STICKY
    }

    @Volatile private var manualOverlay = false

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        overlay.remove()
    }

    override fun onDestroy() {
        stopping = true
        running = false
        if (observingScreen) unregisterReceiver(screen)
        if (watchingOverlayPermission) getSystemService(AppOpsManager::class.java).stopWatchingMode(overlayPermission)
        overlayTest.set(null)
        overlay.remove()
        detectedForeground = null
        foregroundSelected = false
        lastSelectedForeground = null
        sessionDuration = null
        overlayWindowState = "Hidden"
        job.cancel()
        super.onDestroy()
    }

    companion object {
        private const val STOP = "com.cliperoo.app.STOP_HABIT_MONITOR"
        private const val CHANNEL = "cliperoo_habit_monitor"
        @Volatile internal var running = false
        private data class OverlayTest(val message: ClipperNotificationMessage, val due: Long)
        private val overlayTest = AtomicReference<OverlayTest?>()
        private val wakeMonitor = Channel<Unit>(Channel.CONFLATED)
        private val overlayRemoval = AtomicReference<Unit?>()
        @Volatile internal var detectedForeground: String? = null
            private set
        @Volatile internal var overlayWindowState = "Hidden"
            private set
        @Volatile internal var overlayWindowError: String? = null
            private set
        @Volatile internal var overlayError: String? = null
            private set
        internal fun testOverlay(message: ClipperNotificationMessage, delayMs: Long): Boolean {
            if (!BuildConfig.DEBUG || !running) return false
            overlayTest.set(OverlayTest(message, SystemClock.elapsedRealtime() + delayMs.coerceIn(0L, InterventionTiming.PREVIEW_DELAY)))
            wakeMonitor.trySend(Unit)
            return true
        }
        internal fun removeTestOverlay() {
            if (!BuildConfig.DEBUG) return
            overlayRemoval.set(Unit)
            overlayTest.set(null)
            wakeMonitor.trySend(Unit)
        }
        @Volatile internal var lastSelectedForeground: String? = null
            private set
        @Volatile internal var foregroundSelected = false
            private set
        @Volatile internal var sessionDuration: Long? = null
            private set
        @Volatile internal var overlayResult: String? = null
            private set
        @Volatile internal var lastOpening: Long? = null
        @Volatile internal var lastEvaluation: BehavioralSnapshot? = null
        @Volatile internal var lastError: String? = null
    }
}
