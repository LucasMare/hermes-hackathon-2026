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

## Integration checkpoint

I0 build and JVM tests pass. Gate A device checks remain open. I1 wiring is ready for adapter tests. Both modes default to DEMO. Do not select LIVE in MainActivity until the corresponding UI and adapter are ready. AppGraph takes usageMode with liveUsage and socialMode with liveSocial independently. Missing or mislabeled live gateways fail configuration.

Review UI first, then wellbeing, then social against main, one change at a time with approval. Run Gate A after each. Test usage alone under Gate B, social alone under Gate C and both together under Gate D. Keep changes to Gradle, manifest, core and MainActivity with integration. See CONTRACTS.md for callbacks and unresolved adapter requirements.
