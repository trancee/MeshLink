# Add the lab scenario for Swift `.task` collection (#267, #272)

Status: ready-for-agent
Type: AFK

## Behavior

Ticket 63 needs a scenario for #267 and #272: a Swift host app collects `receivedMessages` and dismisses its SwiftUI `.task` while messages arrive, repeatedly. Every message the sender sees `Delivered` reaches the app.

## Acceptance criteria

- [ ] The iOS lab host gains the SwiftUI collection mode; its pass rules are tested.
- [ ] It passes on an iPhone receiving from an Android and from an iPhone sender, in both roles, under `Classical` and `PostQuantum`.
- [ ] `tools/lab/README.md` names it.

## Blocked by

None.
