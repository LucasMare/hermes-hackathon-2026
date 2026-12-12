# Decisions
- Confirmed product: select distracting apps, no configured time limits. Reversible paper/Clipper changes. Social exchange and immutable snapshot content in both archives.
- Chosen implementation: native Android Compose, Firebase (real backend later), QR + manual invite code. Buildable-intended local demo first. No iOS for this hackathon.
- Provisional: edit live paper freely after CLIP; snapshot is the commitment. Ask team before imposing stricter locks.
- Provisional: demo uses local JSON; DataStore optional. Demo strain +30/-25 buttons are illustrations, not validated behavior formula.
- Provisional: live invitation protocol defined in docs/FIREBASE.md must be security tested. The approved frozen visual finish is described in HANDOFF.md.
- No Android SDK/Gradle or network downloads available at packaging time; initial Android build is unverified. Run required gates on lead machine. Pure Kotlin verification recorded in docs/VERIFICATION.md.
