# Add the lab scenario for an interrupted iOS CoC upgrade (#265)

Status: in-progress
Type: AFK

## Behavior

Ticket 63 needs a scenario for #265: an iOS L2CAP CoC upgrade interrupted by `stop()`, a link drop, a Bluetooth toggle or backgrounding, in both roles, leaves no stray L2CAP channel or published PSM. `lab.py` toggles Bluetooth and backgrounds a phone itself (decision 3).

## Acceptance criteria

- [x] The scenario's pass rules are unit-tested in `labapp`.
- [ ] It passes on an iPhone pair and an iPhone–Android pair in both roles under `Classical` and `PostQuantum`.
- [x] `tools/lab/README.md` names it and its cues.
- [x] `lab.py` performs the cues and prints `HUMAN NEEDED` when one fails (decision 3).

## Decisions

Owner, 2026-12-29 ("proceed", recommendations A):

1. Observe channels with a lab-only count: `LinkLab.channels()` returns `LinkChannels(open, published)` through the optional `CountsChannels` radio interface in `meshlink-core`; `RadioPort` stays unchanged (ADR 0007, 2026-12-29 lab channel counts).
2. The app interrupts the upgrade itself at a fresh `LinkOpened`: drops as central, `stop()` in either role. Diagnostics coalesce `LinkOpened` per peer for 10 s, so each cycle waits 11 s quiet and arms a fresh link first. Bluetooth off/on and backgrounding come after the cycles (decision 3); the interrupter must hold nothing while Bluetooth is off, and both phones end with one channel.

3. Owner, 2026-12-29, after the first device run failed because nobody acted on the printed cues: `lab.py` performs the cues itself. Android uses adb (`cmd bluetooth_manager`, the Home key, the launcher intent); an iPhone uses the UI-test runner's `LabCueTests`, which switches Bluetooth in Settings (Control Center only disconnects accessories) and presses Home or reactivates the app. A failed action prints `HUMAN NEEDED`; a scenario whose cues stay manual (`link-proximity`) needs `--attended`.

`VirtualMesh` has no CoC, so like `link-coc` the scenario loop itself is proven on phones only; `LinkLabTest` proves `channels()` on `VirtualAir` with CoC.

## Blocked by

None.
