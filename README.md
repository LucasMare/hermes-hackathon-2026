# Cliperoo
Collect memories, not screen time.

Start with [START_HERE.md](START_HERE.md). This is a runnable-intended native Android starter, not a finished production app. The initial local demo deliberately has no external credentials or network dependencies at runtime. Gradle dependencies must be downloaded at first build. Generated mascot artwork is included.

## Quick commands (after wrapper setup)
`./gradlew assembleDebug testDebugUnitTest`

`adb install -r app/build/outputs/apk/debug/app-debug.apk`

## Status
Demo: local profile, selected apps, paper editor, signature, simulated mood and recovery, local simulated CLIP, immutable-in-content snapshots, local archive persistence. Live Android usage, Firebase accounts, QR exchange and push/local reminders are future assigned tasks. No Android build has been executed in the packaging environment. See docs/ACCEPTANCE.md.
