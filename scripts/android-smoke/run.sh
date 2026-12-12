#!/usr/bin/env bash
# Run in a temporary project so Android simulation dependencies and config stay out of the APK.
set -euo pipefail
cd "$(dirname "$0")/../.."
work=$(mktemp -d)
echo "Simulation reports and screenshots: $work/app/build"
mkdir -p "$work/app" "$work/gradle"
cp gradlew gradle.properties *.gradle.kts "$work/"
cp -R gradle/wrapper "$work/gradle/"
cp -R app/build.gradle.kts app/src "$work/app/"
cp scripts/android-smoke/*Test.kt "$work/app/src/test/java/com/cliperoo/app/"
cd "$work"
cat >> app/build.gradle.kts <<'GRADLE'

android.testOptions.unitTests.isIncludeAndroidResources = true
dependencies {
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
}
tasks.withType<Test>().configureEach {
    systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
    maxHeapSize = "2g"
}
GRADLE
./gradlew --no-daemon --max-workers=3 testDebugUnitTest --tests 'com.cliperoo.app.*SmokeTest' -Pcliperoo.usage=LIVE -Pcliperoo.social=DEMO
./gradlew --no-daemon --max-workers=3 testDebugUnitTest --tests com.cliperoo.app.SmokeTest --tests com.cliperoo.app.OnboardingSmokeTest -Pcliperoo.usage=LIVE -Pcliperoo.social=LIVE
