# Lab record `secured-profiles`: `direct-message`

- **Date:** 2026-12-06T20:34:58+01:00
- **Commit:** `4ca172a01c774d78f749e10d7d5b2558d3198840`, `5dc2659160972e367ebda83c7b9b2a5ff0f67619`, `de9f0e5ad7579d6b01f1cded5ec3eebdf22a1076`
- **Platform pairs:** ios-ios and android-ios and android-android
- **Runs:** 21
- **Result:** pass

Observed on real phones by the lab apps in `labapp/`. Bluetooth addresses are keyed pseudonyms that keep
the 2 address-type bits; the key stays on the lab Mac.

## Notes

Ticket 26 proof, written by hand next to the generated record.

- **Coverage.** Four pairs: `pixel6`+`nothing2`, `pixel6`+`ip15`, `ip15`+`ip12mini`, and `se2020`+`ipx` on older iOS. Each pair ran `unsecured` open, `classical` and `post-quantum` open, and both secured profiles gated. A gated `unsecured` run does not exist: `MeshLinkConfig` and `lab.py` refuse a mesh key without a secured profile. `t26-pi-c-mismatched` is the gated pair with mismatched mesh keys. Its phones never link, which is its pass.
- **No cleartext.** Only the Android phones record an HCI trace. Every trace reports "as expected": the `unsecured` runs are the positive control, and the secured runs show no cleartext message body. The two iOS↔iOS pairs have no HCI trace.
- **Reruns.** Each failed attempt was moved to `build/lab-archive/` on the lab Mac and run again after its cause was fixed. None of the causes was a MeshLink failure:
  - `t26-pn-pq-open`: the first attempt read a stale result from an earlier attempt that `adb install -r` had kept. Fixed in ticket 117 (PR #205).
  - `t26-pi-c-open` and `t26-ii-u-open`: macOS Local Network privacy stopped the lab Mac from reaching the adb server mid-run.
  - `t26-xs-*`: iOS refused to launch the lab app on `se2020` until the owner trusted the re-provisioned developer profile.

## Devices

| Alias | Model | OS |
|---|---|---|
| `ip15` | iPhone15,4 | iOS 17.6.1 |
| `ip12mini` | iPhone13,1 | iOS 27.2.1 |
| `pixel6` | Pixel 6 | Android 17 (API 37) |
| `nothing2` | A065 | Android 16 (API 36) |
| `se2020` | iPhone12,8 | iOS 18.7.8 |
| `ipx` | iPhone10,6 | iOS 16.7.16 |

## Runs

Times are in ms, each on the phone's own monotonic clock: connect is app start to first link, send to
`Sent` is on the sender, link to received is on the receiver and includes the peer's own link and send.
The phones' clocks are not synchronized, so one-way latency is not measured.

| Run | Phone | Role | Result | Connect | Send to `Sent` | Link to received |
|---|---|---|---|---|---|---|
| `t26-ii-c-gated` | `ip12mini` | central | pass | 1749 | 2 | 147 |
| `t26-ii-c-gated` | `ip15` | peripheral | pass | 2672 | 5 | 4 |
| `t26-ii-c-open` | `ip12mini` | peripheral | pass | 1971 | 11 | 90 |
| `t26-ii-c-open` | `ip15` | central | pass | 3124 | 2 | 149 |
| `t26-ii-pq-gated` | `ip12mini` | central | pass | 1851 | 9 | 539 |
| `t26-ii-pq-gated` | `ip15` | peripheral | pass | 2732 | 250 | 244 |
| `t26-ii-pq-open` | `ip12mini` | central | pass | 1888 | 11 | 536 |
| `t26-ii-pq-open` | `ip15` | peripheral | pass | 2731 | 304 | 275 |
| `t26-ii-u-open` | `ip12mini` | central | pass | 2090 | 1 | 90 |
| `t26-ii-u-open` | `ip15` | peripheral | pass | 2865 | 94 | 119 |
| `t26-pi-c-gated` | `ip15` | central | pass | 5217 | 2 | 122 |
| `t26-pi-c-gated` | `pixel6` | peripheral | pass | 5612 | 32 | 16 |
| `t26-pi-c-mismatched` | `ip15` | – | fail | – | – | – |
| `t26-pi-c-mismatched` | `pixel6` | – | fail | – | – | – |
| `t26-pi-c-open` | `ip15` | central | pass | 8337 | 2 | 90 |
| `t26-pi-c-open` | `pixel6` | peripheral | pass | 8986 | 32 | 24 |
| `t26-pi-pq-gated` | `ip15` | central | pass | 4570 | 8 | 318 |
| `t26-pi-pq-gated` | `pixel6` | peripheral | pass | 4994 | 114 | 54 |
| `t26-pi-pq-open` | `ip15` | central | pass | 2865 | 6 | 330 |
| `t26-pi-pq-open` | `pixel6` | peripheral | pass | 3325 | 217 | 187 |
| `t26-pi-u-open` | `ip15` | peripheral | pass | 2945 | 97 | 97 |
| `t26-pi-u-open` | `pixel6` | central | pass | 3426 | 8 | 144 |
| `t26-pn-c-gated` | `nothing2` | peripheral | pass | 780 | 20 | 13 |
| `t26-pn-c-gated` | `pixel6` | central | pass | 1285 | 15 | 156 |
| `t26-pn-c-open` | `nothing2` | central | pass | 2765 | 20 | 131 |
| `t26-pn-c-open` | `pixel6` | peripheral | pass | 3190 | 44 | 39 |
| `t26-pn-pq-gated` | `nothing2` | peripheral | pass | 1117 | 41 | 34 |
| `t26-pn-pq-gated` | `pixel6` | central | pass | 1575 | 38 | 228 |
| `t26-pn-pq-open` | `nothing2` | peripheral | pass | 2310 | 294 | 283 |
| `t26-pn-pq-open` | `pixel6` | central | pass | 2668 | 26 | 445 |
| `t26-pn-unsecured-open` | `nothing2` | peripheral | pass | 2336 | 69 | 114 |
| `t26-pn-unsecured-open` | `pixel6` | central | pass | 2808 | 12 | 84 |
| `t26-xs-c-gated` | `ipx` | central | pass | 1704 | 6 | 175 |
| `t26-xs-c-gated` | `se2020` | peripheral | pass | 2099 | 7 | 54 |
| `t26-xs-c-open` | `ipx` | central | pass | 1726 | 3 | 117 |
| `t26-xs-c-open` | `se2020` | peripheral | pass | 2078 | 5 | 21 |
| `t26-xs-pq-gated` | `ipx` | peripheral | pass | 1870 | 439 | 325 |
| `t26-xs-pq-gated` | `se2020` | central | pass | 2105 | 11 | 962 |
| `t26-xs-pq-open` | `ipx` | central | pass | 1875 | 18 | 439 |
| `t26-xs-pq-open` | `se2020` | central | pass | 2189 | 11 | 444 |
| `t26-xs-u-open` | `ipx` | central | pass | 1842 | 2 | 85 |
| `t26-xs-u-open` | `se2020` | peripheral | pass | 1776 | 68 | 89 |

## Identity across relaunches

Each run relaunches both apps. A phone's NodeId is the one its partner recorded on linking.

| Phone | NodeIds seen | Across runs |
|---|---|---|
| `ip12mini` | `dd64e167f1f78232` | same |
| `ip15` | `58e7d1351c54870d` | same |
| `pixel6` | `4568b8b286e5f544` | same |
| `nothing2` | `b1114649dab98256` | same |
| `ipx` | `05a64e1ea55e4072` | same |
| `se2020` | `a163def748a81f6a` | same |

## Run details

### `t26-ii-c-gated`

- **Date:** 2026-12-06T20:34:58+01:00
- **Commit:** `5dc2659160972e367ebda83c7b9b2a5ff0f67619`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices ip15,ip12mini --profile classical --gated --run-id t26-ii-c-gated`; iOS apps built with Xcode 16.4
- **Profile:** `classical`, gated mesh, 60 s per phone

Launch arguments:

- `ip15`: `scenario=direct-message role=any peer=ip12mini mesh=lab-t26-ii-c-gated profile=classical meshkey=<hidden> run=t26-ii-c-gated duration=60`
- `ip12mini`: `scenario=direct-message role=any peer=ip15 mesh=lab-t26-ii-c-gated profile=classical meshkey=<hidden> run=t26-ii-c-gated duration=60`

```text
  ip12mini   pass       role=central
  ip15       pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t26-ii-c-gated/ip12mini.jsonl`](raw/t26-ii-c-gated/ip12mini.jsonl)
- [`raw/t26-ii-c-gated/ip15.jsonl`](raw/t26-ii-c-gated/ip15.jsonl)
- [`raw/t26-ii-c-gated/run.json`](raw/t26-ii-c-gated/run.json)

### `t26-ii-c-open`

- **Date:** 2026-12-06T20:33:31+01:00
- **Commit:** `5dc2659160972e367ebda83c7b9b2a5ff0f67619`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices ip15,ip12mini --profile classical --run-id t26-ii-c-open`; iOS apps built with Xcode 16.4
- **Profile:** `classical`, open mesh, 60 s per phone

Launch arguments:

- `ip15`: `scenario=direct-message role=any peer=ip12mini mesh=lab-t26-ii-c-open profile=classical run=t26-ii-c-open duration=60`
- `ip12mini`: `scenario=direct-message role=any peer=ip15 mesh=lab-t26-ii-c-open profile=classical run=t26-ii-c-open duration=60`

```text
  ip12mini   pass       role=peripheral
  ip15       pass       role=central
result: pass
```

Raw results:

- [`raw/t26-ii-c-open/ip12mini.jsonl`](raw/t26-ii-c-open/ip12mini.jsonl)
- [`raw/t26-ii-c-open/ip15.jsonl`](raw/t26-ii-c-open/ip15.jsonl)
- [`raw/t26-ii-c-open/run.json`](raw/t26-ii-c-open/run.json)

### `t26-ii-pq-gated`

- **Date:** 2026-12-06T20:38:01+01:00
- **Commit:** `5dc2659160972e367ebda83c7b9b2a5ff0f67619`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices ip15,ip12mini --profile post-quantum --gated --run-id t26-ii-pq-gated`; iOS apps built with Xcode 16.4
- **Profile:** `post-quantum`, gated mesh, 60 s per phone

Launch arguments:

- `ip15`: `scenario=direct-message role=any peer=ip12mini mesh=lab-t26-ii-pq-gated profile=post-quantum meshkey=<hidden> run=t26-ii-pq-gated duration=60`
- `ip12mini`: `scenario=direct-message role=any peer=ip15 mesh=lab-t26-ii-pq-gated profile=post-quantum meshkey=<hidden> run=t26-ii-pq-gated duration=60`

```text
  ip12mini   pass       role=central
  ip15       pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t26-ii-pq-gated/ip12mini.jsonl`](raw/t26-ii-pq-gated/ip12mini.jsonl)
- [`raw/t26-ii-pq-gated/ip15.jsonl`](raw/t26-ii-pq-gated/ip15.jsonl)
- [`raw/t26-ii-pq-gated/run.json`](raw/t26-ii-pq-gated/run.json)

### `t26-ii-pq-open`

- **Date:** 2026-12-06T20:36:29+01:00
- **Commit:** `5dc2659160972e367ebda83c7b9b2a5ff0f67619`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices ip15,ip12mini --profile post-quantum --run-id t26-ii-pq-open`; iOS apps built with Xcode 16.4
- **Profile:** `post-quantum`, open mesh, 60 s per phone

Launch arguments:

- `ip15`: `scenario=direct-message role=any peer=ip12mini mesh=lab-t26-ii-pq-open profile=post-quantum run=t26-ii-pq-open duration=60`
- `ip12mini`: `scenario=direct-message role=any peer=ip15 mesh=lab-t26-ii-pq-open profile=post-quantum run=t26-ii-pq-open duration=60`

```text
  ip12mini   pass       role=central
  ip15       pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t26-ii-pq-open/ip12mini.jsonl`](raw/t26-ii-pq-open/ip12mini.jsonl)
