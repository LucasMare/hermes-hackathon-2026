# Release gates

For the three-destination application, use the [current device acceptance checklist](HANDOFF.md#physical-acceptance). The gates below record the earlier integration baseline.

## Gate A — every merge (required)
- `./gradlew assembleDebug testDebugUnitTest` succeeds (report exact results).
- Install APK; app launches without Firebase configuration; no crash navigating Home / Paper / CLIP / Archive / Apps.
- Edit name, Paper design, custom color and sticker placements. Select apps without a time-limit screen. Simulate unwanted usage and recover. Create demo CLIP. Both snapshot papers visible. Edit live paper: old archive unchanged. Restart: profile, selection and archive persist. Demo indicators visible.
- No unintended shared contract edits or secrets. No simulated data labeled live. No new unrelated features.

## Gate B — real monitoring
- Permission missing → clear unavailable state, no false penalties. Permission granted → selected-app usage counted, unselected ignored. Open target app, use it, return; state updated from real events. Recovery works after elapsed time away, not app launches. Repeated refresh doesn't double-count. Test session boundary, missing events, device restart, clock/time-zone change, app switching, history gap. Test deterministic engine independently. No raw usage upload. Background notification claims only if tested; WorkManager is not real-time.

## Gate C — real social
- Two distinct anonymous auth UIDs on two phones. Different paper designs. QR/manual invite, both consent, exact frozen snapshots. Both archives show the same event, each viewer-relative. Signature exchange recorded and available to recipient. Live edit does not alter snapshot. Restart and reload cloud archive. Third user cannot read event; expired/replayed/self/duplicate exchange blocked. No credentials exposed. If no internet, explicit failure; no mock success. Firebase emulator rule tests pass.

## Gate D — full demo
- Real monitoring and live social enabled independently and together; verify default demo still works. Test app on two phones with internet. Keep last verified APK. Demo fallback labeled and presentation honest. Record what works and what remains unverified. Do not claim actual doomscroll detection, scientifically proven impact, true physical proximity, or instantaneous background monitoring.
