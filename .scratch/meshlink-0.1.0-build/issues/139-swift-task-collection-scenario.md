# Add the lab scenario for Swift `.task` collection (#267, #272)

Status: done
Type: AFK

## Behavior

Ticket 63 needs a scenario for #267 and #272: a Swift host app collects `receivedMessages` and dismisses its SwiftUI `.task` while messages arrive, repeatedly. Every message the sender sees `Delivered` reaches the app.

## Acceptance criteria

- [x] The iOS lab host gains the SwiftUI collection mode; its pass rules are tested.
- [x] It passes on an iPhone receiving from an Android and from an iPhone sender, in both roles, under `Classical` and `PostQuantum`.
- [x] `tools/lab/README.md` names it.

## Blocked by

None.

## Decisions

1. **Receiver app (owner, 2027-01-01: A).** The receiving iPhone runs a second, Swift-only lab app, `SwiftLabHost`, which links only the `swift/` package (the `MeshLink` product over `MeshLinkKit`), as a consumer app does. B (linking `MeshLinkKit` beside `LabKit`, a second Kotlin runtime in one process; ADR 0007 decision 15) and C (a Kotlin approximation, which never runs Swift) were rejected.
2. **Scenario `swift-task-collection`.** The first phone of `--devices` sends; it runs the Kotlin lab app on Android or an iPhone. The second phone receives and must be an iPhone; `lab.py` installs and launches `SwiftLabHost` there (bundle ID `<team bundle>.swift`). `restrictedLinkRole` is hidden from Swift (`@HiddenFromObjC`), so the receiver runs `role=any` and the sender's role picks both roles: a central-only sender never advertises, a peripheral-only one never scans.
3. **Traffic.** The sender sends 40 bursts of 3 numbered messages of 1,024 bytes, one burst every 3 s, and waits until each settles. The receiver shows its collecting view for a random 0.5-3 s, removes it (SwiftUI cancels its `.task`) for a random 0.1-1 s, and repeats until the run ends.
4. **Pass rules.** Receiver (Swift `TaskRules`, XCTest in `labapp/ios/TaskLab`, `swift test` in the CI swiftpm phase): linked; messages 0-119 each arrived once, intact, and no other; at least 20 dismissals between the first and the last message. Sender (Kotlin): all 120 messages sent before the check, every one `Delivered` (`Traffic.failures`). Across both (`lab.py`, Python unit tests): every message the sender saw `Delivered` reached the app, the ticket's rule as written.

## Progress

- 2027-01-01: scenario, `SwiftLabHost`, rules (17 XCTests, Kotlin sender test, Python host tests) and docs in the first PR. Device runs follow at the merge commit; their evidence closes the second criterion.
- 2027-01-01: device run `t139-nothing2-ip12mini-central-classical` at 6a8a75ce failed, and showed two lab defects. The Swift node reached `running` only after 280 s (the new app had not been granted Bluetooth, so its start waited on the alert); the link came up at 283 s, the sender sent 3 messages before the check, all `Delivered`, and still passed. Fixed: the sender fails unless all 120 messages went out before the check; the summary omits the receiver's role, which Swift cannot see, instead of printing `role=None`. Run `lab.py grant --app swift` on each receiving iPhone before its first run.
- 2027-01-01: `lab.py grant --app swift` on ip12mini timed out: iOS refused the Swift grant runner with `ApplicationVerificationFailed` `0xE8008021`, the free developer profile limit of three apps per phone (LabHost, its grant runner and SwiftLabHost were installed). Owner chose A: `grant` uninstalls both lab runners before and after it runs.
- 2027-01-01: all eight cells pass at `931ca3e5`: `ip12mini` runs `SwiftLabHost` and receives from `nothing2` and from `ip15`, each sender as central and as peripheral, under `Classical` and `PostQuantum`. Every sender sent and saw `Delivered` all 120 messages; the receiver took all 120 while dismissing its view 47 to 54 times per run. The failed cell was rerun as `t139-nothing2-ip12mini-central-classical-2`. No grant was needed: `SwiftLabHost` already had Bluetooth, and its node reached `running` 14 ms after `starting`. The evidence table now shows `–` instead of `None` for the Swift receiver's role. Evidence: [`docs/evidence/2027-01-01-swift-task-collection`](../../../docs/evidence/2027-01-01-swift-task-collection/README.md), 8 runs, all pass.
