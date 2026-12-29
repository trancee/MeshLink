# 0009: BLE bearers, PHY policy and link rules

Status: accepted (2026-11-02; ticket "Which BLE bearer(s) and PHY policy should MeshLink use?"). Version: 26 (amended 2026-11-02, ADR 0010; 2026-11-08, protocol spec; 2026-11-14, Android adapter; 2026-11-15, iOS adapter; 2026-11-16, link limits and flow control; 2026-11-18, bearer switch; 2026-11-18, Android CoC adapter; 2026-11-18, iOS CoC adapter; 2026-11-25, central-only nodes; 2026-12-03, platform adapter rules; 2026-12-04, bounded queues; 2026-12-06, chunk size; 2026-12-07, closed iOS CoC channels; 2026-12-07, Android peripheral link hold; 2026-12-09, Android connect timeout; 2026-12-09, record credits; 2026-12-11, refusals by identifier; 2026-12-11, abandoned connection attempts; 2026-12-11, negotiation timeout; 2026-12-11, answer timeout; 2026-12-12, Android 8 write timeout; 2026-12-13, channel credits; 2026-12-13, Android 8 setup timeout; 2026-12-29, iOS state kept through power loss; 2026-12-29, newer link from the same central).

## Context

Two phones can carry MeshLink frames over a GATT link (notifications plus write-without-response) or over an L2CAP connection-oriented channel (CoC). Both run on 1M or 2M PHY. The choice affects interoperability, setup time, throughput, latency and how much platform code MeshLink carries.

The device-lab bake-off answered this on real phones; the simulator never counts as radio evidence. Its numbers, method and raw data are in [the bake-off evidence](../evidence/2026-11-bearer-bakeoff/README.md), and the library rules it produced are in [library rules](../evidence/2026-11-bearer-bakeoff/library-rules.md). Dates: 2026-11-01 13:11 to 2026-11-02 09:38 CET.

- **Phones:** five iPhones (iOS 15.8 to 27.0) and seven Android phones (API 26 to 37).
  - Two Android phones were excluded: the OPPO CPH2385 was unreachable (0 of 400 scans), and the Redmi Note 11 refused installs.
- **Throwaway branch:** `prototype/bearer-bakeoff`.

Measured, medians unless noted:

| Measure | GATT | CoC |
|---|---|---|
| Opened, Android 10+ ↔ iPhone, both directions | 43–50 / 50 as Android central; 50 / 50 as iPhone central | 49–50 / 50 of connections where GATT had succeeded |
| Setup time | 1.3–3.7 s (GATT connect and discovery) | about 160–380 ms more, on top of GATT |
| Throughput, Android central | 47–79 KB/s | 53–82 KB/s (1.0–1.3×) |
| Throughput, iPhone central | 19–31 KB/s | 22–35 KB/s |
| 64 B echo, Android central | 30–45 ms | 23–32 ms |
| 64 B echo, iPhone central | 60 ms | 60 ms |
| Post-quantum handshake (XXhfs), Android central | 101–134 ms | 68–106 ms |

- **Pre-registered CoC criterion:** at least 95% CoC success on Android 10+ ↔ iOS, plus either at least 1.5× throughput or a lower round trip.
  - Success is met, counted over connections where GATT had succeeded.
  - Throughput is not met.
  - The round trip is lower only with an Android central.
  - The user chose to ship CoC anyway, as an upgrade (decision 1).
- **iPhone centrals:** iOS picks a connection interval of about 30 ms that apps cannot set, so round trips land on 60 or 120 ms.
- **2M vs 1M PHY** (Android ↔ Android): 2M gave 1.4–1.9× the throughput on GATT and CoC, with no extra connect failures.
- **Connect failures:** first connects often fail with status 133 or 147.
  - Up to 3 retries fixed most of them: Pixel 6 → S10e 9/20 → 19/20, S10e → Pixel 6 14/20 → 20/20.
  - A 500 ms delay before connecting did not help (8/20).
- **Crossed connections** (both phones connect to each other at the same time): the keep-one rule held in every crossed round, with 0 violations; detection took a median 299 ms.
- **Concurrent links:** Android central reached 7–8 links, Android peripheral 8 and iPhone central 8–9. These are lower bounds, limited by the phones available.
  - **iPhone incoming links, by iOS version** (step 6, one phone each): the SE 2016 (iOS 15) and iPhone X (iOS 16) held 3 incoming links and stayed visible. At 4 they kept the links but became invisible to every scanner, though iOS still reported advertising, and a 5th central could not connect. The iPhone 15 (iOS 17), SE 2020 (iOS 18) and 12 mini (iOS 27) held 6, the most centrals available, and stayed visible.
  - In step 4 the iPhone 15 closed incoming links at 3–4; step 6 did not reproduce it.
- **iPhone-central link closes:** on a reconnect, iOS reads the peer's GAP Device Name 12–13 s after connecting.
  - When the Android peripheral is busy sending a burst of notifications, its stack drops the reply (`failed to write data to L2CAP`).
  - iOS disconnects exactly 30 s later (iOS reason 722, HCI 0x13). The app sees a close with no error.
