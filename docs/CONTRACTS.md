# Shared contracts (source code is canonical)
Read `core/Models.kt` and `core/Contracts.kt` before coding. Coordinate changes through integration lead.

| Field | Meaning |
|---|---|
| WellbeingState.strain | 0 = relaxed, 100 = maximum strain; clamp |
| WellbeingState.condition | 100 - strain; 100 is smooth paper |
| WellbeingState.available | false = unknown/unavailable; never treat as increased strain |
| Paper.style | bundled style identifier (cream/sage/rose) |
| Sticker.id | bundled sticker identifier, not arbitrary remote URL |
| Sticker.x/y | normalized position, 0..1, rendered consistently |
| Sticker.rotation | degrees |
| Profile.id | local UUID in demo; Firebase UID in live, keep separate |
| PaperSnapshot | copy of paper + participant name/id/signature and optional bounded visual finish, no usage metrics |
| ClipEvent | unique stable ID, timestamp ms, own and other snapshots in viewer-relative order |

`LocalStore` loads/saves local demo state; real data owner may introduce separate store with explicit migration. `WellbeingGateway.read` currently synchronous for simple demo. For Android queries, perform on worker thread or propose suspend contract to lead. `simulate` is DEMO only. `SocialGateway` is suspend and uses explicit create/join/confirm/load; no fake data for live operations. The invite's code is opaque. Both participants confirm the exact frozen snapshot version. A completed event must be derived from both confirmed snapshot payloads, with server-validated participant IDs and expiry. `loadArchive` maps canonical participants to viewer-relative `own` and `other`.

The default shell selects live monitoring and uses demo social only when Firebase configuration is absent. Both modes have independent build overrides. The additive controller API below is available for live integration. Existing models, gateway signatures and demo JSON remain unchanged.

For shared state changes: propose data shape, reason, affected files, migration, tests. Lead merges before other branches rebase/merge. Received stickers can be derived from completed archive signature IDs and offered in editor; do not delete sender's original.

## Integration handoff

- **UI** — Keep collecting `controller.state` for profile, selection, wellbeing and archive. Use each gateway's mode separately. When usage is unavailable, show unknown status and a permission/help action instead of interpreting mood. For live social collect `controller.session.state` and launch session methods from a main-thread coroutine. Disable actions while loading, show errors, gate editing on signedIn and call signIn before saveProfile or refreshArchive. Save explicitly before leaving the editor. Session and unsaved live edits are activity-scoped.
- **CLIP** — Call create() or join(code). The app shell observes the current code automatically while started. Display the opaque code, expiry and both frozen Papers from preview. A missing other means wait. Only an explicit consent action calls confirm(shownPreview). Completion automatically reloads the Archive after server acknowledgement. Confirmation alone never adds a memory. Use archive.other.signature per event for received stickers.
- **Social** — Implement ConsentGateway, including preview(code) and confirm(preview). The original confirmInvitation(code, profile) cannot bind both displayed snapshots. Reject that path if unsafe. Freeze candidate payloads at create/join, invalidate the invite if they change, and atomically verify both exact snapshots, authenticated participants, expiry and consent on the server. Return the authenticated UID from signIn, never the transient seed ID. Throw on failure. Never return demo events. Coordinate Firebase, scanner, INTERNET and conditional configuration with lead before enabling.
- **Wellbeing** — Keep read synchronous. The controller serializes live reads on IO on resume, manual refresh and selection changes. Persist live checkpoints separately and handle missing history and unavailable access. Only selected package IDs are shared across modes. Coordinate PACKAGE_USAGE_STATS and settings UI before enabling. The availability card uses AndroidWellbeingGateway.latestSnapshot to distinguish permission denial from history gaps.

V4.1 keeps the previous inline Paper format readable. Larger Papers and repeated photo placements use an additive `packed` map with one bounded binary bank, an ordered key/length table, and compact placement records. Capacity is 440 KiB of unique image data within a 448 KiB estimated Paper budget, up to 24 distinct assets and 64 placements. Firebase rules limit the bank and validate placement ranges and references. The client also checks exact bank framing and PNG limits before decoding. Both invitation and event documents can hold two maximum Papers. Use a matching V4.1 client on each phone when exchanging a packed Paper.


## Visual exchange

Create and join freeze the current Paper with its visual finish. V4.2 adds optional `appearance` to the snapshot only. It holds logical notebook width and height in dp and the owner's selected `material` (`wood` or `plastic`). The existing finish supplies the frozen expression. Keep both fields in snapshot equality checks, server transaction payloads and viewer-relative events. Existing snapshots without appearance retain the prior sheet template and Plastic Clipper where a finish was recorded. Earlier snapshots without a finish remain readable. Changing a live material or screen size applies to the next invitation. Offer changes only change the gift and still invalidate both confirmations. See [the release handoff](HANDOFF.md).
