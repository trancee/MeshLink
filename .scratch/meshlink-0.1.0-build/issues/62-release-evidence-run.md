# Pass the 8-phone release evidence run

Status: done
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

5. Every message reaches every phone in the 8-phone line at `76a50e92` (D-83). Run `l62-unicast-253-1` at `4a17b7b8` failed with 200 of 280: the P10 lite got status 133 on every connect until a reboot. `l62-unicast-253-2` delivered 260 of 280, cut at the XCover 4, which logged `ML2002 ScanFailed` every window and relinked slowly; median latency was 1 s at 1 hop, 146 s at 3 and 344 s at 7. `-253-3` was stopped early for a thread dump of the XCover 4, which showed no blocked thread. `-253-4` delivered 260 of 280: the Nothing Phone (2) lost both CoC links at once and dialed each peer twice (single redial, PR #254), and one of its links stayed open and silent after the iPhone X forgot it (D-83; idle loss is ticket 130). `l62-unicast-256-1` at `76a50e92` passed on all 8 phones, 280 of 280, with median latency 0.8 s at 1 hop, 47 s at 3 and 92 s at 7.
6. The pairwise and mesh matrix at `76a50e92` passed 66 of 71 runs, including all 4 mesh scenarios; each of the 5 failures passed on 2 reruns.
   - `t62-p10lite-pixel6-2-dm-post-quantum` and its rerun `-r6` (one of 5 more) left one message `Delivered`, not `Read`: a link drop within the 2 s read-receipt batch lost the read receipt, and a read receipt was sent once. A recipient now lists a read message in a read receipt again whenever a later copy arrives (D-84, PR #270). That repairs only a read receipt lost together with its delivery receipt, because the sender stops retrying at `Delivered`; a read receipt lost alone needed D-88 (decision 8). The drops were a supervision timeout (platform code 8) and a `ProtocolError` close that 20 probe runs did not reproduce (ticket 131).
   - `pixel6`–`se2016` runs `1-dm-unsecured` and `2-dm-classical` never linked, and `2-frag-coc` lost its link 4 times. All three fell between 21:05 and 21:35 and passed twice each on rerun: a radio-environment window.
   - `1-frag-coc` acknowledged fragments 106 to 175 s late. It failed again at `eb71e5e1` (`t62rc-pixel6-se2016-1-frag-coc` and both reruns), so it was a product bug: CoC records went uncredited, and timed retries queued more 131 kB copies in the OS socket buffer. A proved certificate also resent messages already sealed. Ticket 132 fixed both (D-85, D-86, PR #273).

7. The release evidence runs again at the release candidate commit, after PRs #257–#272 (option A). The run at `76a50e92` predates them. The matrix at `eb71e5e1` passed 72 of 76 and found the ticket 132 defect. PR #273 changed CoC links, so the evidence runs once more at `4be04fe8` (owner, 2026-12-13, option A: the full matrix at one commit; a `mesh-line-unicast` miss there is diagnosed before this ticket closes). The rerun also covers these device checks from the review of PRs #257–#268:
   - `mesh-line-store`: a relay stops and restarts; the held frame is handed over after the restart and not sent back to its source (#260, and #257's stop and restart).
   - `mesh-line-churn`: each dropped link reconnects once and closes without a reconnect loop. An Android peripheral's local disconnect reaches the central (#263, #269).
   - `direct-message` under every profile: a message reaches `Read` after a link drop within the read-receipt batch (#267, D-84).
   - `mesh-line-unicast` on 8 phones: the P10 lite under load drops relayed frames rather than growing memory, and receipts and GRAFTs keep flowing (#266).
   - Pre-#264 simulator latencies aren't comparable, so the P4 baseline comes from this run only.

   The checks no scenario covers yet move to ticket 63.

8. Owner, 2026-12-13, option A: the record is the matrix at `4be04fe8`, plus a 32-run delta loop at `ddd8821b` for the two fixes merged after it. The `t62f` matrix passed 71 of 76 runs on its first pass; the 5 misses passed on rerun (`-r2`). The mesh misses came from the P10 lite's Bluetooth stack degrading over the long matrix: before a reboot, `link-credit` runs with `ip15` linked after 80 and 130 s, after it within 5 and 15 s. To diagnose the 2 direct-message misses, the loop `d62b` (32 runs: `xcover4`–`nothing2` and `p10lite`–`ip12mini`, unsecured and classical, roles swapped) passed 29. All 3 misses were `p10lite`–`ip12mini` runs, and the P10 lite's logcat showed 3 faults:
   - its `GattService` threw a `ConcurrentModificationException` in Huawei's `BluetoothFreeze` inside `clientConnect`, so the connect never started (external);
   - its MTU callback never came after `configureMTU() - No connection for`, so the attempt waited the 30 s negotiate bound. An Android 8 central now bounds the MTU exchange and service discovery by 5 s (D-87, PR #275, ticket 133);
   - in `d62b-4` both ends reached `Delivered` and the link dropped 1.1 s later, inside the read-receipt batch. No link carried the batch, and D-84 can't help after `Delivered`. A recipient now keeps a read receipt no link wrote and sends it on the next link (D-88, PR #276, ticket 134).

   The loop again at `ddd8821b` (`d62c`) passed 31 of 32, all 16 `p10lite`–`ip12mini` runs included. Its one miss, `xcover4`–`nothing2` with no link (`d62c-3-xcover4-1-unsecured`), ended every one of `xcover4`'s connects with HCI reason `0x3E` (connection failed to be established): the Nothing Phone (2)'s controller never completed the connection, an external fault the library retried as designed (owner: external, no ticket).

## Acceptance criteria

- [x] An agent runs `tools/lab/` from a dedicated worktree at the release candidate commit on `main`, and records that commit. The owner is on call for physical faults.
- [x] **Pairwise:** each pair runs twice, roles swapped. The plan covers Android↔Android (`p10lite`–`pixel6`, `xcover4`–`nothing2`), Android↔iOS (`p10lite`–`ip12mini`, `pixel6`–`se2016`, `xcover4`–`ipx`, `nothing2`–`ip15`) and iOS↔iOS (`se2016`–`ip12mini`, `ipx`–`ip15`), so every pairing includes the oldest and the newest OS on each side.
- [x] Each pair runs discovery, handshake, direct unicast with delivery and read receipts, and a 128 KiB message over GATT, plus over L2CAP CoC where both phones support it. Direct unicast runs under `Unsecured`, `Classical` and `PostQuantum`; the other scenarios run under `Classical`.
- [x] **Mesh:** the 8 phones form a mixed-platform line of at least 3 hops, forced by the lab-only topology filter from ticket 43. Routed unicast, signed broadcast, store-and-forward (a relay goes offline and returns) and link churn each pass under `Classical`.
- [x] **Pass:** every message is delivered within its lifetime, exactly once and intact, receipts match, and no phone crashes or shows an ANR. A miss blocks the release unless the record root-causes it to an external fault. A product bug becomes a new ticket with a `VirtualAir` regression case, and the run repeats after its fix.
- [x] **Baseline (P4):** the record holds latency, throughput and connect time per scenario and pair, with the environment metadata of T11, marked as the 0.1.0 baseline.
- [x] `python3 tools/lab/lab.py evidence --run <dir>` writes the record with every T9 field. Bluetooth addresses are pseudonymized, and only aliases appear. Density stays simulator evidence and background behavior is marked unverified.
- [x] The `CHANGELOG.md` "Unreleased" section links the record. `python3 tools/check_private.py` and the docs checks pass.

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
