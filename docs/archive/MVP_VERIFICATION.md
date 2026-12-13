> Historical checkpoint. For current setup and acceptance, see the [README](../../README.md) and [handoff](../HANDOFF.md).

> Historical integration checkpoint. See [current verification](POST_INTEGRATION.md) for the updated APK and device results.

# Cliperoo combined debug build

**Local integration branch** — `feat/final-integration` from `origin/main` at `19d55d8`. Local main was left unchanged. The two original untracked files are committed on `backup/pre-final-19d55d8` at `1590ff6`. No remote writes or Firebase deployment.

## What this APK runs

`app/build/outputs/apk/debug/app-debug.apk` is a **HYBRID** build. Android usage monitoring is LIVE. Social is DEMO because app/google-services.json is absent. The mode banner and simulated friend identify this on screen. Android package com.cliperoo.app, minimum API 28, target 35. APK Signature Scheme v2 verified with apksigner. The packaged launcher, usage permission, camera and internet declarations were checked with aapt.

SHA-256 `b435afb2762c9819955ebe89069f96614fcaf1e6f62cdb481dc93a33f6391950`

Install with `adb install -r app/build/outputs/apk/debug/app-debug.apk` on a test phone with a compatible signing key. Keep app data. In Apps select distracting applications and grant Cliperoo Usage Access through Android settings. Return to Cliperoo to refresh. The first successful sample establishes a baseline. No real-time background notification job is scheduled. Elapsed recovery is evaluated on resume, manual refresh and changes to selected applications.

## Integration and results

| Check | Result |
|---|---|
| UI merge 1c26178 from origin/ui 0380dc0 | Clean, 10 JVM tests passed |
| Wellbeing merge a0c9f79 from origin/feat/wellbeing 3c0c56b | Clean, 36 passed |
| Social merge 71d32cd from origin/feat/social d229c8e | Clean merge. Kotlin compilation failed at FirestoreSocialBackend.kt lines 106 and 144. Applied the preserved patch as 3100b24 and passed 51 tests |
| Final mode matrix | All four combinations of LIVE and DEMO compiled and passed the same 55 JVM tests each. Generated BuildConfig fields checked. LIVE social here had no credentials |
| Default forced rebuild | 43 tasks executed, 55 debug tests passed, zero failures or skips |
| Release JVM tests | 55 passed, zero failures or skips |
| Firestore emulator | 6 passed using Node 22, Firebase CLI 14, rules-unit-testing 4 and Firebase JS 11. No deployed project involved |
| Android lint | JDK 25 failed inside lint. JDK 17 temporary source copy passed with zero errors and seven warnings covering five pinned versions, Compose parameter order and allowBackup |
| Android 14 UI simulation | Passed in a temporary Robolectric 4.14.1 and Compose test harness on JDK 17. Tested the hybrid banner, five tabs, editing a name, scrolling to preview and confirm a demo CLIP, one saved memory, rotation-style recreation, closing and relaunching the activity, and restored name and Archive. Forced LIVE without configuration showed an explicit error and no demo button. These separate tests are outside the 55-test suite |
| Physical phone | ADB listed no devices. No Android emulator executable or KVM device. No connected tests or production Firebase handshake |

The Gradle wrapper is 9.6.0. The repository requests a Java 25 daemon and targets JVM 17. On this workstation the default Java lacks a compiler. The working local command is below. Use a full JDK and SDK Platform 35.

```bash
export JAVA_HOME="$HOME/Android Studio/android-studio/jbr" ANDROID_HOME="$HOME/Android/Sdk"
env 'ORG_GRADLE_PROJECT_org.gradle.java.installations.auto-detect=false' \
    'ORG_GRADLE_PROJECT_org.gradle.java.installations.fromEnv=JAVA_HOME' \
    GRADLE_OPTS=-Dorg.gradle.daemon=false ./gradlew assembleDebug testDebugUnitTest
```

Append `-Pcliperoo.usage=DEMO -Pcliperoo.social=DEMO` for fully simulated operation. Both properties accept LIVE or DEMO independently. Omit usage for real monitoring. Omit social for configuration-based selection. Forcing social LIVE with no configuration reports a sign-in failure without generating local events.

## Functionality and boundaries