- [`raw/t26-ii-pq-open/ip15.jsonl`](raw/t26-ii-pq-open/ip15.jsonl)
- [`raw/t26-ii-pq-open/run.json`](raw/t26-ii-pq-open/run.json)

### `t26-ii-u-open`

- **Date:** 2026-12-06T20:55:02+01:00
- **Commit:** `5dc2659160972e367ebda83c7b9b2a5ff0f67619`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices ip15,ip12mini --profile unsecured --run-id t26-ii-u-open`; iOS apps built with Xcode 16.4
- **Profile:** `unsecured`, open mesh, 60 s per phone

Launch arguments:

- `ip15`: `scenario=direct-message role=any peer=ip12mini mesh=lab-t26-ii-u-open profile=unsecured run=t26-ii-u-open duration=60`
- `ip12mini`: `scenario=direct-message role=any peer=ip15 mesh=lab-t26-ii-u-open profile=unsecured run=t26-ii-u-open duration=60`

```text
  ip12mini   pass       role=central
  ip15       pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t26-ii-u-open/ip12mini.jsonl`](raw/t26-ii-u-open/ip12mini.jsonl)
- [`raw/t26-ii-u-open/ip15.jsonl`](raw/t26-ii-u-open/ip15.jsonl)
- [`raw/t26-ii-u-open/run.json`](raw/t26-ii-u-open/run.json)

### `t26-pi-c-gated`

- **Date:** 2026-12-06T20:43:53+01:00
- **Commit:** `5dc2659160972e367ebda83c7b9b2a5ff0f67619`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices pixel6,ip15 --profile classical --gated --hci-snoop --run-id t26-pi-c-gated`; iOS apps built with Xcode 16.4
- **Profile:** `classical`, gated mesh, 60 s per phone

