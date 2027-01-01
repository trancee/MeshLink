# Link an iPhone central to an Android peripheral promptly, and relink after a loss

Status: claimed
Type: AFK

## Behavior

In ticket 138's rerun (`15f36e3a`, Pixel 6 + iPhone 12 mini, CoC), both runs whose link opened with the iPhone as central took about 7 min to open their first link (`t138-p6m-per-classical-2` at 410 s, `t138-mp6-cen-pq-2` at 443 s). In `t138-mp6-cen-pq-2` the link then closed `ConnectionLost` at 567 s and did not reopen in the remaining 333 s, so 130 messages were never delivered. The two runs whose link opened with the Pixel 6 as central linked at 4 s and 62 s. The phones ran one after another, with the lab apps stopped between runs.

The matrix at `ea9e61ee` (`t138-*-3`, 2026-12-31) repeated the delay with the iPhone as central: `t138-p6m-per-classical-3` linked at 429 s and `t138-mp6-cen-pq-3` at 125 s, against 69 s and 30 s with the Pixel 6 as central. No link was lost in those runs.

Expected: two members of one mesh in reach link within the discovery and connect budget of their preset, in either role, and relink after a `ConnectionLost` while both still run.

## Acceptance criteria

- [x] The cause is found and stated, with the run records or HCI/sysdiagnose evidence that shows it (link layer, discovery, connect or the lab apps).
- [x] A test fails before the fix where a seam reaches the cause; if none does, the ticket says so.
- [x] A device rerun of the iPhone-central pairing links within the budget and relinks after a forced loss: at `504c7622`, `link-coc` linked in 42 s and 12 s; `link-stop` relinked after 39 of 40 stops (median 8.9 s and 7.3 s). `t142-fix-stop-2` cycle 8 missed the 60 s limit because the iPhone waited out a 30 s connect to an address that had gone dark; that is ticket 144 ([evidence](../../../docs/evidence/2026-12-31-android-advertising-power/README.md)).
- [ ] A `link-proximity` run, Pixel 6 advertising at `TX_POWER_HIGH` against an iPhone, still puts each phase in its bucket (ADR 0010 amendment of 2026-12-31, costs).

## Cause

Android advertised at the platform default, `TX_POWER_MEDIUM` (−7 dBm; `BleAdvertiser.PARAMETERS` set no power). With the phones in place, the iPhone 12 mini scanning as central heard the Pixel 6's payload 2 to 13 times in 180 s, at −78 to −86 dBm, and never kept a link (`t142-coc-p6m-per-1` to `-3`). The other way round the Pixel heard the iPhone constantly at about −70 dBm and linked in 13 s (`t142-coc-p6m-cen-1`). With only the power changed to `TX_POWER_HIGH` (+1 dBm) the iPhone heard the Pixel 275 to 411 times at −73 to −76 dBm and linked in 3 to 7 s (`t142-coc-p6m-per-txhigh-1` to `-3`). Evidence came from `[DEBUG-a7c1]` sighting and dial traces on the local throwaway branch `debug/t142-trace` in the lab worktree; the dial logic was not at fault.

A nearby advertiser at −30 dBm carrying the MESH bit without a payload drew the iPhone's first dial in every baseline run; the Pixel's stack logged no connection. iPhones keep their last scan response on air for at least 26 min after the app stops (`docs/agents/lessons.md`), so it was most likely a lab iPhone used earlier. The stale-address rule handled it as designed.

The cross-device matrix of 2027-01-01 ([evidence](../../../docs/evidence/2027-01-01-android-advertising-power-matrix/README.md)) ran 8 Androids against 5 iPhones, plus the Pixel 6 and iPhone 12 mini pair, at −7 dBm (`0d804ce5`) and +1 dBm (`b5a89a64`), the iPhone as central. At −7 dBm 4 of the 41 pairs linked late or never: Pixel 6 and Pixel 7 Pro with the iPhone 12 mini, Pixel 7 Pro with the iPhone SE (2016), and Xiaomi 12X with the iPhone 12 mini. At +1 dBm every pair linked within 12.2 s, and the median barely moved (5.8 s to 6.2 s). The weak advertisement hurts only some pairs, not the Pixel 6 alone.

Red test: `AndroidRadioAdvertisingTest.advertisesAtHighTransmitPowerSoIPhoneCentralsHearItAsFarAsItHearsThem` failed on the default power before the fix.

## Decisions

1. Owner 2026-12-31: opened from ticket 138 (decision 5); ticket 138's rules do not depend on it.
2. Owner 2026-12-31, option A: Android always advertises at `TX_POWER_HIGH` (ADR 0010 amendment of 2026-12-31). Rejected: tying the power to `Power`, and keeping −7 dBm as placement.
3. Owner 2026-12-31: choosing the power from the density class is ticket 143 (needs-triage); this ticket ships the fixed power.
4. Owner 2026-12-31, option A: the dead-address dial in `t142-fix-stop-2` is ticket 144 (needs-triage); this ticket ships the power fix. The `link-proximity` rerun waits for the owner to move the phones.
5. Owner 2027-01-01, option A: after the cross-device matrix, keep the fixed power and ship it; the energy cost stays with ticket 143. The matrix's failures unrelated to power are tickets 145 (OnePlus 6 links to no iPhone), 146 and 147 (Android central never linked to an iPhone SE), and 148 (a Mi 8 and iPhone SE (2016) link ended on GATT), all needs-triage.