- **Android 8 and 9:** the P10 lite (API 26) and XCover 4 (API 28) first looked broken.
  - Both root causes were in the prototype. `readPhy()` aborted the P10 lite's Bluetooth stack. Scanner registrations leaked on the XCover 4 until none were left.
  - After the fixes, the P10 lite connected 16–17 of 20 times as central. The XCover 4 connected 24–25 of 25 in three directions, but only 16 of 25 as central to an iPhone 15.
  - Neither supports 2M. Android 8 and 9 have no CoC API: `createInsecureL2capChannel` arrived in API 29.

## Decision

1. **Bearers:** v1 ships both GATT and L2CAP CoC.
   - Every link starts on GATT. GATT carries discovery, capability exchange and the CoC channel number (PSM).
   - When both phones support CoC (Android 10+, iOS), the link upgrades to an unbonded CoC.
   - If the channel fails to open, or closes later, the link falls back to GATT without losing the session.
   - CoC is on by default; an app may disable it in config.
2. **CoC link security:** unbonded (insecure) CoC only. MeshLink's own encryption protects the data in the classical and post-quantum profiles (ADR 0002).
   - Bonding would ask the user to pair, which breaks joining a mesh, and bonded CoC is untested.
   - In the unsecured profile the bearer adds no protection (ADR 0001).
3. **PHY:** connect with the 1M|2M initiating mask, never 2M only, then request 2M. 1M stays when the peer can't do 2M.
   - Send PHY commands (`setPreferredPhy`, `readPhy`) only when the phone reports 2M support.
   - Coded PHY is out of scope for v1 because it is untested.
4. **Connect retries:** retry a GATT connect that ends with status 133 or 147 up to 3 times, with a backoff of 500 ms × n.
   - A close about 30 s after connect with no error counts as a transient link loss and goes through the same retries.
5. **Crossed connections:** a deterministic keep-one rule keeps exactly one link per pair of phones; both sides compute the same answer.
6. **Link limits:** an iPhone accepts at most 3 incoming (peripheral-role) links on every iOS version. It makes any further links as central.
   - iOS 15 and 16 need it to stay discoverable. iOS 17 and later measured 6; that headroom is kept for a later release, because the routing simulation found no loss at 3 and no gain at 4 (ADR 0008), and the iPhone 15 closes in step 4 are unexplained.
7. **Flow control:** the peripheral side paces notification bursts with credits or acknowledgments, so the platform's own requests still get through.
   - Android's `onNotificationSent` means queued, not sent.
   - Bulk data prefers CoC when it is up, because CoC has its own flow control.
8. **Platform rules:**
   - every `startScan` has a matching `stopScan` on every path, including errors, timeouts and cancellation;
   - every Android GATT operation retries when the stack reports it busy;
   - `openGattServer` retries;
   - the iOS peripheral reuses a link through the control read when a reconnecting central sends no new subscribe.

   The complete list, with evidence runs, is in [library rules](../evidence/2026-11-bearer-bakeoff/library-rules.md).
9. **Support tiers:** Android 10+ and iOS 15+ are fully supported. Android 8 and 9 are allowed but not fully supported.
   - They run GATT only.
   - Their known device problems are documented, and failures there are not release blockers.

## Alternatives

- **GATT only** (the first recommendation): one code path and simpler maintenance. Rejected by the user because CoC is the more modern bearer, lowers latency with Android centrals and speeds up the post-quantum handshake by about 30%.
- **CoC only, no GATT fallback:** Android 8 and 9 have no CoC API, and the iPhone central closed some CoC links (`LinkClosedException`).
- **Bonded CoC:** asks the user to pair and is untested; MeshLink's own encryption already protects the data.
- **2M-only initiating mask:** fails with status 147, because the legacy advertisement is on 1M.
- **A fixed delay before connecting instead of retries:** measured, no gain.
- **Raising the minimum to Android 10:** after the prototype fixes, both older phones worked in most directions, so the user kept Android 8+.

## Risks

- **Unverified causes:**
  - why iOS 15 and 16 phones holding 4 incoming links become invisible, and whether the iOS version or the hardware causes it (one phone per version);
  - why the iPhone 15 closed incoming links at 3–4 in step 4 (open question for the discovery ticket and device tests);
  - why the OPPO was unreachable;
  - whether the leaked scanner registrations also caused the XCover 4's `openGattServer` failures.
- **Limits are lower bounds:** concurrency was limited by the phones available, not measured to the platform maximum.
- **Scanner registration race:** the stack can finish a registration after it reported failure to the app. Library code can't fully prevent this leak.
- **Coverage gaps:** Android 15+ peripherals and iOS 26+ centrals are covered by one phone each.
- **Expiring lab signing:** the free Apple team profiles expire around 2026-11-07, after which device reruns need re-signing.
- **Toolchain deviation:** the prototype ran on JDK 21, not the JDK 25 daemon of ADR 0005. This doesn't affect radio results.

