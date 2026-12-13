> Historical checkpoint. For current setup and acceptance, see the [README](../../README.md) and [handoff](../HANDOFF.md).

# Task board (lead updates)
| ID | Owner | Deliverable | Gate |
|---|---|---|---|
| I0 | Lead | Build starter, establish repo, shared contracts | APK launches, local demo works |
| D1 | UI | Polish all tabs, art, onboarding/editor, archive | Demo works end-to-end |
| W1 | Wellbeing | Real selected-app usage and testable recovery | Real history on Android + no permission handling |
| S1 | Social | Firebase auth, rules, QR invite, consent, snapshots | Two real participants, security tests |
| I1 | Lead | Independent mode wiring, real UI operations | Demo and live gates pass |
| QA | All | Regression/security review, two device demo | docs/ACCEPTANCE.md |

Parallelize D1/W1/S1 after I0. Keep a working demo in every branch and after every merge. If time runs out: skip notifications, custom art animations, draggable positioning and extra accessories; prioritize real monitoring and two-phone exchange.

## Final integration checkpoint

UI, monitoring and social are merged on feat/final-integration. The default APK uses live Android monitoring with local demo CLIP when Firebase configuration is absent. See [MVP verification](MVP_VERIFICATION.md) for mode overrides, tests and remaining device gates. No deployment or push has been performed.
