# Hot-path scans cost CPU in dense meshes

Status: needs-triage
Type: AFK

## Behavior

The ticket 114 profile of `n200-low` seed 1 found four sites that each take 4–7 % of CPU samples but under 2 % of allocation (`docs/evidence/2026-12-hot-path-profile/README.md`):

- `Holding.live` filters every held frame on each `unicasts`, `broadcasts` and `toward` call.
- `Tombstones.buries` scans up to 1,000 kept tombstones for each held frame.
- `Tombstones.keep` removes expired tombstones from the whole store on every keep.
- `Lanes.put` updates the `changes` `StateFlow` and scans the lane for the message.

Decide per site whether an index or a lazier purge is worth its complexity, with before/after numbers from the same profile.

## Spec and ADR references

- Constitution P rules.
- `docs/spec/routing.md` (holding, tombstones).

## Acceptance criteria

- [ ] Owner decision per site, with before/after CPU samples from a JFR profile of `n200-low` seed 1 run on an idle machine (`-Pdensity.jfr`).
- [ ] An unchanged `n200-low` seed 1 result row apart from wall time.

## Proof commands

- `./gradlew :meshlink-testing:densityTest -Pdensity.measureOnly=true -Pdensity.cells=n200-low -Pdensity.seeds=1 -Pdensity.jfr=build/profile`
- `./gradlew check`

## Docs to update

`docs/evidence/2026-12-hot-path-profile/README.md` if the numbers change.

## Devices needed

None.
