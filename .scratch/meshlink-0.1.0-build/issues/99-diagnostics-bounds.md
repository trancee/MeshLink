# Diagnostics stay bounded and never change a delivered event

Status: ready-for-agent
Type: AFK

## Behavior

`DiagnosticsHub` copies its coalescing windows and history on each report and, at window end, sets `count` on the event it already delivered first (`DiagnosticEvent.count` is a public `var`), so subscribers see it change (CODEBASE_AUDIT R2). Now the window-end event is a new instance, `count` is read-only, history is a bounded ring, and the window map has a cap.

## Spec and ADR references

- ADR 0020.

## Acceptance criteria

- [ ] An event a subscriber received never changes afterwards.
- [ ] History and windows have fixed upper bounds (tests).
- [ ] `apiDump` shows `count` as `val`.

## Proof commands

- `./gradlew :meshlink:testAndroidHostTest --tests '*Diagnostics*' :meshlink:apiCheck`

## Docs to update

ADR 0020 amendment if the API changes.

## Devices needed

None.
