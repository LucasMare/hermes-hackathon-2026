# Wellbeing & Behavioral Engine (`wellbeing/`)

Owner: Agent 03 (`feat/wellbeing`).
Status: Phase 2 integration-ready on `feat/wellbeing` (rebased/merged with `origin/main` integration infrastructure). `core/`, `ui/`, `data/`, `AndroidManifest.xml`, `MainActivity.kt`, and `app/build.gradle.kts` remain untouched per `AGENTS.md` and `docs/CONTRACTS.md`.

---

## 1. Digital Strain Algorithm (`DigitalStrainEngine`)

All thresholds are **internal behavioral heuristics**, never user-configured daily limits, timers, budgets, or app blockers.

### Units and Bounds
- **Internal accumulator (`rawStrain`)**: `Double` in `[0.0, 100.0]`, persisted locally in `cliperoo_wellbeing_v1` to prevent integer rounding drift across frequent refreshes.
- **Public output (`WellbeingState.strain`)**: `rawStrain.roundToInt().coerceIn(0, 100)`.
- **Paper condition (`WellbeingState.condition`)**: `100 - strain` (`100` = smooth, `0` = heavily creased).
- **Clipper mood transitions (`WellbeingState.mood`)**:
  - `0..24` -> `ClipperMood.HAPPY`
  - `25..49` -> `ClipperMood.RESTLESS`
  - `50..74` -> `ClipperMood.FRUSTRATED`
  - `75..100` -> `ClipperMood.EXHAUSTED`
- **Time unit**: epoch milliseconds converted to continuous minutes (`ms / 60_000.0`).

### Exact Formula (`StrainConfig` defaults)
1. **Selected-app continuous duration** (integrated piecewise-linearly over `continuousSelectedMinutes`):
   - `0..10` min: `0.9` strain/min
   - `10..25` min: `1.4` strain/min
   - `25+` min: `2.0` strain/min
   - `continuousSelectedMinutes` resets to `0.0` only after `>= 3.0` continuous minutes away from all selected apps (`continuousBreakGraceMin`). Switching straight from one selected app to another preserves continuous immersion.
2. **Repeated openings** (distinct foreground entries outside a `15s` per-package bounce cooldown, tracked over a `60 min` rolling window):
   - Opening #1–#2 in past hour: `+1.8` strain each
   - Opening #3–#5 in past hour: `+4.3` strain each (`1.8 + 2.5`)
   - Opening #6+ in past hour: `+6.3` strain each (`1.8 + 4.5`)
3. **Rapid cross-app hopping**: switching from one selected app directly to a different selected app within `2 min` adds `+1.5` strain and flags `UsagePattern.RAPID_APP_HOPPING`.
4. **Recovery away from selected apps**:
   - First `2.0 min` away (`recoverySettleMin`): `0.0` recovery (prevents brief home-screen bounces from undoing strain).
   - After `2.0 min` away: `-0.55` strain/min (`recoveryRatePerMin`), clamped at `[0.0, 100.0]`.
   - Applies naturally even when Cliperoo is closed, because elapsed time away since `lastProcessedAtMs` is evaluated on next resume (`MainActivity.onResume()`) or background job run.

### Baseline / Warmup and Edge-Case Handling
- **Cold start (`lastProcessedAtMs == null`)**:
  - Queries a 24-hour sanity window (`sanityLookbackMs`) to verify OS `UsageStatsManager` has recorded device history. If completely empty (`EMPTY_HISTORY`), returns `available = false` without penalizing or advancing `lastProcessedAtMs`.
  - Otherwise establishes the baseline at `nowMs` (`initialBaselineLookbackMs = 0L`) so pre-install usage does not trigger unexpected retroactive penalties.
- **Session reconstruction (`SessionReconstructor`)**:
  - Reads `ACTIVITY_RESUMED`, `ACTIVITY_PAUSED`, `ACTIVITY_STOPPED`, `SCREEN_INTERACTIVE`, `SCREEN_NON_INTERACTIVE`, `KEYGUARD_SHOWN`, `DEVICE_SHUTDOWN`, and `DEVICE_STARTUP` across **all** packages (with a `60 min` pre-checkpoint context lookback), merges intra-app activity switches within `2s`, closes active sessions on unselected-app resumes or screen-off/lock/shutdown/startup events, and caps unclosed runaway sessions (`maxUnclosedTailMs = 4h`) if an OEM drops pause events.
  - Only sessions whose `packageName in selectedApps` contribute strain.
- **Missing permissions / unavailable service**: returns `previous.copy(available = false)` (`PERMISSION_MISSING` or `SERVICE_UNAVAILABLE`) without modifying `rawStrain` or advancing `lastProcessedAtMs`.
- **Clock skew**: backwards clock (`nowMs < lastProcessedAtMs`) or manual forward jumps (`|wallDelta - uptimeDelta| > 5 min` on the same `bootCount`) return `CLOCK_SKEW` (`available = false`) without fabricating penalties or recovery.
- **History gap (`> 48h` since last checkpoint)**: returns `HISTORY_GAP` (`available = false`) and resets baseline safely rather than guessing over evicted Android `UsageEvents`.
- **Device restarts**: detected via `Settings.Global.BOOT_COUNT` and `SystemClock.elapsedRealtime()`. Unclosed pre-reboot sessions close safely at last pre-boot activity rather than stretching across reboot downtime, while legitimate elapsed time away across reboot recovers naturally.
- **Privacy**: raw `UsageEvents`, package names, timestamps, and `BehavioralCheckpoint` JSON stay strictly local in private `SharedPreferences` (`cliperoo_wellbeing_v1`). Only selected package IDs are shared with `LocalStore` (`AppController`). Nothing is sent to Firebase.

