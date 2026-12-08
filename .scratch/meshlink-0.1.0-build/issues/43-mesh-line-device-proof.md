# Prove a forced 3-hop line on real phones

Status: done
Type: HITL
Blocked by: 33, 42

## Behavior

Four lab phones, alternating Android and iPhone, form a line of 3 hops. Routed unicast and mesh broadcasts cross the whole line. The line is forced by an internal topology filter that only the lab app enables.

- **Topology filter (AFK part of this ticket):** an internal allowlist of link peers that the lab app sets from its launch arguments. It is not public API: like the other lab hooks it needs the `InternalMeshLinkApi` opt-in and is hidden from Objective-C, and no config field exposes it. It adds `LinkLab` members to the ABI dump (decisions Q1, Q4, Q6).
- **Profile:** `unsecured` (the lab's `--profile` name for `Unsecured`, defined by ticket 16 after ADR 0007 decision 5). Secured routed unicast needs tickets 45 and 46. Signed broadcast (ticket 39a) and store-and-forward on the line are covered by the release run (ticket 62).
- **Scenarios:** routed unicast end to end in both directions; a mesh broadcast from each end; link churn (one middle link drops and returns).
- **Pass criteria:** every message is delivered within its lifetime, exactly once and intact; no crash or ANR. Latency is recorded as a baseline, not judged.

## Spec and ADR references

- [ADR 0017](../../../docs/adr/0017-testing-architecture.md) decisions 7 and 8, and the 2026-11-13 amendment (mesh scenarios, topology filter, pass criteria, lab app).
- [ADR 0007](../../../docs/adr/0007-public-api-shape.md) (the filter stays out of the public API).
- [routing.md, Unicast forwarding](../../../docs/spec/routing.md#unicast-forwarding), [Flood forwarding](../../../docs/spec/routing.md#flood-forwarding) and [Plumtree](../../../docs/spec/routing.md#plumtree).
- [Lessons, Device lab](../../../docs/agents/lessons.md#device-lab) (aliases resolved locally, pre-push privacy gate).

## Owner decisions (2026-12-08)

- Q1 A: no mechanism keeps the ABI dump unchanged short of a platform setting the library reads, so the filter is `LinkLab.restrictLinks(allowed: Set<NodeId>?)`, with the internal opt-in like every lab hook ([ADR 0007](../../../docs/adr/0007-public-api-shape.md) amendment "lab topology filter").
- Q2 A: an unsecured advertisement carries no identity, so a link to a peer outside the allowlist closes as `RESOURCE_LIMIT` once its peer is known, and a central doesn't dial that address again while it stays a candidate. The end phones may connect briefly before the refusal; they never keep a link.
- Q3 A: before each run `lab.py` launches a short `whoami` step on the four phones that records each NodeId (`LinkLab.nodeId()`), then passes each phone its neighbors' NodeIds.
- Q4 A: `LinkLab.nodeIdOf(hex)` turns the launch arguments' hex NodeIds into `NodeId`s, since `NodeId` has no public factory. A public factory is a separate question (ticket 121, needs-triage).
- Q5 A: the latency baseline is unicast send to `Delivered` (the receipt's round trip) per hop count 1 to 3, in both directions. Broadcasts are judged on delivery only, since they have no receipts.
- Q6 A: `mesh-line-churn` drops a middle link with `LinkLab.dropLink(peer)`, which disconnects without a `CLOSE` as a lost radio link does. `nothing2` (position 2, Android) drops its link to `ip12mini` (position 3) at 300 s and 600 s, since an iOS peripheral can't end a central's connection.
- Defaults (owner said proceed on the recommendations): `mesh-line-unicast` 600 s, every phone sends 5 numbered 256 B messages to each other phone; `mesh-line-broadcast` 600 s, each end sends 10 broadcasts; `mesh-line-churn` 900 s, unicast between the ends. A message passes when it is `Delivered` before the run ends (the `OfflineChat` lifetime is 30 min) and received exactly once, keyed by sender and sequence, and intact.

## Acceptance criteria

- [x] AFK: the topology filter exists, is enabled only by `labapp/` launch arguments, and has a `VirtualAir` test showing it forces a 4-node line (`LinkLabTest`; `MeshLineTest` runs all three scenarios on a four-node `VirtualMesh`). The ABI dump gains only `LinkLab.nodeId()`, `restrictLinks(allowed)`, `nodeIdOf(hex)` and `dropLink(peer)`, plus `LinkCounts.refusals` and `LinkRefusals` for the refusal proof (ADR 0007 amendment "lab refusal counts", PR #222).
- [x] AFK: `tools/lab/` gains the line scenarios `mesh-line-unicast`, `mesh-line-broadcast` and `mesh-line-churn`, each with a timeout.
- [x] Owner: the four phones run all three scenarios under `--profile unsecured`. The end phones never keep a link to each other: neither lists the other as a link peer, and the radio trace shows every connection between them closes right after its hello. In [the mesh-line record](../../../docs/evidence/2026-12-08-mesh-line/README.md) the `peers` records show `pixel6` and `ip12mini` only ever listed their neighbor. Instead of a radio trace (owner decision A, PR #222) each phone counts the links it refused: in `t43-unicast-2` every non-neighbor link closed 60 to 68 ms after it came up (8 refusals), and the ends never connected at all.
- [x] Every message in every run meets the pass criteria: 4 runs, every phone passes (unicast 60 of 60 twice, broadcast 20 of 20 at each middle and 10 at each end, churn 46 of 46 across two link drops). Any miss is root-caused in the record, or the ticket stays open.
- [x] `python3 tools/lab/lab.py evidence --run <dir>` writes a T9 evidence record under `docs/evidence/` with every field, latency per hop count as the baseline and pseudonymized addresses. The mesh-line records carry no Bluetooth address.
- [x] `python3 tools/check_private.py` passes and the pre-push privacy gate is active.
- [x] `./gradlew check` and `./gradlew iosSimulatorArm64Test` pass with the filter in place.

## Proof commands

```sh
./gradlew check
./gradlew iosSimulatorArm64Test
python3 tools/lab/lab.py run --scenario mesh-line-unicast --devices pixel6,ip15,nothing2,ip12mini --profile unsecured
python3 tools/lab/lab.py run --scenario mesh-line-broadcast --devices pixel6,ip15,nothing2,ip12mini --profile unsecured
python3 tools/lab/lab.py run --scenario mesh-line-churn --devices pixel6,ip15,nothing2,ip12mini --profile unsecured
python3 tools/lab/lab.py evidence --run <dir>
npx --yes markdownlint-cli2@0.24.1
typos
lychee --offline .
python3 tools/check_private.py
```

## Docs to update

- New evidence record under `docs/evidence/` from the `evidence` subcommand.
- `labapp/` and `tools/lab/` usage notes for the new scenarios.

## Devices needed

- Android: `pixel6` and `nothing2`, through remote adb on host `adb-server`.
- iOS: `ip15` and `ip12mini`, on the Mac.
- Placed so that the filter, not distance, decides the line. Any four release phones with two per platform may stand in; the record names the ones used.
