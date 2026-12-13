> Historical checkpoint. For current setup and acceptance, see the [README](../../README.md) and [handoff](../HANDOFF.md).

# Cliperoo — start here (share the entire ZIP)

**Goal:** four developers, one Android app, a runnable checkpoint after every task.

## 0. What is included
A Kotlin/Compose starter project with generated paperclip art, a local persistent demo profile, paper/sticker editor, distracting-app selection, simulated mood changes/recovery, a clearly labeled local CLIP with a demo friend, and historical snapshots. Real monitoring, Firebase, QR and notifications are intentionally not implemented yet. No APK is included. The Android SDK/Gradle are not available in the creation environment, so the first Android build must be verified by the integration lead. No credentials are included.

## 1. One person only: integration lead
1. Extract the ZIP. Open the **cliperoo-team-kit** folder in a terminal (not its app subfolder).
2. Install Android Studio (https://developer.android.com/studio), Android SDK Platform 35, build tools and platform tools using SDK Manager. Set Gradle JDK to JDK 17. Linux/Windows/macOS supported; use a real Android phone for monitoring. Enable USB debugging.
3. Generate the missing official Gradle wrapper (not bundled because the creation environment could not download its binary). On Linux/macOS, run `bash scripts/bootstrap-gradle.sh`. On Windows use `powershell -ExecutionPolicy Bypass -File scripts/bootstrap-gradle.ps1`. These download Gradle 8.9 from the official distribution server or use an already installed Gradle 8.9. Alternatively, generate the wrapper with an existing Gradle 8.9 installation: `gradle wrapper --gradle-version 8.9 --distribution-type bin`. On Windows use `gradlew.bat` afterwards. Do not copy an unknown wrapper binary from a random source.
4. Open this folder in Android Studio, let it sync. Run `./gradlew assembleDebug testDebugUnitTest` (Windows: `gradlew.bat assembleDebug testDebugUnitTest`). Run the app on a real device. If needed, give Codex `agents/01-integration.md` immediately to fix setup. No team member should fork a broken foundation.
5. Create an EMPTY private GitHub repo. In this directory:

```bash
git init -b main
git add .
git status
git commit -m "Initialize Cliperoo shared starter"
git remote add origin https://github.com/YOUR-TEAM/cliperoo.git
git push -u origin main
```

Check that local.properties, keys and credentials are not staged. Invite the other three teammates via GitHub Settings → Collaborators. Share the repo URL, not four separate ZIP copies to edit.

## 2. Everyone else
Clone the repository AFTER the lead verifies the starter:

```bash
git clone https://github.com/YOUR-TEAM/cliperoo.git
cd cliperoo
```

| Person | Branch | Paste this file into Codex |
|---|---|---|
| 1 — Integration | `feat/integration` | `agents/01-integration.md` |
| 2 — Design / frontend | `feat/ui` | `agents/02-design.md` |
| 3 — Monitoring / behavior | `feat/wellbeing` | `agents/03-wellbeing.md` |
| 4 — Firebase / social | `feat/social` | `agents/04-social.md` |

Each runs `git switch -c feat/YOUR-BRANCH`, then `codex` from the repo root. Paste the relevant file content, or say **Read AGENTS.md and agents/02-design.md and carry out the assigned task.** (Use your own number.) Codex can read repository files; never give an agent only the isolated role prompt without the project context.

## 3. How to keep an app running after every agent
- UI consumes the controller and demo gateways; design can finish without Firebase or monitoring.
- Wellbeing agent adds a separate real gateway and tests; demo still works when permission is missing or live mode has not been enabled.
- Social agent adds a separate real gateway, Firestore rules and QR/consent logic; no Firebase credentials required for the default demo build.
- Lead wires adapters behind independent switches. Default is DEMO; real usage and real social can be enabled separately. UI must disclose exactly which parts are demo. Live mode must not silently fabricate data on failure.
- Every branch runs `./gradlew assembleDebug testDebugUnitTest` and a physical device smoke test before requesting merge. After every merge, run again on main. If a gate fails, fix before merging more.
- Suggested order: design → wellbeing → social → final integration (implementation can happen simultaneously). Small incremental PRs welcome.

## 4. Each contributor's Git commands
```bash
git status
git diff
git add path/to/changed/files
git commit -m "Implement my assigned feature"
git push -u origin HEAD
```
Create a PR to `main`. Integration lead reviews/merges. Before starting another task, commit local work, then `git fetch origin` and `git merge origin/main`. Never force-push or overwrite another person's code. Use a fresh branch after a merged PR.

## 5. Final demo
Follow `docs/ACCEPTANCE.md`. Two actual Android phones, same Firebase project, internet, permissions granted. Demo fallback must be labeled clearly. Do not claim real-time detection or real social sync unless proven. Keep the last known working APK on a separate device before making final changes.

Read `docs/ARCHITECTURE.md`, `docs/CONTRACTS.md`, `docs/TASKS.md`, `docs/DECISIONS.md` and `docs/FIREBASE.md` for details. See `agents/05-review.md` for independent QA.
