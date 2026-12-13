# Add the lab scenario for `stop()` under load (#257)

Status: ready-for-agent
Type: AFK

## Behavior

The review of PRs #257–#268 (ticket 62, decision 7) left device checks that no lab scenario covers. Ticket 63 needs a scenario for #257, which passes on a pair in both roles under `Classical` and `PostQuantum`:

- `stop()` during a stalled write reaches `Stopped` within about 5 s.
- A cancelled `stop()` followed by `start()` runs again.
- A loop of 20 or more stop/restart cycles with GATT and CoC links leaves no stuck node.
- An Android 8 central with an iPhone peripheral whose notify queue is full also stops.

## Acceptance criteria

- [ ] The scenario's pass rules are unit-tested in `labapp`.
- [ ] It passes on a pair in both roles under `Classical` and `PostQuantum`, including `p10lite` with an iPhone.
- [ ] `tools/lab/README.md` names it.

## Blocked by

None.
