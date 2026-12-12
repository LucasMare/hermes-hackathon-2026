# Architecture
Single Android Gradle module; Kotlin 2.0.21, AGP 8.7.3, checked-in Gradle 9.6.0 wrapper, JVM target 17, compile/target 35, min 28. Deliberately pinned, not latest. Source root `app/src/main/java/com/cliperoo/app`.

- `core/Models.kt`, `Contracts.kt`: shared immutable data shapes and gateway interfaces. Lead owns changes.
- `core/AppController.kt`: single observable UI state, local edits, gateway orchestration. Lead owns; extend live operations with coroutine error/loading state and persistence. No cloud calls in composables.
- `core/AppGraph.kt`: dependency wiring; lead owns independent demo/live choices. CliperooModel in MainActivity owns the activity-scoped controller, selects BuildConfig modes and retains edits across rotation. The default uses live Android monitoring and enables live social when app/google-services.json is present. See MVP_VERIFICATION.md.
- `ui/`: design agent; consumes controller; owns all composables and assets. Basic tabs already available, not Navigation Compose (avoid adding dependency unless needed).
- `wellbeing/`: monitoring agent; pure strain calculation + Android UsageStats adapter. Local only. Use mock source in tests. Real processing off main thread; coordinate API change if necessary.
- `data/`: social agent owns new live Firebase files; existing LocalJsonStore is the demo persistence boundary (coordinate schema changes). DemoSocial remains available.
- `app/build.gradle.kts`, root Gradle, `AndroidManifest.xml`, MainActivity: lead coordinates all changes.
- `firestore.rules`, `firebase.json`: social agent. Participant-only rules and local emulator tests are included. Deployment is separate.

The starter stores profile + selected apps + wellbeing + demo archives in private SharedPreferences JSON. For MVP this avoids DataStore dependency; migrate to DataStore only if necessary, with stable identity and backwards-compatible data handling. Live and demo identities/archive must not mix. Use independent environment selection, not a fake event after a live error. Keep mock data demonstrably labeled.
