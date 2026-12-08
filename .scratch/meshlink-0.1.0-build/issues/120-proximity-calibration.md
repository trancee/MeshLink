# Calibrate proximity per phone model

Status: needs-triage
Type: HITL
Blocked by: 62, 63

## Behavior

`ProximityBucket` uses fixed thresholds (Immediate at −55 dBm or more, Near at −75 dBm or more). On lab phones the same distance reads up to 26 dB apart across pairs and directions, so a bucket isn't comparable between phone pairs ([ADR 0007](../../../docs/adr/0007-public-api-shape.md) amendment "proximity on phones", runs `t33-prox-pi-3` and `t33-prox-pn` of ticket 33). The ordering holds: within one direction the median falls with distance.

## Questions for triage

- Do the fleet runs of tickets 62 and 63 give enough pairs to fit a per-model correction (for example, one transmit and one receive offset per model, as the Exposure Notification calibration table did)? This precedent is unverified: check the published table and its method before relying on it.
- Where would the table live, and who keeps it current as models appear?
- Would raising Android's advertising TX power to `TX_POWER_HIGH` (+1 dBm instead of −7 dBm) narrow the gap enough on its own? Weigh it against its power cost and the larger reach (density estimate, dial candidates).
- Should the buckets instead derive from each peer's own history (relative to its strongest reading)?

## Docs to update

ADR 0007 decision 10 and its amendments, the `ProximityBucket` KDoc, and `CHANGELOG.md`.
