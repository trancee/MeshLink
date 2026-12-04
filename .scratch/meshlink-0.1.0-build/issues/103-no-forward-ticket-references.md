# Code and docs make no promises about finished tickets

Status: done
Type: AFK

## Behavior

Constitution O9 and ADR 0006 (amendment 2026-12-03): tickets are named as provenance ("ticket 32, Q5"), never as a promise. `Sessions.CAPACITY` said "until ticket 53" long after ticket 53 was done (spec audit 3.5, ticket 91). Add a Gradle check in `build-logic`, wired into `check` like `checkNames`, that scans tracked `.kt`, `.kts`, `.swift`, `.py` and `.md` files outside `.scratch` for forward phrases ("until ticket N", "once ticket N", "ticket N will", "after ticket N lands", "deferred to ticket N") and fails when ticket N's file under `.scratch/*/issues/` has `Status: done`, or doesn't exist. Ticket IDs with a letter suffix (`35a`) count. ADR Amendments sections are history: a dated block that said "deferred to ticket 29" stays, so the check skips lines under `## Amendments` in `docs/adr/`.

## Spec and ADR references

- ADR 0006 amendment 2026-12-03; Constitution O9; `build-logic/src/main/kotlin/ch/trancee/meshlink/buildlogic/Names.kt` (pattern for a source-scanning check).

## Acceptance criteria

- [x] Unit tests: a forward phrase naming a done ticket fails, naming an open ticket passes, naming a missing ticket fails, a provenance reference passes, an ADR amendment line passes.
- [x] `./gradlew check` runs the new check; it passes on `main` after fixing what it finds.
- [x] `PROJECT.md` lists the gate.

## Proof commands

- `./gradlew :build-logic:test checkTicketReferences check`

## Docs to update

`PROJECT.md` gate table; ADR 0006 (name the check); PR template comment.

## Devices needed

None.

## Outcome

Done: `checkTicketReferences` (`build-logic` `TicketReferences.kt`), part of `check`. It generalizes "done or missing" to "not open": a ticket counts as open only when one of its issue files has status `needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human` or `blocked`, so `resolved`, `split` and `wontfix` tickets fail too, as none of them will deliver the promise. Phrases in double quotes are quotations and pass (`docs/agents/lessons.md` quotes the old `Sessions.CAPACITY` comment). First run fixed `CHANGELOG.md` (tickets 32a, 32b, 53) and `PROJECT.md` (ticket 60, the `swift-api-digester` dump that now runs in `meshlink-swift` CI). ADR 0006 amendment 2026-12-04.
