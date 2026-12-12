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
| PaperSnapshot | copy of paper + participant name/id/signature, no usage metrics |
| ClipEvent | unique stable ID, timestamp ms, own and other snapshots in viewer-relative order |

`LocalStore` loads/saves local demo state; real data owner may introduce separate store with explicit migration. `WellbeingGateway.read` currently synchronous for simple demo. For Android queries, perform on worker thread or propose suspend contract to lead. `simulate` is DEMO only. `SocialGateway` is suspend and uses explicit create/join/confirm/load; no fake data for live operations. The invite's code is opaque. Both participants confirm the exact frozen snapshot version. A completed event must be derived from both confirmed snapshot payloads, with server-validated participant IDs and expiry. `loadArchive` maps canonical participants to viewer-relative `own` and `other`.

Controller currently handles local demo only. Integration agent must add live sign-in/save/invite/join/confirm/refresh with UI state (loading/error/invite code, consent preview, archive). Agree on this extension before UI agent implements live screens. A backend can finish independently with its own tests/fakes while default app still runs. UI must never directly call Firebase or compute behavior scoring. Real and demo archive entries must be isolated by mode.

For shared state changes: propose data shape, reason, affected files, migration, tests. Lead merges before other branches rebase/merge. Received stickers can be derived from completed archive signature IDs and offered in editor; do not delete sender's original.