Launch arguments:

- `pixel6`: `scenario=direct-message role=any peer=ip15 mesh=lab-t26-pi-c-gated profile=classical meshkey=<hidden> run=t26-pi-c-gated duration=60`
- `ip15`: `scenario=direct-message role=any peer=pixel6 mesh=lab-t26-pi-c-gated profile=classical meshkey=<hidden> run=t26-pi-c-gated duration=60`

```text
  ip15       pass       role=central
  pixel6     pass       role=peripheral
result: pass
  pixel6     hci trace: as expected (1 logs, 2045851 B)
```

Raw results:

- [`raw/t26-pi-c-gated/ip15.jsonl`](raw/t26-pi-c-gated/ip15.jsonl)
- [`raw/t26-pi-c-gated/pixel6.jsonl`](raw/t26-pi-c-gated/pixel6.jsonl)
- [`raw/t26-pi-c-gated/run.json`](raw/t26-pi-c-gated/run.json)

### `t26-pi-c-mismatched`

- **Date:** 2026-12-06T20:56:49+01:00
- **Commit:** `5dc2659160972e367ebda83c7b9b2a5ff0f67619`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices pixel6,ip15 --profile classical --mismatched-keys --run-id t26-pi-c-mismatched`; iOS apps built with Xcode 16.4
- **Profile:** `classical`, mismatched mesh, 60 s per phone

Launch arguments:

- `pixel6`: `scenario=direct-message role=any peer=ip15 mesh=lab-t26-pi-c-mismatched profile=classical meshkey=<hidden> run=t26-pi-c-mismatched duration=60`
- `ip15`: `scenario=direct-message role=any peer=pixel6 mesh=lab-t26-pi-c-mismatched profile=classical meshkey=<hidden> run=t26-pi-c-mismatched duration=60`

```text
  ip15       no link
  pixel6     no link
