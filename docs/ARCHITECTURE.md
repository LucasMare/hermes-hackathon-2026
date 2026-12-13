# Architecture

Cliperoo uses a single Android module with Kotlin, Jetpack Compose, Material 3 and manual dependency injection. The pinned wrapper is Gradle 9.6.0 and the daemon and compiler target use JDK/JVM 17. The Android compile and target SDK are 35, with min SDK 28.

- `core/` defines models and gateway contracts. The activity-scoped controller coordinates local persistence, Paper drafts and the social session. The graph selects the usage and social adapters independently from the build modes.
- `ui/` renders the desk, Paper, Clip-it and cabinet in Compose. The same viewer renders frozen preview and Archive geometry. Scoped photo selection and the editor support reusable artwork and independently transformed placements.
- `wellbeing/` consumes Android UsageStats locally. The strain engine and persisted checkpoints drive recovery and Clipper's mood. A foreground service coordinates Living Clipper windows and contextual notifications, and WorkManager handles periodic checks when enabled. See [wellbeing](WELLBEING.md).
- `nfc/` implements the HCE invitation and BLE discovery and transfer. Clip-it selects complementary roles while active. A short-lived token is handed to the social session.
- `data/` contains the private JSON store, DEMO adapters, Firebase client and Firestore repositories. Firebase Auth supplies the LIVE identity. Firestore binds participant consent to immutable snapshots. LIVE errors are surfaced to the user and local DEMO state is independently labeled. See [Firebase setup](FIREBASE.md) and [contracts](CONTRACTS.md).
- `app/src/debug` adds privileged support tools and the Compose preview samples. `app/src/release` supplies read-only diagnostics. See the [handoff](HANDOFF.md) for builds and device checks.
