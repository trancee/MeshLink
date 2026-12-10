# A scan failure ends discovery while the node stays Running

Status: done
Type: HITL

## Behavior

Found in ticket 61 on `xcover4` (Android 9, wedged stack): the scanner failed with code 2 (`SCAN_FAILED_APPLICATION_REGISTRATION_FAILED`). `Scanner.run` returns early on `RadioEvent.ScanFailed` or `ServeFailed`, as documented, and records `scanner.failure`. `MeshLink.watch()` then ends the session (`links` becomes null), but nothing changes `state`. The node reports `MeshState.Running` while it neither scans, advertises nor links, until the app stops and starts it again. The app sees only the `ScanFailed` (ML2002) or `GattServiceFailed` (ML2008) diagnostic. `radioFailure` is internal (`meshlink-testing` only).

Seen again in ticket 62 (run `l62-unicast-fix-1`): `xcover4` scan failed with code 2 sixteen seconds after start, with Bluetooth on and no leaked scanner registrations in `dumpsys bluetooth_manager`, and it saw no peer for the rest of the 600 s run.

## Questions for the owner

1. After a radio failure, should the node retry the session with backoff, move to `Blocked` with a new requirement, or report a terminal failure state?
2. Is the answer the same for a scan failure and a GATT service failure?

## Decisions (owner, 2026-12-10)

1. A: retry with backoff; the node stays `Running`. Backoff 5 s, 15 s, then 60 s, reset after a session that lasted 60 s (5 s stays above Android's limit of 5 scan starts per 30 s).
2. Yes: scan and GATT service failures retry the same way. `AdvertisingFailed` keeps its central-only fallback.

## Follow-up (owner, 2026-12-11)

1. A: a scan failure keeps the session. The device rerun `l62-unicast-retry-1` split the line at `xcover4`: Android 9 reported scan error 2 seven times in 10 min (its 2 s scanner registration timeout; the registration completed 0.1–4.6 s later), and each session restart closed every link. Now a scan failure reports `ML2002` and only skips that scan window; only a GATT service failure restarts the session. ADR 0010 amendment of 2026-12-11.

## Root cause and fix

Two faults. `watch()` ran one session per limitation change and never started another after a failure. And the failed session never returned at all: `Links` launches endless loops in the session's `coroutineScope`, and `session()` cancelled only the jobs it had named, so the node kept stale `links`. `session()` now cancels all its children when discovery ends and returns the radio failure, and the new internal `RadioRetry` starts the next session after the backoff. Recorded in the ADR 0010 amendment of 2026-12-10, with pointers in ADR 0009 and ADR 0020.

## Acceptance criteria

- [x] `RadioFailureRetryTest` (4 tests): growing backoff while `Running`, a retried run finds peers, a late `ServeFailed` is retried, and a minute-long run resets the backoff. All red before the fix.
- [x] Gherkin `discovery.feature` "A node whose first scan fails finds its peer once it scans again": red without the `MeshLink` retry (Alice listed 0 peers), green with it.
- [x] ML2002 and ML2008 KDoc, the generated diagnostics reference, and `troubleshoot-peers-not-found.md` describe the retry.
- [x] Follow-up: `RadioFailureRetryTest` backoff tests use `ServeFailed`; new tests show a refused or failed scan keeps the links and advertising, reports `ML2002` and scans in the next window (red before the follow-up: `LinkClosed(reason=ShuttingDown)`, `radioFailure=RADIO_ERROR`). Gherkin "A linked node keeps its link when a scan fails": red before, green after.
- [ ] Device: the ticket 62 8-phone run passes with `xcover4` in the line (tracked in ticket 62).

## Proof commands

- `./gradlew :meshlink-testing:testAndroidHostTest --tests '*RadioFailureRetryTest*' --tests '*DiscoveryFeatureTest*'`

## Spec and ADR references

- [ADR 0010](../../../docs/adr/0010-discovery-and-advertising.md) amendments of 2026-12-10 (radio failure retry) and 2026-12-11 (scan failure keeps the session).
- [ADR 0020](../../../docs/adr/0020-diagnostics-catalog.md) decision 7: radio failures are reported through diagnostics.
- [ADR 0007](../../../docs/adr/0007-public-api-shape.md): `MeshState`.