result: pass
```

Raw results:

- [`raw/t26-pi-c-mismatched/ip15.jsonl`](raw/t26-pi-c-mismatched/ip15.jsonl)
- [`raw/t26-pi-c-mismatched/pixel6.jsonl`](raw/t26-pi-c-mismatched/pixel6.jsonl)
- [`raw/t26-pi-c-mismatched/run.json`](raw/t26-pi-c-mismatched/run.json)

### `t26-pi-c-open`

- **Date:** 2026-12-06T20:40:04+01:00
- **Commit:** `5dc2659160972e367ebda83c7b9b2a5ff0f67619`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices pixel6,ip15 --profile classical --hci-snoop --run-id t26-pi-c-open`; iOS apps built with Xcode 16.4
- **Profile:** `classical`, open mesh, 60 s per phone

Launch arguments:

- `pixel6`: `scenario=direct-message role=any peer=ip15 mesh=lab-t26-pi-c-open profile=classical run=t26-pi-c-open duration=60`
- `ip15`: `scenario=direct-message role=any peer=pixel6 mesh=lab-t26-pi-c-open profile=classical run=t26-pi-c-open duration=60`

```text
  ip15       pass       role=central
  pixel6     pass       role=peripheral
result: pass
  pixel6     hci trace: as expected (1 logs, 1956899 B)
```

