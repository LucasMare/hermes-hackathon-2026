package com.cliperoo.app.wellbeing

import android.content.Context
import android.content.Intent
import android.os.Looper
import com.cliperoo.app.core.AppOption
import com.cliperoo.app.core.Mode
import com.cliperoo.app.core.WellbeingGateway
import com.cliperoo.app.core.WellbeingState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Production Android [WellbeingGateway] backed by `UsageStatsManager.queryEvents`,
 * `AppOpsManager` permission checks, private SharedPreferences checkpoints, and the deterministic
 * [DigitalStrainEngine].
 *
 * Compatible with the existing synchronous [WellbeingGateway.read] contract (offloading binder IPC
 * and disk I/O to a worker thread when invoked from the main thread) and also exposes
 * [refreshAsync] for non-blocking coroutine callers.
 */
class AndroidWellbeingGateway(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val config: StrainConfig = StrainConfig(),
    delivery: ClipperNotifier? = null,
    private val passiveOverlay: () -> Boolean = { false },
    private val overlaySession: () -> Pair<String?, Long?> = { null to null },
) : WellbeingGateway {

    private val appContext = context.applicationContext
    private val accessChecker = AndroidUsageAccessChecker(appContext)
    private val appCatalog = AndroidInstalledAppCatalog(appContext)
    private val checkpointStore = SharedPreferencesCheckpointStore(appContext)
    private val notifier = delivery ?: AndroidClipperNotifier(appContext)
    private val coordinator = WellbeingCoordinator(
        usageAccessChecker = accessChecker,
        eventSource = AndroidUsageStatsSource(appContext),
        checkpointStore = checkpointStore,
        clockProvider = AndroidSystemClockProvider(appContext),
        engine = DigitalStrainEngine(config = config),
        notificationPolicy = ClipperNotificationPolicy(),
        notifier = notifier,
        allowManualTest = com.cliperoo.app.BuildConfig.DEBUG,
        notificationOptions = { AlertOptions.effective(appContext) },
        alertContext = { evidence ->
            val (pkg, age) = overlaySession()
            NotificationResponses.enrich(appContext, evidence).copy(
                passiveOverlay = passiveOverlay() && (pkg == null || pkg == evidence.app),
                sessionAge = if (pkg != null && pkg == evidence.app && age != null) {
                    // Android may report a second activity resume after the launch activity.
                    // Neither source should allow the opening delay to expire early.
                    evidence.sessionStart?.let { minOf(age, (evidence.now - it).coerceAtLeast(0)) }
                } else null
            )
        },
        interactive = {
            appContext.getSystemService(android.os.PowerManager::class.java)?.isInteractive == true &&
                appContext.getSystemService(android.app.KeyguardManager::class.java)?.isDeviceLocked != true
        },
        ownPackage = appContext.packageName,
    )

    private val syncExecutor by lazy {
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "cliperoo-wellbeing-io").apply { isDaemon = true }
        }
    }

    override val mode: Mode = Mode.LIVE

    /**
     * Observable behavioral diagnostics, availability reason, and local daily minutes.
     */
    val latestSnapshot: StateFlow<BehavioralSnapshot> = coordinator.latestSnapshot

    /**
     * Synchronous [WellbeingGateway.read] entrypoint. Offloads OS queries off the Android main
     * thread to avoid main-thread IPC and disk I/O. Prefer [refreshAsync] once AppController uses
     * coroutines.
     */
    override fun read(selectedApps: Set<String>, previous: WellbeingState): WellbeingState {
        val mainLooper = Looper.getMainLooper()
        val isMainThread = mainLooper != null && Looper.myLooper() == mainLooper
        val snapshot = if (isMainThread) {
            try {
                syncExecutor.submit(
                    Callable {
                        coordinator.evaluateBlocking(
                            selectedApps = selectedApps,
                            previous = previous,
                            isAppInForeground = true,
                            notifyIfEligible = false,
                        )
                    },
                ).get(SYNC_READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
                return previous.copy(available = false)
            }
        } else {
            coordinator.evaluateBlocking(
                selectedApps = selectedApps,
                previous = previous,
                isAppInForeground = true,
                notifyIfEligible = false,
            )
        }
        return snapshot.wellbeing
    }

    /**
     * Recommended non-blocking suspend refresh for coroutine-driven controllers.
     */
    suspend fun refreshAsync(
        selectedApps: Set<String>,
        previous: WellbeingState,
        isAppInForeground: Boolean = true,
        notifyIfEligible: Boolean = false,
    ): BehavioralSnapshot = withContext(ioDispatcher) {
        coordinator.evaluateBlocking(
            selectedApps = selectedApps,
            previous = previous,
            isAppInForeground = isAppInForeground,
            notifyIfEligible = notifyIfEligible,
        )
    }

    /**
     * LIVE mode never fabricates simulated strain deltas; returns [previous] unchanged.
     */
    override fun simulate(previous: WellbeingState, delta: Int): WellbeingState = previous

    fun checkUsageAccess(): UsageAccessStatus = accessChecker.checkUsageAccess()

    fun createUsageAccessSettingsIntent(): Intent = accessChecker.createUsageAccessSettingsIntent()

    fun isNotificationPermissionGranted(): Boolean = accessChecker.isNotificationPermissionGranted()

    fun createNotificationSettingsIntent(): Intent = accessChecker.createNotificationSettingsIntent()

    fun loadSelectableApps(currentlySelected: Set<String> = emptySet()): AppCatalogResult =
        appCatalog.loadCatalog(currentlySelected)

    suspend fun loadSelectableAppsAsync(currentlySelected: Set<String> = emptySet()): AppCatalogResult =
        withContext(ioDispatcher) {
            appCatalog.loadCatalog(currentlySelected)
        }

    fun loadSelectableAppOptions(currentlySelected: Set<String> = emptySet()): List<AppOption> =
        appCatalog.loadSelectableAppOptions(currentlySelected)

    internal fun checkpoint() = coordinator.loadSavedCheckpoint()
    internal fun setManualTest(strain: Int?) = coordinator.setManualTest(strain)
    internal fun resetStrain() = coordinator.updateCheckpoint {
        it.copy(rawStrain = 0.0, manualTestStrain = it.manualTestStrain?.let { 0 })
    }
    internal fun resetCooldown() = coordinator.updateCheckpoint {
        NotificationResponses.resetCooldowns(appContext)
        it.copy(lastNotifiedAtMs = null, lastNotifiedMood = null, lastNotifiedByPackage = emptyMap(),
            alertCooldownResetAt = System.currentTimeMillis())
    }
    internal fun resetAlertBudget() = coordinator.updateCheckpoint {
        it.copy(alertBudgetResetAt = System.currentTimeMillis())
    }
    internal fun resetFirstQuestion() = coordinator.updateCheckpoint {
        it.copy(firstQuestionDelivered = false)
    }

    internal suspend fun inspectAlertDecision(apps: Set<String>, current: WellbeingState) =
        withContext(ioDispatcher) {
            coordinator.evaluateBlocking(apps, current, isAppInForeground = false, previewAlerts = true)
        }

    fun resetBehavioralState() {
        coordinator.resetState()
    }

    internal fun evaluateFromBackground(apps: Set<String>, account: String = wellbeingAccount(appContext)): BehavioralSnapshot {
        if (account != wellbeingAccount(appContext)) return coordinator.latestSnapshot.value
        val saved = coordinator.loadSavedCheckpoint()
        val previous = WellbeingState(
            strain = kotlin.math.round(saved.rawStrain).toInt().coerceIn(0, 100),
            available = true,
        )
        return coordinator.evaluateBlocking(
            selectedApps = apps,
            previous = previous,
            isAppInForeground = ClipperWorker.visible,
            notifyIfEligible = true,
        )
    }

    companion object {
        private const val SYNC_READ_TIMEOUT_MS = 1_500L
    }
}
