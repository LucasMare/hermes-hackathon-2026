# Cliperoo handoff · 12 December 2026

**Resume at checkpoint 5, physical-device acceptance.** The product polish and NFC client are implemented. The final client code is committed at `9e30327` on `feat/product-polish-nfc`. This checkpoint is suitable for device testing. Two-phone acceptance and production compatibility are still open.

## Git and build artifact

The development branch starts at the published post-integration application, `5e20c33`. The local backup is `backup/pre-product-polish-5e20c33`. The draft PR targets `feat/cliperoo-post-integration`. Main remains at `19d55d8`. [Development PR #3](https://github.com/LucasMare/hermes-hackathon-2026/pull/3)

| Commit | Checkpoint |
|---|---|
| `458f19b` | Three primary destinations, stationery theme and Paper-centered home |
| `70cdce0` | One-time privacy explanation and contextual Settings |
| `e7990be` | Visual finish in frozen snapshots and Archive folders |
| `bfe2d9b` | NFC host and reader, QR/code fallback, peer preview and filing animation |
| `9e30327` | Consistent Paper proportions, softer folds, NFC lifecycle and regression coverage |

The configured LIVE/LIVE debug APK is **/home/green/CTF/The Project/hermes-hackathon-2026/app/build/outputs/apk/debug/app-debug.apk**. APK Signature Scheme v2 verified. SHA-256 `2479a56c73c3305946c4bc3f3258fd1d93f61aa1d8da57c21e75e19687709851`. The APK and the local Firebase Android configuration are ignored by Git. Copy the APK before building another mode at the same path.

## Completed functionality

- My Paper, Let’s CLIP and Archive are the primary destinations. My Paper opens editing and Settings. The editor retains textures, bundled stickers, custom images and signature seals. Settings contains app selection, Usage Access, reminders, quiet hours and debug tools. The redesign uses warm paper, ink, muted sage, serif titles and restrained sheet shadows.
- A versioned local preference shows the privacy explanation once to new and existing installations. Camera and notification requests remain contextual. The gallery picker grants scoped image access. Onboarding does not replace account or Paper data.
- The optional snapshot field `finish` accepts `SMOOTH`, `FOLDED`, `CREASED` or `RUMPLED`. Create and join freeze that template with each Paper. Both users must approve the frozen pair. Legacy snapshots without a finish render as a clean sheet. Account profiles and snapshots exclude raw behavioral state. The Archive groups by stable participant ID, orders memories newest first and provides both historical sheets.
- In LIVE social mode a resumed host with HCE exposes a short-lived invitation using the private non-payment AID `F0434C495045524F`. The joining phone uses foreground NFC-A reader mode and ISO-DEP. The token response contains a protocol version, the invitation code and status bytes. Pausing, leaving the host screen, a successful join or expiry stops disclosure. Firebase remains responsible for authorization, both confirmations and atomic completion. QR and formatted manual codes reach the same lifecycle. DEMO stays explicitly local.
- The previous monitoring engine, notification channel, WorkManager policy, quiet hours, photo limits and Firestore participant checks remain in use. No new application blocking or time budgets were added. Dependencies stayed pinned.

## Verification at shutdown

| Check | Result and scope |
|---|---|
| LIVE and DEMO APK builds and unit tests | Both `assembleDebug testDebugUnitTest` commands passed with matching usage/social overrides. 68 tests per mode. Final LIVE XML records zero failures, errors or skips. |
| Firestore emulator | 10 tests passed. Covered visual field bounds, denied raw fields, participant-only reads, atomic consent, snapshot immutability, full photo payloads, expiry, duplicate joins and replay. |
| Android 14 Robolectric | Both harness builds passed. Exercised onboarding, editor, custom seal persistence, process-style relaunch, folders, permission denial/posting, simulated reader start/stop, host pause/resume, APDU service response and a two-party flow against an in-memory backend. Forced LIVE with missing configuration showed an error. |
| Android lint | Zero errors, eight warnings in an isolated JDK 17 source copy. Warnings cover pinned dependency versions, a Compose modifier parameter and Android backup configuration. |
| Physical hardware | One Samsung SM-G996B appeared in ADB at the final check. The new APK was not installed or exercised on it before shutdown. Physical results recorded for the previous APK do not establish acceptance of this one. |

Ten [Android simulation screenshots](screenshots/product-polish/) are saved alongside this report. NFC screens use simulated hardware and identities. Studio uses a bundled image fixture. They are separate from physical-device evidence.

## Production blocker

A read-only check of `hermes-hackathon-3ad7a` found deployed ruleset `df5a47d0-4006-409d-ab69-80687469c769`. It rejects the new snapshot finish and the preceding branch’s custom photo fields. The deployed indexes also lack the five photo-field exemptions. **New LIVE invitations from this APK are expected to fail on production, including through QR or manual entry.** A failed request never creates a demo event. Existing compatible documents remain readable. Use matching client versions for acceptance because an older client can omit the finish when finalizing the event.

The owner explicitly chose to keep production unchanged. No deployment, billing change or main merge was performed. Use an isolated compatible test backend for social verification or wait for fresh deployment approval. The production-targeted APK points to the production project. Never clear a tester’s existing anonymous account to switch environments.

## Physical acceptance

1. On resume, run `git fetch origin`, `git status --short --branch` and `git rev-parse HEAD origin/feat/product-polish-nfc`. Confirm the working tree is on the development branch and inspect new remote changes before editing.
2. Check the saved APK hash. To rebuild, use `./gradlew assembleDebug testDebugUnitTest -Pcliperoo.usage=LIVE -Pcliperoo.social=LIVE` with the full JDK and SDK settings in [MVP verification](MVP_VERIFICATION.md). To repeat the Android simulation, use JDK 17, set `ANDROID_HOME`, and run `bash scripts/android-smoke/run.sh`.
3. Connect two unlocked, USB-debugging-authorized NFC phones and check `adb devices -l`. Once a compatible backend is available, install the matching test build in place on both with `adb -s SERIAL install -r APK_PATH`. Verify existing identity, Paper and a legacy memory after restart.
4. Verify permission explanation once, optional denial, Usage Access and selected-app recovery. Post a developer notification, inspect it outside the app, tap it and observe a real eligible background episode. Verify cooldown, quiet hours and foreground suppression.
5. On A host and on B join by NFC. Verify pause/lock interrupts sharing, unsupported or disabled NFC offers QR/code, and interrupted contact can retry. Repeat with QR and manual entry. Test cancellation, timeout and reconnect. Record phone models, Android versions and actual results.
6. Inspect different frozen Papers and custom seals on the two phones. Confirm separately. Check one event and both sheets in each Archive after restart. Edit the live Paper and delete the gallery source, then verify the archived copies again. Check larger text and a smaller display.
7. Update this report and the draft PR with device evidence and any bugs. Merge into main and production deployment each require separate human approval.

## Modified files

The following source, test and configuration files changed between the preserved baseline and the final tested code. This handoff also updates `AGENTS.md`, `docs/ACCEPTANCE.md`, `docs/CONTRACTS.md`, `docs/DECISIONS.md` and adds `docs/HANDOFF.md` and the ten screenshot PNGs.
- `app/src/main/AndroidManifest.xml`
- `app/src/main/java/com/cliperoo/app/core/AppController.kt`
- `app/src/main/java/com/cliperoo/app/core/Contracts.kt`
- `app/src/main/java/com/cliperoo/app/core/Models.kt`
- `app/src/main/java/com/cliperoo/app/core/SocialSession.kt`
- `app/src/main/java/com/cliperoo/app/data/DemoSocial.kt`
- `app/src/main/java/com/cliperoo/app/data/FirebaseSocialGateway.kt`
- `app/src/main/java/com/cliperoo/app/data/FirestoreSocialBackend.kt`
- `app/src/main/java/com/cliperoo/app/data/LocalJsonStore.kt`
- `app/src/main/java/com/cliperoo/app/data/SocialModels.kt`
- `app/src/main/java/com/cliperoo/app/nfc/ClipApdu.kt`
- `app/src/main/java/com/cliperoo/app/nfc/ClipHostService.kt`
- `app/src/main/java/com/cliperoo/app/nfc/NfcSession.kt`
- `app/src/main/java/com/cliperoo/app/ui/CliperooApp.kt`
- `app/src/main/java/com/cliperoo/app/ui/components/ClipperCompanion.kt`
- `app/src/main/java/com/cliperoo/app/ui/components/PaperCanvas.kt`
- `app/src/main/java/com/cliperoo/app/ui/screens/AppsScreen.kt`
- `app/src/main/java/com/cliperoo/app/ui/screens/ArchiveScreen.kt`
- `app/src/main/java/com/cliperoo/app/ui/screens/ClipScreen.kt`
- `app/src/main/java/com/cliperoo/app/ui/screens/ClipperAlertSettings.kt`
- `app/src/main/java/com/cliperoo/app/ui/screens/HomeScreen.kt`
- `app/src/main/java/com/cliperoo/app/ui/screens/OnboardingScreen.kt`
- `app/src/main/java/com/cliperoo/app/ui/screens/PaperEditorScreen.kt`
- `app/src/main/java/com/cliperoo/app/ui/screens/StickerStudio.kt`
- `app/src/main/java/com/cliperoo/app/ui/theme/CliperooTheme.kt`
- `app/src/main/res/values/nfc_strings.xml`
- `app/src/main/res/xml/clip_invitation_service.xml`
- `app/src/test/java/com/cliperoo/app/core/FinalIntegrationTest.kt`
- `app/src/test/java/com/cliperoo/app/core/IntegrationTest.kt`
- `app/src/test/java/com/cliperoo/app/data/FirebaseSocialGatewayTest.kt`
- `app/src/test/java/com/cliperoo/app/nfc/ClipApduTest.kt`
- `firebase-tests/firestore.rules.test.mjs`
- `firestore.rules`
- `scripts/android-smoke/SmokeTest.kt`

## V3 checkpoint 1

Development continues on `feat/cliperoo-v3`, based on the published product-polish tip. The pre-existing untracked `firebase-tests/package-lock.json` is left in the worktree.

- Settings opens a dedicated debug-source-set console. Release compiles empty entry points. The Wellbeing section persists a device-scoped manual override and uses the real local behavioral checkpoint. The override pauses genuine evaluation, including worker evaluation. Resume drops the override and rebases the real cursor, preserving the underlying real strain. In LIVE mode manually chosen visual condition is visible on the Paper and eligible for the existing frozen snapshot. Raw history stays on the device.
- Synthetic events advance a separate in-memory timeline through `DigitalStrainEngine`. Reset clears that timeline independently of real Android history. The notification section can post a native test and clear the global cooldown.
- The next checkpoint is interactive notification responses and diagnostics. Near-real-time monitoring, BLE and remote exchange prevention, authentication switching, and server inspection are still open. Production rules remain at the previously documented incompatible version.
- Changed files are the build-variant Developer Tools entry points, Settings and app navigation, the Android wellbeing gateway and checkpoint classes, and the coordinator regression test. The regression covers persistence across coordinator re-creation, paused background evaluation, and resuming real behavior.

## V3 checkpoint 2

- Native contextual notifications have two Android actions. The non-exported receiver dismisses the notification and records the last response locally. Real responses pause alerts for 30 minutes. Test responses leave the real snooze unchanged.
- Opt-in faster observation is a user-started, stoppable foreground service. It polls recent Android usage events every five seconds when the display is interactive and Cliperoo is in the background. Android event delivery and process limits still apply. WorkManager remains the fallback.
- Diagnostics expose policy suppression, cooldown and active session, service state, WorkManager, last evaluation and Android usage errors. The service has not been exercised on a connected handset. Google Play review of the special-use foreground service is separate from local APK verification.
- Changed files are the notification policy, notifier and response receiver, worker and service, behavioral diagnostics, Settings and debug console. The Paper artwork was moved to overlap its top edge while sticker placements and stored snapshots were preserved.

## V3 checkpoint 3

- Nearby exchange prefers NFC. Bluetooth fallback uses a scoped foreground scan, GATT service and short-lived invitation token. The production client no longer displays or accepts the bearer token through QR or manual entry. Consent, atomic completion and the Archive still use the existing Firestore protocol.
- The transport establishes receipt of a token on the local radio path. The current backend continues to authenticate based on possession plus participant consent. Neither older compatible clients distributing their tokens nor custom token relay is prevented by this client change.
- Android 12+ requests Nearby Devices permissions on demand. Older Android requires Location permission for BLE scans. Cliperoo does not collect location data. Physical NFC and BLE testing remains pending. BLE capability and a real debug transport are available in Proximity Diagnostics.

## V3 checkpoint 4

- Account Manager uses normal Firebase Auth operations. It links email/password to the existing anonymous UID. Account changes cancel an active invitation, detach the prior session, wait for pending writes and verify the loaded UID before publishing the new profile. Sign-out opts out of automatic anonymous recreation. Existing persistent accounts need their own credentials to return.
- The Firestore Inspector reads authorized server and cached profile documents, sanitizes binary fields, and saves validated name and Paper style changes. The active invitation and participant Archive panels use the normal repositories. Reset operations are granular. Account deletion is outside this console.
- An optional emulator build points Auth and Firestore at local endpoints under a separate app/package and uses a demo Firebase project. Production authentication and Firestore configuration were not changed.
- Changed files are the debug account, Inspector and reset panels, session orchestration, Firebase provider/diagnostics and debug build configuration, account-switching unit regression, and backend emulator test.
- See [V3 testing](V3_TESTING.md) for exact launch, Firebase provider configuration and two-phone acceptance instructions.

## V3 delivery verification

- Branch `feat/cliperoo-v3`, stacked on `feat/product-polish-nfc`. Checkpoints `5c2a943` wellbeing console, `ee46715` native responses and faster monitoring, `f82ea23` BLE, and `ff2f3b9` account and Inspector. [Draft PR #4](https://github.com/LucasMare/hermes-hackathon-2026/pull/4)
- The final diagnostics checkpoint adds local per-application cooldowns, a 30-minute quiet-hours bypass, and a reset for stale discovery. It preserves actual notification settings unless the dedicated notification reset is chosen.
- LIVE and DEMO APK builds and unit tests passed. Final LIVE XML records 71 tests and zero failures, errors or skips. Auth and Firestore emulators passed 11 tests. Android 14 simulations passed navigation, native notification action handling, NFC lifecycle simulation, Paper exchange and unconfigured LIVE behavior. Release assembly and Android lint passed in an isolated JDK 17 build. Lint reported zero errors and nine warnings.
- Configured LIVE debug APK is `app/build/outputs/apk/debug/app-debug.apk` under the repository root. SHA-256 `b6afe9cf74ff15ca60fa615ce516bbe581a439a7a6926b1e4f808c4664fa9f93`.
- Device acceptance remains open. ADB listed no phones during V3 checks. Test Android account UI against the isolated backend, real NFC and BLE on two phones, and Android foreground behavior and event delivery. The current backend can validate token possession and mutual consent. It cannot certify radio proximity or reject a custom relay. Follow [V3 testing](V3_TESTING.md).
- Production Firestore rules and authentication configuration were left untouched. Production exchanges remain blocked by its deployed rules. Enable Email/Password only through the project owner. The pre-existing untracked lockfile was preserved.

## V3.1 · Expressive Clipper notifications

This update starts from V3 commit `7267023` on `feat/cliperoo-v3`. The current Android LIVE debug APK is `app/build/outputs/apk/debug/app-debug.apk` under the repository root.

### Delivery policy

- **Intentionality** uses reconstructed Android foreground sessions. It can ask during the first eligible opening at any strain. Subsequent openings qualify within 45 seconds if it is the third distinct same-app opening in five minutes, a return 10–120 seconds after leaving that app, or a return after at least 30 minutes. Openings less than 10 seconds apart are deduplicated.
- **Wellbeing** can send a gentle note at five minutes and a stronger note at ten minutes of an uninterrupted selected-app session. Evaluations use the five-to-ten and ten-to-fifteen-minute windows, with one timed note per session. A recent selected-app visit and rising strain also allow a Restless, Frustrated or Exhausted escalation. The Paper algorithm is unchanged.
- **Companion** covers morning greetings, positive observations, recovery, humor, reflection, evenings and a recently completed LIVE CLIP. It uses recent non-selected app foreground activity or screen activation within two minutes, an interactive unlocked screen, and no selected-app visit within five minutes. Positive observations require an observed 30-minute gap. Recovery uses a measured decrease, and real completed CLIPs have a one-hour opportunity. Companion messages are silent and avoid repeating a topic on the same day. Every third day of the year is silent for companion messages.
- **Shared scheduling** allows five unsolicited notifications per local day. Companion delivery can use at most two of the first three daily slots, preserves the last two for contextual alerts, and is spaced at least six hours apart. Contextual alerts have a 30-minute shared gap. Companion messages also wait 30 minutes after any delivery. A silent companion note does not restart the contextual gap. Questions for the same app wait 60 minutes. The last 32 deliveries preserve budget, deduplication and recent dialogue through restart. Dialogue selection excludes the last eight lines where alternatives exist. Quiet hours respect the existing 22:00–08:00 preference. All unsolicited delivery is suppressed while Cliperoo is visible.
- **Responses** use immutable, one-shot Android actions with a per-notification token and a ten-minute expiry. Something specific pauses questions about that app for 60 minutes. Taking a break and No idea pause unsolicited alerts for 30 minutes. Replies replace the card silently, expire after two minutes and do not spend a daily slot. Actions and usage data stay local.
- **Migration** preserves the master switch and quiet-hours setting. Intentionality and wellbeing are enabled by default when the master switch is on. Casual messages default off for existing installs with saved preferences and on for fresh installs after consent.

The opted-in foreground service still checks openings roughly every five seconds and reconciles every 15 seconds while interactive. WorkManager retains its 15-minute periodic request. Delivery depends on Android usage event timing, permissions, channel and OEM scheduling. The thresholds are product defaults, not user-configured limits or scientific cutoffs.

### Test on a phone

1. Install in place with `adb install -r app/build/outputs/apk/debug/app-debug.apk`. Complete onboarding, grant Usage Access and notifications, select an app, enable Intentionality questions and start faster habit checks.
2. In Settings → Developer tools → Notifications reset the cooldowns and daily budget, then re-arm the first-opening question. Open a freshly started session of the selected app with Cliperoo in the background. Expand the notification and answer from Android’s shade. A silent reply replaces the question. Use **Send intention question** again for each remaining response.
3. Use the Restless, Frustrated, Exhausted, Positive, Casual and Recovery buttons to verify Android rendering. Manual tests use a separate notification ID and do not affect real cooldowns or budgets. Use the synthetic five-minute, ten-minute, repeat-openings and recovery scenarios to inspect policy outcomes without posting or altering Android history. Developer Tools also exposes live decisions, the last response, category cooldowns and a timed quiet-hours bypass.
4. For an automatic wellbeing timing check, disable intention questions, open a fresh selected-app session and observe the five-minute note. Use the synthetic ten-minute scenario to check stronger wording without waiting for a second notification in that same session. For an automatic companion check, enable casual messages and test outside selected apps while using the phone.

### Scope

Changed files are in the wellbeing notification policy, local checkpoint and response storage, Android service/worker integration, alert Settings, debug notification console and tests. The app shell records only the timestamp of an already-confirmed LIVE CLIP for companion dialogue. No Firebase, proximity, Archive, Paper rendering, sticker, or historical snapshot implementation changed.

### Verification

- LIVE/LIVE `assembleDebug testDebugUnitTest` passed, with 74 unit tests and zero failures or skips.
- Android 14 Robolectric smoke passed in both hybrid and unconfigured LIVE builds. The native notification test pressed all three choices, checked that the reply card was silent and action-free, and replayed a second action from the original card to confirm it was ignored. The Android same-ID update behavior is documented in [Android notification updates](https://developer.android.com/develop/ui/compose/notifications/create-notification#Updating).
- Release assembly and Android lint passed in an isolated JDK 17 build. Lint reported zero errors and nine warnings. The release DEX does not contain the new Developer Tools controls.
- No physical handset appeared in `adb devices -l`. Timing and actual system-shade appearance still need handset acceptance.
- The debug APK signature verified. SHA-256 `ab21023d084b32836c7fdcd1f3162dac06d758e163a01a66cad9327faa167d3b`.

## V3.1.1 · Stability fixes

- **BLE**. The V3-to-V3.1 diff contains no BLE, proximity UI, invitation, or consent change. The deployed production Firestore ruleset `89b7c332-8613-45a8-bd29-c24d36fa552c` was retrieved read-only and matches `firestore.rules` byte for byte. It allows the current finish and photo schema, superseding the older production-rule blocker above. The reported phone failure could not be reproduced because ADB listed no devices. Inspection found terminal radio errors left the attempt active, the discovery timeout could overwrite its error, and already-queued callbacks could outlive a paused transport. The patch stops failed attempts, scopes callbacks and timeout to the resumed attempt, detects an adapter shutdown, and distinguishes advertising, scanning, GATT discovery, token transfer and invitation-sync errors. It keeps the existing UUIDs and short-lived token-read protocol, mutual consent and Firestore rules. There is no separate BLE challenge-response protocol in this baseline.
- **BLE verification**. LIVE debug assembly and targeted BLE token and NFC APDU tests passed. Physical discovery, NFC-disabled or NFC-less phones, radio/permission retry, repeated exchanges, peer previews and both Archives still need two-device acceptance.
- **Paper draft**. Editor controls previously mutated the shared saved profile immediately. The old leave dialog only navigated away. Entering the editor now copies the saved profile and placement lists into a controller-owned draft. Save publishes it after authorized LIVE acknowledgement or saves the DEMO profile locally. Cancel keeps the draft. Don’t save drops only the draft. The editor uses live wellbeing and Archive state separately, and Sticker Studio protects assets referenced by the last saved Paper. DEMO uses LocalJsonStore. LIVE uses the existing Firestore transaction and Android persistent document cache. A failed LIVE save keeps the draft open for retry. [Firestore Android cache](https://firebase.google.com/docs/firestore/manage-data/enable-offline)
- **Paper verification**. LIVE debug assembly and two draft regressions passed. The tests cover discard and local reload, sticker placement and seal edits, archive preservation, continued wellbeing changes, cloud write gating, failed save and explicit successful save through the in-memory Firebase backend. Device and production-profile checks remain pending.
- **Cancellation**. The terminal cancel path previously put successful cancellation in the session’s persistent shared error field, so Paper/Archive views and navigation could show it again. The session now publishes a separate consumable notice keyed by the closed invitation. Both the local cancel command and remote observation use the same guarded transition. The lifecycle-aware CLIP snackbar consumes it once. Later invite creation clears any unhandled notice. Expiry and backend failures still use the existing error paths. Closing the invitation removes the composition that owns NFC/HCE and BLE.
- **Cancellation verification**. Targeted LIVE invitation lifecycle tests passed for local cancel, observed remote cancel, stale observation, and creating and canceling a new invitation. The Android smoke flow also exercises cross-tab dismissal.
- **Final verification**. LIVE/LIVE assembly passed with 77 unit tests and zero failures or skips. Android 14 Robolectric passed the two smoke runs, including Paper discard/save and draft retention on Cancel, Bluetooth-off error and idle retry, cancellation across tabs, and existing NFC and notification checks. Auth and Firestore emulator tests passed 11 of 11. Android lint passed with zero errors and nine warnings.
- **Physical verification**. The signed LIVE APK installed in place on the Samsung SM-G996B with `adb install -r`. Android reported a successful cold launch and the existing first-install timestamp was retained. The phone stayed locked and only one handset was attached, so in-app device interaction and physical BLE/NFC exchanges remain pending.
- **Release checkpoint**. Backup `backup/v3.1-before-3-fixes` points to `03d69fe`. Fixes are `7696fbf`, `7753121`, and `4b196ac` on `feat/cliperoo-v3`. The updated APK is `app/build/outputs/apk/debug/app-debug.apk` under the repository root. SHA-256 `b3cb16f22d6d56f67775c745aecd87d5c252d91b6192e2804f1a14f20c5a799d`.
- **Backend and next step**. Production’s Archive index and photo exemptions match the repository configuration, as do the current security rules. No Firebase changes are required by these fixes. For the next acceptance pass, use two unlocked phones. With NFC disabled, use Host by Bluetooth and Join by Bluetooth. If it fails, record the sanitized Bluetooth stage and invitation-sync error from Proximity Diagnostics. Then check both consent screens and Archives, and repeat once using NFC.

## BLE lifecycle and peripheral diagnostics

- **Baseline and finding**. Based on teammate commit `47b782a`. That patch already disconnected and closed its GATT client. It also tried restarting advertising after disconnection and called the hidden GATT cache refresh API. Source inspection found that a host could wait indefinitely for service-registration or advertising callbacks, and separate attempts did not share an ownership boundary or scan-start budget. These are confirmed implementation defects. The original intermittent adapter-reset symptom and the separate Nothing Phone failure have yet to be captured with stage logs.
- **Transport**. Each attempt owns its scanner, advertiser callbacks, GATT resources, and queued work under one main-looper generation. A new attempt or a local reset invalidates the old one before cleanup. Cleanup unregisters the original callbacks, disconnects clients and connected peers, clears server services, and closes the GATT resources. Duplicate/late callbacks are ignored. Active requests clean up on adapter loss and reacquire fresh handles on STATE_ON. A transient failure gets one retry after 1.5 seconds, and local discovery admits at most four scan starts per rolling 30 seconds. Android scan throttling stops the attempt and asks for a wait. Cliperoo never resets the system radio.
- **Hosting**. The host waits for successful GATT registration and the advertising success callback before reporting nearby readiness. Initialization has a ten-second deadline capped by invitation expiry. The legacy connectable payload contains one 128-bit service UUID and flags, with no device name or TX power. The 16-byte invitation token fits in the default ATT read response and remains in the characteristic, with the original UUIDs and consent protocol. An advertiser is probed directly and the multi-advertising flag is diagnostic. Existing guest mode is available on scanners that cannot host. The Firebase creator and BLE host roles are unchanged pending evidence of a capability limitation. [Android BLE advertising](https://developer.android.com/reference/android/bluetooth/le/BluetoothLeAdvertiser) · [Android GATT server](https://developer.android.com/reference/android/bluetooth/BluetoothGattServer)
- **Diagnostics**. Settings → Developer tools → Proximity Diagnostics displays device, adapter state, permissions, owned resources and recent stages. **Copy diagnostics** includes the last 100 timestamped entries, exact Android callback status codes and exception class names. It omits invitation tokens, peer addresses, Firebase UIDs and credentials. **Reset BLE transport** releases Cliperoo’s local resources. **Cancel server invitation** is separate and ends the Firebase flow.
- **Verification**. LIVE/LIVE assembly passed with 82 unit tests. Tests cover ownership, exact-once cleanup, a failed cleanup step, asynchronous hosting order, Bluetooth state transitions and throttling. Android 14 simulations passed, including original scan callback cleanup, stale callback rejection, NFC and unconfigured LIVE. Lint passed with zero errors and nine warnings.
- **Physical evidence**. Installed in place on the Samsung SM-G996B running Android 15. One real exchange reached Firebase create accepted, GATT registration status 0, connectable legacy advertising success, host connected status 0, characteristic read status 0, advertising and server cleanup, peer preview and Firebase completion. The partner was not attached to ADB. Partner Archive UI, five consecutive exchanges, physical OFF/ON recovery, Pixel and Nothing Phone acceptance remain unverified. Next, reproduce hosting on Nothing and share the copied diagnostics after one attempt.
- **APK**. `app/build/outputs/apk/debug/app-debug.apk` under the repository root. SHA-256 `d3222146829425135f35774985e393c88d877b064fb788116fbf7c2dba5d5084`. Firebase implementation, rules and configuration are unchanged.

- **Samsung role-switch follow-up**. The first handset build (`8a43332`) also scanned and connected as guest twice in the same process, without an adapter restart. Both GATT discovery callbacks returned status 0 and found the invitation characteristic. Android accepted both read requests and delivered neither read callback before timeout. Both client attempts disconnected and closed, with one bounded retry between them. The other phone’s model and server-side read logs are unknown. The final APK restores the teammate’s 200 ms pre-discovery and 50 ms pre-read delays, now canceled with the owning attempt. It keeps the public GATT API and passed the LIVE build again. This timing adjustment needs physical retesting. On the peer, capture whether the host characteristic read callback ran and whether `sendResponse` returned true before diagnosing the missing guest callback.

## V3.2 checkpoints

- **A · Stickers**. The editor offers saved photo assets and collected stickers alongside newly imported photos. Existing placed art remains readable. The default bundled tray and permanent seal controls are hidden. Direct drag and sliders both edit normalized placements in the existing draft. Added an optional bounded scale for legacy placements, with tests for draft isolation and save. Production needs the updated rules before writing non-default legacy scale.
- **B · Paper designs**. Classic, Notebook, Grid, Dotted, Vintage and Blueprint use the shared renderer. The color wheel previews changes and applies to the draft, with accessible Hue, Saturation and Brightness sliders. The optional RGB color and design are stored in the Paper and in frozen snapshots. Legacy tones still render, and the color field is omitted when unused. LIVE assembly and unit tests passed, including cloud and local round trips for a colored dotted sheet with a photo.
- **C · Living Clipper**. Settings offers appearances plus native notifications, notifications only, or no interventions. Appearances require explicit Android overlay permission, Usage Access and faster habit checks. The existing foreground service owns one passive top-right window. It checks foreground transitions about every 350 ms while a window is visible, removes it on screen-off or permission loss, and respects Android’s touch obscuring opacity. It remains visible for about five seconds plus a 250 ms exit, with accessibility timeout and reduced-motion support. INTENTION remains a native notification. Contextual wellbeing and occasional selected-app companion messages can appear as overlays through the same cooldown, deduplication and daily budget. Settings → Developer tools → Living Clipper tests four dialogue types and mood artwork without counting against production limits. LIVE assembly and JVM regressions passed. Physical touch-through and multi-device checks remain pending.
- **D · CLIP and Archive**. Normal Paper screens have no permanent seal. Each participant can offer one sticker already placed on their current Paper, or share none. The peer and own frozen previews show the offer before confirmation. Archive ownership is derived only from the completed offer or a legacy collected seal. New Papers remain editable after exchange. The Archive filters folder names locally, case-insensitively and in existing order. The existing NFC and BLE transports were left alone. See [Archive migration](archive-migration-v32.md) for the read-only inventory, private backup and separately gated reset procedure.
- **Delivery schedule**. Intentionality remains native and is eligible for 45 seconds after the first monitored opening, the third opening within five minutes, a return after 10–120 seconds, or after a break of at least 30 minutes. Wellbeing reminders use one continuous-session opportunity, gentle at 5–10 minutes and stronger at 10–15, plus existing strain escalation. Contextual interventions share a persisted 30-minute cooldown and intention questions also have a 60-minute per-app gap. The Specific, Break and Unsure actions pause further eligible intervention for 60 minutes for that app, 30 minutes globally, and 30 minutes globally respectively. The daily maximum is five, with at most two companions, six hours between companion messages and two daily slots reserved for contextual messages. Casual messages do not start a contextual cooldown. Every third calendar day by day-of-year is quiet for companions. Optional quiet hours remain 22:00–08:00 local. Passive deliveries count once through the same policy. An intentionality action remains available only through the native notification.
- **Verification**. LIVE/LIVE and DEMO/DEMO assembly and 89 JVM tests passed. Android 14 Robolectric smoke checks passed in DEMO and unconfigured LIVE, including draft discard and save, custom color persistence, gift preview, Archive search and restart. Firestore emulator passed 13 tests, including maximum-size legacy exchange, new bounded gifts and colors, immutability, authorization and replay checks. Emulator inventory and backup reported one invitation and zero completed events in the last test fixture. Lint reported zero errors and nine existing warnings. The LIVE release assembled and contained an inert Developer Tools stub.
- **Samsung check**. Installed without clearing data on the SM-G996B running Android 15. With the optional overlay permission enabled, faster habit checks active and YouTube selected, a delayed debug appearance opened one top-right window. A tap inside that window reached YouTube's search action. The window cleared on timeout, app switch and screen-off. The final LIVE APK also installed and launched. Automated and debug checks did not cover a physical production-triggered appearance, permission revocation during display, Pixel or Nothing behavior, or a two-phone NFC/BLE exchange with V3.2 rules. Android limits foreground detection to observable app transitions and may suppress overlays on protected screens.
- **APK**. `app/build/outputs/apk/debug/app-debug.apk` under the repository root. SHA-256 `922ff36059a4faffc9bcb2ec4326e9b58f902329a1c87fa8bd24d297d67c70c0`.
- **Production next step**. Review and approve the bounded `firestore.rules` diff for `hermes-hackathon-3ad7a`. The update permits new design values, optional RGB color and sticker scale, and a single frozen gift reference. Indexes, Auth configuration and production data were left alone. Test with two V3.2 clients after rules deployment is approved, since older clients may omit fields that must match the frozen snapshot during finalization. No Archive reset is needed. The starting commit is retained at `backup/pre-v3.2`.

## V3.3 checkpoints

- **A · Living Clipper**. The passive window uses higher permitted opacity, a 62 dp Clipper and a higher-contrast paper panel. Questions use the same passive artwork and a separate, adjacent window for controls. The answer updates the bubble without opening Cliperoo, and only the active production question can store a cooldown. Native wellbeing and companion notices remain available. Native intentionality notices have been removed. The LIVE build and policy regressions passed.
- **Temporary cadence**. `InterventionTiming.active` selects `presentation`. Change it to `conservative` and rebuild to restore V3.2 cadence with V3.3's delivery channels. The presentation preset waits seven seconds after a qualifying opening, allows questions through the first minute, counts three openings within five minutes, and allows session reminders at two and five minutes. It enforces two minutes between any automatic interventions, five minutes between same-app questions, ten minutes between companion messages, twelve contextual and four companion deliveries per local day. The existing response pauses remain sixty minutes for that app after Something specific and thirty minutes globally after the other two answers. Quiet hours remain 22:00–08:00 when enabled. Passive, unanswered and replied-to windows use five, fourteen and two-and-a-half seconds respectively, plus the exit animation and any accessibility timeout extensions.
- **B · Paper gestures**. Drag, pinch and twist update the existing temporary draft. The gesture handler measures movement on the stationary Paper, hit-tests the topmost rotated sticker, and re-anchors when fingers are added or removed. Scale is 0.5×–2×, and sticker centers remain reachable inside the Paper. Tap the Paper to deselect or use Remove selected sticker. Manipulation sliders have been removed from the Paper editor. Image crop controls and the Paper color picker are unchanged. LIVE assembly and the geometry and draft tests passed.
- **C · Paper-only exchanges**. The editor imports through Android Photo Picker and places cropped photos directly in the draft. The saved and collected shelves, offer picker and reward copy are gone. Referenced photos and legacy placed stickers still render. Existing account asset stores, archived snapshots and older seal and gift payloads are left intact. New CLIPs use the existing neutral `signature=none` format with no gift field. The rules, NFC, BLE, authorization and atomic consent stay unchanged. Firestore emulator passed fourteen cases including a Paper-only exchange, and the deployed ruleset `bed5dd48-4250-46c6-9fcb-bca846709499` matches the tested repository file. No Firebase deployment or Archive reset is required.
