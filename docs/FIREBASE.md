# Firebase setup and verification

Register Android `com.cliperoo.app` in the intended Firebase project. Enable Anonymous Authentication and provision Cloud Firestore. Obtain `app/google-services.json` for that Android client. The file is ignored and contains client identifiers and an API key used to route requests. Authorization is enforced by Firebase Authentication and Firestore rules. Keep service-account keys and signing credentials outside the checkout. See the [Firebase API key documentation](https://firebase.google.com/docs/projects/api-keys).

## Repository configuration

- `firebase.json` binds `firestore.rules` and `firestore.indexes.json` and sets Auth and Firestore emulator ports to 9099 and 8080.
- Profiles in `users` are owner-private. Reads of `clipInvitations` and `clipEvents` are participant-scoped. The rules check expiry, both confirmations and the exact snapshots, and bind atomic event creation to the completed invitation. Unmatched document paths deny access by default.
- The Archive query uses `participantUids` and descending `createdAt`. The index file defines that composite index and exempts large legacy photo and packed Paper fields across profiles, invitations and events.
- This submission changes no schema, rule or index. An existing backend on the integrated V4.3 configuration needs no deployment. Verify the target project's rules and index readiness before using LIVE with a new or older project. For a separately approved deployment to an intended project, use `firebase deploy --only firestore:rules,firestore:indexes --project PROJECT_ID`.

## Emulator checks

From the repository root, with Node.js, npm and the Firebase CLI installed:

```bash
npm ci --prefix firebase-tests
firebase emulators:exec --project demo-cliperoo --only auth,firestore \
  'node --test firebase-tests/firestore.rules.test.mjs firebase-tests/account.emulator.test.mjs'
```

The optional debug Android emulator backend uses `-Pcliperoo.emulatorHost=10.0.2.2` alongside explicit LIVE switches. It uses a separate Android application ID. See [historical setup notes](archive/V3_TESTING.md#isolated-firebase) for the emulator workflow. Use a dedicated test identity and keep personal Firebase account data on its existing installation.
