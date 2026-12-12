# Post-integration acceptance

## Clipper alerts

The old JobService was never registered or scheduled. Foreground reads explicitly suppress notifications and no UI requested POST_NOTIFICATIONS. WorkManager 2.10.0 now owns one unique 15-minute periodic request. Apps → Contextual Clipper notifications opts in. On Android 13+ grant the system permission. If previously denied, allow notifications and the Clipper Wellbeing Updates channel in Android settings. Grant Usage Access separately and select at least one app.

LIVE evaluates real events off the main thread. The UI and worker serialize checkpoint updates. Only rising strain at RESTLESS or above can alert while Cliperoo is away. There is a two-hour cooldown and no repeat at the same or lower tier until recovery. The private checkpoint retains last sent time and mood. Quiet nights default to 22:00–08:00 local and can be disabled. These affect notifications only. DEMO never schedules contextual alerts. Android Doze, vendor restrictions and force-stop can delay or prevent checks. There is no exact delivery promise.

In debug builds the Apps test action sends a separate test ID even during quiet hours or in DEMO, subject to OS permission and channel settings. Check the shade outside Cliperoo and tap to return Home. Disable permission and verify feedback. On a real phone check repeated selected-app use, cooldown across restart, recovery, missing Usage Access and denial. JVM tests do not establish OS delivery.

## Real-time CLIP

The backend exposed a callbackFlow, but the shell only read invitations on button presses. The app now collects one invitation flow while its lifecycle is STARTED. Metadata events distinguish server acknowledgement from cache and pending writes. The collector stops on cancellation, completion, expiry, replacement or backgrounding. Resume reattaches the current code. Listener errors retry with bounded backoff. Each side still taps Confirm. Completion reloads the server archive and checks the matching immutable event before showing success.

Test two distinct anonymous accounts. Create on A, scan and join on B, verify A sees B without refresh, confirm in either order and compare Archives. Repeat with cancellation, expiry, a network interruption, navigation and background/resume. An active code is memory-only during an application process. A process kill requires rejoining or creating an invitation. Completed events reload from the cloud.
