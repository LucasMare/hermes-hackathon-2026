# Social Integration Guide (Agent 04 -> Integration Lead & UI)

This document describes the live Firebase social backend implemented on `feat/social`, how to set up Firebase, and the minimal wiring needed in `core/` and `ui/` to expose two-device Let's CLIP in LIVE mode.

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
Install `firebase-tools` globally (`npm i -g firebase-tools`), then run:
```bash
cd firebase-tests
npm install
cd ..
firebase emulators:exec --only firestore "npm --prefix firebase-tests test"
```
This tests unauthenticated denials, profile privacy, rejection of private wellbeing fields, self-CLIP rejection, third-party hijack prevention, expired invite rejection, one-party confirmation denial, snapshot spoofing rejection, atomic `clipEvents` creation, archive privacy, and completed event immutability.

## 3. Minimal Proposed Changes for Integration Lead (`core/`)
`FirebaseSocialGateway` already implements `com.cliperoo.app.core.SocialGateway` without modifying `core/Models.kt` or `core/Contracts.kt`.

To expose real-time consent previews, QR rendering/scanning, cancellation, received signature stickers, and loading/error state in `AppController` and `CliperooApp`:

### A. `AppGraph.kt`
Keep DEMO as the default or gate LIVE behind an explicit mode toggle:
```kotlin
val liveSocial: SocialGateway = FirebaseSocialGateway.create(context)
```
When `app/google-services.json` is absent, `FirebaseSocialGateway.create(context)` returns a gateway whose `createInvitation`/`signIn`/etc. throw `SocialException.NotConfigured` instead of crashing app startup or silently falling back to `DemoSocial`.

### B. Proposed `Contracts.kt` / `AppController.kt` Extensions
Coordinate these additions in `core/`:
1. Separate live identity & archive storage from `LocalJsonStore` (`cliperoo_local_v1`) so demo and live data never mix.
2. On entering LIVE social mode:
   - Call `val liveProfile = social.signIn(localProfile)` (reuses existing Firebase Anonymous UID if already signed in, or creates a new one and initializes `users/{uid}`).
   - Call `social.loadArchive(liveProfile)` and derive received stickers via `receivedStickersFromArchive(archive)`.
   - On live Paper/name/signature edits, call `social.saveProfile(liveProfile)`.
3. For two-device **Let's CLIP**:
   - **Host (Creator)**:
     - Call `val invite = social.createInvitation(liveProfile)`
     - Render QR via `QrMatrixEncoder.encodeToBitmap(ClipQrCodec.encodePayload(invite))` and show `ClipQrCodec.formatManualCode(invite.code)` as manual fallback.
     - Collect `firebaseSocialGateway.observeInvitation(invite.code)` to show `InvitationState` (switches from `OPEN` to `JOINED` when the friend joins, displaying `otherSnapshot(liveProfile.id)` for explicit consent!).
   - **Guest (Joiner)**:
     - Launch QR scanner via `rememberLauncherForActivityResult(QrScannerSupport.createContract()) { result -> ... }` (check `QrScannerSupport.hasCameraFeature(context)` and camera permission, falling back to manual code text input if unavailable or denied).
     - Normalize scanned/typed input with `ClipQrCodec.parseCode(input)`.
     - Call `social.joinInvitation(code, liveProfile)` and collect `firebaseSocialGateway.observeInvitation(code)` to display `otherSnapshot(liveProfile.id)` for explicit consent.
   - **Both Parties Confirm**:
     - Both review the exact frozen `InvitationState.otherSnapshot(uid)` and tap Confirm -> `social.confirmInvitation(code, liveProfile)`.
     - When `InvitationState.status == InvitationStatus.COMPLETED`, reload `social.loadArchive(liveProfile)` and unlock `receivedStickersFromArchive(archive)` in the Paper sticker selector (never deleting the sender's original signature).
   - **Cancel**:
     - Call `firebaseSocialGateway.cancelInvitation(code, liveProfile)` before completion.
4. **Error Handling**:
   - Catch `SocialException` and surface `e.message` in UI state; **never** fall back to `DemoSocial.simulateClip` when a live call fails.

## 4. Security & Product Limitations
- **Reinstall / Clear Data**: Anonymous Firebase Auth credentials are stored locally by the Play Services / Firebase SDK. Uninstalling the app or clearing app storage loses access to that anonymous UID unless account linking (e.g., Google/Email) is added later.
- **No Proximity Proof**: A QR code or 16-character manual code proves possession of the invitation token, not physical proximity.
- **Account Deletion**: `FirebaseSocialGateway.deleteAccount(profile)` deletes `users/{uid}` and the anonymous Firebase Auth user. Shared immutable `clipEvents/{eventId}` documents remain intact for the other participant; dual-party redaction of shared archive events would require a trusted Cloud Function if needed later.
- **No Wellbeing Data in Cloud**: Behavioral strain, condition, selected distracting apps, and screen-time metrics are never written to Firestore.
