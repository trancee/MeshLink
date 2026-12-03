# Diagnostics stay bounded and never change a delivered event

Status: done
Type: AFK

## Behavior

CODEBASE_AUDIT R2 said `DiagnosticsHub` sets `count` on the event it already delivered and keeps an unbounded history. Checked against the code on 2026-12-03, both claims were overstated:

- At window end the hub sets `count` on the latest repeat, which it hasn't delivered yet, so a delivered event never changed.
- History was already capped at the last 500 events, pinned by `theHistoryKeepsTheLatestDeliveredEventsWithTheirTimeAcrossStarts`.

Two findings were real. `DiagnosticEvent.count` was a public `var` in the klib ABI, and the window map had no cap. Now `count` is a `val` over an internal count the hub sets once before delivery. At most 256 windows are open at once, and an event for a new code and reference beyond them is delivered at once without coalescing (owner decisions Q1 A, Q2 A, Q3 A: history stays a bounded copy).

## Spec and ADR references

- ADR 0020 (amended 2026-12-03, ticket 99).

## Acceptance criteria

- [x] An event a subscriber received never changes afterwards (`count` is read-only; the hub sets it before delivery).
- [x] History and windows have fixed upper bounds (tests: `theHistoryKeepsTheLatestDeliveredEventsWithTheirTimeAcrossStarts`, `aNewCodeAndReferenceOverTheWindowCapIsDeliveredAtOnceWithoutCoalescing`).
- [x] The klib dump shows `count` as `val`.

## Proof commands

- `./gradlew :meshlink:testAndroidHostTest --tests '*Diagnostics*' :meshlink:checkKotlinAbi`

## Docs to update

ADR 0020 amendment; `DiagnosticEvent` KDoc.

## Devices needed

None.
