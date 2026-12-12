# Wellbeing & Behavioral Engine (`wellbeing/`)

Owner: Agent 03 (`feat/wellbeing`).  
Status: Android implementation and JVM unit tests complete inside `wellbeing/` and `test/.../wellbeing/`. Existing `core/`, `ui/`, `data/`, `AndroidManifest.xml`, and `app/build.gradle.kts` are untouched per `AGENTS.md`; minimal integration patches for the lead and UI agent are documented below.

---

## 1. Digital Strain Algorithm (`DigitalStrainEngine`)

All thresholds are **internal behavioral heuristics**, never user-configured daily limits, timers, budgets, or app blockers.

### Units and Bounds
- **Internal accumulator (`rawStrain`)**: `Double` in `[0.0, 100.0]`, persisted locally to prevent integer rounding drift across frequent refreshes.
- **Public output (`WellbeingState.strain`)**: `rawStrain.roundToInt().coerceIn(0, 100)`.
- **Paper condition (`WellbeingState.condition`)**: `100 - strain` (`100` = smooth, `0` = heavily creased).
- **Clipper mood transitions (`WellbeingState.mood`)**:
  - `0..24` → `ClipperMood.HAPPY`
  - `25..49` → `ClipperMood.RESTLESS`
  - `50..74` → `ClipperMood.FRUSTRATED`
  - `75..100` → `ClipperMood.EXHAUSTED`
- **Time unit**: epoch milliseconds converted to continuous minutes (`ms / 60_000.0`).

### Exact Formula (`StrainConfig` defaults)
1. **Selected-app continuous duration** (integrated piecewise-linearly over `continuousSelectedMinutes`):
   - `0..10` min: `0.9` strain/min
   - `10..25` min: `1.4` strain/min
   - `25+` min: `2.0` strain/min
   - `continuousSelectedMinutes` only resets to `0.0` once the user spends `>= 3.0` continuous minutes away from all selected apps (`continuousBreakGraceMin`). Switching straight from one selected app to another preserves continuous immersion.
2. **Repeated openings** (distinct foreground entries outside a `15s` per-package bounce cooldown, tracked over a `60 min` rolling window):
   - Opening #1–#2 in past hour: `+1.8` strain each
   - Opening #3–#5 in past hour: `+4.3` strain each (`1.8 + 2.5`)
   - Opening #6+ in past hour: `+6.3` strain each (`1.8 + 4.5`)
3. **Rapid cross-app hopping**: switching from one selected app directly to a different selected app within `2 min` adds `+1.5` strain and flags `UsagePattern.RAPID_APP_HOPPING`.
4. **Recovery away from selected apps**:
   - First `2.0 min` away (`recoverySettleMin`): `0.0` recovery (prevents bouncing to home screen for seconds from undoing strain).
   - After `2.0 min` away: `-0.55` strain/min (`recoveryRatePerMin`), clamped at `[0.0, 100.0]`.
   - Applies naturally when Cliperoo is closed, because elapsed time away since `lastProcessedAtMs` is evaluated on next resume or background job run.

### Baseline / Warmup and Edge-Case Handling
- **Cold start (`lastProcessedAtMs == null`)**:
  - Queries a 24-hour sanity window (`sanityLookbackMs`) to verify OS `UsageStatsManager` has recorded device history. If completely empty (`EMPTY_HISTORY`), returns `available = false` without penalizing or advancing `lastProcessedAtMs`.
  - Otherwise establishes the initial baseline at `nowMs` (`initialBaselineLookbackMs = 0L`) so pre-install usage does not surprise the user with an immediate penalty.
- **Session reconstruction (`SessionReconstructor`)**:
  - Reads `ACTIVITY_RESUMED`, `ACTIVITY_PAUSED`, `ACTIVITY_STOPPED`, `SCREEN_INTERACTIVE`, `SCREEN_NON_INTERACTIVE`, `KEYGUARD_SHOWN`, `DEVICE_SHUTDOWN`, and `DEVICE_STARTUP` across **all** packages (with a `60 min` pre-checkpoint context lookback), merges intra-app activity transitions within `2s`, closes active sessions on unselected-app resumes or screen-off/lock/shutdown/startup events, and caps unclosed runaway sessions (`maxUnclosedTailMs = 4h`) if an OEM drops pause events.
  - Only sessions whose `packageName in selectedApps` contribute strain.
- **Missing permissions / unavailable service**: returns `WellbeingState(strain = previous.strain, available = false)` (`PERMISSION_MISSING` or `SERVICE_UNAVAILABLE`) without modifying strain or advancing `lastProcessedAtMs`.
- **Clock skew**: backwards clock (`nowMs < lastProcessedAtMs`) or manual forward jumps (`|wallDelta - uptimeDelta| > 5 min` on the same `bootCount`) return `CLOCK_SKEW` (`available = false`) without fabricating penalties or recovery.
- **History gap (`> 48h` since last checkpoint)**: returns `HISTORY_GAP` (`available = false`) and resets baseline safely rather than guessing over evicted Android `UsageEvents`.
- **Device restarts**: detected via `Settings.Global.BOOT_COUNT` and `SystemClock.elapsedRealtime()`. Unclosed pre-reboot sessions are terminated safely at last pre-boot activity rather than stretched across reboot downtime, while legitimate elapsed time away across reboot recovers naturally.
- **Privacy**: all raw `UsageEvents`, package names, timestamps, and `BehavioralCheckpoint` JSON stay strictly local in private `SharedPreferences` (`cliperoo_wellbeing_v1`). Nothing is sent to Firebase.

