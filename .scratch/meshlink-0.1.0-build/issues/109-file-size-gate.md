# File size gate for Constitution D9

Status: ready-for-agent
Type: AFK

## Behavior

D9 says files MUST stay under 500 lines; 35 tracked files exceed it (2026-12-03) and nothing checks it. Owner decision 2026-12-03: gate now with an exceptions list. Add a `build-logic` check wired into `check` (like `checkNames`) that fails on a source file over 500 lines unless listed with its current line count in a committed exceptions file; a listed file fails when it grows, and the list entry must be removed once the file is under the limit.

## Acceptance criteria

- [ ] Unit tests: an unlisted long file fails; a listed file at or below its count passes; a listed file that grew fails; a stale entry fails.
- [ ] `PROJECT.md` gate table lists it.

## Proof commands

- `./gradlew :build-logic:test check`

## Devices needed

None.
