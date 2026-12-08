# A scan failure ends discovery while the node stays Running

Status: needs-triage
Type: HITL

## Behavior

Found in ticket 61 on `xcover4` (Android 9, wedged stack): the scanner failed with code 2 (`SCAN_FAILED_APPLICATION_REGISTRATION_FAILED`). `Scanner.run` returns early on `RadioEvent.ScanFailed` or `ServeFailed`, as documented, and records `scanner.failure`. `MeshLink.watch()` then ends the session (`links` becomes null), but nothing changes `state`. The node reports `MeshState.Running` while it neither scans, advertises nor links, until the app stops and starts it again. The app sees only the `ScanFailed` (ML2002) or `GattServiceFailed` (ML2008) diagnostic. `radioFailure` is internal (`meshlink-testing` only).

## Questions for the owner

1. After a radio failure, should the node retry the session with backoff, move to `Blocked` with a new requirement, or report a terminal failure state?
2. Is the answer the same for a scan failure and a GATT service failure?

## Spec and ADR references

- [ADR 0020](../../../docs/adr/0020-diagnostics-catalog.md) decision 7: radio failures are reported through diagnostics.
- [ADR 0007](../../../docs/adr/0007-public-api-shape.md): `MeshState`.
