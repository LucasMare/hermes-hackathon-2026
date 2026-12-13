> Historical checkpoint. For current setup and acceptance, see the [README](../../README.md) and [handoff](../HANDOFF.md).

> **Combined build** — See [MVP verification and Firebase setup](MVP_VERIFICATION.md) for current results. The notes below record earlier checkpoints.

# Packaging verification
Android SDK, Gradle and dependency downloads were unavailable in the packaging environment. APK compilation and device tests are not verified; no APK or Gradle wrapper binary included. Bootstrap scripts are supplied. The lead must run the full build and acceptance gates before assigning parallel development.

Executed standalone Kotlin compiler smoke test on Models.kt, Contracts.kt, DemoWellbeing.kt and DemoSocial.kt: PASS (bounded strain, recovery, snapshot independence, selected-app catalog). Android-specific source, JUnit suite, Compose layout, Firebase, Gradle and device tests were NOT run. Shell script syntax checked with bash -n. This is not a substitute for the Android build gate.

## Integration branch verification

This checkout includes the Gradle 9.6.0 wrapper. Skip the ZIP bootstrap step. The default system Java lacked JAVA_COMPILER and the SDK was not auto-discovered. This workstation used Android Studio JBR 25.0.4.1 and SDK 35 with the existing JVM target 17.

```bash
export ANDROID_HOME="$HOME/Android/Sdk" JAVA_HOME="$HOME/Android Studio/android-studio/jbr"
./gradlew assembleDebug testDebugUnitTest
```

Baseline passed with two tests. Integration tests exercise an in-memory LocalStore and fake live gateways. They do not verify Android JSON persistence, Firebase, UsageStats or Compose. ADB listed no devices and the local SDK has no emulator executable. Install app/build/outputs/apk/debug/app-debug.apk on a connected test phone and complete Gate A including process restart before accepting the branch. Gates B through D remain open.
