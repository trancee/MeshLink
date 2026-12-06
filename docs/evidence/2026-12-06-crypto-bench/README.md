# Lab record `crypto-bench`: `crypto-bench`

- **Date:** 2026-12-06T20:58:18+01:00
- **Commit:** `5dc2659160972e367ebda83c7b9b2a5ff0f67619`
- **Platform pairs:** android-ios
- **Runs:** 1
- **Result:** pass

Observed on real phones by the lab apps in `labapp/`. Bluetooth addresses are keyed pseudonyms that keep
the 2 address-type bits; the key stays on the lab Mac.

## Devices

| Alias | Model | OS |
|---|---|---|
| `p10lite` | WAS-LX1A | Android 8.0.0 (API 26) |
| `se2016` | iPhone8,4 | iOS 15.8.8 |

## Runs

Times are in ms, each on the phone's own monotonic clock: connect is app start to first link, send to
`Sent` is on the sender, link to received is on the receiver and includes the peer's own link and send.
The phones' clocks are not synchronized, so one-way latency is not measured.

| Run | Phone | Role | Result | Connect | Send to `Sent` | Link to received |
|---|---|---|---|---|---|---|
| `t26-bench` | `p10lite` | – | pass | – | – | – |
| `t26-bench` | `se2016` | – | pass | – | – | – |

## Identity across relaunches

Each run relaunches both apps. A phone's NodeId is the one its partner recorded on linking.

| Phone | NodeIds seen | Across runs |
|---|---|---|
| `p10lite` |  | changed |
| `se2016` |  | changed |

## Run details

### `t26-bench`

- **Date:** 2026-12-06T20:58:18+01:00
- **Commit:** `5dc2659160972e367ebda83c7b9b2a5ff0f67619`
- **Method:** `python3 tools/lab/lab.py run --scenario crypto-bench --devices p10lite,se2016 --profile unsecured --duration 900 --run-id t26-bench`; iOS apps built with Xcode 16.4
- **Profile:** `unsecured`, open mesh, 900 s per phone

Median / p95 in µs; the SE 2016 prior column is the median (handshakes: median / p95) of
[the prior run](../2026-11-se2016-bench/README.md), which timed prototype code, not MeshLink's.

| Operation | `p10lite` | `se2016` | SE 2016 prior |
|---|---|---|---|
| `x25519-keypair` | 153.1 / 159.9 | 52.9 / 60.0 | 42.92 |
| `x25519-scalarmult` | 329.2 / 343.8 | 122.3 / 140.0 | 114.04 |
| `ed25519-sign` | 264.6 / 271.9 | 106.5 / 164.0 | 45.63 |
| `ed25519-verify` | 369.3 / 374.5 | 147.5 / 174.8 | 139.69 |
| `chacha20poly1305-seal-244` | 20.3 / 26.0 | 2.1 / 2.2 | 1.83 |
| `chacha20poly1305-seal-2048` | 33.9 / 37.5 | 10.0 / 12.4 | 8.13 |
| `sha256-2048` | 29.2 / 32.8 | 13.4 / 13.7 | 12.50 |
| `blake2b-2048` | 24.5 / 27.6 | 5.7 / 5.9 | – |
| `hkdf-sha256` | 25.5 / 29.7 | 6.6 / 6.8 | 6.17 |
| `mlkem768-keypair` | 201.0 / 220.8 | 70.5 / 84.1 | 45.23 |
| `mlkem768-encapsulate` | 231.2 / 248.4 | 73.8 / 93.1 | 44.06 |
| `mlkem768-decapsulate` | 252.6 / 263.0 | 86.5 / 100.2 | 50.42 |
| `xwing-keypair` | 314.1 / 355.2 | 119.8 / 146.7 | 86.79 |
| `xwing-encapsulate` | 665.1 / 703.1 | 252.3 / 302.9 | 210.69 |
| `xwing-decapsulate` | 852.6 / 946.9 | 321.0 / 368.8 | 250.08 |
| `xx` initiator | 2113.5 / 2403.6 | 744.6 / 818.5 | – |
| `xx` responder | 2071.9 / 2315.6 | 745.6 / 823.1 | – |
| `xx+psk3` initiator | 2070.3 / 2253.6 | 756.0 / 863.5 | – |
| `xx+psk3` responder | 2046.4 / 2239.6 | 759.6 / 828.5 | – |
| `xxhfs` initiator | 2401.6 / 2540.6 | 971.2 / 1098.3 | 790 / 900 |
| `xxhfs` responder | 2144.8 / 2256.2 | 888.7 / 982.8 | 729 / 811 |
| `xxhfs+psk3` initiator | 2469.8 / 2638.0 | 996.0 / 1118.5 | – |
| `xxhfs+psk3` responder | 2216.7 / 2364.1 | 917.4 / 1017.8 | – |

On-device vectors:

- `p10lite`: pass (cacophony/cacophony.txt: 3 valid, 0 invalid, 0 acceptable, 941 skipped; hpke-pq/test-vectors.json: 1 valid, 0 invalid, 0 acceptable, 12 skipped; vectors/advertisement.json: 4 valid, 5 invalid, 1 acceptable, 0 skipped; vectors/broadcast-signatures.json: 6 valid, 6 invalid, 0 acceptable, 0 skipped; vectors/capability.json: 4 valid, 10 invalid, 0 acceptable, 0 skipped; vectors/certificate-signatures.json: 6 valid, 22 invalid, 0 acceptable, 0 skipped; vectors/certificate.json: 3 valid, 10 invalid, 0 acceptable, 0 skipped; vectors/derivations.json: 51 valid, 0 invalid, 0 acceptable, 0 skipped; vectors/e2e-sessions.json: 2 valid, 10 invalid, 0 acceptable, 0 skipped; vectors/first-message.json: 2 valid, 6 invalid, 0 acceptable, 0 skipped; vectors/handshake-hfs.json: 2 valid, 5 invalid, 0 acceptable, 0 skipped; vectors/handshake-payload.json: 4 valid, 4 invalid, 0 acceptable, 0 skipped; vectors/handshake-xx.json: 2 valid, 5 invalid, 0 acceptable, 0 skipped; vectors/hpke-seal.json: 2 valid, 5 invalid, 0 acceptable, 0 skipped; vectors/inner-plaintext.json: 16 valid, 16 invalid, 0 acceptable, 0 skipped; vectors/link-frames.json: 22 valid, 53 invalid, 0 acceptable, 0 skipped; vectors/link-transport.json: 4 valid, 6 invalid, 0 acceptable, 0 skipped; vectors/lookup-reply.json: 2 valid, 5 invalid, 0 acceptable, 0 skipped; vectors/records.json: 3 valid, 5 invalid, 0 acceptable, 0 skipped; vectors/routed-frames.json: 14 valid, 43 invalid, 2 acceptable, 0 skipped; wycheproof/chacha20_poly1305_test.json: 256 valid, 69 invalid, 0 acceptable, 0 skipped; wycheproof/ed25519_test.json: 117 valid, 64 invalid, 29 acceptable, 0 skipped; wycheproof/hkdf_sha256_test.json: 83 valid, 3 invalid, 0 acceptable, 0 skipped; wycheproof/mlkem_768_encaps_test.json: 133 valid, 132 invalid, 0 acceptable, 0 skipped; wycheproof/mlkem_768_keygen_seed_test.json: 100 valid, 0 invalid, 0 acceptable, 0 skipped; wycheproof/mlkem_768_semi_expanded_decaps_test.json: 3 valid, 4 invalid, 0 acceptable, 2 skipped; wycheproof/mlkem_768_test.json: 161 valid, 40 invalid, 0 acceptable, 0 skipped; wycheproof/x25519_test.json: 264 valid, 0 invalid, 254 acceptable, 0 skipped)
- `se2016`: pass (cacophony/cacophony.txt: 3 valid, 0 invalid, 0 acceptable, 941 skipped; hpke-pq/test-vectors.json: 1 valid, 0 invalid, 0 acceptable, 12 skipped; vectors/advertisement.json: 4 valid, 5 invalid, 1 acceptable, 0 skipped; vectors/broadcast-signatures.json: 6 valid, 6 invalid, 0 acceptable, 0 skipped; vectors/capability.json: 4 valid, 10 invalid, 0 acceptable, 0 skipped; vectors/certificate-signatures.json: 6 valid, 22 invalid, 0 acceptable, 0 skipped; vectors/certificate.json: 3 valid, 10 invalid, 0 acceptable, 0 skipped; vectors/derivations.json: 51 valid, 0 invalid, 0 acceptable, 0 skipped; vectors/e2e-sessions.json: 2 valid, 10 invalid, 0 acceptable, 0 skipped; vectors/first-message.json: 2 valid, 6 invalid, 0 acceptable, 0 skipped; vectors/handshake-hfs.json: 2 valid, 5 invalid, 0 acceptable, 0 skipped; vectors/handshake-payload.json: 4 valid, 4 invalid, 0 acceptable, 0 skipped; vectors/handshake-xx.json: 2 valid, 5 invalid, 0 acceptable, 0 skipped; vectors/hpke-seal.json: 2 valid, 5 invalid, 0 acceptable, 0 skipped; vectors/inner-plaintext.json: 16 valid, 16 invalid, 0 acceptable, 0 skipped; vectors/link-frames.json: 22 valid, 53 invalid, 0 acceptable, 0 skipped; vectors/link-transport.json: 4 valid, 6 invalid, 0 acceptable, 0 skipped; vectors/lookup-reply.json: 2 valid, 5 invalid, 0 acceptable, 0 skipped; vectors/records.json: 3 valid, 5 invalid, 0 acceptable, 0 skipped; vectors/routed-frames.json: 14 valid, 43 invalid, 2 acceptable, 0 skipped; wycheproof/chacha20_poly1305_test.json: 256 valid, 69 invalid, 0 acceptable, 0 skipped; wycheproof/ed25519_test.json: 117 valid, 64 invalid, 29 acceptable, 0 skipped; wycheproof/hkdf_sha256_test.json: 83 valid, 3 invalid, 0 acceptable, 0 skipped; wycheproof/mlkem_768_encaps_test.json: 133 valid, 132 invalid, 0 acceptable, 0 skipped; wycheproof/mlkem_768_keygen_seed_test.json: 100 valid, 0 invalid, 0 acceptable, 0 skipped; wycheproof/mlkem_768_semi_expanded_decaps_test.json: 3 valid, 4 invalid, 0 acceptable, 2 skipped; wycheproof/mlkem_768_test.json: 161 valid, 40 invalid, 0 acceptable, 0 skipped; wycheproof/x25519_test.json: 264 valid, 0 invalid, 254 acceptable, 0 skipped)

Launch arguments:

- `p10lite`: `scenario=crypto-bench run=t26-bench duration=900`
- `se2016`: `scenario=crypto-bench run=t26-bench duration=900`

```text
  p10lite    pass
  se2016     pass
result: pass
```

Raw results:

- [`raw/t26-bench/p10lite.jsonl`](raw/t26-bench/p10lite.jsonl)
- [`raw/t26-bench/run.json`](raw/t26-bench/run.json)
- [`raw/t26-bench/se2016.jsonl`](raw/t26-bench/se2016.jsonl)