- **Shell and customization** — MainActivity retains the controller in an AndroidViewModel. Welcome completion survives relaunch. The five tabs use the contributor screens. Clipper wears the chosen signature seal, so the existing profile choice customizes both Clipper and Paper without a new account field. The demo preview and saved friend share one definition.
- **Usage** — The installed-app catalog is loaded off the UI thread. UsageStats reads run on IO. Availability messages use the gateway diagnostics. Tests use synthetic events for selected apps, interrupted sessions, repeated openings, recovery, idempotency, history and clock handling. No user time limits, schedules or app locks. Duration is a heuristic and cannot establish intent.
- **Persistence** — Tests round-trip production local profile, archive, selection and checkpoint JSON including fractional strain. Live account reload, exchanged seals and frozen Papers are tested with a shared in-memory social backend. These tests do not establish device storage durability after a reboot. Explicitly save live profile changes. Unconfirmed invitations and unsaved live changes can be lost on process death.
- **Social** — The host creates a code and QR. The guest scans or enters the code and taps Join. Both refresh to inspect the two candidate snapshots and explicitly confirm. Refresh status and Archive to load the completed event. The demo friend is local. Anonymous authentication, camera, cross-phone connectivity and deployed Firestore remain unverified.
- **Privacy** — Only public Paper content, names, signatures, participant identifiers and exchange metadata enter the social payload. Package lists, events, strain, mood and screen time remain local. The emulator checked participant-only reads, atomic completion, immutable events, expiry, self-join, duplicate codes, nested private fields and spoofed snapshots. Host Papers require an accepted join before guest read. The guest claims using arrayUnion with a rules-validated UID. No runtime network capture was performed.
- **Compatibility** — Core models, gateway signatures and local JSON keys remain unchanged. The cloud limit is eight placements, matching the eight unique editor choices. Nested sticker validation at the former 24-placement limit exceeded the Firestore evaluation budget. Full eight-sticker profile saves and two full Papers passed. Review any preexisting cloud data with more than eight placements before deploying. Only org.json was added for JVM serialization tests beyond merged dependencies.

## Enable Firebase on two devices

1. In the intended Firebase project register the Android app `com.cliperoo.app`. Download its Android configuration to `app/google-services.json`. This file is ignored. Never add a service account file.
2. In Authentication → Sign-in method enable Anonymous. Create the default Cloud Firestore database in production mode. Anonymous account access may be lost after reinstall or clearing storage.
3. From the repository root, with the Firebase CLI installed and the project owner signed in, run the commands below. Check the target project and review existing rules before deployment. Deployment replaces active rules and may change indexes.
4. Rebuild with both flags LIVE and install the new APK on both devices. The previously built hybrid APK does not change when the JSON file is added.

```bash
npm --prefix firebase-tests install
firebase emulators:exec --project cliperoo-rules-test --only firestore "npm --prefix firebase-tests test"
firebase login
firebase deploy --project YOUR_PROJECT_ID --only firestore:rules,firestore:indexes
./gradlew assembleDebug testDebugUnitTest -Pcliperoo.usage=LIVE -Pcliperoo.social=LIVE
```

## Change inventory

The merges brought in the UI screens, design components, wellness engine, Android adapters, Firebase gateway, QR codec, emulator project and contributor test suites. Integration changes after the merges include the following files.

- Build and startup — .gitignore, app/build.gradle.kts, AndroidManifest.xml and MainActivity.kt
- Controller and persistence — SocialSession.kt, DemoSocial.kt, FirestoreSocialBackend.kt, LocalJsonStore.kt, SocialModels.kt and WellbeingCheckpointStore.kt
- UI — CliperooApp.kt, IntegrationCards.kt, PaperCanvas.kt, AppsScreen.kt, ClipScreen.kt, HomeScreen.kt, OnboardingScreen.kt and PaperEditorScreen.kt
- Validation — FinalIntegrationTest.kt, firestore.rules, firebase-tests/package.json and firebase-tests/firestore.rules.test.mjs
- Handoff — README.md and docs/{ARCHITECTURE,CONTRACTS,MVP_VERIFICATION,SOCIAL_INTEGRATION,TASKS,VERIFICATION,WELLBEING}.md

## Remaining acceptance

Follow [ACCEPTANCE.md](../ACCEPTANCE.md). On a test phone verify permission denial, grant, selected versus unselected activity, away time, repeated refresh, process restart and reboot. On two distinct UIDs check camera refusal and manual entry, both consent orders, identical event IDs, received signatures, later Paper edits, offline failure and server reload. Test both live gateways together before representing the build as a verified two-device MVP.
