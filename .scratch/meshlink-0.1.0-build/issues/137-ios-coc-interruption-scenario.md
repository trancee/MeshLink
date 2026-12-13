# Add the lab scenario for an interrupted iOS CoC upgrade (#265)

Status: ready-for-agent
Type: AFK

## Behavior

Ticket 63 needs a scenario for #265: an iOS L2CAP CoC upgrade interrupted by `stop()`, a link drop, a Bluetooth toggle or backgrounding, in both roles, leaves no stray L2CAP channel or published PSM. The Bluetooth toggle and backgrounding are owner actions at lab cues, as in `link-proximity`.

## Acceptance criteria

- [ ] The scenario's pass rules are unit-tested in `labapp`.
- [ ] It passes on an iPhone pair and an iPhone–Android pair in both roles under `Classical` and `PostQuantum`.
- [ ] `tools/lab/README.md` names it and its cues.

## Blocked by

None.
