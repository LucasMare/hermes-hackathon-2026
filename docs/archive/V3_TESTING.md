> Historical checkpoint. For current setup and acceptance, see the [README](../../README.md) and [handoff](../HANDOFF.md).

# Cliperoo V3 testing

## Debug console

Open Settings → Developer tools on a debug APK. The production variant omits the console and emulator settings. The Android usage checkpoint and notifications are device-scoped. Switching Firebase identities does not reset those records or Android UsageStats. Sticker collections are keyed by identity. The emulator APK additionally has a separate package and storage namespace.

For manual testing choose a deterioration percentage or a mood preset in Wellbeing. Changes pause automatic evaluation, persist across restart and affect the live Paper. Resume automatic monitoring to return to the real checkpoint. Synthetic inputs drive the same decision engine on a separate timeline and can be cleared independently.

Notifications → Test question posts a native notification. Answer through Android’s notification shade. Refresh diagnostics for the last response, cooldown, current foreground session and WorkManager. Both global and per-application cooldowns are local. Developer Tools can bypass quiet hours for 30 minutes, then normal preferences resume. Faster monitoring is opt-in in Settings and continues while Android allows its visible foreground service. An opening may appear in UsageStats later than the five-second polling interval.

## Isolated Firebase

Start Auth and Firestore on the development computer. Use the same demo project ID as the Android build.

```bash
firebase emulators:start --project demo-cliperoo-v3 --only auth,firestore
```

For a USB-connected device configure both ports with ADB reverse. For the standard Android emulator use `10.0.2.2` instead of `127.0.0.1`.

```bash
adb reverse tcp:9099 tcp:9099
adb reverse tcp:8080 tcp:8080
./gradlew assembleDebug -Pcliperoo.usage=LIVE -Pcliperoo.social=LIVE -Pcliperoo.emulatorHost=127.0.0.1
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The separate package is `com.cliperoo.app.emulator`. Account Manager and Firebase Inspector display **Firebase Emulator · demo-cliperoo-v3**. Emulator connectivity failures stay in the emulator environment. A production APK and emulator APK can coexist. For two phones, repeat the reverse/install commands using each serial with `adb -s SERIAL`.

Run backend tests with:

```bash
npm --prefix firebase-tests install
firebase emulators:exec --project cliperoo-rules-test --only auth,firestore 'node --test --test-concurrency=1 firebase-tests/*.mjs'
```

The JS client test follows anonymous linking, UID preservation, creation of a second account, rejected cross-account read and write, failed credentials, and returning to the original document. Android unit tests also exercise session publication, failed switch preservation and an authorized profile reset with a fixed UID.

## Production prerequisites

The owner can review **Firebase Console → Authentication → Sign-in method → Email/Password**, enable the Email/Password provider and save after approval. Keep the Anonymous provider available for initial accounts. Link the original anonymous account before switching. If Firebase rejects linking, the existing anonymous session is retained. The official SDK docs note a linking issue in some projects. [Android account linking](https://firebase.google.com/docs/auth/android/account-linking)

Existing deployed Firestore rules reject the Paper finish and photo fields. The repository rules and indexes passed the emulator suite. Production still requires separate deployment approval. The production app retains its existing application ID and Firebase project configuration.

## Two-phone acceptance

1. Install the isolated APK on both phones. Confirm Firebase Emulator and use different accounts. Link an anonymous user to an unused email, switch accounts and back, and verify the same UID and restored Paper and Archive. Try wrong credentials and a reset, and check that the other account stays isolated.
2. On compatible phones choose NFC host and join. On a separate run choose Host by Bluetooth and Join by Bluetooth. Android 12+ uses Nearby Devices. Android 9–11 may need Location permission and system Location enabled for discovery. Confirm distinct frozen previews, mutual consent and one immutable entry per Archive.
3. Disable each radio, deny runtime permission, interrupt contact, leave the screen and expire an invitation. Verify recovery or a visible error. The current LIVE client accepts radio tokens. The existing Firestore protocol does not attest physical proximity or prevent a custom relay, and older clients may still distribute their invitation secrets. [Android Bluetooth permissions](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions)
4. Enable faster habit checks, open a selected app, check the last opening on return and stop through the ongoing notification. Trigger each Android notification response while Cliperoo is backgrounded. Compare manual override, recovery and stored sticker placement before and after restart. [Android foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types)
