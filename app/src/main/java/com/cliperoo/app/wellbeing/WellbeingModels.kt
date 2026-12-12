package com.cliperoo.app.wellbeing

import com.cliperoo.app.core.ClipperMood
import com.cliperoo.app.core.Mode
import com.cliperoo.app.core.WellbeingState

/**
 * Status of Android's Usage Access (`PACKAGE_USAGE_STATS`) capability on this device.
 */
enum class UsageAccessStatus {
    GRANTED,
    DENIED,
    SERVICE_UNAVAILABLE,
}

/**
 * Distinguishes real availability states without conflating missing data with healthy usage.
 */
enum class MonitoringAvailability {
    ACTIVE,
    PERMISSION_MISSING,
    SERVICE_UNAVAILABLE,
    NO_APPS_SELECTED,
    EMPTY_HISTORY,
    HISTORY_GAP,
    CLOCK_SKEW,
    SIMULATED,
    MANUAL_TEST,
}

/**
 * Explainable behavioral pattern flags derived strictly from local foreground transitions.
 * These never claim literal "doomscrolling" or intent.
 */
enum class UsagePattern {
    PROLONGED_SESSION,
    REPEATED_OPENINGS,
    RAPID_APP_HOPPING,
    RECOVERING,
}

/**
 * Normalized Android UsageEvents transitions supported on API 28+.
 */
enum class UsageTransitionType {
    FOREGROUND_RESUMED,
    FOREGROUND_PAUSED,
    ACTIVITY_STOPPED,
    SCREEN_INTERACTIVE,
    SCREEN_NON_INTERACTIVE,
    KEYGUARD_SHOWN,
    DEVICE_SHUTDOWN,
    DEVICE_STARTUP,
}

/**
 * Normalized local usage event emitted by [UsageEventSource]. Kept strictly local.
 */
data class UsageEventRecord(
    val packageName: String,
    val className: String? = null,
    val timestampMs: Long,
    val type: UsageTransitionType,
)

/**
 * Reconstructed continuous foreground interval for a single package.
 */
data class AppForegroundSession(
    val packageName: String,
    val startMs: Long,
    val endMs: Long,
    val isContinuation: Boolean = false,
    val isOngoingAtWindowEnd: Boolean = false,
) {
    val durationMs: Long
        get() = (endMs - startMs).coerceAtLeast(0L)
}

/**
 * Metadata for an installed or curated app shown in the app-selection picker.
 */
data class InstalledAppInfo(
    val packageName: String,
    val displayName: String,
    val isInstalled: Boolean,
    val isSuggestedDistractor: Boolean,
    val isLaunchable: Boolean = false,
)

/**
 * Result of querying launchable apps while respecting Android 11+ package visibility.
 */
data class AppCatalogResult(
    val apps: List<InstalledAppInfo>,
    val visibleInstalledCount: Int,
    val visibilityPossiblyRestricted: Boolean,
)

/**
 * Persisted local checkpoint for idempotent, restart-safe behavioral recalculation.
 * Never uploaded to Firebase or shared externally.
 */
data class BehavioralCheckpoint(
    val rawStrain: Double = 0.0,
    val lastProcessedAtMs: Long? = null,
    val lastElapsedRealtimeMs: Long? = null,
    val lastBootCount: Int? = null,
    val continuousSelectedMinutes: Double = 0.0,
    val awayStreakMinutes: Double = 0.0,
    val activeSessionPackage: String? = null,
    val activeSessionStartMs: Long? = null,
    val lastSelectedPackage: String? = null,
    val lastSelectedEndedAtMs: Long? = null,
    val recentOpeningTimestampsMs: List<Long> = emptyList(),
    val lastOpeningByPackageMs: Map<String, Long> = emptyMap(),
    val lastTrackedSelectedApps: Set<String> = emptySet(),
    val lastNotifiedAtMs: Long? = null,
    val lastNotifiedMood: ClipperMood? = null,
    val dailySelectedMs: Long = 0L,
    val dailySelectedDateKey: String? = null,
    val manualTestStrain: Int? = null,
    val lastNotifiedByPackage: Map<String, Long> = emptyMap(),
    val alertDeliveries: List<AlertDelivery> = emptyList(),
    val firstQuestionDelivered: Boolean = false,
    val alertEpisode: Long = 0,
    val alertBudgetResetAt: Long = 0,
    val alertCooldownResetAt: Long = 0,
)

/**
 * Rich local summary produced on each evaluation for UI hints, diagnostics, and notifications.
 */
data class BehavioralSnapshot(
    val wellbeing: WellbeingState,
    val availability: MonitoringAvailability,
    val selectedMinutesInWindow: Int = 0,
    val todaySelectedMinutes: Int = 0,
    val longestContinuousSessionMinutes: Int = 0,
    val recentOpeningsCount: Int = 0,
    val patterns: Set<UsagePattern> = emptySet(),
    val explanation: String = "",
    val evaluatedAtMs: Long = 0L,
    val mode: Mode = Mode.LIVE,
    val intervention: String = "",
    val interventionRetryAfterMs: Long? = null,
    val strainDelta: Double = 0.0,
)
