# Find why the OnePlus 6 links to no iPhone

Status: needs-triage
Type: AFK

## Behavior

In ticket 142's cross-device matrix (2027-01-01, [evidence](../../../docs/evidence/2027-01-01-android-advertising-power-matrix/README.md)), `oneplus6` (ONEPLUS A6003, Android 11) linked to no iPhone in any of its 11 `link-coc` runs: as peripheral against all five iPhones at −7 dBm (`0d804ce5`) and at +1 dBm (`b5a89a64`), and as central against `ipx` (`t142x-ctl-oneplus6-ipx`). Both phones of every run recorded `no peer linked` after 180 s. Every other Android in the matrix linked to every iPhone at +1 dBm, except `p10lite`, which can't advertise.

`link-coc` records no sightings or diagnostics, so the runs don't show whether either phone heard the other. The phone's links to other Androids were not tried in this matrix.

Expected: the OnePlus 6 links to an iPhone in either role, or the fleet inventory records why it can't.

## Acceptance criteria

- [ ] A run with HCI traces (`--hci-snoop`) or Debug diagnostics shows where linking stops: no sighting, no connect, or a failed handshake.
- [ ] The cause is fixed with a test that fails before the fix, or the phone's limit is recorded in `../android-devices/devices.md` and `docs/agents/lessons.md`.
- [ ] One `link-coc` run per role against an iPhone passes, or the ticket says why the phone can't.

## Decisions

1. Owner 2027-01-01: opened from ticket 142 (decision 5); ticket 142 ships the advertising power fix without waiting for this.