### Caveats
- Heuristic internal model only—**not** clinically validated and **does not** detect literal "doomscrolling" or content/intent from `UsageStatsManager` alone.
- Android `UsageStatsManager` is **not real-time**; OS event flushing, OEM power policies, and `JobScheduler` batching (minimum `15 min`, subject to Doze/App Standby) introduce delays. Primary evaluation occurs when Cliperoo resumes or toggles selected apps via `AppController.refresh()`.

---

## 2. Original integration notes

The final shell activates AndroidWellbeingGateway by default. It evaluates on resume, app selection changes and manual refresh. The JobScheduler examples below describe the original integration plan. See the [submission handoff](HANDOFF.md) for current build commands and the [post-integration checkpoint](archive/POST_INTEGRATION.md) for the transition to WorkManager.

### A. `AppController` & `WellbeingGateway` Compatibility
Per `docs/CONTRACTS.md`:
- `WellbeingGateway.read(...)` remains **synchronous**.
- `AppController.refresh()` serializes `wellbeing.read(before.selectedApps, before.wellbeing)` on `Dispatchers.IO` inside `reads.withLock` on `onResume()`, manual refresh, and `toggleApp(id)`.
- `AndroidWellbeingGateway.read(...)` executes directly on that `Dispatchers.IO` thread (and includes a single-thread executor fallback if ever called on the main thread).
- `AppController` keeps `LocalJsonStore` demo wellbeing isolated from `Mode.LIVE` readings, while `AndroidWellbeingGateway` persists live checkpoints separately in `SharedPreferencesCheckpointStore`.
- `DemoWellbeing` remains the explicit `Mode.DEMO` fallback.

### B. `AppGraph.kt` / `MainActivity.kt` Independent Activation
`AppGraph` already supports independent `usageMode` and `socialMode` flags:

```kotlin
// Keep Mode.DEMO as default until UI permission prompt & AndroidManifest permissions are wired.
val graph = AppGraph(
    context = applicationContext,
    usageMode = Mode.LIVE,
    socialMode = Mode.DEMO, // Independent of live wellbeing
    liveUsage = AndroidWellbeingGateway(applicationContext),
)
```

### C. Required `app/src/main/AndroidManifest.xml` Patch (Coordinate with Lead)
Add `xmlns:tools`, `PACKAGE_USAGE_STATS`, `POST_NOTIFICATIONS`, `<queries>` for Android 11+ (API 30+) app discovery without `QUERY_ALL_PACKAGES`, and optional `WellbeingRefreshJobService`:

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

### D. Proposed Shared `reason` Field Extension (for UI Permission vs History Gap Distinction)
Per `docs/CONTRACTS.md` (*"The current available flag cannot distinguish permission denial from a history gap. Propose a reason field before UI needs that distinction."*):

- **Data shape (`core/Models.kt`)**:
  ```kotlin
  enum class WellbeingStatusReason {
      OK,
      PERMISSION_MISSING,
      SERVICE_UNAVAILABLE,
      NO_APPS_SELECTED,
      EMPTY_HISTORY,
      HISTORY_GAP,
      CLOCK_SKEW,
      SIMULATED,
  }

  data class WellbeingState(
      val strain: Int = 0,
      val available: Boolean = true,
      val reason: WellbeingStatusReason = WellbeingStatusReason.OK,
  )
  ```
- **Why**: lets the UI show a `Settings.ACTION_USAGE_ACCESS_SETTINGS` CTA specifically when `reason == PERMISSION_MISSING`, vs an informational message when `reason == EMPTY_HISTORY` or `HISTORY_GAP`, without guessing from `available == false` alone.
- **Affected files**: `core/Models.kt`, `data/LocalJsonStore.kt` (optional `reason` default `"OK"` backward-compatible), `wellbeing/DigitalStrainEngine.kt`, `wellbeing/WellbeingCoordinator.kt`, `wellbeing/DemoWellbeing.kt` (`reason = SIMULATED`), and `ui/CliperooApp.kt`.
- **Migration**: default `reason = WellbeingStatusReason.OK` keeps all existing `LocalJsonStore` JSON and `WellbeingState(...)` call sites backwards-compatible.
- **Tests**: verify `PERMISSION_MISSING` vs `EMPTY_HISTORY` vs `HISTORY_GAP` vs `SIMULATED` mapping in `DigitalStrainEngineTest`, `WellbeingCoordinatorTest`, and `ModelTest`.
- **Interim note**: `AndroidWellbeingGateway.latestSnapshot: StateFlow<BehavioralSnapshot>` already exposes `MonitoringAvailability` (`PERMISSION_MISSING`, `EMPTY_HISTORY`, `HISTORY_GAP`, `CLOCK_SKEW`, etc.) without waiting for the `Models.kt` change.

### E. Proposed UI Agent (`feat/ui`) Callbacks
1. **Unavailable / Permission prompt**: when `controller.wellbeing.mode == Mode.LIVE` and `!state.wellbeing.available`, show an unknown status card (do not interpret mood/creases) with an action launching `gateway.createUsageAccessSettingsIntent()`.
2. **Dynamic installed app picker**: on the `Apps` tab in live mode, load `gateway.loadSelectableAppOptions(state.selectedApps)` off the main thread (`loadSelectableAppsAsync`) instead of static `appOptions`.
3. **Optional background updates / notifications**: after Usage Access is granted, call `gateway.schedulePeriodicBackgroundRefresh()` (safe no-op until `<service>` is registered in `AndroidManifest.xml`) and optionally request `POST_NOTIFICATIONS` on Android 13+.
4. **Mode disclosure**: keep `DEMO • simulated usage` visibly labeled whenever `DemoWellbeing` is active.
