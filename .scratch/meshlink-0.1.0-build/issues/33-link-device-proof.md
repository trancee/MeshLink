# Prove the link layer on real phone pairs

Status: done
Type: HITL
Blocked by: 30, 31, 31a, 31b, 32, 32a, 32b

## Behavior

The M4 exit criterion holds on real phones: links rotate, fragment, flow-control, rekey and upgrade to L2CAP CoC where both phones support it. The runs also confirm the `CREDIT` window of ticket 29 and the proximity buckets of ticket 32. The agent prepares the scenarios. The owner runs them in the home lab, and each run becomes a T9 evidence record.

New lab scenarios, each with a timeout:

- **`link-rotation`:** a gated `Classical` pair stays linked across at least 3 own rotations and one resolving-key update; neither side ever shows a second peer. An open-mesh run stays linked across the rotations with one peer, the link never closes, and no resolving key moves (S4).
- **`link-fragments`:** bursts of multi-record direct messages both ways, up to the largest size the API accepts before ticket 50, on GATT and on CoC. Every message arrives once, intact, and any `BUSY` is followed by a retry.
- **`link-rekey`:** a secured link held for more than 3,600 s with steady traffic shows a rekey in each direction and no drop.
- **`link-coc`:** the link switches to CoC on pairs where both support it, and stays on GATT otherwise. A forced CoC close ends the link; a fresh GATT link follows and switches again.
- **`link-phy`:** the Android central's trace shows a 2M request both ways from API 29, LE 1M and LE 2M initiating PHYs on every extended connect on API 29–36, and no PHY command on `p10lite`.
- **`link-credit`:** sustained GATT notification bursts from the peripheral with the `gatt-credit-window` of 8 records (ticket 29). The peripheral never exceeds its credits, no notification is dropped, and the link stays up past 60 s after the burst, on the two pairs that failed in the bake-off: `ip15`↔`p10lite` and `se2016`↔`pixel6`.
- **`link-proximity`:** the phones stand at about 0.3 m, 2 m and 8 m in turn; each side records `Peer.proximity` (smoothed RSSI and bucket) over time. Each phase lasts 90 s, and the median RSSI in its last 30 s falls at least 5 dB below the phase before (S7); the most common bucket per phase is recorded. After the last phase one phone stops, and the other drops it from its peers within 30 s. The device doesn't check `Unknown`: the stale rule is unit-tested (S1).

Pairs, one per platform pairing plus the oldest Android:

| Pair | Covers |
|---|---|
| `pixel6` + `nothing2` | Android↔Android, CoC, 2M |
| `pixel6` + `ip15` | Android↔iOS, CoC |
| `ip15` + `ip12mini` | iOS↔iOS, CoC |
| `p10lite` + `pixel6` | Android 8: GATT only, 1M, no PHY commands; `p10lite` central, since Android 8 can't advertise MESH ([ADR 0010](../../../docs/adr/0010-discovery-and-advertising.md) amendment "single advertising instance") |
| `ip15` + `p10lite` | `link-credit`: bake-off failure pair |
| `se2016` + `pixel6` | `link-credit`: bake-off failure pair |

## Spec and ADR references

