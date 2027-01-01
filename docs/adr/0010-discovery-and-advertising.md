# 0010: Discovery, advertising and identifier rotation

Status: accepted (2026-11-02; ticket "How do nodes discover each other, and what goes in the advertisement?"). Version: 18 (amended 2026-11-02, ADR 0012; 2026-11-08, energy measurements; 2026-11-08, protocol spec; 2026-11-09, iOS Power Profiler; 2026-11-13, 0.1.0 scope; 2026-11-14, random fill source; 2026-11-15, radio tracer device proof; 2026-11-15, single advertising instance; 2026-11-18, core scanning and background iPhones; 2026-11-18, Android manufacturer data; 2026-11-18, iOS scanning; 2026-11-23, overflow bit anywhere; 2026-11-25, central-only nodes; 2026-12-10, radio failure retry; 2026-12-11, scan failure keeps the session; 2026-12-11, newest address per identifier; 2026-12-31, Android advertising power).

## Context

Nodes find each other by BLE advertising and scanning before any link exists. The advertisement must work on both platforms in the foreground and background, carry enough to pick useful peers before connecting, and rotate so that a tracker (A5, ADR 0001) cannot follow a node. ADR 0008 fixed a 15 min rotation and left open how MeshLink stays in step with an address the operating system controls. ADR 0009 fixed the legacy 1M advertisement and the iPhone 3-link cap.

Sources:

- [Desk research](../research/2026-11-02-discovery-advertising.md): platform rules, AOSP address rotation (7–15 min), iOS background overflow area, Android 17 scan limits.
- [Device evidence](../evidence/2026-11-discovery/README.md), 2026-11-02 12:14–18:50 CET: five iPhones (iOS 15–27) and up to 22 Android phones (API 26–37). Throwaway branch `prototype/discovery`.

Measured:

| Question | Result |
|---|---|
| Android idle address rotation | Pixel 6 7.1–8.7 min; Samsung 14.1 min; XCover 4 15.0 min; P10 lite alternating 4.1 and 10.9 min |
| Android: new `AdvertisingSet` or stop/start | new address 264 / 264, in the same packet as the new identifier, 0 mixed sightings; dark 2.5–4.3 s |
| Android: data update or enable/disable on a live set | new address 0 / 72 |
| iOS 15–18: stop/start with a new UUID | new address 0 / 93; old and new identifiers share one address for a median of 5.3–7.5 min, up to 22.7 min |
| iOS idle rotation | 11.3–19.3 min; the iOS 15, 16 and 17 phones changed address within 5 s of each other every time (cause unverified) |
| Layout E on air | both UUIDs in the main packet on both platforms; Android 27 B, iOS 30 B including flags and TX power; no OS rejected `0x4D455348` |
| Backgrounded iPhone (iOS 15–27) | no UUID in the packet; only Apple's overflow bitmap (MESH bit set); the rotating identifier is unrecoverable |
| Finding a backgrounded iPhone | iOS foreground MESH scan 21 / 21; iOS background MESH scan 13 / 21; Android MESH filter 0; Android Apple 0x004C filter 0.80–0.97 recall |
| iOS background scanner re-reports after a scan restart | 118 / 122 restarts |
| After the app stops (iOS) | the last scan response (name or bitmap) stays on air for at least 26 min, across address changes |
| Extended advertising | received by extended-capable Android only; by no iPhone and no legacy-only Android |
| Coded PHY | 6 of 15 Android phones that report support received none |
| iOS 27 background scan with a Live Activity (n = 1 per cell) | unfiltered: 3,959 callbacks/min and recall 1.0, the same as foreground (16/min and 0.056 without); advertising still dropped to the overflow area about 33 s after backgrounding |
| Android 17 scan limits (Pixel 6, filtered, 2 h) | no downgrade or suspension |
| Unfiltered Android scan | moved to opportunistic after 5 min (logcat) |

## Decision

1. **Advertisement (layout E):** legacy, connectable advertising on 1M with exactly two service UUIDs and nothing else (no local name, no scan response data):
   - a fixed 32-bit service UUID `0x4D455348` ("MESH"), 128-bit form `4D455348-0000-1000-8000-00805F9B34FB`. The Bluetooth SIG has not assigned it. Using it is deliberate: it fits both platforms' budgets, and no OS rejected it.
   - one rotating 128-bit service UUID that carries 16 B of metadata:
     - a mesh tag, the same for all members in an epoch: from the mesh identifier (open meshes, `unsecured`) or the mesh key (gated meshes);
     - a resolvable tag in gated meshes (decision 4), random otherwise;
     - flags (capabilities);
     - random fill.

     Field sizes, derivations and test vectors belong to the wire-format work (protocol spec, C6/C7). The placeholder tested was 8 B tag, 4 B mesh tag, 1 B flags, 3 B random.
