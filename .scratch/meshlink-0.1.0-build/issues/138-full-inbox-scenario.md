# Add the lab scenario for a full inbox (#262)

Status: ready-for-agent
Type: AFK

## Behavior

Ticket 63 needs a scenario for #262: a secured and a post-quantum inbox fills to 1,024 messages or 256 KiB per sender. A drain before the first retry ends `Delivered` through the re-sealed retry; a drain between retries also ends `Delivered`.

## Acceptance criteria

- [ ] The scenario's pass rules are unit-tested in `labapp`.
- [ ] It passes on a pair in both roles under `Classical` and `PostQuantum`.
- [ ] `tools/lab/README.md` names it.

## Blocked by

None.
