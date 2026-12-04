# Hot-path allocations have a benchmark baseline

Status: done
Type: AFK

## Behavior

CODEBASE_AUDIT P1: hot paths key maps by hex strings and concatenate byte arrays. Measure them before changing anything, then change only what the baseline shows is slow. Split from ticket 100 (owner, 2026-12-04).

## Spec and ADR references

- Constitution P rules.

## Acceptance criteria

- [x] A JFR allocation and CPU profile of a VirtualAir density run (n200-low seed 1, host test) committed as evidence under `docs/evidence/`, ranking the hot sites: `ByteArray.toHexString()` map keys (Routes, Plumtree, Holding, MessageIds, HopLimits, Lookups, Certificates, Tombstones, Attempts) and `+` concatenation in codecs (Tlv, DeliveryReceipt).
- [x] Owner decision on each change, with before/after numbers from the same profile.

## Owner decision (2026-12-04)

A of four: JFR (in the JDK, no new dependency) on the real mixed workload, evidence only. kotlinx-benchmark has no Android target and would need a `jvm()` target; it may follow (option B) only if the profile shows a hot site worth a repeatable microbenchmark. Rejected: Jetpack Microbenchmark on a device (C), won't fix (D).

## Outcome (2026-12-04)

Evidence: `docs/evidence/2026-12-hot-path-profile/README.md`. The audit's candidates were small (Tlv 0.0 %, DeliveryReceipt 0.2 %, other hex keys 2.6 % of allocation). Owner shipped three unnamed sites: the `Roster` sort by hex string, the per-chunk handshake `timer.cancel()`, and the `CatchUp` section fold; the run allocates 28 % less with an identical result row. CPU-only scans moved to ticket 115. No kotlinx-benchmark (option B dropped).

## Proof commands

- `./gradlew check`

## Docs to update

None unless a change alters a documented limit.

## Devices needed

None.
