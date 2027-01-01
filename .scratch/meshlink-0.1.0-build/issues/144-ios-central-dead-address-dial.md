# Stop an iPhone central from waiting 30 s on an address that has gone dark

Status: needs-triage
Type: AFK

## Behavior

In ticket 142's `t142-fix-stop-2` (Pixel 6 peripheral at `TX_POWER_HIGH`, iPhone 12 mini central and stopper, `link-stop`), 19 of 20 cycles relinked, but cycle 8 did not relink within 60 s. Timeline from the run record and both phones' logs:

1. The iPhone restarted. 0.2 s later it dialed a peripheral, before the Pixel's side of the old link had finished closing.
2. 2.4 s after the link closed, the Pixel started a new `AdvertisingSet`, which advertises from a new address (ADR 0010: dark 2.5–4.3 s).
3. The Pixel's stack logged no incoming connection. The iPhone's attempt ran the full `CONNECT_TIMEOUT_MILLIS` (30 s, `ConnectTimeout.kt`) and ended `ConnectFailed`.
4. The next attempt reached a device without the MeshLink service (`StaleAddressMarked`). The one after that was still pending when the cycle's 60 s ran out. The Pixel advertised from its new address the whole time.

`t142-fix-stop-1` passed, but 3 of its 20 relinks took 24–41 s, which fits the same 30 s wait. Ticket 136's slowest relink was 44.9 s.

Unverified: that the first attempt went to the Pixel's old address (iOS redacts addresses in its log), and whether iOS replayed a cached advertisement when the scan started 0.12 s before the sighting.

Android already ends an attempt early when the peer is still heard advertising after `CONNECT_HEARD_GRACE_MILLIS` (D-78). The iOS path (`AppleCentralLink.establish`) has no rule based on sightings; it waits only for the timeout.

Expected: a central stops waiting on an address soon after that address goes dark, and dials a live candidate.

## Acceptance criteria

- [ ] The first attempt's target is confirmed (a tagged trace of the dialed handle and its last sighting) or the ticket says why it can't be.
- [ ] A test fails before the fix at the dial or connect seam.
- [ ] Two `link-stop` runs with the iPhone as central and stopper against an Android peripheral pass, and no relink waits out a 30 s connect.

## Decisions

1. Owner 2026-12-31: opened from ticket 142 (decision 4); ticket 142 ships the advertising power fix without waiting for this.