2. **Extended advertising:** optional, off by default. It adds nothing that every phone can receive. Coded PHY is out of v1. Deferred beyond 0.1.0 (see Amendments).
3. **Rotation:** every 5 min, with each node on its own phase. One epoch drives the advertisement identifier and the routing tags (amends ADR 0008 decision 6; the routing simulation found 5 min within budget).
   - **Android:** each epoch starts a new `AdvertisingSet` (stop/start on phones without the API), never a data update. The new address and identifier then appear in the same packet. 5 min is shorter than the measured OS interval on Android 10+ phones.
   - **iOS:** the same 5 min period by stop/start. iOS keeps the address, and the app can neither change nor observe it, so rotations on iOS are linkable (decision 7).
4. **Recognizing a rotated peer:** peers are keyed by `NodeId` after the handshake (ADR 0007), so a rotation never creates a second peer.
   - **Gated meshes:** each node keeps a resolving key, rotated daily. It hands the key to a peer only inside the authenticated link handshake, and sends the next one over the link when it rotates. The resolvable tag is a keyed hash (libsodium, ADR 0004) of the resolving key and the epoch. Peers precompute the tags they expect for the current epoch ±1, so a sighting resolves by table lookup. Peers delete a resolving key when it expires.
   - **Open meshes and `unsecured`:** no resolving keys, because anyone can link and would then track passively. A node is recognized only after a handshake.
   - The bridge rule (ADR 0008) skips sightings that resolve to known peers.
5. **Background iPhones:** a backgrounded iPhone advertises only the MESH bit in Apple's overflow bitmap.
   - iOS scanners find it with a MESH service scan.
   - Android scanners filter on Apple manufacturer data (company `0x004C`) and check each AD structure for the overflow area (type `0x01`) with the MESH bit. A screen-off scan uses this as a second hardware filter (amended 2026-11-18, Android manufacturer data).
   - Such a sighting carries no identifier. MeshLink connects and reads the current identifier from a GATT characteristic. This counts against the bridge rule's limit of one dial per 60 s.
   - A connect that fails, or a phone without the MeshLink service, marks that address as stale; MeshLink does not dial it again until its address changes. That covers other apps' UUIDs that hash to the same bit and iPhones whose app has stopped (decision 7).
   - Background ↔ background discovery between iPhones is a degraded mode: 62% of 40 s trials. Apps that need better keep MeshLink in the foreground.
6. **Scanning rules:**
   - Background iOS scanners restart the scan every 10 s, so the 10 s density window holds (ADR 0008).
   - Android screen-off scans always use hardware filters (MESH UUID, Apple overflow).
   - An unfiltered Android scan restarts at least every 4 min, because Android moves it to opportunistic mode after 5 min.
   - **iOS Live Activity (opt-in hook):** when the host app runs a Live Activity, MeshLink switches its background scan to foreground mode (unfiltered allowed, duplicates on). The app owns the activity, its widget extension and UI; MeshLink does not create one. A how-to guide documents the setup. On iOS 27 (one phone) this gave foreground-level scanning in the background; advertising still falls back to the overflow area after about 33 s. Behavior at the 8 h end and on iOS 26 is unverified.
   - The local density estimate counts distinct advertisement identifiers, plus distinct addresses of identifier-less MESH sightings, in the 10 s window. A node that rotates in the window counts twice for that window (about 3% at a 5 min epoch); the estimator's hysteresis absorbs it.
7. **Stated limitations** (threat model, ADR 0001 amendment):
   - **iOS rotations are linkable** by a nearby observer who keeps watching: each identifier change by the unchanged address, and each OS address change by the identifier. iOS gives apps no control. On Android 8 and 9 phones whose OS rotates faster than 5 min (P10 lite: 4.1 min), an address change can also fall inside an epoch.
   - **A stopped iOS app stays visible:** iOS keeps the last scan response, with the MESH bit, on air for at least 26 min. It leaks that MeshLink ran and links addresses. MeshLink cannot clear it after the app is killed and does not try to work around it.
   - **Gated-mesh recognition:** peers you have linked with can recognize you across rotations until your resolving key rotates, at most a day after your last link with them.