Raw results:

- [`raw/t26-pi-c-open/ip15.jsonl`](raw/t26-pi-c-open/ip15.jsonl)
- [`raw/t26-pi-c-open/pixel6.jsonl`](raw/t26-pi-c-open/pixel6.jsonl)
- [`raw/t26-pi-c-open/run.json`](raw/t26-pi-c-open/run.json)

### `t26-pi-pq-gated`

- **Date:** 2026-12-06T20:51:17+01:00
- **Commit:** `5dc2659160972e367ebda83c7b9b2a5ff0f67619`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices pixel6,ip15 --profile post-quantum --gated --hci-snoop --run-id t26-pi-pq-gated`; iOS apps built with Xcode 16.4
- **Profile:** `post-quantum`, gated mesh, 60 s per phone

Launch arguments:

- `pixel6`: `scenario=direct-message role=any peer=ip15 mesh=lab-t26-pi-pq-gated profile=post-quantum meshkey=<hidden> run=t26-pi-pq-gated duration=60`
- `ip15`: `scenario=direct-message role=any peer=pixel6 mesh=lab-t26-pi-pq-gated profile=post-quantum meshkey=<hidden> run=t26-pi-pq-gated duration=60`

```text
  ip15       pass       role=central
  pixel6     pass       role=peripheral
result: pass
  pixel6     hci trace: as expected (1 logs, 2306468 B)
```

Raw results:

- [`raw/t26-pi-pq-gated/ip15.jsonl`](raw/t26-pi-pq-gated/ip15.jsonl)
- [`raw/t26-pi-pq-gated/pixel6.jsonl`](raw/t26-pi-pq-gated/pixel6.jsonl)
- [`raw/t26-pi-pq-gated/run.json`](raw/t26-pi-pq-gated/run.json)

### `t26-pi-pq-open`

- **Date:** 2026-12-06T20:47:37+01:00
- **Commit:** `5dc2659160972e367ebda83c7b9b2a5ff0f67619`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices pixel6,ip15 --profile post-quantum --hci-snoop --run-id t26-pi-pq-open`; iOS apps built with Xcode 16.4
- **Profile:** `post-quantum`, open mesh, 60 s per phone

Launch arguments:

- `pixel6`: `scenario=direct-message role=any peer=ip15 mesh=lab-t26-pi-pq-open profile=post-quantum run=t26-pi-pq-open duration=60`
- `ip15`: `scenario=direct-message role=any peer=pixel6 mesh=lab-t26-pi-pq-open profile=post-quantum run=t26-pi-pq-open duration=60`

```text
  ip15       pass       role=central
  pixel6     pass       role=peripheral
result: pass
  pixel6     hci trace: as expected (1 logs, 2171395 B)
```

Raw results:

- [`raw/t26-pi-pq-open/ip15.jsonl`](raw/t26-pi-pq-open/ip15.jsonl)
- [`raw/t26-pi-pq-open/pixel6.jsonl`](raw/t26-pi-pq-open/pixel6.jsonl)
- [`raw/t26-pi-pq-open/run.json`](raw/t26-pi-pq-open/run.json)

### `t26-pi-u-open`

- **Date:** 2026-12-06T20:25:47+01:00
- **Commit:** `5dc2659160972e367ebda83c7b9b2a5ff0f67619`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices pixel6,ip15 --profile unsecured --hci-snoop --run-id t26-pi-u-open`; iOS apps built with Xcode 16.4
- **Profile:** `unsecured`, open mesh, 60 s per phone

Launch arguments:

- `pixel6`: `scenario=direct-message role=any peer=ip15 mesh=lab-t26-pi-u-open profile=unsecured run=t26-pi-u-open duration=60`
- `ip15`: `scenario=direct-message role=any peer=pixel6 mesh=lab-t26-pi-u-open profile=unsecured run=t26-pi-u-open duration=60`

```text
  ip15       pass       role=peripheral
  pixel6     pass       role=central
result: pass
  pixel6     hci trace: as expected (1 logs, 1764428 B)
