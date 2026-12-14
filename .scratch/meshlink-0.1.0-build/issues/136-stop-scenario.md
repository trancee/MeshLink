# Add the lab scenario for `stop()` under load (#257)

Status: done
Type: AFK

## Behavior

The review of PRs #257–#268 (ticket 62, decision 7) left device checks that no lab scenario covers. Ticket 63 needs a scenario for #257, which passes on a pair in both roles under `Classical` and `PostQuantum`:

- `stop()` during a stalled write reaches `Stopped` within about 5 s.
- A cancelled `stop()` followed by `start()` runs again.
- A loop of 20 or more stop/restart cycles with GATT and CoC links leaves no stuck node.
- An Android 8 central with an iPhone peripheral whose notify queue is full also stops.

## Acceptance criteria

- [x] The scenario's pass rules are unit-tested in `labapp`.
- [x] It passes on a pair in both roles under `Classical` and `PostQuantum`, including `p10lite` with an iPhone.
- [x] `tools/lab/README.md` names it.

## Blocked by

None.

## Findings

### Lab bug

The stopper kept loading the link after its 20 cycles, so the scenario never reached its check. Fixed in `6ccebddb` before any verdict counted.

### Dial cool-down after `stop()` (D-89)

- **Rule B (`b3fd2033`).** On the `t136m-*` matrix (7 of 8 pass) a restarted peer waited out the 120 s dial cool-down before it was dialed again. Owner chose B: a peer that closed its kept link with `SHUTTING_DOWN` is exempt.
- **Rule C (`d7150fcd`).** `t136m-pn-cp-classical-gatt` (`pixel6` central, `nothing2` stopper, GATT) still failed: `nothing2` advertises from a new address after every restart, and `pixel6` dialed the dead old address until the 30 s connect timeout. Owner chose C: the address keeps the cool-down until heard advertising after the close.
- **Quiet period (`b2029a53`).** `t136v-pn-cp-classical-gatt` still failed 3 of 20 cycles. Tagged debug logs (`t136v-pn-diag-2`, throwaway branch, deleted) showed `pixel6` hearing the old address 0.4 s and 5.7 s after the close; each late sighting lifted the cool-down and cost a 30–60 s dead dial. Owner chose A: a sighting counts only more than 10 s after the close. Whether the stopping advertiser lingers or the scanner delivers late is unverified (no HCI capture).

### Lab tooling

The iPhone 15's file service stalled mid-run twice (`t136q-p10i-classical`, `-r2`); a timed-out poll ended `lab.py` (`4fa96bab` now polls again). A `devicectl device reboot` cleared it (`docs/agents/lessons.md`).

### Result

All 8 runs pass, the first six at `b2029a53` and the two `p10lite` runs (`-r3`) at `4fa96bab` (lab tooling only): both roles, `Classical` and `PostQuantum`, GATT and the default bearer, and `p10lite` with `ip15` in both orders. Evidence: [`docs/evidence/2026-12-14-link-stop`](../../../docs/evidence/2026-12-14-link-stop/README.md). Every `stop()` reached `Stopped` within 113 ms. Median relink per stopper: 4–5 s for `pixel6` against an iPhone and for `nothing2`, 13–14 s for the central stoppers `pixel6` (with `nothing2`) and `p10lite`, 17–22 s for the iPhone peripheral stopper. Slowest relink 44.9 s, inside the 60 s limit. Why the iPhone peripheral and some central stoppers relink slower than the 10 s quiet period plus one scan window is not analyzed.
