# Pass the 8-phone release evidence run

Status: ready-for-human
Type: HITL
Blocked by: 43, 57, 61

## Behavior

The 0.1.0 build passes every pairwise and mesh scenario of ADR 0017's release amendment on the 8 release phones, and the run becomes a T9 evidence record in `docs/evidence/`. Every message arrives exactly once, intact and within its lifetime, with matching receipts and no crash or ANR. Latency, throughput and connect time become the P4 baseline for later releases.

## Spec and ADR references

- [ADR 0017](../../../docs/adr/0017-testing-architecture.md#amendments), 2026-11-13 amendment: release phones, pairwise and mesh scenarios, pass criteria, lab app, who runs it, pseudonymized addresses. [Decisions](../../../docs/adr/0017-testing-architecture.md#decision) 7 and 8: tools in `tools/lab/`, a record per run, both roles, oldest and newest OS on each side.
- [0.1.0 map ticket 06](../../meshlink-0.1.0/issues/06-release-device-evidence.md#answer).
- [ADR 0019](../../../docs/adr/0019-release-versioning-and-api-compatibility.md#decision) decision 7, step 1: the release workflow checks that the changelog links this record.
- [ADR 0009](../../../docs/adr/0009-ble-bearers-and-phy-policy.md#decision): L2CAP CoC only where both phones support it; Android 8 and 9 stay GATT only. [Lessons](../../../docs/agents/lessons.md#device-lab): never send PHY commands to `p10lite`.
- Constitution T9 and P4 in [`CONSTITUTION.md`](../../../CONSTITUTION.md).

## Decisions

Owner, 2026-12-09:

1. `direct-message` asks for a read receipt and the receiver calls `markRead()`; a phone passes only when its message reaches `Read`, under every profile. The record lists send to `Read` per phone.
2. Store-and-forward runs as a new lab scenario `mesh-line-store` on 4 or more phones: a middle relay stops its node for 120 s while the ends keep sending, then restarts. Every message is delivered exactly once within its lifetime.
3. `p10lite` is central in both runs of each of its pairs, and the record says why: Android 8 can't advertise ([ADR 0009](../../../docs/adr/0009-ble-bearers-and-phy-policy.md#decision), ticket 66).

Owner, 2026-12-10:

1. A mesh line gets 180 s, not 60 s, to link every phone to its neighbors; sending starts then, and `mesh-line-store`'s relay stops at 300 s. In 8-phone `mesh-line-unicast` runs every message arrived, yet 2 to 4 phones linked in 63 to 159 s. A dial probe showed where the time went: each phone dials its non-neighbors one at a time, and each such dial connects and handshakes (about 5 s) before the lab's line filter refuses it (`ip15` 7 dials in 44 s); single 30 s unreachable dials and runs of GATT 133/147 retries added the rest. The filter can't skip non-neighbors before dialing, because their tag resolves only after the handshake. Three phones linked within 37 s, so the cost grows with the number of phones in reach, a lab artifact rather than a product bug.

Owner, 2026-12-11:

1. Every GATT request on an open Android link waits at most 30 s for its callback, then closes the link, as a transient loss for a central (D-81). In the 8-phone `mesh-line-unicast` run `l62-unicast-242-2`, after the 180 s line-up linked every phone within 119 s, the P10 lite's link to the iPhone 15 stayed open from 107 s to the end with no traffic either way; every other message arrived. The lab app now writes its diagnostics to the platform log, so the next stall shows its events in logcat.

Owner, 2026-12-12:

1. On Android before 9 a central's write waits at most 5 s for its callback, then closes the link as a transient loss (D-82). Reruns of `mesh-line-unicast` at `a26569c8`: `l62-unicast-243-1` and `-3` failed, `-2` passed. In both failures the P10 lite's `GattService` logged `writeCharacteristic() - No connection for` its live link to the iPhone 15 exactly 30 s before the D-81 close: the stack had dropped the open link from its connection map and ignored its writes. Run 1's last link (174 s to the end) stayed silent with no such line and no D-81 close; that is not explained yet.
2. Diagnose slow multi-hop delivery before the Android 8 dial hold (option A). Run `l62-unicast-250-1` at `627fed35` failed: D-82 closed each dropped P10 lite link 5 s after `No connection for` and it relinked about 6 s later, but 7 of its 8 link losses came within 3 s of its connect attempt to another phone. On every phone, messages sent at 180 s were delivered after a median 4 s at 1 hop, 26 s at 2, 72 s at 3 and 263 s at 7, with no link closing during the burst. A `VirtualAir` probe of the same burst (branch `prototype/slow-line-delivery`) delivers 7 hops within 17 s, 24 s with 100–300 ms per write, and matches the phones only with links capped near 1.5 kB/s; the middle link carries about 106 kB each way. Only the CoC-capable phones logged `ML3010`, so positions 0 to 3 talk over GATT, and every slow 1-hop delivery involves the XCover 4.
3. The lab measures each link's rate (option B): `LinkCounts.bytesSent` and `bytesReceived` by peer, which the `mesh-line-*` scenarios sample every 5 s with the snapshot's queues and frame counters (ADR 0007, lab link byte counts).
4. `mesh-line-unicast` paces its sends, one message every 2 s per phone, round by round over the other phones (option B), and the phones' slow links are diagnosed next (option A). Run `l62-unicast-252-1` at `dac048fd` delivered 180 of 280 messages. The line is in the low density class, so every unicast floods and no phone found a route; latencies clustered at the low-class retry times, and each retry floods again. The `ML6001` evictions (about 195) dropped relays' backup copies, not messages. A `VirtualAir` probe of the 8-phone burst (`PrototypeLineTest`, branch `prototype/slow-line-delivery` at `e0b58b6f`) delivers all 280 within 120 s at 1,500 B/s per link, 232 at 500 B/s (276 with retries off), and 119 at 250 B/s; pinning the medium class delivers fewer. The middle link carries 155 to 190 kB each way, against about 28 kB with ideal routing. The phones' GATT links moved 0.1 to 0.5 kB/s, far below the 5.5 to 82 kB/s ticket 33 measured, so the stalled links are the main cause, not the burst.

## Acceptance criteria

- [ ] An agent runs `tools/lab/` from a dedicated worktree at the release candidate commit on `main`, and records that commit. The owner is on call for physical faults.
- [ ] **Pairwise:** each pair runs twice, roles swapped. The plan covers Android↔Android (`p10lite`–`pixel6`, `xcover4`–`nothing2`), Android↔iOS (`p10lite`–`ip12mini`, `pixel6`–`se2016`, `xcover4`–`ipx`, `nothing2`–`ip15`) and iOS↔iOS (`se2016`–`ip12mini`, `ipx`–`ip15`), so every pairing includes the oldest and the newest OS on each side.
- [ ] Each pair runs discovery, handshake, direct unicast with delivery and read receipts, and a 128 KiB message over GATT, plus over L2CAP CoC where both phones support it. Direct unicast runs under `Unsecured`, `Classical` and `PostQuantum`; the other scenarios run under `Classical`.
- [ ] **Mesh:** the 8 phones form a mixed-platform line of at least 3 hops, forced by the lab-only topology filter from ticket 43. Routed unicast, signed broadcast, store-and-forward (a relay goes offline and returns) and link churn each pass under `Classical`.
- [ ] **Pass:** every message is delivered within its lifetime, exactly once and intact, receipts match, and no phone crashes or shows an ANR. A miss blocks the release unless the record root-causes it to an external fault. A product bug becomes a new ticket with a `VirtualAir` regression case, and the run repeats after its fix.
- [ ] **Baseline (P4):** the record holds latency, throughput and connect time per scenario and pair, with the environment metadata of T11, marked as the 0.1.0 baseline.
- [ ] `python3 tools/lab/lab.py evidence --run <dir>` writes the record with every T9 field. Bluetooth addresses are pseudonymized, and only aliases appear. Density stays simulator evidence and background behavior is marked unverified.
- [ ] The `CHANGELOG.md` "Unreleased" section links the record. `python3 tools/check_private.py` and the docs checks pass.

## Proof commands

```sh
python3 tools/lab/lab.py run --scenario <name> --devices <alias>,<alias> --profile <p>
python3 tools/lab/lab.py evidence --run <dir>
python3 tools/check_private.py
npx --yes markdownlint-cli2@0.24.1 "**/*.md"
typos
lychee --offline .
```

Scenario and profile names are the ones ticket 16 defines, one run per pair, role order, scenario and profile in the plan above.

## Docs to update

- `docs/evidence/<date>-release-0.1.0/` (new; generated by `lab.py evidence`).
- `CHANGELOG.md`: the evidence link.
- [`docs/agents/lessons.md`](../../../docs/agents/lessons.md#device-lab): new root causes.

## Devices needed

`p10lite`, `xcover4`, `nothing2`, `pixel6` through the remote adb server (`adb-server`); `ip15` and `ip12mini` through `xcrun devicectl`; `se2016` and `ipx` through libimobiledevice. Both free signing teams, re-signed within 7 days. The owner, for physical faults.