### Caveats (Required Honesty Guidelines)
- This heuristic model is **not clinically validated** and does **not** detect literal "doomscrolling" or user intent from `UsageStatsManager` duration/event counts alone.
- Android `UsageStatsManager` is **not real-time**; OS event flushing, OEM power-saving policies, and `JobScheduler` batching (minimum 15 min, subject to Doze/App Standby) introduce delays. Primary recalculation runs whenever Cliperoo opens or resumes (`MainActivity.onResume()`).

---

## 2. Required Permissions & Minimal Patches for Lead (`feat/integration`)

### A. `app/src/main/AndroidManifest.xml` Patch
Add `xmlns:tools`, `PACKAGE_USAGE_STATS`, `POST_NOTIFICATIONS`, `<queries>` for Android 11+ app discovery (without `QUERY_ALL_PACKAGES`), and optional `WellbeingRefreshJobService`:

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools">

    <uses-permission
        android:name="android.permission.PACKAGE_USAGE_STATS"
        tools:ignore="ProtectedPermissions" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />

    <!-- Android 11+ (API 30+) package visibility for launcher app selection -->
    <queries>
        <intent>
            <action android:name="android.intent.action.MAIN" />
            <category android:name="android.intent.category.LAUNCHER" />
        </intent>
        <package android:name="com.instagram.android" />
        <package android:name="com.zhiliaoapp.musically" />
        <package android:name="com.ss.android.ugc.trill" />
        <package android:name="com.facebook.katana" />
        <package android:name="com.google.android.youtube" />
        <package android:name="com.reddit.frontpage" />
    </queries>

    <application ...>
        ...
        <service
            android:name=".wellbeing.WellbeingRefreshJobService"
            android:permission="android.permission.BIND_JOB_SERVICE"
            android:exported="false" />
    </application>
</manifest>
```

### B. `AppGraph.kt` Wiring Switch
Keep `DemoWellbeing()` as the default until permission UI is connected, then gate behind an independent flag:

```kotlin
class AppGraph(context: Context, useLiveWellbeing: Boolean = false) {
    val store: LocalStore = LocalJsonStore(context)
    val wellbeing: WellbeingGateway = if (useLiveWellbeing) {
        AndroidWellbeingGateway(context)
    } else {
        DemoWellbeing()
    }
    val social: SocialGateway = DemoSocial()
}
```

### C. Recommended `Contracts.kt` / `AppController.kt` Async Upgrade (Optional)
`AndroidWellbeingGateway.read(...)` already offloads `UsageStatsManager` IPC and disk I/O to a worker executor when called on the main thread, so it works immediately with the existing synchronous `WellbeingGateway` contract. To eliminate even brief main-thread waiting during `onResume()`, the lead can convert `WellbeingGateway.read` to `suspend` (or invoke `AndroidWellbeingGateway.refreshAsync(...)` from `viewModelScope` in `AppController`), expose `latestSnapshot: StateFlow<BehavioralSnapshot>`, and call `schedulePeriodicBackgroundRefresh()` once Usage Access is granted.

*(If the team prefers `WorkManager` over the zero-dependency `JobScheduler` `WellbeingRefreshJobService`, add `implementation("androidx.work:work-runtime-ktx:2.9.1")` in `app/build.gradle.kts` and wrap `AndroidWellbeingGateway.evaluateFromBackground()` inside a `CoroutineWorker`.)*

### D. Proposed UI Agent (`feat/ui`) Callbacks
1. **Unavailable / Permission prompt**: when `controller.wellbeing.mode == Mode.LIVE` and `!state.wellbeing.available` (or `latestSnapshot.availability == MonitoringAvailability.PERMISSION_MISSING`), show an honest notice with a button calling `context.startActivity(gateway.createUsageAccessSettingsIntent())` (Settings → Usage access). Distinguish `EMPTY_HISTORY`, `HISTORY_GAP`, and `CLOCK_SKEW` cleanly without blaming the user.
2. **Dynamic installed app picker**: on the `Apps` tab in live mode, load `gateway.loadSelectableAppOptions(state.selectedApps)` off the main thread instead of static `appOptions`.
3. **Notification opt-in (Android 13+)**: optionally request `Manifest.permission.POST_NOTIFICATIONS` after Usage Access is enabled; notifications remain rate-limited (`2h` cooldown, never sent while Cliperoo is open or `HAPPY`).
4. **Mode disclosure**: keep `DEMO • simulated usage` clearly labeled whenever `DemoWellbeing` or `SimulatedWellbeingScenario` is active.