## Alternatives

- **Layout A** (one 128-bit mesh UUID plus 13 B of service data in the scan response; the desk-research recommendation): needs a scan response, which background and passive scanners miss, and iOS apps cannot set service data. Layout E (the project owner's proposal) fits both platforms in the main packet.
- **Two 128-bit UUIDs:** 40 B, over budget; iOS moved the second one to the overflow area.
- **Rotating by data update on Android:** keeps the address, so it is linkable for minutes (0 / 72 address changes).
- **Keeping 15 min** (ADR 0008): longer than Android's 7–9 min idle rotation, so the address would change mid-epoch.
- **Recognition by a tag from the mesh key:** anyone holding the mesh key, including after a leak, could follow every member passively, also in old recordings. Rejected for the per-node resolving key.
- **Resolving keys in open meshes:** anyone can link once and then track passively.
- **Clearing the stale iOS scan response** by briefly advertising another UUID: works only while the app runs, and adds a second UUID's footprint. Rejected.
- **Extended advertising by default:** iPhones and legacy-only phones receive none of it.

## Risks

- **Undocumented Apple behavior:** the overflow bitmap and the MESH bit position are not documented by Apple and could change in any iOS release.
- **Synchronized iPhone rotation:** three iPhones on iOS 15–17 rotated within 5 s of each other. If iOS rotates on a shared schedule, a tracker can predict address changes. Cause unverified.
- **Coverage:** iOS 27 is missing from the background-advertiser and extended-advertising tests; the Live Activity results come from one phone, without the 8 h end. Android restart periods between 3 and 7 min were not tested. No Doze, no overnight runs, one room.
- **Android 17 scan limits:** only the Pixel 6 runs Android 17, and only filtered scans were tested.
- **Google Play foreground-service policy** for phone-to-phone meshes is unverified (T12, a Play review, not a radio test).
- **The 16 B payload** was a placeholder; the real field layout is untested on air.

## Consequences

- The wire-format ticket defines the 16 B rotating UUID layout, the tag derivations and their vectors, and the GATT identifier characteristic.
- The protocol spec carries the resolving-key exchange inside the handshake payload and the key-rotation message over the link.
- The density estimator (ADR 0008) counts identifier-less sightings by address.
- The modules ticket maps discovery, background modes, the Live Activity hook and the extended-advertising toggle to config and presets.
- Diagnostics report background-degraded discovery, stale-address marks and scan restarts (ADR 0006 codes).

## Amendments

2026-11-02, wire format (ADR 0012):

- **Payload layout (decision 2):** the placeholder is replaced. Byte 0 holds a 3-bit layout version and 5 flag bits; bytes 1–4 the 32-bit mesh tag; bytes 5–12 the 64-bit resolvable tag (random in open and `unsecured` meshes); bytes 13–15 random. Only byte 0 is bit-packed. The new layout is still untested on air; the payload size and position are unchanged.

2026-11-08, energy measurements ([evidence](../evidence/2026-11-energy/README.md)):

- **Scanning rules (decision 6):** Android never scans continuously; every scan runs in start/stop windows with a period of at least 6 s (ADR 0008 amendment). AOSP rejects more than 5 scan starts per 30 s: a 2 s on / 2 s off schedule produced 5 empty bursts of 16. On the Pixel 6 with the screen off, continuous filtered LOW_LATENCY and BALANCED scans fell to baseline power after 2–5 min and returned about 15× fewer results (6 of 6 windows). This conflicts with the 2 h T9 run, which saw no downgrade with one advertiser; the cause is unverified. The 4 min restart for unfiltered scans still applies.
- **Background timing:** Android Doze stretched a 4 s on / 4 s off schedule to 30 s gaps overnight (scan duty 0.12), with links held and results still arriving. iOS suspended the energy app about 30 s after locking even with Bluetooth background modes, so only iOS-managed scanning and advertising continue. Background discovery latency is set by the OS on both platforms.
- **Risk "Coverage":** Doze and one overnight run per platform are now measured (Pixel 6, iPhone 15); other Android OEMs overnight remain untested.

2026-11-08, protocol spec ([ticket 29 decision log](../spec/decisions.md)):

- **Mesh tag (decision 1, [C-03](../spec/decisions.md#c-03)):** the mesh tag is the same for all members within one epoch number, `floor(unix / 300)`. Each node switches at its own moment, so members can show tags from adjacent epochs at once; scanners accept e − 1 to e + 1 ([D-02](../spec/decisions.md#d-02-epoch-number-and-acceptance)).
- **Next identifier (decision 3, [C-10](../spec/decisions.md#c-10)):** before each rotation a node sends linked peers a `NEIGHBOR_LIST` that carries its next 8 B advertisement identifier, as the routing simulation assumed. Only peers already linked learn it.

2026-11-09, iOS Power Profiler ([evidence](../evidence/2026-11-energy/README.md#ios-power-profiler-iphone-12-mini-run)):

- **Background timing:** with the screen on and the app sent to the Home screen (iPhone 12 mini, iOS 27.0.1), iOS kept advertising and the filtered scan running and suspended the app about 40 s after backgrounding, the same as after locking. Background scanning and advertising cost no measurable whole-phone power (median about 0, at most about +17 mW), so the background rules need no energy-driven change.

2026-11-13, 0.1.0 scope (owner decision, 0.1.0 backlog review):

- **Extended advertising (decision 2):** deferred beyond 0.1.0. 0.1.0 advertises with legacy advertising only and has no extended-advertising toggle ([ADR 0011](0011-modules-toggles-and-presets.md) amendment). Extended advertising stays optional and off by default when a later release adds it.

2026-11-14, random fill source (0.1.0 backlog ticket "Discover an `Unsecured` peer on `VirtualAir`"):

- **Random fill (decisions 1 and 4):** the random resolvable tag of open meshes and `unsecured`, and the 3 random bytes, come from `CryptoProvider.randomBytes`, not from the seeded `RandomSource` of ADR 0017 decision 1. A seeded non-cryptographic generator would let an observer who saw a few payloads predict the next ones and link a node across rotations. Multi-node tests stay reproducible: no event order depends on these bytes.

2026-11-15, radio tracer device proof (ticket 17, [lessons](../agents/lessons.md#device-lab)):

- **GATT service UUID (decisions 1 and 5):** the GATT service is served under `4D455348-4D4C-4E4B-8000-000000000000` ([D-13](../spec/decisions.md#d-13-gatt-service-and-characteristic-uuids-and-properties)), not the advertised MESH UUID. Advertising, scan filters and advertisement matching keep the 32-bit `0x4D455348`. As a peripheral the Xiaomi Mi Note 3 (Android 9) sent the Base-UUID service in its 32-bit form in the ATT Read By Group Type response, which ATT forbids; the Pixel 6 central logged `DO NOT ALLOW 32 BITS UUID IN ATT PDU`, dropped the service and closed with `CAPABILITY_MISSING` (2 of 2 runs). AOSP 9–11 widens such UUIDs to 128 bits, so the defect is the vendor stack's. A UUID off the Base UUID cannot be shortened by any stack. Service and characteristics now share the `4D455348-4D4C-4E4B-80xx` family.
- **Risk "Coverage":** the Huawei P10 lite (Android 8.0) cannot advertise MESH; it reports `isMultipleAdvertisementSupported` false and was not seen on air when advertising was forced. It stays `Unsupported` and was replaced by the Mi Note 3 in the proof; whether such phones may join as central-only nodes is a separate decision. (Corrected by the next amendment.)

2026-11-15, single advertising instance ([radio tracer evidence](../evidence/2026-11-15-radio-tracer/README.md), [lessons](../agents/lessons.md#device-lab)):

- **Advertising capability (decision 1):** an Android phone can't advertise only when `getBluetoothLeAdvertiser()` returns null while Bluetooth is on, and MeshLink reports that as `Unsupported`. `isMultipleAdvertisementSupported` false means fewer than 5 advertising instances, and MeshLink needs one, so it no longer gates on that flag. An advertising start that fails surfaces as a radio failure.
- **Risk "Coverage" (replaces the bullet above):** Android 8.0 and 8.1 (API 26–27) drop the upper 16 bits of an advertised 32-bit UUID ([AOSP 8.x `BluetoothUuid`](https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-8.1.0_r1/core/java/android/bluetooth/BluetoothUuid.java#227) masks with `0x0000FFFF00000000L`; Android 9 fixed the mask). On the P10 lite `0x4D455348` arrived as `0x00005348`, while 128-bit UUIDs off the Base UUID arrived intact. Every start reports success, so the phone can't detect it. Such a phone links as a central but no scanner finds it. Layout E keeps the 32-bit UUID: a 128-bit MESH UUID plus the payload UUID would take 39 B, beyond the 31 B legacy budget. Unpatched API 26–27 phones reach the mesh only as centrals; ticket 66 stops them advertising.

2026-11-18, core scanning and background iPhones (0.1.0 backlog ticket "Apply the PHY policy, advertising and scanning rules", owner decisions):

- **Scan windows (decision 6):** the core, not each adapter, drives the scan schedule. A central scans in windows of 4 s on and 4 s off, the low-density `Balanced` schedule, so at most 4 starts fall in any 30 s, until density classes (ticket 36) change it. It stops scanning on every exit.
- **Hardware filters (decision 6):** Android scans with both hardware filters, the MESH UUID and the Apple overflow bit, in the foreground too, not only with the screen off; ticket 32a applies it.
- **Background iPhones (decision 5):** a sighting that matched only the overflow bit reaches the core without a payload. The core dials it, reads the advertisement from the `ADVERTISEMENT` TLV of the capability record rather than a separate characteristic, and links only if it belongs to this mesh. An address whose connect fails, that serves no capability or no `ADVERTISEMENT`, or whose advertisement belongs to another mesh is stale. Sightings of a stale address are ignored until it goes 10 min without one, rather than until the address changes: an iPhone keeps its address across rotations (decision 7), so its address may never change. A version mismatch doesn't make an address stale. The bridge rule's limit of one dial per 60 s applies once the bridge rule exists (ticket 35).
- **Rotation on Android (decision 3):** every rotation starts a new `AdvertisingSet`. The stop/start fallback for phones without the API is dropped: `AdvertisingSet` is API 26, MeshLink's minSdk.

2026-11-18, Android manufacturer data (0.1.0 backlog ticket "Android PHY, advertising and scanning rules", owner decision):

- **Apple filter (decisions 5 and 6):** the second Android hardware filter matches Apple's company ID `0x004C` with empty data and no mask. The scanner then walks the raw AD structures of each result for an `ff 4c 00 01` overflow area whose MESH bit is set. A data mask can't do this: since [`android-15.0.0_r1`](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/refs/tags/android-15.0.0_r1/framework/java/android/bluetooth/le/ScanRecord.java), `ScanRecord` concatenates every manufacturer data entry of a company, and `ScanController.matchesFilters` re-checks each filter in software against that array. A background iPhone's Nearby Info (`10 05 …`) then comes before the overflow area, so a filter expecting `0x01` at byte 0 drops it on Android 15 and later. Android 14 and earlier keep only the last entry, which is why the Android 9 XCover 4 in the field run matched. The data must be empty, not null: `ScanFilter.matches` skips the manufacturer check for null data.
- **Risk "Android 17 scan limits" (addition):** with the screen off, an Android phone now wakes for every nearby iPhone's advertisement, not only MeshLink's. The extra callbacks and their energy cost are unmeasured; ticket 33 measures them on a phone running Android 15 or later.

2026-11-18, iOS scanning (0.1.0 backlog ticket "iOS advertising, background and scanning rules"):

- **Background scan restart (decision 6):** the iOS radio adds no restart timer of its own. Each core scan window starts a fresh `scanForPeripherals` and lasts 4 s in every schedule (ticket 36 changes only the gap), so no iOS scan runs longer than 10 s. A schedule with a longer window must restart the scan within it.
- **Background iPhones (decision 5):** the iOS scan looks only for the MESH service, so every discovery is a sighting. One without the rotating UUID, such as a background iPhone whose MESH UUID iOS reports only under `CBAdvertisementDataOverflowServiceUUIDsKey`, reaches the core without a payload, as on Android.

2026-11-23, overflow bit anywhere (0.1.0 backlog ticket "Find a background iPhone's MESH bit wherever iOS packs its overflow area", [research note](../research/2026-11-23-ios-overflow-area-android.md)):

- **Apple filter (decisions 5 and 6; amends "Apple filter" of 2026-11-18):** the scanner walks every Apple sub-field of each `ff 4c 00` AD structure until it finds type `0x01`, so an overflow area that follows another Apple sub-field in the same structure is found too. Other sub-fields are type, length, data; type `0x01` has no length byte and a 16-byte bitmap. The MESH bit is computed, not hard-coded: `bit = CRC-8(poly 0x09, init 0, no reflection)` over the 16 UUID bytes, big-endian, `& 0x7F`, found at byte `bit >> 3` with mask `1 << (bit & 7)`. iOS expands 16-bit UUIDs with the Bluetooth Base UUID and zero-pads 32-bit ones on the right, so MESH (`4D455348`) is bit 123, the last byte's `0x08` as before. Two device runs (iPhone 15 on iOS 17, Pixel 7 Pro) matched the predicted bits for seven UUIDs (research note §4.2.7). The bit stays a hint that the core vets.
- **Risk "Android 17 scan limits" (addition of 2026-11-18, partly measured):** on a Pixel 7 Pro running Android 16, screen off, a backgrounded iPhone 15 nearby, 4 s on / 4 s off scans, four 300 s windows in A/B/A/B order with power rails read through Perfetto: the empty-data Apple filter drew 41.0 / 40.7 mW on the `wifi.bt` rail against 40.8 / 40.8 mW for the legacy `[0x01]` filter, and about 2 mW more CPU for about 3,100 results per window instead of 0. The extra callbacks cost no radio power. Android 15 and Android 17 stay unmeasured.

2026-11-25, central-only nodes (0.1.0 backlog ticket "Run phones that can't advertise MESH as central-only nodes", owner decisions):

- **Central-only nodes (decisions 1 and 6; replaces "reports that as `Unsupported`" and "surfaces as a radio failure" in the amendment of 2026-11-15):** not every node advertises. A node that can't put the MESH advertisement on air scans and connects as central and doesn't advertise; one that is central-only from the start of its run doesn't serve its capability record or accept links either. It reports `Running` with `Limitation.CentralOnly(reason)` (ADR 0007 amendment of 2026-11-25):
  - `NoAdvertiser`: `getBluetoothLeAdvertiser()` returns null while Bluetooth is on. The node is no longer `Blocked(Unsupported)`; a phone without Bluetooth LE still is.
  - `LegacyUuidBug`: Android 8.0 and 8.1 (API 26–27), decided by API level because the phone can't detect the truncated UUID.
  - `AdvertisingFailed`: an advertising start was refused, or a started advertisement failed later (Android `onAdvertisingSetStarted` with an error, iOS `peripheralManagerDidStartAdvertising` with an error). Advertising stops and rotations end for the rest of the run, but the node keeps scanning, serving its capability record and listening, so links already open stay up. A refused serve or scan still ends discovery (until the retry of the amendment of 2026-12-10 and, for scans, the amendment of 2026-12-11).
- **Costs:** two central-only nodes never link. Peers can't find a central-only node, so it joins only by connecting to them, and it counts no link a peer opens. Routing needs no change: routes run over links, and a central-only node's links are ordinary links.

2026-12-10, radio failure retry (0.1.0 backlog ticket 123 "A scan failure ends discovery while the node stays Running", owner decisions):

- **Retry (replaces "A refused serve or scan still ends discovery" of 2026-11-25):** a refused or failed scan (`ML2002`) or GATT service (`ML2008`) ends the run, and with it the run's links. The node stays `Running` and starts a new run after 5 s, 15 s, then every 60 s, reporting the diagnostic again on every failure. A run that lasted 60 s starts the backoff over. A change of requirements, such as Bluetooth turning off, cancels the wait as it cancels a run. Scan and GATT service failures are handled the same.
- **Why:** on device (ticket 62, `xcover4`, Android 9) the first scan failed with code 2 (`SCAN_FAILED_APPLICATION_REGISTRATION_FAILED`) 16 s after start while Bluetooth was on and no registration had leaked. The node then saw no peer for 600 s and still reported `Running`. Code 2 is often a transient registration race; a leaked-registration wedge still needs a Bluetooth toggle or a reboot, which the retry can't replace.
- **Rejected:** `Blocked` with a new requirement (a public API change every app must handle) and a terminal failed state (no self-healing).
- **Android scan limit:** the first wait of 5 s keeps the retry within 5 scan starts in any 30 s, given the 4 s on, 4 s off windows.

2026-12-11, scan failure keeps the session (ticket 62 device rerun, owner decision A):

- **Decision (replaces the scan half of "Retry" of 2026-12-10):** a refused or failed scan (`ML2002`, with `ML8001` on Android error 2) ends only that scan window. The node keeps its session: links, advertising, rotations and the GATT service stay up, and the next window stops and starts the scan on its normal schedule. Only a refused or failed GATT service (`ML2008`) ends the session and waits for the 5 s, 15 s, 60 s backoff.
- **Why:** on the 8-phone line run `l62-unicast-retry-1` the `xcover4` (Android 9, Exynos 7570) reported code 2 seven times in 10 min. Each was Android 9's 2 s scanner registration timeout (`REGISTRATION_CALLBACK_TIMEOUT_MILLIS = 2000` in AOSP pie `BluetoothLeScanner`), with `onScannerRegistered status=0` arriving 0.1–4.6 s later, so no registration leaked. Every session restart closed all of the node's links (`ShuttingDown`), and with sessions rarely lasting 60 s the backoff climbed to 60 s, so the line split. Links don't need scanning, so a scan failure is no reason to close them.
- **Rejected:** keeping the session restart with a shorter backoff (still closes every link per failure); stopping scanning for the rest of the session (no recovery from a transient failure).
- **Android scan limit:** after a failure the scan starts again only with the next window, so starts stay within 5 in any 30 s.

2026-12-11, newest address per identifier (ticket 62; found by the HCI trace of the 8-phone run `l62-unicast-snooz-1`, owner decision A; [D-77](../spec/decisions.md#d-77-the-newest-address-of-an-identifier-is-the-only-candidate)):

- **Finding:** a peer advertised the same payload under 7 addresses in 4 minutes. The HUAWEI P10 lite kept dialing an address 34 to 96 s after a new one replaced it, and each dead dial held its only connection attempt for 30 s.
- **Rule (decision 6):** a sighting whose identifier another candidate address carries replaces that address's candidate and keeps when it was first heard. A candidate without an identifier keeps its own address rule.

2026-12-31, Android advertising power (0.1.0 backlog ticket 142 "Link an iPhone central to an Android peripheral promptly, and relink after a loss", owner decision A):

- **Decision (decision 1):** Android advertises at `AdvertisingSetParameters.TX_POWER_HIGH` (+1 dBm). It used the platform default, `TX_POWER_MEDIUM` (−7 dBm; AOSP `AdvertisingSetParameters.Builder`). iOS lets an app set no advertising power, so nothing changes there. The advertisement still carries no TX power field.
- **Why:** with the phones in place, an iPhone 12 mini scanning as central heard a Pixel 6 advertising at −7 dBm 2 to 13 times in 180 s, at −78 to −86 dBm, and never kept a link (`t142-coc-p6m-per-1` to `-3`). At +1 dBm it heard the same Pixel 275 to 411 times at −73 to −76 dBm and linked in 3 to 7 s (`t142-coc-p6m-per-txhigh-1` to `-3`). With the fix, the iPhone relinked after 39 of 40 forced stops ([evidence](../evidence/2026-12-31-android-advertising-power/README.md)); the one miss waited out a connect to an address that had gone dark (ticket 144). The other way round the Pixel heard the iPhone all along at about −70 dBm. A weaker Android advertisement made every Android peripheral harder to reach than an iPhone one.
- **Across phones (decision 5):** a matrix of 8 Androids (Android 10–17) against 5 iPhones (iOS 15–27), plus the Pixel 6 and iPhone 12 mini pair, the iPhone as central, one run per pair and power. At −7 dBm 4 of 41 pairs linked late or never (Pixel 6, Pixel 7 Pro and Xiaomi 12X with the iPhone 12 mini or SE (2016)); at +1 dBm every pair linked within 12.2 s, with the median 5.8 s before and 6.2 s after ([evidence](../evidence/2027-01-01-android-advertising-power-matrix/README.md)).
- **Costs:** Android spends more on each advertising packet; not yet measured. Proximity buckets (ADR 0007 decision 10) take some samples from advertisements, so an Android peer's advertisements now read about 8 dB stronger than at −7 dBm; ticket 142 reruns `link-proximity` to check the buckets.
- **Rejected:** tying the power to `Power` (`Balanced` stays short-range, which is the failure seen); keeping −7 dBm as a placement matter (Android peripherals stay harder to reach than iPhones).
