plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The Android client configuration is optional for DEMO and emulator builds.
if (file("google-services.json").exists() && !providers.gradleProperty("cliperoo.emulatorHost").isPresent) {
    apply(plugin = "com.google.gms.google-services")
}

fun gatewayMode(key: String, default: String): String =
    providers.gradleProperty(key).getOrElse(default).uppercase().also {
        require(it in setOf("DEMO", "LIVE")) { "$key must be DEMO or LIVE" }
    }

val usageMode = gatewayMode("cliperoo.usage", "LIVE")
val socialMode = gatewayMode("cliperoo.social", if (file("google-services.json").isFile) "LIVE" else "DEMO")

val emulatorHost = providers.gradleProperty("cliperoo.emulatorHost").orElse("").get().also {
    require(it.matches(Regex("[a-zA-Z0-9.-]*"))) { "cliperoo.emulatorHost must be a hostname or IPv4 address" }
}

android {
    namespace = "com.cliperoo.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.cliperoo.app"
        buildConfigField("String", "USAGE_MODE", "\"$usageMode\"")
        buildConfigField("String", "SOCIAL_MODE", "\"$socialMode\"")
        minSdk = 28
        targetSdk = 35
        versionCode = 8
        versionName = "4.3"
    }
    buildTypes {
        debug {
            if (emulatorHost.isNotEmpty()) applicationIdSuffix = ".emulator"
            buildConfigField("String", "FIREBASE_EMULATOR_HOST", "\"$emulatorHost\"")
        }
        release { buildConfigField("String", "FIREBASE_EMULATOR_HOST", "\"\"") }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}

tasks.register<Copy>("submissionDebugApk") {
    val mode = usageMode.lowercase()
    require(usageMode == socialMode && !providers.gradleProperty("cliperoo.emulatorHost").isPresent) {
        "Submission APKs require matching LIVE or DEMO modes and no emulator override."
    }
    require(usageMode != "LIVE" || file("google-services.json").isFile) {
        "The LIVE submission APK requires app/google-services.json."
    }
    dependsOn("assembleDebug")
    from(layout.buildDirectory.file("outputs/apk/debug/app-debug.apk"))
    into(layout.buildDirectory.dir("outputs/submission"))
    rename { "cliperoo-v4.3-$mode-debug.apk" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    implementation(platform("com.google.firebase:firebase-bom:33.16.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.zxing:core:3.5.4")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("com.google.protobuf:protobuf-javalite:3.25.5")
    testImplementation("org.json:json:20240303")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}
