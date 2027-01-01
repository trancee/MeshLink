# Find why a Mi 8 and iPhone SE (2016) link ended on GATT

Status: needs-triage
Type: AFK

## Behavior

In ticket 142's cross-device matrix (2027-01-01, [evidence](../../../docs/evidence/2027-01-01-android-advertising-power-matrix/README.md)), `t142x-a-mi8-se2016-r2` (build `0d804ce5`, `link-coc`, `classical`, 180 s, `mi8` peripheral, `se2016` central) linked in 3.4 s but failed. Each phone recorded 2 links and 1 switch to L2CAP CoC, and the last link ended on GATT; the iPhone also recorded that it had no CoC channel to drop. The same pair passed at +1 dBm (`t142x-b-mi8-se2016-r2`, 6.7 s), and the first link came up promptly, so advertising power is not the suspect.

It is one run. `link-coc` records no diagnostics beyond links, so the record doesn't show why the second link stayed on GATT.

Expected: each link between the two phones switches to L2CAP CoC, as `link-coc` requires (ADR 0009).

## Acceptance criteria

- [ ] Three reruns of the pair show whether it repeats; a repeat gets Debug diagnostics (ML3010 `BearerSwitched`, `BearerFallback`) or an HCI trace that shows why the second link stayed on GATT.
- [ ] A repeat's cause is fixed with a test that fails before the fix; if it doesn't repeat, the reruns close the ticket as evidence.

## Decisions

1. Owner 2027-01-01: opened from ticket 142 (decision 5); ticket 142 ships the advertising power fix without waiting for this.
