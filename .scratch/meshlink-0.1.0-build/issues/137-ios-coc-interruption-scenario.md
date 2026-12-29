# Add the lab scenario for an interrupted iOS CoC upgrade (#265)

Status: in-progress
Type: AFK

## Behavior

Ticket 63 needs a scenario for #265: an iOS L2CAP CoC upgrade interrupted by `stop()`, a link drop, a Bluetooth toggle or backgrounding, in both roles, leaves no stray L2CAP channel or published PSM. The Bluetooth toggle and backgrounding are owner actions at lab cues, as in `link-proximity`.

## Acceptance criteria

- [x] The scenario's pass rules are unit-tested in `labapp`.
- [ ] It passes on an iPhone pair and an iPhone–Android pair in both roles under `Classical` and `PostQuantum`.
- [x] `tools/lab/README.md` names it and its cues.

## Decisions

Owner, 2026-12-29 ("proceed", recommendations A):

1. Observe channels with a lab-only count: `LinkLab.channels()` returns `LinkChannels(open, published)` through the optional `CountsChannels` radio interface in `meshlink-core`; `RadioPort` stays unchanged (ADR 0007, 2026-12-29 lab channel counts).
2. The app interrupts the upgrade itself at a fresh `LinkOpened`: drops as central, `stop()` in either role. Diagnostics coalesce `LinkOpened` per peer for 10 s, so each cycle waits 11 s quiet and arms a fresh link first. Bluetooth off/on and backgrounding are owner cues after the cycles; the interrupter must hold nothing while Bluetooth is off, and both phones end with one channel.

`VirtualMesh` has no CoC, so like `link-coc` the scenario loop itself is proven on phones only; `LinkLabTest` proves `channels()` on `VirtualAir` with CoC.

## Blocked by

None.
