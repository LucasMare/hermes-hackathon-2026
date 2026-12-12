package com.cliperoo.app.wellbeing

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.cliperoo.app.core.ClipperMood
import com.cliperoo.app.core.Mode
import com.cliperoo.app.core.WellbeingState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Clock and boot metadata provider so wall-clock skew and device restarts are detectable
 * in production and deterministic in unit tests.
 */
interface SystemClockProvider {
    fun currentTimeMillis(): Long
    fun elapsedRealtimeMillis(): Long?
    fun bootCount(): Int?
    fun zoneId(): ZoneId
}

class AndroidSystemClockProvider(
    context: Context,
) : SystemClockProvider {
    private val appContext = context.applicationContext

    override fun currentTimeMillis(): Long = System.currentTimeMillis()

    override fun elapsedRealtimeMillis(): Long = SystemClock.elapsedRealtime()

    override fun bootCount(): Int? = try {
        Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT, -1)
            .takeIf { it >= 0 }
    } catch (_: Exception) {
        null
    }

    override fun zoneId(): ZoneId = ZoneId.systemDefault()
}

/**
 * Coordinates permission checking, local checkpoint persistence, deterministic strain
 * evaluation, and optional rate-limited notifications without Android UI dependencies.
 */
class WellbeingCoordinator internal constructor(
    private val usageAccessChecker: UsageAccessChecker,
    private val eventSource: UsageEventSource,
    private val checkpointStore: CheckpointStore,
    private val clockProvider: SystemClockProvider,
    private val engine: DigitalStrainEngine = DigitalStrainEngine(),
    private val notificationPolicy: ClipperNotificationPolicy = ClipperNotificationPolicy(),
    private val notifier: ClipperNotifier = NoOpClipperNotifier,
    private val allowManualTest: Boolean = false,
    private val notificationOptions: () -> AlertOptions = { AlertOptions(true, false) },
    private val alertContext: (AlertContext) -> AlertContext = { it },
    private val interactive: () -> Boolean = { true },
    private val ownPackage: String? = null,
) {
    private companion object { val stateLock = Any() }
    private val mutableSnapshot = MutableStateFlow(
        BehavioralSnapshot(
            wellbeing = WellbeingState(strain = 0, available = false),
            availability = MonitoringAvailability.PERMISSION_MISSING,
            mode = Mode.LIVE,
        ),
    )

    val latestSnapshot: StateFlow<BehavioralSnapshot> = mutableSnapshot.asStateFlow()

    /**
     * Thread-safe evaluation of usage history up to now. Must be invoked off the Android main thread.
     */
    fun evaluateBlocking(
        selectedApps: Set<String>,
        previous: WellbeingState,
        isAppInForeground: Boolean = true,
        notifyIfEligible: Boolean = false,
        previewAlerts: Boolean = false,
    ): BehavioralSnapshot = synchronized(stateLock) {
        val checkpointStore = checkpointStore.forEvaluation()
        val nowMs = clockProvider.currentTimeMillis()
        val elapsed = clockProvider.elapsedRealtimeMillis()
        val boot = clockProvider.bootCount()
        val stored = checkpointStore.load().validAlertHistory(nowMs, elapsed, boot)


        if (allowManualTest && stored.manualTestStrain != null) {
            return BehavioralSnapshot(WellbeingState(stored.manualTestStrain), MonitoringAvailability.MANUAL_TEST,
                explanation = "Local manual test. Automatic evaluation is paused.", evaluatedAtMs = nowMs)
                .also { mutableSnapshot.value = it }
        }

        when (usageAccessChecker.checkUsageAccess()) {
            UsageAccessStatus.DENIED -> {
                if (stored.lastTrackedSelectedApps != selectedApps) {
                    checkpointStore.save(stored.copy(lastTrackedSelectedApps = selectedApps))
                }
                val unavailable = BehavioralSnapshot(
                    wellbeing = previous.copy(available = false),
                    availability = MonitoringAvailability.PERMISSION_MISSING,
                    todaySelectedMinutes = currentDayMinutes(stored, nowMs),
                    recentOpeningsCount = stored.recentOpeningTimestampsMs.size,
                    explanation = "Usage Access permission is not granted. Enable it in Settings to observe selected apps.",
                    evaluatedAtMs = nowMs,
                    mode = Mode.LIVE,
                )
                mutableSnapshot.value = unavailable
                return unavailable
            }

            UsageAccessStatus.SERVICE_UNAVAILABLE -> {
                val unavailable = BehavioralSnapshot(
                    wellbeing = previous.copy(available = false),
                    availability = MonitoringAvailability.SERVICE_UNAVAILABLE,
                    todaySelectedMinutes = currentDayMinutes(stored, nowMs),
                    explanation = "Android UsageStats service is unavailable on this profile.",
                    evaluatedAtMs = nowMs,
                    mode = Mode.LIVE,
                )
                mutableSnapshot.value = unavailable
                return unavailable
            }

            UsageAccessStatus.GRANTED -> Unit
        }

        var observed = emptyList<UsageEventRecord>()
        val outcome = engine.evaluate(
            selectedApps = selectedApps,
            previousState = previous,
            checkpoint = stored,
            nowMs = nowMs,
            elapsedRealtimeMs = elapsed,
            bootCount = boot,
            zoneId = clockProvider.zoneId(),
        ) { windowStartMs, contextStartMs, sanityStartMs ->
            val queryStart = if (contextStartMs < windowStartMs) contextStartMs else windowStartMs
            eventSource.queryEvents(
                startMs = queryStart,
                endMs = nowMs,
                sanityLookbackStartMs = sanityStartMs,
            ).also { if (!it.queryFailed) observed = it.events }
        }

        val mood = outcome.snapshot.wellbeing.mood
        var nextCheckpoint = outcome.nextCheckpoint.copy(
            alertDeliveries = stored.alertDeliveries,
            firstQuestionDelivered = stored.firstQuestionDelivered,
            alertEpisode = stored.alertEpisode,
            alertBudgetResetAt = stored.alertBudgetResetAt,
            alertCooldownResetAt = stored.alertCooldownResetAt,
            lastNotifiedAtMs = stored.lastNotifiedAtMs,
            lastNotifiedMood = stored.lastNotifiedMood
        )
        if (outcome.snapshot.availability == MonitoringAvailability.ACTIVE &&
            mood == ClipperMood.HAPPY && stored.lastNotifiedMood != null) {
            nextCheckpoint = nextCheckpoint.copy(lastNotifiedMood = null, alertEpisode = nowMs)
        }
        var intervention = "Foreground evaluation only"
        var retryAfter: Long? = null
        if (notifyIfEligible || previewAlerts) {
            val evidence = alertEvidence(observed, selectedApps, stored, outcome, nowMs, clockProvider.zoneId(),
                interactive(), ownPackage)
            val decision = notificationPolicy.evaluate(
                alertContext(evidence.copy(foreground = isAppInForeground)), nextCheckpoint, notificationOptions())
            val message = decision.message
            intervention = decision.reason
            retryAfter = decision.retryAfterMs
            if (message != null && previewAlerts) intervention = "Eligible · ${message.category.name.lowercase()} · ${decision.reason}"
            else if (message != null) {
                if (notifier.notify(message)) {
                    intervention = "Sent ${message.category.name.lowercase()} · ${decision.reason}"
                    val delivery = AlertDelivery(clockProvider.currentTimeMillis(), message.category, message.app,
                        message.opportunity, message.lineId, clockProvider.elapsedRealtimeMillis(), boot)
                    nextCheckpoint = nextCheckpoint.copy(
                        alertDeliveries = (stored.alertDeliveries + delivery).takeLast(32),
                        firstQuestionDelivered = stored.firstQuestionDelivered || message.category == AlertCategory.INTENTION,
                        lastNotifiedMood = if (message.opportunity.startsWith("mood:")) mood else nextCheckpoint.lastNotifiedMood
                    )
                } else intervention = DELIVERY_UNAVAILABLE
            }
        }

        checkpointStore.save(nextCheckpoint)
        val evaluated = outcome.snapshot.copy(intervention = intervention, interventionRetryAfterMs = retryAfter,
            strainDelta = nextCheckpoint.rawStrain - stored.rawStrain)
        mutableSnapshot.value = evaluated
        return evaluated
    }

    internal fun updateCheckpoint(transform: (BehavioralCheckpoint) -> BehavioralCheckpoint) = synchronized(stateLock) {
        val store = checkpointStore.forEvaluation()
        store.save(transform(store.load()))
    }

    internal fun setManualTest(strain: Int?) {
        check(allowManualTest)
        updateCheckpoint { saved ->
            if (strain != null) saved.copy(manualTestStrain = strain.coerceIn(0, 100))
            else saved.copy(manualTestStrain = null, lastProcessedAtMs = clockProvider.currentTimeMillis(),
                lastElapsedRealtimeMs = clockProvider.elapsedRealtimeMillis(), lastBootCount = clockProvider.bootCount(),
                activeSessionPackage = null, activeSessionStartMs = null, continuousSelectedMinutes = 0.0)
        }
    }

    fun loadSavedCheckpoint(): BehavioralCheckpoint = synchronized(stateLock) {
        checkpointStore.load().validAlertHistory(
            clockProvider.currentTimeMillis(), clockProvider.elapsedRealtimeMillis(), clockProvider.bootCount()
        )
    }

    fun resetState() = synchronized(stateLock) {
        checkpointStore.clear()
        mutableSnapshot.value = BehavioralSnapshot(
            wellbeing = WellbeingState(strain = 0, available = false),
            availability = MonitoringAvailability.PERMISSION_MISSING,
            evaluatedAtMs = clockProvider.currentTimeMillis(),
            mode = Mode.LIVE,
        )
    }

    private fun currentDayMinutes(checkpoint: BehavioralCheckpoint, nowMs: Long): Int {
        val todayKey = Instant.ofEpochMilli(nowMs)
            .atZone(clockProvider.zoneId())
            .toLocalDate()
            .toString()
        return if (checkpoint.dailySelectedDateKey == todayKey) {
            (checkpoint.dailySelectedMs / 60_000.0).roundToInt()
        } else {
            0
        }
    }
}

internal const val DELIVERY_UNAVAILABLE = "Clipper delivery unavailable, or delivery conditions changed"


/** Resolve wall timestamps for this boot from elapsed time. Legacy and pre-reboot records use wall time. */
internal fun BehavioralCheckpoint.validAlertHistory(now: Long, elapsed: Long?, boot: Int?): BehavioralCheckpoint {
    val valid = alertDeliveries.mapNotNull { item ->
        val recorded = item.elapsed
        val at = if (boot != null && item.boot == boot && elapsed != null && recorded != null &&
            recorded in 0..elapsed) now - (elapsed - recorded) else item.at
        item.copy(at = at).takeIf { at in 0..now }
    }
    return copy(
        alertDeliveries = valid,
        alertCooldownResetAt = alertCooldownResetAt.takeIf { it in 0..now } ?: 0,
        alertBudgetResetAt = alertBudgetResetAt.takeIf { it in 0..now } ?: 0,
        lastNotifiedAtMs = lastNotifiedAtMs?.takeIf { it in 0..now }
    )
}