```

Raw results:

- [`raw/t26-pi-u-open/ip15.jsonl`](raw/t26-pi-u-open/ip15.jsonl)
- [`raw/t26-pi-u-open/pixel6.jsonl`](raw/t26-pi-u-open/pixel6.jsonl)
- [`raw/t26-pi-u-open/run.json`](raw/t26-pi-u-open/run.json)

### `t26-pn-c-gated`

- **Date:** 2026-12-06T01:22:04+01:00
- **Commit:** `4ca172a01c774d78f749e10d7d5b2558d3198840`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices pixel6,nothing2 --profile classical --gated --hci-snoop --run-id t26-pn-c-gated`
- **Profile:** `classical`, gated mesh, 60 s per phone

Launch arguments:

- `pixel6`: `scenario=direct-message role=any peer=nothing2 mesh=lab-t26-pn-c-gated profile=classical meshkey=<hidden> run=t26-pn-c-gated duration=60`
- `nothing2`: `scenario=direct-message role=any peer=pixel6 mesh=lab-t26-pn-c-gated profile=classical meshkey=<hidden> run=t26-pn-c-gated duration=60`

```text
  nothing2   pass       role=peripheral
  pixel6     pass       role=central
result: pass
  pixel6     hci trace: as expected (1 logs, 339914 B)
  nothing2   hci trace: as expected (2 logs, 6389252 B)
```

Raw results:

- [`raw/t26-pn-c-gated/nothing2.jsonl`](raw/t26-pn-c-gated/nothing2.jsonl)
- [`raw/t26-pn-c-gated/pixel6.jsonl`](raw/t26-pn-c-gated/pixel6.jsonl)
- [`raw/t26-pn-c-gated/run.json`](raw/t26-pn-c-gated/run.json)

### `t26-pn-c-open`

- **Date:** 2026-12-06T01:17:23+01:00
- **Commit:** `4ca172a01c774d78f749e10d7d5b2558d3198840`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices pixel6,nothing2 --profile classical --hci-snoop --run-id t26-pn-c-open`
- **Profile:** `classical`, open mesh, 60 s per phone

Launch arguments:

- `pixel6`: `scenario=direct-message role=any peer=nothing2 mesh=lab-t26-pn-c-open profile=classical run=t26-pn-c-open duration=60`
- `nothing2`: `scenario=direct-message role=any peer=pixel6 mesh=lab-t26-pn-c-open profile=classical run=t26-pn-c-open duration=60`

```text
  nothing2   pass       role=central
  pixel6     pass       role=peripheral
result: pass
  pixel6     hci trace: as expected (1 logs, 271400 B)
  nothing2   hci trace: as expected (2 logs, 5801766 B)
```

Raw results:

- [`raw/t26-pn-c-open/nothing2.jsonl`](raw/t26-pn-c-open/nothing2.jsonl)
- [`raw/t26-pn-c-open/pixel6.jsonl`](raw/t26-pn-c-open/pixel6.jsonl)
- [`raw/t26-pn-c-open/run.json`](raw/t26-pn-c-open/run.json)

### `t26-pn-pq-gated`

- **Date:** 2026-12-06T18:53:57+01:00
- **Commit:** `de9f0e5ad7579d6b01f1cded5ec3eebdf22a1076`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices pixel6,nothing2 --profile post-quantum --gated --hci-snoop --run-id t26-pn-pq-gated`
- **Profile:** `post-quantum`, gated mesh, 60 s per phone

Launch arguments:

- `pixel6`: `scenario=direct-message role=any peer=nothing2 mesh=lab-t26-pn-pq-gated profile=post-quantum meshkey=<hidden> run=t26-pn-pq-gated duration=60`
- `nothing2`: `scenario=direct-message role=any peer=pixel6 mesh=lab-t26-pn-pq-gated profile=post-quantum meshkey=<hidden> run=t26-pn-pq-gated duration=60`

```text
  nothing2   pass       role=peripheral
  pixel6     pass       role=central
result: pass
  pixel6     hci trace: as expected (1 logs, 1522488 B)
  nothing2   hci trace: as expected (2 logs, 5812417 B)
```

Raw results:

- [`raw/t26-pn-pq-gated/nothing2.jsonl`](raw/t26-pn-pq-gated/nothing2.jsonl)
- [`raw/t26-pn-pq-gated/pixel6.jsonl`](raw/t26-pn-pq-gated/pixel6.jsonl)
- [`raw/t26-pn-pq-gated/run.json`](raw/t26-pn-pq-gated/run.json)

### `t26-pn-pq-open`