## Consequences

- The protocol framing is bearer-independent, so the session survives a CoC ↔ GATT switch. The protocol spec must define the capability exchange and the PSM announcement over GATT.
- Two transport implementations per platform need tests. Robolectric covers Android logic; radio behavior needs the device lab.
- The routing simulation is recalibrated with these numbers (ADR 0008).
- The discovery and advertising ticket inherits the iPhone 3-link cap, the 1M legacy advertisement and the scanner rules.

## Amendments

2026-11-02, discovery measurements (ADR 0010):

- **iPhone 15 incoming-link closes:** not reproduced with the current build. In 3 of 3 runs the iPhone 15 held 4 incoming links for 500 s with no close. The cap of 3 stays. Candidate causes, all unverified: the old build `be5c761`, the larger fleet in step 4, and `bluetoothd`'s "scalable pipes are idle" disconnect logic seen for iPhone centrals.
- **Coded PHY:** stays out of v1. 6 of 15 Android phones that report Coded support received no Coded advertisement.
- **Legacy 1M advertisement:** confirmed. No iPhone and no legacy-only Android phone received extended advertising.

2026-11-08, protocol spec ([ticket 29 decision log](../spec/decisions.md)):

- **CoC failure (decision 1, [C-07](../spec/decisions.md#c-07)):** "without losing the session" means routing and end-to-end state. Link cipher state never moves to another bearer after a failure: losing the CoC channel ends the link, and a GATT reconnect runs a fresh link handshake. Routing state is kept by NodeId, end-to-end sessions are unaffected, and retries recover frames in flight. A planned move to CoC uses the `BEARER_SWITCH` frame ([D-43](../spec/decisions.md#d-43-bearer-switch)).
- **Flow control (decision 7, [C-09](../spec/decisions.md#c-09)):** pacing is local to the peripheral. There is no credit frame in protocol 1; one could be added later as a non-critical link-local frame type.

2026-11-14, Android adapter (0.1.0 backlog ticket "Scan, advertise and carry links over GATT on Android"):

- **Busy retries (decision 8):** a GATT request the stack reports busy retries every 10 ms, up to 100 attempts (1 s), then fails. On API 26 to 32 a notify or write returns only a Boolean, so a refused request can't be told from a busy one and also retries.
- **Server open retries (decision 8):** `openGattServer` is retried after 250 ms, 500 ms, 1 s and 2 s. If every attempt returns null, the radio reports `RadioEvent.Failed(RADIO_ERROR)`, which ends discovery until the next start. (Amended by ADR 0010, 2026-12-10: the node starts discovery again after a backoff.)
- **Link start and order (decision 1):** the central connects, asks for an ATT MTU of 517, discovers the service, reads the capability record and then enables notifications. A refused or failed MTU exchange keeps the default MTU of 23. On the peripheral, a link begins when the central enables notifications, not when it connects.
- **Notifications (decision 7):** one notification at a time across the server, each waiting for `onNotificationSent`. Pacing beyond that (credits, CoC preference) is still open.
- **Late radio failures:** a scan or advertising set that fails after it started reports `RadioEvent.Failed(RADIO_ERROR)` through `RadioPort.events`, and discovery ends as for a refusal. Retries and diagnostics stay with tickets 32 and 54.
- **Deferred:** connect retries on 133 and 147 (decision 4) to ticket 29, PHY requests (decision 3) and scan restarts to ticket 32, CoC to ticket 31. GATT requests have no timeout yet: an answer the stack never sends holds the link's queue until the link closes.

2026-11-15, iOS adapter (0.1.0 backlog ticket "Scan, advertise and carry links over GATT on iOS"):

- **Connect timeout (decision 4):** a CoreBluetooth connection attempt never times out by itself, so the iOS central cancels it after 30 s and fails the connect with `PEER_UNREACHABLE`, about when Android's stack gives up with status 147 (owner decision). Retries stay with ticket 29.
- **Link start and order (decision 1):** the iOS central connects, discovers the service and its three characteristics, reads the capability record and then enables notifications. CoreBluetooth negotiates the ATT MTU by itself. A link's ATT MTU is `maximumWriteValueLength(for: .withoutResponse)` plus 3 as central, and `maximumUpdateValueLength` plus 3 as peripheral.
- **Control-read reuse (decision 8):** on the iOS peripheral, a link begins when a central subscribes to the peripheral-to-central characteristic and ends when it unsubscribes, which CoreBluetooth also reports when the central disconnects. A capability read at offset 0 from a subscribed central closes that central's link and opens a new one.
- **A peripheral can't disconnect (decision 8):** `CBPeripheralManager` has no call that ends a central's connection. Closing a peripheral-side link on iOS drops it from MeshLink only; the connection lasts until the central leaves.
- **Pacing (decision 7):** central writes wait while `canSendWriteWithoutResponse` is false, until `peripheralIsReady(toSendWriteWithoutResponse:)`. Notifications wait while `updateValue` returns false, until `peripheralManagerIsReady(toUpdateSubscribers:)`.
- **Deferred:** background advertising and scanning rules and state restoration to ticket 32, the 3-link cap (decision 6) to ticket 29, CoC to ticket 31.

2026-11-16, link limits and flow control (0.1.0 backlog ticket "Enforce link limits, flow control and connect retries"):

- **Flow control (decision 7; reverses [C-09](../spec/decisions.md#c-09) and the 2026-11-08 amendment):** the central grants the peripheral GATT notification credits with the link-local `CREDIT` frame ([D-47](../spec/decisions.md#d-47-gatt-credit-frame)). One credit allows one notification of up to ATT MTU − 3 bytes, at most `attribute-value-max` (amendment of 2026-12-06). The central grants the window `gatt-credit-window` = 8 when the link opens and 4 more after every 4 notifications it receives. `CLOSE` needs no credit. A grant above the window, or a `CREDIT` from the peripheral, closes the link with `PROTOCOL_ERROR`. Central writes and CoC traffic are not credited. Evidence: library rule R14. Owner decision.
- **Connect retries (decision 4):** implemented in the core. A connect that fails with `RadioFailure.TRANSIENT` is retried up to 3 times, after 500 ms × n, and each failed attempt reports `ML3003`. A link the radio reports lost with `RadioEvent.Disconnected(transient = true)` is reconnected by its central through the same retries. The adapters map status 133 and 147 and the silent 30 s close in ticket 31.
- **Link limits (decision 6):** implemented in the core against `RadioPort.peripheralLinkCap`. Every bearer held as peripheral counts toward the cap, including those still opening. A bearer beyond the cap gets `CLOSE` `RESOURCE_LIMIT` at once and reports `ML3004`, and the node keeps advertising and dialing as central. A central refused this way before its link opens doesn't dial that address again while it stays a candidate. The iOS adapter reports its cap of 3 in ticket 31.

2026-11-18, bearer switch (0.1.0 backlog ticket "Upgrade links to L2CAP CoC with GATT fallback"):

- **Switch (decisions 1 and 6):** implemented in the core. Every profile, `unsecured` included, moves a kept link to CoC with `BEARER_SWITCH` once it opens. `BEARER_SWITCH` needs no credit; the central grants no more after its own, and the peripheral's notifications until its own are uncredited. A peripheral waits `coc-accept-timeout` (5 s) for the central's channel, then closes with `PROTOCOL_ERROR` ([D-49](../spec/decisions.md#d-49-bearer-switch-timing-and-credits)). Owner decision.
- **CoC failure (decision 1):** a channel that fails to open leaves the link on credited GATT and reports `ML3005` `BearerFallback`, unless the platform has no CoC. A lost channel ends the link, and the central links again once, as after a transient loss; the new link runs a fresh hello or handshake ([C-07](../spec/decisions.md#c-07)).
- **Adapters:** the Android and iOS radios report CoC `UNSUPPORTED` until the backlog's tickets 31a and 31b, which also take over the 133/147 and silent-close mapping and the iOS cap of 3 listed above for ticket 31.

2026-11-18, Android CoC adapter (0.1.0 backlog ticket "Android L2CAP CoC adapter and GATT failure mapping"):

- **CoC (decisions 1 and 6):** on Android 10 (API 29) and later the radio listens on an insecure LE CoC server socket and opens insecure channels to a peer's PSM (library rule R2). Android 8 and 9 report CoC `UNSUPPORTED`, so those nodes offer no PSM and stay on GATT. A server whose `accept` fails, or Bluetooth turning off, closes the server and every channel it accepted without a `RadioEvent.Failed`; centrals that read the old PSM fail to open a channel and fall back with `ML3005`. Owner decision.
- **Blocking calls:** socket `accept`, `connect` and reads block, and cancelling a coroutine doesn't abort them, so the adapter closes the socket when the caller is cancelled. A collector that stops reading a channel therefore closes it.
- **Transient failures (decision 4):** a central connect the stack ends with status 133 (`GATT_ERROR`) or 147 (`GATT_CONNECTION_TIMEOUT`), during connection or service discovery, fails with `RadioFailure.TRANSIENT`. The stack closing an open central link with 133, 147 or 22 (`TERMINATED_BY_LOCAL_HOST`) reports `RadioEvent.Disconnected(transient = true)`. AOSP's `gatt_rsp_timeout` drops a link whose ATT request goes unanswered for 30 s (library rule R8), which should arrive as status 22; ticket 33 checks this on phones. Every other status, the app's own disconnect and every peripheral-side close are not transient. Owner decision.

2026-11-18, iOS CoC adapter (0.1.0 backlog ticket "iOS L2CAP CoC adapter and peripheral link cap"):

- **CoC (decisions 1 and 6):** the iOS radio publishes an unencrypted L2CAP channel (`publishL2CAPChannel(withEncryption: false)`, library rule R2) and opens channels to a peer's PSM with `openL2CAPChannel`. A channel accepted as peripheral carries the peer of the same central's GATT link.
- **Stream run loop:** a channel's `NSInputStream` and `NSOutputStream` are scheduled on the main run loop in its common modes, as in the bake-off, and each stream event moves to the Bluetooth queue. `CFReadStreamSetDispatchQueue` would avoid the main thread, but no device run has used it. Owner decision.
- **Open timeout:** CoreBluetooth never times out `openL2CAPChannel`, so the iOS central fails an open with `RADIO_ERROR` after 30 s, the same as its connect timeout, and closes a channel that opens later. Owner decision.
- **Listener and power:** CoreBluetooth ignores a publish while the peripheral manager isn't powered on, so `listenForChannels` fails at once with `RADIO_ERROR` and the node stays on GATT. Bluetooth turning off fails a pending publish and closes the accepted channels; the PSM outlives it (amendment of 2026-12-29). Owner decision.
- **Link limits (decision 6):** the iOS radio reports `peripheralLinkCap` = 3.

2026-11-25, central-only nodes (0.1.0 backlog ticket "Run phones that can't advertise MESH as central-only nodes"):

- **Support tiers (decision 9):** Android 8.0 and 8.1 (API 26–27) run as central-only nodes: they scan and connect as central and never advertise, because the platform truncates the advertised MESH UUID (ADR 0010 amendments of 2026-11-15 and 2026-11-25). They report `Running(setOf(CentralOnly(LegacyUuidBug)))` (ADR 0007 amendment of 2026-11-25). Android 9 advertises and stays allowed but not fully supported.

2026-12-03, platform adapter rules (codebase audit tickets 92–96; Constitution 5.1.0 C12, Q13–Q15):

- **Requests and answers (Q13):** an adapter completes a pending platform request only with the callback for that operation and that owner: device for a central, central for the GATT server. A late answer to a cancelled request, an unsolicited `onMtuChanged` (Android 14 negotiates the MTU itself) and `onNotificationSent` for another central are ignored. Pending state is cleared in `finally`, so cancellation can't leave the queue waiting (ticket 92).
- **Every request is answered (C12):** a GATT server answers or refuses every read, write and descriptor request the platform delivers, and a CCCD disable ends the link as `didUnsubscribeFrom` does on iOS (ticket 93). A request left unanswered stalls the central until the ATT timeout.
- **Blocking I/O (Q14):** every blocking socket call, write included, runs in `blocking {}`, so cancelling the caller closes the channel and aborts the call (ticket 94).
- **Throwing platform calls (C12):** a platform call that throws, checked in AOSP or Apple source and not assumed, fails as `RadioFailure.RADIO_ERROR` instead of throwing. `startScan`, `stopScan` and `startAdvertisingSet` throw once Bluetooth is off; `stopAdvertisingSet` and `openGattServer` don't, and stay unguarded (ticket 95).
- **Platform values (C12):** values the platform returns are validated before use. An ATT MTU of 3 or less fails the write as a closed link instead of throwing (ticket 96).
- **Queues (Q15):** ticket 100 bounds the radio and stream channels (amendment of 2026-12-04), and ticket 99 bounds the diagnostics history. The iOS CoC streams stay on the main run loop until ticket 97's device runs.

2026-12-04, bounded queues (ticket 100; user decisions on the ticket's seven questions):

- **Evidence:** VirtualAir counted the deepest queues (prototype `prototype/queue-depths`). With honest peers, across every `meshlink-testing` host test and the n50-medium and n100-high density cells, they peaked at 16 GATT chunks, 32 CoC chunks and 8 radio events. A fake peer sending 131,072 uncredited records grew one GATT inbox to 10,200 chunks. Devices deliver callbacks on other threads and may queue deeper, so the bounds keep wide headroom.
- **Radio events:** each radio queues at most 256 events for the node. Past that an event is dropped: a dropped incoming link or CoC channel is disconnected again, since the node never learns of it, and the drops are reported as `ML2009 RadioEventsDropped(dropped)` (ADR 0020 amendment of 2026-12-04).
  A central link's owner learns how the link ended even when its disconnect observation is dropped. It starts one reconnect after a transient loss or the loss of a kept link's CoC bearer.
- **Streams:** a GATT link or iOS CoC channel holds at most `unread-chunk-bound` (256) unread chunks (spec "Flow control"). One more closes the link with `PROTOCOL_ERROR`, because the ordered stream lost bytes. Central writes and CoC frames aren't credited (D-47), so this bound is what stops a peer that floods them. Android's CoC channel reads only when the node does, so L2CAP credits throttle the peer and it has no queue.
- **Received messages:** the app's inbox channel holds at most 1,024 messages, its existing count bound (ADR 0007 decision 9).
- **Gate (Q15):** `checkUnboundedQueues`, part of `check`, fails on `UNLIMITED` in a main source set. VirtualAir in `meshlink-testing` stays unbounded: it models the air, not a queue the library ships.
- **Not changed:** the set of refused reassembly streams holds at most 256 stream ids (`stream_id` is a `u8`), so it needs no expiry. Hot-path allocations move to ticket 114, which measures them first.

2026-12-06, chunk size (ticket 116; found by the ticket 26 device runs):

- **Chunk size:** a GATT write or notification carries at most `min(ATT MTU − 3, attribute-value-max)` bytes, `attribute-value-max` = 512 (Bluetooth Core Specification Vol 3, Part F, 3.2.9). At the requested MTU of 517 the old rule gave 514-byte chunks: Android 13+ throws `IllegalArgumentException` from `BluetoothGatt.writeCharacteristic` for a value over 512 B, which ended the app during a post-quantum handshake. Classical handshakes never filled a chunk. `RadioPort.chunkMax` holds the rule for the GATT links, the credits and VirtualAir.

2026-12-07, closed iOS CoC channels (ticket 33; found by the `link-coc` device run `t33-coc-pi`, owner decision C):

- **Finding:** freeing a `CBL2CAPChannel` makes CoreBluetooth close the channel to its peer and PSM, even if that channel already closed. iOS reuses the PSM for the peer's next channel, so this closes the open successor. Kotlin/Native frees an unreachable channel at its timer garbage collection, every 10 s by default. In `t33-coc-pi`, the iPhone 15's own app process logged `Close L2CAP channel for peerUUID … psm :192` every 10.005 s after the first deliberate drop. The Pixel 6's HCI trace shows the ACL link stayed up while the iPhone sent an L2CAP disconnection request for each new channel. The link opened 18 times and closed 17 times in 180 s. A probe that kept closed channels reachable passed the same run.
- **Rule:** the iOS radio keeps every closed or unwanted `CBL2CAPChannel` reachable until its radio session ends. The radio session ends at `stopListening`, which the scanner calls once as the node's session stops. At that point the radio drops them and runs one full garbage collection (`kotlin.native.runtime.GC.collect`), so iOS frees them while no channel is wanted.
- **Cost:** each kept channel holds its two streams until the session ends; the memory per channel is not measured. Rejected: keep them for the process lifetime (grows without bound), or drop them on a timer (the successor may still be open).

2026-12-07, Android peripheral link hold (ticket 33; found by the `link-coc` device run `t33-coc-p10`):

- **Finding:** an Android stack disconnects an LE link once the last app that holds it lets go. A peripheral's GATT server never holds the link that a central opens to it. In `t33-coc-p10` another app on the Pixel 6 (a location-sharing app) connected a GATT client to the HUAWEI P10 lite central, read its services and let go 1.2 s later. Those 1.2 s were the only time anything held the link. About 4 s later the Pixel 6 host sent HCI Disconnect with reason 0x13, and the P10 lite reported `platformCode` 19. The Pixel 6's `stack::gatt` history in `dumpsys bluetooth_manager` records each step: `No ACL holders`, that app as the holder, `No ACL holders`, `GATT_CH_CLOSE`. AOSP `gatt_update_app_use_link_flag` arms the link idle timer when the holder set becomes empty; earlier `link-phy` runs on this pair showed the same drop.
- **Rule:** when a central's link opens on the GATT server, which is the subscribe to the peripheral-to-central characteristic, the Android radio calls `BluetoothGattServer.connect(device, false)`. On an open link, AOSP `GATT_Connect` adds the server as a holder without a new connection, so another app's client no longer ends the link. `cancelConnection` on release removes the hold. Rerun `t33-coc-p10-fix` passed with the same app holding and letting go of the link while the server held it.
- **Not changed:** the server doesn't hold a central's connection before the subscribe, so a central that only reads, such as another app's scanner, is not kept connected. A link the central unsubscribes from stays held until either side disconnects, as before the hold.

2026-12-09, Android connect timeout (ticket 125; found by the ticket 62 device run `r62c-dm-cl-p10lite-ip12mini-2`, owner decision A):

- **Finding:** on the Huawei P10 lite (Android 8), `connectGatt` can throw inside the Bluetooth process (`ConcurrentModificationException` in the vendor's `BluetoothFreeze.setBleConnectItemAddress`). The binder drops the exception, so the app gets no connection callback at all, and the stack never ends the attempt with status 147.
- **Rule:** the Android central fails a connection attempt with no callback after 30 s, the same bound as the iOS central (decision 4 amendment of 2026-11-15), as `RadioFailure.TRANSIENT` without a platform code, and closes its client. The core retries it like a 133 or 147. Both platforms share one constant.
- **Cost:** a legitimate connect that takes longer than 30 s fails; the stack's own 147 comes at about the same time, so none is expected.

2026-12-09, record credits (ticket 62; found by the `link-fragments` device runs `d62pe-5` to `d62pe-9`, owner decision; [D-75](../spec/decisions.md#d-75-record-credits-in-both-directions)):

- **Finding:** an Android central's writes without response were uncredited, and the stack queues them, so the central's `CREDIT` waited behind its own large messages: 2.0–2.7 s per grant in `d62pe-9` (Pixel 6 central, iPhone SE (2016) peripheral). The peripheral ran out of credits mid-stream for longer than the reassembly idle purge, and the link closed with `PROTOCOL_ERROR`.
- **Rule (replaces the 2026-11-16 flow-control amendment for GATT):** both ends grant each other record credits with `CREDIT`: `gatt-credit-window` = 8 when the link opens and 4 more per 4 credited records received. One credit allows one whole record, however many writes or notifications it takes. An end takes the credit before a record's first chunk and writes its records in the order it sent them; `CREDIT`, `CLOSE`, `BEARER_SWITCH` and `REKEY` need none, and a `CREDIT` never waits behind a record. A grant above the window still closes the link with `PROTOCOL_ERROR`; a `CREDIT` from the peripheral no longer does. CoC traffic stays uncredited, and the bearer switch ends crediting as before ([D-49](../spec/decisions.md#d-49-bearer-switch-timing-and-credits)).
- **Cost:** up to 8 records in flight per direction, about 48 notifications at ATT MTU 185 instead of 8, so library rule R14 is rechecked on devices with an iOS central and an Android peripheral before release. Large messages are paced by the receiver's grants: a 131,072 B message takes about 0.8 s per hop in VirtualAir.

2026-12-11, refusals by identifier (ticket 62; found by the 8-phone `mesh-line-unicast` runs `l62-unicast-dbg2` to `dbg6`, owner decision; [D-76](../spec/decisions.md#d-76-a-refusal-is-remembered-by-the-advertisement-identifier)):

- **Finding:** a refused central skipped only the refusing address, and an XCover 4 (Android 9) appeared under a new address after nearly every connection, so its peers dialed it again 12 to 15 times per run.
- **Rule (decision 6):** a central remembers a `RESOURCE_LIMIT` refusal by the candidate's advertisement identifier while that identifier stays a link candidate, and by the address only for a candidate without an advertisement. The identifier rotates each epoch, so the refusal lasts at most 300 s.

2026-12-11, abandoned connection attempts (ticket 62; found by the 8-phone `mesh-line-unicast` run `l62-unicast-newaddr-2`, owner decision A and R; [D-78](../spec/decisions.md#d-78-a-connection-attempt-is-abandoned-once-its-peer-is-heard-again)):

- **Finding:** a HUAWEI P10 lite held 13 connection attempts for the full 30 s. In 7 its controller kept hearing the target's connectable advertisements without initiating; 6 retried an address no longer heard. Successful attempts connected within 2.6 s (156 measured).
- **Rule (replaces the transient timeout of the 2026-12-09 Android connect timeout amendment):** the Android central abandons an attempt still pending when its scanner hears the peer `connect-heard-grace` (5 s) or more after the attempt began, as `RadioFailure.TRANSIENT`, so the core retries it. An attempt that reaches the 30 s timeout fails as `RadioFailure.PEER_UNREACHABLE`, as on iOS, and is not retried.
- **Cost:** a genuine attempt slower than 5 s to a peer that keeps advertising restarts after a backoff.

2026-12-11, negotiation timeout (ticket 62; found by the 8-phone `mesh-line-unicast` run `l62-unicast-d79-1`, owner decision A with 30 s; [D-80](../spec/decisions.md#d-80-an-android-central-bounds-the-mtu-exchange-and-service-discovery)):

- **Finding:** a HUAWEI P10 lite (Android 8) connected, then its stack reported the MTU callback under the peer's previous address. `BluetoothGatt` drops such a callback, so the MTU request never completed and the link held the node's single pending connect for 8.5 min. Nothing bounded the requests between the connect and the core's handshake timer.
- **Rule (decision 4):** the Android central closes a connected link that has not exchanged its MTU and discovered the MeshLink service within `negotiate-timeout` (30 s, the ATT transaction timeout), as `RadioFailure.TRANSIENT`, so the core retries it.
- **Cost:** a genuine negotiation slower than 30 s fails; the slowest measured MTU exchange took 15 s.

2026-12-11, answer timeout (ticket 62; found by the 8-phone `mesh-line-unicast` run `l62-unicast-242-2`, owner decision A; [D-81](../spec/decisions.md#d-81-an-android-link-bounds-every-gatt-request-once-it-is-open)):

- **Finding:** a HUAWEI P10 lite (Android 8) kept an open link to an iPhone for 8 min with no traffic either way. D-80 bounds the requests only until the link opens, so a write or notification whose callback the stack lost waited forever and held every later request on the link.
- **Rule (decision 4):** an Android link closes when a GATT request it made after opening (write, read, CCCD write, RSSI read, notification) has no callback within `answer-timeout` (30 s, the ATT transaction timeout). The central closes it as a transient loss, so the core reconnects; the peripheral cancels that central's connection, freeing its other centrals' notifications.
- **Cost:** a callback slower than 30 s on an open link closes it; ATT already treats such a transaction as failed.

2026-12-12, Android 8 write timeout (ticket 62; found by the 8-phone `mesh-line-unicast` runs `l62-unicast-243-1` and `-3`, owner decision A; [D-82](../spec/decisions.md#d-82-an-android-8-link-bounds-a-write-by-5-s)):

- **Finding:** the P10 lite's (Android 8) `GattService` dropped its open link to an iPhone from its connection map. Writes were then refused without a callback (`writeCharacteristic() - No connection for`), so each one held the link for the full 30 s `answer-timeout`.
- **Rule (decision 4):** on Android before 9, a central's write without response waits at most `legacy-write-answer-timeout` (5 s) for its callback; then the link closes as a transient loss, as under D-81.
- **Cost:** an Android 8 write whose callback takes longer than 5 s closes its link; the margin is not yet measured on Android 8.

2026-12-13, Android 8 setup timeout (ticket 133; found by the ticket 62 diagnosis loop `d62b-*`, owner decision A; [D-87](../spec/decisions.md#d-87-an-android-8-central-bounds-the-mtu-exchange-and-service-discovery-by-5-s)):

- **Finding:** right after reporting a connection, the P10 lite's (Android 8) `GattService` sometimes dropped it from its connection map and ignored the MTU request (`configureMTU() - No connection for`), so the attempt waited the full 30 s `negotiate-timeout`.
- **Rule (decision 4):** on Android before 9, a central's MTU exchange and service discovery each wait at most `legacy-negotiate-answer-timeout` (5 s) for their callback; then the attempt fails as transient and the central dials again.
- **Cost:** an answered MTU exchange slower than 5 s (about 3 % on the P10 lite) costs a reconnect.

2026-12-13, channel credits (ticket 132; found by the 0.1.0 ticket 62 run `t62-pixel6-se2016-1-frag-coc`, owner decision; [D-85](../spec/decisions.md#d-85-an-l2cap-coc-link-keeps-record-credits)):

- **Finding:** on an L2CAP CoC channel a write returns once the platform's socket buffer holds its bytes. Uncredited, timed retries of a 131,072 B message filled that buffer with whole copies while the channel moved about 5 kB/s (HCI snoops on a Pixel 6 and an iPhone SE (2016)), and delivery receipts waited 106–175 s behind them.
- **Rule (amends the 2026-12-09 record-credits amendment and the 2026-11-18 bearer switch):** the channel is credited like GATT, with a fresh account per direction. Each end holds `gatt-credit-window` = 8 credits when it writes its own `BEARER_SWITCH`, without a `CREDIT`; its peer counts the channel records it reads after that `BEARER_SWITCH` and grants 4 per 4 on the channel. A GATT grant that arrives after this end's switch is ignored, and one not yet written by then is dropped. The peripheral's GATT records between the two `BEARER_SWITCH` frames stay uncredited.
- **Cost:** at most 8 records in flight per direction on the channel; VirtualAir at 5 kB/s measured no throughput loss against windows of 16 and 32 (prototype branch `prototype/coc-credits`).

2026-12-29, iOS state kept through power loss (ticket 137; found by the `link-coc-interrupt` device runs `t137-ii-per-*-4`):

- **Finding:** a `CBPeripheralManager` keeps its published services and L2CAP PSMs while Bluetooth is off. The iOS radio assumed both were gone, so after Bluetooth returned it added a second MeshLink service and published a second PSM. An iPhone 12 mini (iOS 27.2.1) peripheral then never relinked within 240 s, with an iPhone 15 or a Nothing Phone (2) as central: centrals connected, both ends timed out the handshake (`ML4001`), since a central's subscription and the radio's notifications could land on different copies of the service, and the Android central's channel to the new PSM was refused with L2CAP result `0x0004`. Each half of the rule below was probed alone on the phone before it was written.
- **Rule:** the iOS radio removes every service its peripheral manager published (`removeAllServices`) before it adds the MeshLink service. PSMs still published when the manager powered off are unpublished before the next publish, or when listening stops, once the manager is powered on again; CoreBluetooth ignores both calls while it is off. With both, both centrals relinked on L2CAP CoC 5–9 s after Bluetooth came back (`ML3010`).
- **Cost:** none measured; the peripheral manager is MeshLink's own, so `removeAllServices` touches no app service.

2026-12-29, newer link from the same central (ticket 137; found by the `link-coc-interrupt` device run `t137-ip6-cen-classical-4`):

- **Finding:** a Pixel 6 central lost its link to an iPhone 15 peripheral and dialed again 2 s later, while the iPhone still held the old link. The keep-one rule (decision 5) kept the first of two links from the same central, so the iPhone closed the live link with `DUPLICATE_LINK`, and the Pixel 6 cooled its address down for 120 s: no link for 123 s.
- **Rule (amends decision 5):** two links from the same central keep the newer one ([D-90](../spec/decisions.md#d-90-two-links-from-the-same-central-keep-the-newer-one)). A central never dials a peer it holds a link to, so its second link means the first is gone at its end. Crossed links keep the link whose central has the lower NodeId, as before.
- **Cost:** none; the central already released the old link, so both ends still keep the same one.
