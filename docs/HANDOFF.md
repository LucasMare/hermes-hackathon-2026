# Cliperoo V4.3 submission handoff

The cleanup starts at integrated V4.3, the merge of PR #7 (`2dcfc06`). Android uses `com.cliperoo.app`, version 4.3, code 8. The build remains a single Android module with independent usage and social switches.

## Builds and signing

Use the [README commands](../README.md#instalare-și-compilare) with JDK 17 and Android SDK 35. The checked-in daemon setting selects JDK 17 for Gradle, which also runs the pinned Android lint successfully. Run mode builds sequentially from one checkout. Gradle stages both debug variants at `app/build/outputs/apk/debug/app-debug.apk`. `submissionDebugApk` copies the result to the corresponding name in `app/build/outputs/submission/` and keeps the previous mode's copy there. It rejects mixed modes and emulator builds and requires the client config for the LIVE debug deliverable. The default development build selects LIVE usage and picks LIVE social when `app/google-services.json` exists, otherwise DEMO social. Explicit LIVE social without its configuration reports an unavailable backend.

To sign a LIVE release, first use the configured Firebase client and assemble the release as shown in the README. Set `ANDROID_BUILD_TOOLS` to an installed SDK Build Tools directory (36.0.0 was used for this handoff) and `CLIPEROO_SIGNING_KEYSTORE` to the authorized local key. Android can update an existing install when the package and signing identity match. Use a single-key store or supply `--ks-key-alias` for the established key. Enter any requested password at the prompt.

```bash
test -f app/google-services.json
./gradlew assembleRelease -Pcliperoo.usage=LIVE -Pcliperoo.social=LIVE
mkdir -p app/build/outputs/submission
"$ANDROID_BUILD_TOOLS/apksigner" sign --ks "$CLIPEROO_SIGNING_KEYSTORE" \
  --out app/build/outputs/submission/cliperoo-v4.3-live-release.apk \
  app/build/outputs/apk/release/app-release-unsigned.apk
"$ANDROID_BUILD_TOOLS/apksigner" verify --verbose --print-certs \
  app/build/outputs/submission/cliperoo-v4.3-live-release.apk
```

Compare the signer fingerprint with the previous distribution APK before installing with `adb install -r`. Fresh clones need the authorized signing material separately to reproduce an update-compatible signed APK. Preserve app data and stay on the same Firebase project to retain anonymous account access. See the [Android signing reference](https://developer.android.com/tools/apksigner).

## Runtime and support

- Guided setup explains permissions and lets users select apps. Local wellbeing processing drives Paper recovery, optional Living Clipper overlays and contextual notifications. Reflection questions run in the overlay. See [wellbeing](WELLBEING.md).
- Clip-it uses NFC reader/card slots or a BLE rendezvous. Transport roles are chosen automatically. Firestore binds both confirmations to the frozen Papers and any explicitly offered stickers. Historical Papers retain their legacy rendering and snapshots preserve the captured geometry, material and mood when those fields exist. See [architecture](ARCHITECTURE.md) and [shared contracts](CONTRACTS.md).
- LIVE Debug includes Settings → Developer Tools for synthetic usage, overlay previews, account actions, Firestore inspection and write controls, and transport tests. The release Settings title shortcut (five quick taps) opens read-only diagnostics. The synthetic participant comes from the DEMO social adapter and is unreachable through the normal LIVE flow.
- The previous unexpected nearby participant was not reproduced. The picker receives transient names from BLE, and account data was not identified as the cause. Treat a repeated incident as a device acceptance case.
- V4.3 uses the same Firestore configuration as the integrated baseline. See [Firebase setup](FIREBASE.md) for fresh projects and emulator commands.

## Submission validation

| Check | Result |
| --- | --- |
| LIVE Debug and LIVE Release | Both assembled on JDK 17. LIVE JVM tests passed, 129 of 129. |
| DEMO Debug without Firebase client config | Assembled in a separate source copy. DEMO JVM tests passed, 129 of 129. The saved LIVE Debug APK kept its original hash. |
| LIVE Debug and LIVE Release lint | Zero errors. Five debug warnings and six release warnings for SDK-gated permission flags, portrait orientation, a Compose modifier parameter, backup configuration and the release monochrome launcher icon. Gradle also reports deprecations. |
| Packaged release | Signature verified with the previous V4.3 handset certificate. APK inspection found the read-only diagnostics and excluded the privileged debug classes. |
| Firebase and device scope | Repository Firebase files are unchanged. No emulator rerun or deployment was needed. No ADB devices were attached for this pass. |

## Device acceptance

Use the [acceptance checklist](ACCEPTANCE.md) with two phones on the same compatible Firebase project. Confirm a known existing account and Archive still open after an in-place update. Then run NFC and BLE exchanges with mutual consent and a sticker offer, and check that cancelling or reopening discovery retires old rows. The last V4.3 handoff records a fresh-install timestamp after a signed install whose cause was unresolved. Confirm account retention on the handset before distribution. Older observations and test results are in the [development history](archive/DEVELOPMENT-HANDOFF.md).
