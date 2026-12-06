# Prove the secured profiles and crypto speed on real phones

Status: done
Type: HITL
Blocked by: 17, 25

## Behavior

The M3 exit criterion holds on real phones: `Classical` and `PostQuantum` links come up over GATT, carry a direct message, and match the `Unsecured` baseline from ticket 17. The primitives are also timed on the oldest Android and the oldest iPhone in the release set, as ADR 0004 requires.

The agent prepares the scenarios and the benchmark. The owner runs the phones, because they sit in the home lab. Each run becomes a T9 evidence record.

- **Profile runs:** the ticket 17 direct-message scenario, once per profile, on one minimal pair per platform pairing: `pixel6`+`nothing2` (Android↔Android), `pixel6`+`ip15` (Android↔iOS), `ip15`+`ip12mini` (iOS↔iOS), and `se2020`+`ipx` as a second iOS↔iOS pair on older iOS, across `devicectl` and libimobiledevice (owner, 2026-12-06). Each pair runs an open and a gated mesh.
- **Crypto benchmark:** a new lab scenario, `crypto-bench`, times each `CryptoProvider` primitive, one full `XX` and one full `XXhfs` handshake per side, on `p10lite` (Android 8.0) and `se2016` (iOS 15.8). It reports the median and the spread over a fixed number of runs.
- **Vectors on device:** the benchmark build also runs the X-Wing A.5 and tier 2 `XXhfs` vectors on both phones and fails on any mismatch.

## Spec and ADR references

- [ADR 0004, Decision](../../../docs/adr/0004-crypto-provider-libsodium.md#decision) (microbenchmark gate) and its [2026-11-03 amendment](../../../docs/adr/0004-crypto-provider-libsodium.md#amendments) (SE 2016 prior numbers).
- [Prior SE 2016 benchmark](../../../docs/evidence/2026-11-se2016-bench/README.md), the baseline to compare against.
- [ADR 0017](../../../docs/adr/0017-testing-architecture.md) decisions 7, 8 and 13, and the 2026-11-13 [amendment](../../../docs/adr/0017-testing-architecture.md#amendments) (release phones, aliases).
- [ADR 0001, Decision](../../../docs/adr/0001-threat-model-and-profile-guarantees.md#decision); [link.md, Handshake limits](../../../docs/spec/link.md#handshake-limits).
- [Lessons, Device lab](../../../docs/agents/lessons.md#device-lab) (hosts, signing for `se2016`, iOS 15/16 tooling).

## Acceptance criteria

- [x] AFK: `tools/lab/` gains the `crypto-bench` scenario with a timeout, and the lab app runs it on Android and iOS.
- [x] AFK: the ticket 17 scenario accepts the `Classical` and `PostQuantum` profiles and a mesh key.
- [x] Owner: each pair above links and exchanges a direct message both ways in all three profiles, open and gated. The radio trace shows no cleartext message body in the secured profiles.
- [x] Owner: a gated pair with mismatched mesh keys never links, on one Android↔iOS pair.
- [x] Owner: `crypto-bench` passes on `p10lite` and `se2016`, with every on-device vector matching.
- [x] `python3 tools/lab/lab.py evidence --run <dir>` writes the T9 records under `docs/evidence/` (one per `--run`, or one `--name`d record covering several), with handshake time per profile, the benchmark table and the environment metadata. Only aliases appear, and `python3 tools/check_private.py` passes.
- [x] The record compares each `se2016` result with the prior SE 2016 evidence. The owner accepts or rejects the numbers and handshake times; a rejection returns the trade-off to the owner (ADR 0002 latency safeguard).
- [x] No retry hides a failure (ADR 0017 decision 13).

## Proof commands

Each pair runs `--profile unsecured`, `classical` and `post-quantum` open, and the two secured profiles again with `--gated` (a mesh key needs a secured profile: `MeshLinkConfig` and `lab.py` refuse `unsecured` with a key). `--hci-snoop` needs HCI snoop logging on the Android phones ([lab tools, HCI trace](../../../tools/lab/README.md#hci-trace)); the `unsecured` run is its positive control. The two iOS↔iOS pairs have no HCI trace, which the record states.

```sh
python3 tools/lab/lab.py run --scenario direct-message --devices pixel6,nothing2 --profile classical --gated --hci-snoop
python3 tools/lab/lab.py run --scenario direct-message --devices pixel6,ip15 --profile post-quantum --gated --hci-snoop
python3 tools/lab/lab.py run --scenario direct-message --devices ip15,ip12mini --profile post-quantum --gated
python3 tools/lab/lab.py run --scenario direct-message --devices se2020,ipx --profile post-quantum --gated
python3 tools/lab/lab.py run --scenario direct-message --devices pixel6,ip15 --profile classical --mismatched-keys
python3 tools/lab/lab.py run --scenario crypto-bench --devices p10lite,se2016 --duration 900
python3 tools/lab/lab.py evidence --run <dir>
python3 tools/check_private.py
npx --yes markdownlint-cli2@0.24.1 "docs/**/*.md"
lychee --offline .
```

## Outcome (2026-12-06)

- [Secured profiles](../../../docs/evidence/2026-12-06-secured-profiles/README.md): 21 runs on four pairs pass, including the mismatched-key run. Every Android HCI trace is as expected. The record's Notes list each rerun and its non-MeshLink cause (ticket 117, Local Network privacy, an untrusted developer profile).
- [Crypto bench](../../../docs/evidence/2026-12-06-crypto-bench/README.md): every vector matches on `p10lite` and `se2016`. The `se2016` `XXhfs` handshake takes 971 / 889 µs median per side, against 790 / 729 µs for the prototype. The owner accepted the numbers; see ADR 0004's 2026-12-06 amendment.

## Docs to update

- `docs/evidence/<date>-secured-profiles/` and `docs/evidence/<date>-crypto-bench/` (new, generated by `lab.py evidence`).
- [Security profile guarantees](../../../docs/reference/security-profile-guarantees.md): link the evidence.
- `docs/agents/lessons.md`: any new device-lab fact found during the runs.

## Devices needed

- Android: `pixel6`, `nothing2`, `p10lite`, through the remote adb server.
- iOS: `ip15`, `ip12mini`, `se2020` through `devicectl`; `se2016`, `ipx` through libimobiledevice, signed with `apple-team-2` and bundle `ch.trancee.lab.host.b`.
