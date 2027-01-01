# Find why the Motorola Edge 30 as central never linked to the iPhone SE (2016)

Status: needs-triage
Type: AFK

## Behavior

In ticket 142's cross-device matrix (2027-01-01, [evidence](../../../docs/evidence/2027-01-01-android-advertising-power-matrix/README.md)), the reverse control `t142x-ctl-edge30-se2016` (build `0d804ce5`, `link-coc`, `classical`, 180 s) ran `edge30` as central and `se2016` as peripheral. Neither phone linked; both recorded `no peer linked`. The same pair linked with `edge30` as peripheral in both builds of the matrix (28.8 s and 12.2 s). The Android's advertising power plays no part when the Android is central, so this is not ticket 142's cause.

It is one run. `link-coc` records no sightings or diagnostics, so the record doesn't show whether the Android heard the iPhone's advertisement, dialed it, or failed in the handshake.

Expected: an Android central links to an iPhone peripheral in reach within the discovery and connect budget.

## Acceptance criteria

- [ ] Three reruns of the pair with the Android as central show whether it repeats; a repeat gets an HCI trace (`--hci-snoop`) or Debug diagnostics that show where linking stops.
- [ ] A repeat's cause is fixed with a test that fails before the fix; if it doesn't repeat, the reruns close the ticket as evidence.

## Decisions

1. Owner 2027-01-01: opened from ticket 142 (decision 5); ticket 142 ships the advertising power fix without waiting for this.
