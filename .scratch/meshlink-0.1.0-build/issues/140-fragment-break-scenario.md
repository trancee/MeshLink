# Add the lab scenario for a link break during fragments (#266)

Status: ready-for-agent
Type: AFK

## Behavior

Ticket 63 needs a scenario for #266: a link break during fragments puts the message back once, an expired broadcast is not written, and a CoC switch wakes a writer waiting for credits.

## Acceptance criteria

- [ ] The scenario's pass rules are unit-tested in `labapp`.
- [ ] It passes on a pair in both roles under `Classical` and `PostQuantum`, over GATT and over CoC.
- [ ] `tools/lab/README.md` names it.

## Blocked by

None.