- [ADR 0009](../../../docs/adr/0009-ble-bearers-and-phy-policy.md) decisions 1–9 and [ADR 0010](../../../docs/adr/0010-discovery-and-advertising.md) decisions 3–6.
- [link.md: Fragments](../../../docs/spec/link.md#fragments), [Busy reply](../../../docs/spec/link.md#busy-reply), [Rekey](../../../docs/spec/link.md#rekey), [Bearer switch](../../../docs/spec/link.md#bearer-switch), [Resolving key update](../../../docs/spec/link.md#resolving-key-update).
- [ADR 0017](../../../docs/adr/0017-testing-architecture.md) decisions 7, 8 and 13, and the 2026-11-13 [amendment](../../../docs/adr/0017-testing-architecture.md#amendments).
- [Bearer bake-off library rules](../../../docs/evidence/2026-11-bearer-bakeoff/library-rules.md), the baseline for CoC and PHY behavior; R14 is the flow-control evidence behind the `CREDIT` frame.
- [Ticket 29](29-link-limits-flow-control.md) (`CREDIT` frame, `gatt-credit-window` = 8) and [ticket 32](32-phy-advertising-scanning.md) (proximity EWMA and buckets, recorded in an ADR 0007 amendment).
- [Lessons, Device lab](../../../docs/agents/lessons.md#device-lab).

## Owner decisions (2026-12-06)

- Q1 A: the lab reads link-layer counts the public diagnostics don't show through an internal hook: `REKEY`s sent and received per link, own advertisement rotations, resolving keys announced and learned.
- Q2 A: an internal call hastens the next resolving key, so `link-rotation` sees a key change in minutes instead of a day.
- Q3 A: an internal call closes a link's CoC channel, so `link-coc` proves the relink after a lost channel.
- All three are `MeshLink.linkLab` (ADR 0007 amendment of 2026-12-06, link lab hooks).

Scenario rules (owner, 2026-12-06, all A):

- S1 `link-proximity`: fixed 90 s phases at 0.3 m, 2 m and 8 m with a countdown cue from `lab.py`; the most common bucket in the last 30 s of each phase decides. No device `Unknown` check: after the phases one phone stops and the other must drop it from its peers within 30 s; the stale rule is unit-tested.
- S2 `link-credit`: `linkLab` also counts credits granted and credited notifications per link (ADR 0007 amendment of 2026-12-06, link lab credit counts); on each side notifications ≤ credits granted.
- S3 run durations go up to 7,200 s; `link-rekey` runs 4,200 s by default.
- S4 an open-mesh `link-rotation` passes with one peer, no link close and no resolving key moved.
- S5 `link-coc`: one `BearerSwitched` (ML3010) per link, and one L2CAP CoC connection request per link in the Android HCI trace.
- S6 (owner, 2026-12-07, A) link counts: when both phones link at once, the spec keeps one link and closes the other as `DuplicateLink`; that collapse counts neither as an open nor as a close. Each link scenario checks 15 s before its end (not before its middle) and keeps running to the end, so the peer's own stop never counts as a close. Found on the first `link-rotation` run, which failed only on these two closes.
- S7 (owner, 2026-12-08, A) `link-proximity` checks ordering, not buckets: on `pixel6`↔`ip15` and `pixel6`↔`nothing2` the same distance read up to 26 dB apart across pairs and directions, so no fixed thresholds fit every direction, while every direction's median fell at least 7.8 dB per step (ADR 0007 amendment "proximity on phones"). Each phase's median RSSI must fall at least 5 dB below the phase before. Per-model calibration is ticket 120.

## Acceptance criteria

- [x] AFK: `tools/lab/` and the lab app gain the seven scenarios above, each with a timeout and a pass rule.
- [x] Owner: every scenario passes on every pair in the table where it applies; `link-coc` expects GATT on the `p10lite` pair. 16 passing runs in [the link-layer record](../../../docs/evidence/2026-12-08-link-layer/README.md), `link-rotation` gated and open, `link-fragments` on GATT and CoC.
- [x] Owner: each CoC run records exactly one `BearerSwitched` (ML3010) per link, and the Android HCI trace shows exactly one L2CAP CoC connection request per link (S5), and the `p10lite` run shows no PHY command.
- [x] Owner: flow control holds during `link-fragments` on the Android peripheral: no `already congested` drop, and no iOS close about 30 s after a burst (rule R14).
- [x] Owner: `link-credit` passes on `ip15`↔`p10lite` and `se2016`↔`pixel6`. If the window of 8 fails, the agent changes `gatt-credit-window` through a spec change (D-xx entry, regenerated vectors) and the ADR 0009 amendment of ticket 29, and the run repeats.
- [x] Owner: `link-proximity` runs on `pixel6`↔`ip15` and `pixel6`↔`nothing2`. Each phase's median RSSI falls at least 5 dB below the phase before, on both phones. Fixed bucket thresholds can't match every pair (S7), so the buckets are recorded, not checked.
- [x] `python3 tools/lab/lab.py evidence --run <dir>` writes one T9 record per run under `docs/evidence/`, with throughput, connect time and rekey times per pair, and environment metadata. Only aliases appear, and `python3 tools/check_private.py` passes.
- [x] A failure is fixed in its owning ticket's code with a regression test, then the run repeats. No retry hides it (ADR 0017 decision 13).

## Proof commands

Profile names are the ones ticket 16 defines.

```sh
python3 tools/lab/lab.py run --scenario link-rotation --devices pixel6,ip15 --profile classical
python3 tools/lab/lab.py run --scenario link-fragments --devices pixel6,nothing2 --profile classical
python3 tools/lab/lab.py run --scenario link-rekey --devices ip15,ip12mini --profile classical
python3 tools/lab/lab.py run --scenario link-coc --devices pixel6,ip15 --profile classical
python3 tools/lab/lab.py run --scenario link-phy --devices p10lite,pixel6 --roles central,peripheral --profile classical
python3 tools/lab/lab.py run --scenario link-credit --devices ip15,p10lite --roles peripheral,central --profile classical
python3 tools/lab/lab.py run --scenario link-credit --devices se2016,pixel6 --profile classical
python3 tools/lab/lab.py run --scenario link-proximity --devices pixel6,ip15 --profile classical
python3 tools/lab/lab.py run --scenario link-proximity --devices pixel6,nothing2 --profile classical
python3 tools/lab/lab.py evidence --run <dir>
python3 tools/check_private.py
```

## Findings

- `t33-coc-pi` (pixel6 central, ip15 peripheral) failed: after the deliberate drop, the iPhone closed each new CoC channel about 10 s after it opened (18 opens, 17 closes), while the ACL link stayed up. Cause: freeing a closed `CBL2CAPChannel` closes the peer's current channel on the same PSM, and Kotlin/Native's timer garbage collection freed it. Fix: the iOS radio keeps closed channels until its session ends (owner decision C; ADR 0009 amendment of 2026-12-07). Rerun as `t33-coc-pi-2`.
- Not a defect: `t33-coc-pi-debug` (ip15 central) counted 2 bearer switches on 1 link because it ran with role `any` for 60 s, so the deliberate drop collided with a duplicate-link collapse. `t33-coc-ip-fix` (ip15 central, pixel6 peripheral, fixed roles) passed, and the Pixel 6 saw the iPhone's close about 0.2 s after the switch.
- `t33-coc-p10` (p10lite central, pixel6 peripheral) failed: the first link dropped about 7 s after it opened (P10 lite `platformCode` 19); the earlier `link-phy` runs on this pair show the same drop. The Pixel 6 host sent HCI Disconnect 0x13 about 4 s after another app's GATT client, the link's only holder, let go of it. A GATT server holds no link. Fix: the Android radio holds a central's link with a direct `BluetoothGattServer.connect` (ADR 0009 amendment of 2026-12-07). Rerun `t33-coc-p10-fix` passed on both phones, with that app holding and letting go of the link again. The run's verdict is fail only because the P10 lite's Android 8 btsnooz buffer does not reach the trace window.
- `t33-credit-ip`, `t33-credit-ip-2`, `t33-credit-ip-dbg2` (ip15 peripheral, p10lite central, `link-credit`) failed: the P10 lite received all 20 messages of 8,192 B, but 10 or 11 stayed `Sent` on the iPhone. The link carried about 5.5 KB/s, so the burst outlasted the session: at about 16 s the sender's second retries ended it and the waiting messages were sealed again as first messages, one at a time per peer. The receiver's receipts for the copies it took still came, but the sender matched them against each message's current draft, which was empty while its first message waited. Fix: a receipt matches the message's kept `message_id` (spec `end-to-end.md` "Sessions"). VirtualAir regression `receiptsForCopiesSentBeforeTheSessionLapsedStillCount` at 5,500 B/s. Rerun `t33-credit-ip-3` passed: all 20 `Delivered`, 519 notifications against 605 before.
- `t33-credit-se` (se2016 peripheral, pixel6 central, `link-credit`) failed only on time: the link opened at 139 s, so the burst's last 3 messages arrived after the check at 165 s. Credits held (440 notifications, 440 granted). Rerun `t33-credit-se-2` linked at 10 s and passed: 519 notifications, 524 credits, all 20 `Delivered`. The slow link-up is [ticket 119](119-intermittent-slow-link-up.md).
- `t33-prox-pi-3` (pixel6 central, ip15 peripheral) and `t33-prox-pn` (pixel6 central, nothing2 peripheral) failed the bucket check (`[Immediate, Far, Far]` on ip15; `[Near, Near, Far]` and `[Near, Far, Far]` on the `pixel6`↔`nothing2` pair), though every direction's median RSSI fell with distance; see S7 and the ADR 0007 amendment "proximity on phones". In `t33-prox-pi-3`, ip15's smoothed RSSI also jumped from −76 to −25 dBm for 3 samples: CoreBluetooth reported 127 ("RSSI is not available"), which the iOS adapter took as a reading. Fixed: such a discovery is no sighting and such a read fails (`AppleRadioDiscoveryTest`, `AppleRadioCentralTest`).
- `t33-coc-pn` (pixel6 central, nothing2 peripheral) failed: after the deliberate drop the phones never linked again. The central relinked over the open connection 1.2 s after its first handshake, and the responder's `handshake-neighbor-interval` (2 s per address, D-20) dropped the new message 1 silently (`ML4002 HandshakeLimitDropped`). Android left the connection up, so the central waited out its 10 s handshake timeout. Fix (owner A, D-73, #217): an initiator paces its handshakes to one address by the same interval. VirtualAir regression `aChannelLostWithinTheNeighborIntervalLinksAgainWithoutADroppedHandshake`. Rerun `t33-coc-pn-2` passed: relink 1.9 s after the drop, one CoC request per link on both phones.
- `t33-coc-pn-fix` passed on both phones but failed nothing2's HCI count (1 request for 2 links): Qualcomm's stack stamps the snoop log in local time, and the lab read it as UTC, so the window fell in an hour-old log. Fixed in the lab: the bugreport's own records tell the clock (owner A, #218; [Lessons, Device lab](../../../docs/agents/lessons.md#device-lab)).
- `t33-credit-ip-3` ran on the unpushed pre-squash commit of #215; `t33-credit-ip-4` repeats it on main and passed (524 credits, 519 notifications on both phones, all 20 `Delivered`).

## Docs to update

- `docs/evidence/<date>-link-layer/` (new, generated by `lab.py evidence`).
- `docs/agents/lessons.md`: any new device-lab fact found during the runs.
- Only if a run forces a change: the ADR 0009 amendment and `limits.json` (credit window), or the ADR 0007 amendment (proximity thresholds).

## Devices needed

- Android: `pixel6`, `nothing2`, `p10lite`, through the remote adb server.
- iOS: `ip15`, `ip12mini`, through `devicectl`; `se2016` (iOS 15) through libimobiledevice with the team B bundle.
