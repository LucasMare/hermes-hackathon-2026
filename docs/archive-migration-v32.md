# V3.2 Archive migration and optional reset

V3.2 can read existing profiles, invitations and Archives. The rollout needs the revised Firestore rules. An Archive reset is unnecessary. Existing memories and collected stickers remain available, including legacy seal artwork on historical sheets. New exchanges use an optional frozen gift and leave the old signature field neutral. The indexes are unchanged.

## Read-only inventory and backup

Run on a workstation using an existing Google Cloud identity authorized to read this project. The tool uses Firestore document reads and prints collection counts. The manifest contains exact document paths, including invitation IDs, so keep it private. The backup includes frozen Papers and sticker bytes. Both outputs are created with owner-only permissions and refuse to replace an existing file. Keep them on encrypted local storage with restricted access. No Cloud Storage, billing upgrade or Firebase administrator credential in the app is needed. [Firestore document listing](https://firebase.google.com/docs/firestore/reference/rest/v1/projects.databases.documents/listDocuments)

```bash
gcloud auth login
python3 scripts/archive-inventory.py --project hermes-hackathon-3ad7a \
  --output "$HOME/cliperoo-v32-archive-inventory.jsonl"
python3 scripts/archive-inventory.py --project hermes-hackathon-3ad7a --backup \
  --output "$HOME/cliperoo-v32-archive-backup.jsonl"
```

The exact reset candidates are the `clipEvents/{id}` entries in the inventory. The report lists `clipInvitations/{code}` separately for review. Keep those invitations as terminal records for replay protection. For a future cutover, allow open invitations to expire according to their server TTL or have a participant cancel them. Leave `users/{uid}`, Firebase Auth, personalized Papers, sticker files and device wellbeing preferences outside the reset.

## If an Archive reset is explicitly approved later

1. Pause exchanges during the cutover. Re-run the inventory and backup, then verify both counts and the backup checksum before changing data.
2. Materialize archive-derived gifts and older collected stickers into a participant-private durable inventory first. Use the peer’s frozen gift or legacy seal for each recipient. Store bounded photo assets separately from profile documents, deduplicate by sticker ID and authorize each inventory by recipient UID. V3.2 does not need or deploy this collection. Until this retention step is implemented and verified for both participants, keep the old events.
3. Rehearse on the Firestore emulator using a sanitized copy. Verify that only the reviewed `clipEvents` paths would be deleted. Apply the exact reviewed manifest using a workstation administrator and Firestore write preconditions based on each recorded `updateTime`. Abort on any changed or new document. Keep terminal invitation documents, user accounts and profiles.
4. Reload Archive from the server with Settings → Developer tools → Application Reset → Reload cloud Archive, or sign out and back in with linked credentials. A successful reload replaces only the current account’s local Archive list. Check the preserved collections and live Paper on both devices.
5. For rollback, restore only missing reviewed Archive documents by their original paths from the typed JSONL backup using create-only administrative writes. Keep the original `createdAt`, participants, images and frozen fields. Rehearse an empty-record and a partial-restore case in the emulator before proceeding. Reload each device’s Archive from the server.

No shared project documents were inventoried or changed in this development pass. Production counts require the read-only workstation command above. Normal V3.2 app startup performs no Archive mutation.
