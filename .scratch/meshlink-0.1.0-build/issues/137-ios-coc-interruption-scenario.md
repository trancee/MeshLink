# Add the lab scenario for an interrupted iOS CoC upgrade (#265)

Status: done
Type: AFK

## Behavior

Ticket 63 needs a scenario for #265: an iOS L2CAP CoC upgrade interrupted by `stop()`, a link drop, a Bluetooth toggle or backgrounding, in both roles, leaves no stray L2CAP channel or published PSM. `lab.py` toggles Bluetooth and backgrounds a phone itself (decision 3).

## Acceptance criteria

- [x] The scenario's pass rules are unit-tested in `labapp`.
- [x] It passes on an iPhone pair and an iPhone–Android pair in both roles under `Classical` and `PostQuantum`.
- [x] `tools/lab/README.md` names it and its cues.
- [x] `lab.py` performs the cues and prints `HUMAN NEEDED` when one fails (decision 3).

## Decisions

Owner, 2026-12-29 ("proceed", recommendations A):

1. Observe channels with a lab-only count: `LinkLab.channels()` returns `LinkChannels(open, published)` through the optional `CountsChannels` radio interface in `meshlink-core`; `RadioPort` stays unchanged (ADR 0007, 2026-12-29 lab channel counts).
2. The app interrupts the upgrade itself at a fresh `LinkOpened`: drops as central, `stop()` in either role. Diagnostics coalesce `LinkOpened` per peer for 10 s, so each cycle waits 11 s quiet and arms a fresh link first. Bluetooth off/on and backgrounding come after the cycles (decision 3); the interrupter must hold nothing while Bluetooth is off, and both phones end with one channel.

3. Owner, 2026-12-29, after the first device run failed because nobody acted on the printed cues: `lab.py` performs the cues itself. Android uses adb (`cmd bluetooth_manager`, the Home key, the launcher intent); an iPhone uses the UI-test runner's `LabCueTests`, which switches Bluetooth in Settings (Control Center only disconnects accessories) and presses Home or reactivates the app. A failed action prints `HUMAN NEEDED`; a scenario whose cues stay manual (`link-proximity`) needs `--attended`.

`VirtualMesh` has no CoC, so like `link-coc` the scenario loop itself is proven on phones only; `LinkLabTest` proves `channels()` on `VirtualAir` with CoC.

## Findings

- 2026-12-29, run `-4` (3 of 8 pass). An iPhone peripheral never relinked after its Bluetooth power cycle (`ii-per-*`): iOS keeps the peripheral manager's services and PSMs while Bluetooth is off, and the radio published second copies. Fixed (ADR 0009 amendment of 2026-12-29); a power-cycle probe then relinked on CoC 5–9 s after Bluetooth returned with an iPhone and an Android central.
- iPhone 15 (iOS 17.6.1) as interrupter (`p6i`, `n2i`): the Settings switch flips under the UI test but Bluetooth stays on, and the switch reads on again after Settings relaunches; a hand toggle holds. `LabCueTests` now reopens Settings and fails on a reverted switch, so `lab.py` prints `HUMAN NEEDED` (owner chose to do both): the rerun interrupts from ip12mini (`p6m`, `n2m`) instead.
- `ip6-cen-classical-4`: no CoC relink within 1 min in cycle 4, before the cues. Pixel 6 dropped its link at 74.7 s, reopened at 76.8 s with an immediate `BearerFallback(LinkClosed)`, lost that link to the iPhone's `DuplicateLink` close at 84.7 s, then had no link until 200.0 s. The iPhone still held the old link, dead at the Pixel 6's end, and kept the first of two links from the same central; the Pixel 6 then cooled it down for 120 s. Fixed: two links from the same central keep the newer one (D-90, owner chose A over a keepalive or skipping the cool-down); `HalfOpenLinkTest` red before, green after.
- 2026-12-30, run `-5` at `76782ea3` (after #282, #283, #284): 6 of 8 pass, including `ii-per-*` and `ip6-cen-classical-5`. `n2m-per-classical-5` and `-6` failed because the iPhone 12 mini's UI-test runner hung ("Timed out while enabling automation"), so Bluetooth never went off; a reboot fixed it and `-7` passed. `lab.py` printed `HUMAN NEEDED` only at the end of the run.
- `p6m-cen-pq-5` to `-8`: the Pixel 6 and the iPhone 12 mini lost each link to supervision timeouts after 9–100 s, and the iPhone's redials never reached the Pixel 6 for 2–6 min, past the scenario's 1-minute relink bound. Placement, not MeshLink: the Pixel 6's server still held the link (ADR 0009 amendment of 2026-12-07) and kept advertising. Side by side, `-9` passed with every relink within 10 s (`docs/agents/lessons.md`, "Device lab").
- Two cells completed the iPhone–Android pair in both roles under both profiles: `p6m-cen-classical-1` passed; `p6m-per-pq-1` lost its adb link to the Pixel 6 (Wi-Fi relay, `docs/agents/lessons.md`) before the background cue, and `-2` passed with an adb reconnect loop. Evidence: [`docs/evidence/2026-12-30-link-coc-interrupt`](../../../docs/evidence/2026-12-30-link-coc-interrupt/README.md), 10 runs at `76782ea3`, all pass.

## Blocked by

None.
