# Hot-path scans cost CPU in dense meshes

Status: done
Type: AFK

## Triage

Owner 2026-12-04, option A: prototype an index or a lazier purge for each of the four sites. Measure CPU samples with JFR on an idle machine, about three runs per variant because CPU samples are noisy. The owner decides per site from the numbers.

## Behavior

The ticket 114 profile of `n200-low` seed 1 found four sites that each take 4–7 % of CPU samples but under 2 % of allocation (`docs/evidence/2026-12-hot-path-profile/README.md`):

- `Holding.live` filters every held frame on each `unicasts`, `broadcasts` and `toward` call.
- `Tombstones.buries` scans up to 1,000 kept tombstones for each held frame.
- `Tombstones.keep` removes expired tombstones from the whole store on every keep.
- `Lanes.put` updates the `changes` `StateFlow` and scans the lane for the message.

Decide per site whether an index or a lazier purge is worth its complexity, with before/after numbers from the same profile.

## Outcome (2026-12-04)

Evidence: `docs/evidence/2026-12-hot-path-profile/README.md`, section "CPU-only sites". Three JFR runs per variant, mean inclusive CPU samples: `HandOver.flush` → `Holding.toward` 8.0 % → 0.9 %, `Tombstones.buries` 7.4 % → 0.5 %, `Tombstones.keep` 7.7 % → 0.5 %, with an identical row in all runs. Owner shipped the `Holding` index by destination tag and the `Tombstones` index by message id with a purge only when the store is full. Owner dropped the `Lanes.put` change (wake senders only when a lane fills from empty, 8.8 % → 4.1 %): it changed the seeded run to 415/416 unicasts and 4,170 B/s; tagged debug code found no lost wake-up. Both shipped indexes share `IndexedStore` (values by key plus an index key) so neither class grows past detekt's function limit; the shipped code gives the same `n200-low` seed 1 row.

## Spec and ADR references

- Constitution P rules.
- `docs/spec/routing.md` (holding, tombstones).

## Acceptance criteria

- [x] Owner decision per site, with before/after CPU samples from a JFR profile of `n200-low` seed 1 run on an idle machine (`-Pdensity.jfr`).
- [x] An unchanged `n200-low` seed 1 result row apart from wall time.

## Proof commands

- `./gradlew :meshlink-testing:densityTest -Pdensity.measureOnly=true -Pdensity.cells=n200-low -Pdensity.seeds=1 -Pdensity.jfr=build/profile`
- `./gradlew check`

## Docs to update

`docs/evidence/2026-12-hot-path-profile/README.md` if the numbers change.

## Devices needed

None.
