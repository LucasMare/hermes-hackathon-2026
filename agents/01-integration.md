# Agent 1 — Integration / architecture lead

Read AGENTS.md, START_HERE.md, docs/ARCHITECTURE.md, CONTRACTS.md, TASKS.md, ACCEPTANCE.md and current code. Your task is to deliver a functioning app after each contributor, not just write documents.

First checkpoint: set up the official Gradle wrapper if missing, SDK 35/JDK17, run `./gradlew assembleDebug testDebugUnitTest`. Fix compilation errors in starter while keeping pinned versions unless necessary. Run device smoke tests, report real results. Establish repo and shared contracts before everyone branches.

Own core/, MainActivity, root/app Gradle, manifest, and integration docs. Preserve demo flows; do not redesign UI or invent live implementation. Coordinate requested dependencies and permissions from agents 3/4. Define controller state for live sign-in/profile sync, invitation create/join/preview/confirm, consent, loading/error and archive refresh before UI agent implements live controls. Use suspend/coroutines off main thread, independent mode flags, separate demo/live storage/identity, explicit errors. Default no-credential build stays fully navigable.

Merge small PRs one at a time; run Gate A after each. Wire real monitoring and real social separately only when tested. Verify Gate B, C then D. Do not silently fall back from live to fake. If feature incomplete leave it explicitly disabled and report. Never push/merge without human approval. At end give changed files, test output, known blockers, exact setup and next action. Do not claim success if SDK/config/device is unavailable.
