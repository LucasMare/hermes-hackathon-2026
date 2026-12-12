# Post-integration acceptance

## Clipper alerts

The old JobService was never registered or scheduled. Foreground reads explicitly suppress notifications and no UI requested POST_NOTIFICATIONS. WorkManager 2.10.0 now owns one unique 15-minute periodic request. Apps → Contextual Clipper notifications opts in. On Android 13+ grant the system permission. If previously denied, allow notifications and the Clipper Wellbeing Updates channel in Android settings. Grant Usage Access separately and select at least one app.

LIVE evaluates real events off the main thread. The UI and worker serialize checkpoint updates. Only rising strain at RESTLESS or above can alert while Cliperoo is away. There is a two-hour cooldown and no repeat at the same or lower tier until recovery. The private checkpoint retains last sent time and mood. Quiet nights default to 22:00–08:00 local and can be disabled. These affect notifications only. DEMO never schedules contextual alerts. Android Doze, vendor restrictions and force-stop can delay or prevent checks. There is no exact delivery promise.

In debug builds the Apps test action sends a separate test ID even during quiet hours or in DEMO, subject to OS permission and channel settings. Check the shade outside Cliperoo and tap to return Home. Disable permission and verify feedback. On a real phone check repeated selected-app use, cooldown across restart, recovery, missing Usage Access and denial. JVM tests do not establish OS delivery.

## Real-time CLIP

The backend exposed a callbackFlow, but the shell only read invitations on button presses. The app now collects one invitation flow while its lifecycle is STARTED. Metadata events distinguish server acknowledgement from cache and pending writes. The collector stops on cancellation, completion, expiry, replacement or backgrounding. Resume reattaches the current code. Listener errors retry with bounded backoff. Each side still taps Confirm. Completion reloads the server archive and checks the matching immutable event before showing success.

Test two distinct anonymous accounts. Create on A, scan and join on B, verify A sees B without refresh, confirm in either order and compare Archives. Repeat with cancellation, expiry, a network interruption, navigation and background/resume. An active code is memory-only during an application process. A process kill requires rejoining or creating an invitation. Completed events reload from the cloud.

## Sticker Studio

Paper → + Create sticker uses Android's Photo Picker and the AndroidX system document fallback. No broad gallery permission or original upload. Pick one still image (up to 20 MiB and 100 megapixels), pinch, drag and choose a cut, border and thickness. API 28+ ImageDecoder applies orientation and targets at most 1536 pixels on the longest side. Fresh ARGB renders discard source metadata. Lossless PNG output steps down from 256 to 72 pixels as needed to meet 32 KiB. Unused designs live in a private local collection of 24 per identity. Only placed designs synchronize. Select a thumbnail, place it, adjust its axes, scale or angle, and optionally choose it as the seal. Removing the current photo seal resets it to moon. Save live profile changes explicitly.

A Paper holds up to eight placements total, at most four photo cutouts. A photo seal uses the first photo in that immutable Paper, with the string photo in the existing signature field. Content hashes identify thumbnails on device. Exchanged photo seals are available from the participant's Archive. Finished image bytes are embedded in each snapshot. Local JSON uses base64. Firestore uses Blob, never public URLs, local paths or Storage. Removing the source, collection item or live placement leaves existing snapshots unchanged.

Existing Papers omit photos and remain readable. Update both clients before exchanging images. Old clients cannot display the new photos and could discard them when editing a live profile. Existing production rules reject new photo fields until approved deployment. The rules enforce byte type and length, counts, geometry, field allowlists, participants and immutable consent. They cannot decode pixels or prove a client stripped metadata. A malformed image from another client may be unreadable. Keep using trusted test partners. Five field overrides exclude the nested photo arrays from indexing. No billing change.

### Payload budget and production change

The structural field limits reserve 144 KiB for one binary Paper and 304 KiB for the combined CLIP document including metadata. The Firestore protobuf regression uses four 32,768-byte payloads, four predefined stickers, long names and IDs. It measured 131,850 bytes per Paper and 265,000 bytes for the complete event fixture. The tests enforce the budgets. Rules enforce the constituent lengths and counts rather than computing serialized document size. The binary cap excludes base64 expansion in local JSON.

Review with `git diff feat/final-integration...HEAD -- firestore.rules firestore.indexes.json`. The diff adds the optional photos list, validates the nested fields and the photo seal, and exempts image arrays in users, clipInvitations and clipEvents. The archive index, participant restrictions, expiry, immutability and atomic completion predicates are unchanged. Test locally before deployment. Both older and current clients can still exchange bundled stickers. Do not deploy before explicit owner approval.

```bash
npm --prefix firebase-tests install
firebase emulators:exec --project cliperoo-rules-test --only firestore "npm --prefix firebase-tests test"
# Only after approval
firebase deploy --project hermes-hackathon-3ad7a --only firestore:rules,firestore:indexes
```
