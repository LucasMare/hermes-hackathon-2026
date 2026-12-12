# Social Integration Guide (Agent 04 -> Integration Lead & UI)

This document describes the live Firebase `ConsentGateway` implementation on `feat/social`, how to configure Firebase, and how the integration lead activates live social independently of wellbeing mode.

## 1. Firebase Project Setup (Required for LIVE Mode)
Default DEMO builds work **without** any Firebase configuration (`app/google-services.json` is optional; `com.google.gms.google-services` is only applied when `app/google-services.json` exists).

To enable LIVE social on devices:
1. Create a Firebase project at <https://console.firebase.google.com/>.
2. Register an Android app with package name `com.cliperoo.app`.
3. Download `google-services.json` and save it to `app/google-services.json` (git-ignored; never commit it or service account keys).
4. In Firebase Console -> **Authentication** -> **Sign-in method**, enable **Anonymous**.
5. In Firebase Console -> **Firestore Database**, create a Firestore database in production mode.
6. Deploy the security rules and index config from the repo root:
   ```bash
   firebase deploy --only firestore:rules,firestore:indexes
   ```

## 2. Running Firestore Security Rules Tests (Firebase Emulator Suite)
Install `firebase-tools` (`npm i -g firebase-tools`), then run:
```bash
cd firebase-tests
npm install
cd ..
firebase emulators:exec --only firestore "npm --prefix firebase-tests test"
```
This tests unauthenticated denials, profile privacy, rejection of private wellbeing fields, self-CLIP rejection, third-party hijack prevention, expired invite rejection, one-party confirmation denial, snapshot spoofing rejection, atomic `clipEvents` creation, archive privacy, and completed event immutability.

## 3. Activating Live Social in `AppGraph` / `MainActivity`
`FirebaseSocialGateway` implements `com.cliperoo.app.core.ConsentGateway` (`Mode.LIVE`).

1. **Preserve DEMO fallback when unconfigured**:
   `AppGraph(context)` defaults both `usageMode` and `socialMode` to `Mode.DEMO`, so the default APK launches and works without `app/google-services.json`.
2. **Independent LIVE social activation**:
   Check `FirebaseClientProvider.isConfigured(context)` (or switch explicitly when live social UI is enabled) and wire `AppGraph` independently of `usageMode`:
   ```kotlin
   val useLiveSocial = FirebaseClientProvider.isConfigured(applicationContext) // and live social UI flag
   val graph = AppGraph(
       context = applicationContext,
       usageMode = Mode.DEMO, // or Mode.LIVE independently
       socialMode = if (useLiveSocial) Mode.LIVE else Mode.DEMO,
       liveSocial = if (useLiveSocial) FirebaseSocialGateway.create(applicationContext) else null
   )
   ```
   - Never silently switch from `Mode.LIVE` back to `DemoSocial` on runtime/network errors.
   - If `FirebaseSocialGateway.create(context)` is called when Firebase is not configured, it does not crash construction; all live gateway methods throw `SocialException.NotConfigured` explicitly.

## 4. `SocialSession` + `ConsentGateway` Flow (UI Integration)
Collect `controller.session.state` (`SocialStatus`) and invoke `controller.session` suspend methods from a main-thread coroutine:

1. **Sign in & Load Archive**:
   - Call `controller.session.signIn()` before editing live Paper or calling `saveProfile()` / `refreshArchive()`.
   - `FirebaseSocialGateway.signIn(seed)` reuses the existing Firebase Anonymous UID if already signed in and loads or initializes `users/{uid}`, returning a `Profile` with the Firebase UID (separate from `LocalJsonStore`).
   - Call `controller.session.refreshArchive()` to populate `controller.state.value.archive`.
   - Derive received signature stickers with `receivedStickersFromArchive(state.archive)` (do not remove the original owner's signature).
2. **Host (Creator)**:
   - Call `controller.session.create()`, which sets `session.state.value.code`.
   - Render QR via `QrMatrixEncoder.encodeToBitmap(ClipQrCodec.encodePayload(code))` and display `ClipQrCodec.formatManualCode(code)` for manual fallback.
   - Call `controller.session.refreshPreview()` (or collect `firebaseSocialGateway.observeInvitation(code)` to auto-trigger `refreshPreview()` when the partner joins).
3. **Guest (Joiner)**:
   - Launch QR scanner via `rememberLauncherForActivityResult(QrScannerSupport.createContract()) { result -> ... }` (check `QrScannerSupport.hasCameraFeature(context)` and camera permission; offer manual code input fallback whenever camera/permission is unavailable).
   - Parse scanned or typed input with `ClipQrCodec.parseCode(rawInput)`.
   - Call `controller.session.join(code)` and then `controller.session.refreshPreview()`.
4. **Mutual Consent & Completion**:
   - Display `preview.own` and `preview.other` (`ConsentPreview`) from `session.state.value.preview`. If `preview.other == null`, show "Waiting for friend to join".
   - When the user explicitly taps Confirm, call `controller.session.confirm(shownPreview)`.
   - `FirebaseSocialGateway.confirm(preview)` atomically verifies **both** `preview.own` and `preview.other`, authenticated participants, and expiry on Firestore before recording consent and creating `clipEvents/{code}` on the second confirmation.
   - Note: `confirmInvitation(code, profile)` throws `UnsupportedOperationException` in `Mode.LIVE` because it cannot bind both displayed snapshots.
   - Refresh `controller.session.refreshPreview()` and `controller.session.refreshArchive()` for server results.

## 5. Security & Product Limitations
- **Reinstall / Clear Data**: Anonymous Firebase Auth credentials are stored locally by the Firebase/Play Services SDK. Uninstalling the app or clearing app storage loses access to that anonymous UID unless account linking is added later.
- **No Proximity Proof**: A QR code or 16-character manual code proves possession of the invitation token, not physical proximity.
- **Account Deletion**: `FirebaseSocialGateway.deleteAccount(profile)` deletes `users/{uid}` and the anonymous Firebase Auth user. Shared immutable `clipEvents/{eventId}` documents remain intact for the other participant; dual-party erasure of shared archive events would require a trusted Cloud Function.
- **No Wellbeing Data in Cloud**: Behavioral strain, condition, selected distracting apps, and screen-time metrics are never written to Firestore (`users/{uid}` rules explicitly reject extra fields).
