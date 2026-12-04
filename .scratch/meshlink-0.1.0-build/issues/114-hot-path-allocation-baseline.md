# Hot-path allocations have a benchmark baseline

Status: needs-triage
Type: AFK

## Behavior

CODEBASE_AUDIT P1: hot paths key maps by hex strings and concatenate byte arrays. Measure them with kotlinx-benchmark before changing anything, then change only what the baseline shows is slow. Split from ticket 100 (owner, 2026-12-04).

## Spec and ADR references

- Constitution P rules.

## Acceptance criteria

- [ ] A committed kotlinx-benchmark baseline for the hot paths named in P1.
- [ ] Owner decision on each change, with before/after numbers.

## Proof commands

- `./gradlew check`

## Docs to update

None unless a change alters a documented limit.

## Devices needed

None.
