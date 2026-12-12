# Cliperoo

Cliperoo is an Android wellbeing app. Select the apps you want to observe. Clipper and your Paper respond to usage patterns and recover with time away. There are no daily budgets or app locks.

See [post-integration acceptance](docs/POST_INTEGRATION.md) for notifications, live CLIP, Sticker Studio, tests and deployment. [Baseline verification](docs/MVP_VERIFICATION.md) describes the earlier combined build. [START_HERE.md](START_HERE.md) describes the original starter kit.

## Run locally

Use Android SDK 35 and the checked-in Gradle wrapper with a full JDK 25 for the Gradle daemon. Kotlin and Java target JVM 17.

```bash
./gradlew assembleDebug testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

By default, Android usage monitoring is live. Grant Usage Access in Android settings. Social exchange is a labeled local demo unless you provide the ignored file `app/google-services.json` and configure Firebase. For the fully simulated demo, build with `-Pcliperoo.usage=DEMO -Pcliperoo.social=DEMO`.