- **Date:** 2026-12-06T19:38:26+01:00
- **Commit:** `5dc2659160972e367ebda83c7b9b2a5ff0f67619`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices pixel6,nothing2 --profile post-quantum --hci-snoop --run-id t26-pn-pq-open`
- **Profile:** `post-quantum`, open mesh, 60 s per phone

Launch arguments:

- `pixel6`: `scenario=direct-message role=any peer=nothing2 mesh=lab-t26-pn-pq-open profile=post-quantum run=t26-pn-pq-open duration=60`
- `nothing2`: `scenario=direct-message role=any peer=pixel6 mesh=lab-t26-pn-pq-open profile=post-quantum run=t26-pn-pq-open duration=60`

```text
  nothing2   pass       role=peripheral
  pixel6     pass       role=central
result: pass
  pixel6     hci trace: as expected (1 logs, 1639715 B)
  nothing2   hci trace: as expected (2 logs, 9607142 B)
```

Raw results:

- [`raw/t26-pn-pq-open/nothing2.jsonl`](raw/t26-pn-pq-open/nothing2.jsonl)
- [`raw/t26-pn-pq-open/pixel6.jsonl`](raw/t26-pn-pq-open/pixel6.jsonl)
- [`raw/t26-pn-pq-open/run.json`](raw/t26-pn-pq-open/run.json)

### `t26-pn-unsecured-open`

- **Date:** 2026-12-06T01:12:04+01:00
- **Commit:** `4ca172a01c774d78f749e10d7d5b2558d3198840`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices pixel6,nothing2 --profile unsecured --hci-snoop --run-id t26-pn-unsecured-open`
- **Profile:** `unsecured`, open mesh, 60 s per phone

Launch arguments:

- `pixel6`: `scenario=direct-message role=any peer=nothing2 mesh=lab-t26-pn-unsecured-open profile=unsecured run=t26-pn-unsecured-open duration=60`
- `nothing2`: `scenario=direct-message role=any peer=pixel6 mesh=lab-t26-pn-unsecured-open profile=unsecured run=t26-pn-unsecured-open duration=60`

```text
  nothing2   pass       role=peripheral
  pixel6     pass       role=central
result: pass
  pixel6     hci trace: as expected (1 logs, 200756 B)
  nothing2   hci trace: as expected (2 logs, 5173398 B)
```

Raw results:

- [`raw/t26-pn-unsecured-open/nothing2.jsonl`](raw/t26-pn-unsecured-open/nothing2.jsonl)
- [`raw/t26-pn-unsecured-open/pixel6.jsonl`](raw/t26-pn-unsecured-open/pixel6.jsonl)
- [`raw/t26-pn-unsecured-open/run.json`](raw/t26-pn-unsecured-open/run.json)

### `t26-xs-c-gated`

- **Date:** 2026-12-06T21:54:16+01:00
- **Commit:** `5dc2659160972e367ebda83c7b9b2a5ff0f67619`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices se2020,ipx --profile classical --gated --run-id t26-xs-c-gated`; iOS apps built with Xcode 16.4
- **Profile:** `classical`, gated mesh, 60 s per phone

Launch arguments:

- `se2020`: `scenario=direct-message role=any peer=ipx mesh=lab-t26-xs-c-gated profile=classical meshkey=<hidden> run=t26-xs-c-gated duration=60`
- `ipx`: `scenario=direct-message role=any peer=se2020 mesh=lab-t26-xs-c-gated profile=classical meshkey=<hidden> run=t26-xs-c-gated duration=60`

```text
  ipx        pass       role=central
  se2020     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t26-xs-c-gated/ipx.jsonl`](raw/t26-xs-c-gated/ipx.jsonl)
- [`raw/t26-xs-c-gated/run.json`](raw/t26-xs-c-gated/run.json)
- [`raw/t26-xs-c-gated/se2020.jsonl`](raw/t26-xs-c-gated/se2020.jsonl)

### `t26-xs-c-open`

- **Date:** 2026-12-06T21:52:49+01:00
- **Commit:** `5dc2659160972e367ebda83c7b9b2a5ff0f67619`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices se2020,ipx --profile classical --run-id t26-xs-c-open`; iOS apps built with Xcode 16.4
- **Profile:** `classical`, open mesh, 60 s per phone

Launch arguments:

- `se2020`: `scenario=direct-message role=any peer=ipx mesh=lab-t26-xs-c-open profile=classical run=t26-xs-c-open duration=60`
- `ipx`: `scenario=direct-message role=any peer=se2020 mesh=lab-t26-xs-c-open profile=classical run=t26-xs-c-open duration=60`

```text
  ipx        pass       role=central
  se2020     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t26-xs-c-open/ipx.jsonl`](raw/t26-xs-c-open/ipx.jsonl)
- [`raw/t26-xs-c-open/run.json`](raw/t26-xs-c-open/run.json)
- [`raw/t26-xs-c-open/se2020.jsonl`](raw/t26-xs-c-open/se2020.jsonl)

### `t26-xs-pq-gated`

- **Date:** 2026-12-06T21:57:12+01:00
- **Commit:** `5dc2659160972e367ebda83c7b9b2a5ff0f67619`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices se2020,ipx --profile post-quantum --gated --run-id t26-xs-pq-gated`; iOS apps built with Xcode 16.4
- **Profile:** `post-quantum`, gated mesh, 60 s per phone

Launch arguments:

- `se2020`: `scenario=direct-message role=any peer=ipx mesh=lab-t26-xs-pq-gated profile=post-quantum meshkey=<hidden> run=t26-xs-pq-gated duration=60`
- `ipx`: `scenario=direct-message role=any peer=se2020 mesh=lab-t26-xs-pq-gated profile=post-quantum meshkey=<hidden> run=t26-xs-pq-gated duration=60`

```text
  ipx        pass       role=peripheral
  se2020     pass       role=central
result: pass
```

Raw results:

- [`raw/t26-xs-pq-gated/ipx.jsonl`](raw/t26-xs-pq-gated/ipx.jsonl)
- [`raw/t26-xs-pq-gated/run.json`](raw/t26-xs-pq-gated/run.json)
- [`raw/t26-xs-pq-gated/se2020.jsonl`](raw/t26-xs-pq-gated/se2020.jsonl)

### `t26-xs-pq-open`

- **Date:** 2026-12-06T21:55:45+01:00
- **Commit:** `5dc2659160972e367ebda83c7b9b2a5ff0f67619`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices se2020,ipx --profile post-quantum --run-id t26-xs-pq-open`; iOS apps built with Xcode 16.4
- **Profile:** `post-quantum`, open mesh, 60 s per phone

Launch arguments:

- `se2020`: `scenario=direct-message role=any peer=ipx mesh=lab-t26-xs-pq-open profile=post-quantum run=t26-xs-pq-open duration=60`
- `ipx`: `scenario=direct-message role=any peer=se2020 mesh=lab-t26-xs-pq-open profile=post-quantum run=t26-xs-pq-open duration=60`

```text
  ipx        pass       role=central
  se2020     pass       role=central
result: pass
```

Raw results:

- [`raw/t26-xs-pq-open/ipx.jsonl`](raw/t26-xs-pq-open/ipx.jsonl)
- [`raw/t26-xs-pq-open/run.json`](raw/t26-xs-pq-open/run.json)
- [`raw/t26-xs-pq-open/se2020.jsonl`](raw/t26-xs-pq-open/se2020.jsonl)

### `t26-xs-u-open`

- **Date:** 2026-12-06T21:51:19+01:00
- **Commit:** `5dc2659160972e367ebda83c7b9b2a5ff0f67619`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices se2020,ipx --profile unsecured --run-id t26-xs-u-open`; iOS apps built with Xcode 16.4
- **Profile:** `unsecured`, open mesh, 60 s per phone

Launch arguments:

- `se2020`: `scenario=direct-message role=any peer=ipx mesh=lab-t26-xs-u-open profile=unsecured run=t26-xs-u-open duration=60`
- `ipx`: `scenario=direct-message role=any peer=se2020 mesh=lab-t26-xs-u-open profile=unsecured run=t26-xs-u-open duration=60`

```text
  ipx        pass       role=central
  se2020     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t26-xs-u-open/ipx.jsonl`](raw/t26-xs-u-open/ipx.jsonl)
- [`raw/t26-xs-u-open/run.json`](raw/t26-xs-u-open/run.json)
- [`raw/t26-xs-u-open/se2020.jsonl`](raw/t26-xs-u-open/se2020.jsonl)
