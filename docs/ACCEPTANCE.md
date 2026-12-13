# Release gates

Use the [submission handoff](HANDOFF.md) for current build and signing commands.

## V4.3 device acceptance

- Update a known LIVE installation in place and verify its account, current Paper, selected apps and historical memories survive. Confirm the branded cold launch and the first tap on Paper, including while Archive is loading. Use a separate test account for first-time onboarding, optional permission denial and searchable app selection.
- On two phones, check NFC and BLE from Clip-it. Reopen or cancel discovery, rename a profile, and check expiry. With an extra phone, verify same-name peers remain separate and selection stays explicit. Complete a mutual exchange with and without a sticker offer and open both private Archives.
- Verify LIVE Release shows read-only diagnostics through the Settings title shortcut. Keep write and simulated intervention controls on LIVE Debug.

## V4.2 device acceptance

- Cold-launch Cliperoo and verify the supplied logo appears. Leave for another app, then resume Cliperoo and verify the same desk returns directly.
- Open the tray and compare the sheet edges and a sticker above the tray while expanding and collapsing it. Cancel Remove all once. Confirm it, then use Discard and Don’t save to restore the placements. Verify the received-sticker picker and an existing memory still contain their assets.
- With both phones running V4.2 against compatible Firebase rules, use different Clipper materials and different device sizes. Compare each owner's desk to the same frozen Paper in CLIP and Archive, including its proportions, stickers and Clipper expression. Confirm, change each owner's live material, and reopen both memories.

## V4.1 paired device acceptance

- Install the same LIVE build on both phones and use a backend with the V4.1 rules and indexes. With Bluetooth on, press Clip-it on both phones and hold them near each other. Complete one exchange without offers and another with offers. On each phone, expand both Papers and close with Back. Verify the offers and confirmations remain in place. Change an offer after the first confirmation, then confirm again on both phones and open both Archives.
- Repeat with Bluetooth off and NFC on. Hold the backs together for several seconds to give the automatic reader and card slots time to align. Verify Cancel stops discovery, then start again. With three phones, match the displayed nearby labels before selecting. Record the resulting phone roles from Developer Tools and repeat the historical Nothing-to-Samsung GATT read in both directions.
- Make two Papers with more than 20 placements, including repeated photos, and complete a CLIP. Reopen the frozen Papers after editing the originals. Check photos and received stickers still render and the notebook bounds stay fixed when the editor tray opens. Test the desk, cabinet, meeting and Settings transitions with reduced motion enabled and disabled.

## V4 device acceptance

- Install the signed LIVE debug APK in place. Confirm the same account, current Paper, selected apps and historical memories survive. Confirm the notebook, paper holes, material selector, Settings, Clip-it and both bottom destinations fit at the handset's font size.
- Open a fresh Paper draft from an empty area and from a sticker. Check the same sheet geometry while the tools are shown and collapsed. Import and crop a photo, then drag, pinch and rotate it. Verify Save, Don’t save and Cancel independently, including ongoing wellbeing changes.
- In Settings, enable Living Clipper and start faster habit checks. Use a selected app with no active response pause. Observe a real automatic appearance under normal timing. Answer one question, ignore another and check app switch, lock, timeout, touch-through and process-restart behavior. Developer previews help isolate Android window failures.
- With two phones on the same compatible Firebase backend, exchange without offers over BLE and repeat with offers. Test NFC where supported. Change an offer after the first confirmation, then confirm again on both phones. Check both Archives and the received-sticker tool. Repeat without restarting Bluetooth, switch roles, and record the precise result of the Nothing-host/Samsung-guest read.
- Filter real folders by partial case-insensitive name, open a memory, edit the original live Paper and re-open the archived snapshot. Check old accounts and memories before approving rollout.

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
