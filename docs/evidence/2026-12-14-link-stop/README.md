# Lab record `link-stop`: `link-stop`

- **Date:** 2026-12-14T08:35:03+01:00
- **Commit:** `4fa96babce3293480c30964d95c538bcd5090df8`, `b2029a53fcbd935eb5a2a8734b4ebaff1be525a6`
- **Platform pairs:** android-ios and android-android
- **Runs:** 8
- **Result:** pass

Observed on real phones by the lab apps in `labapp/`. Bluetooth addresses are keyed pseudonyms that keep
the 2 address-type bits; the key stays on the lab Mac.

## Devices

| Alias | Model | OS |
|---|---|---|
| `pixel6` | Pixel 6 | Android 17 (API 37) |
| `ip15` | iPhone15,4 | iOS 17.6.1 |
| `nothing2` | A065 | Android 16 (API 36) |
| `p10lite` | WAS-LX1A | Android 8.0.0 (API 26) |

## Runs

Times are in ms, each on the phone's own monotonic clock: connect is app start to first link, send to
`Sent` and send to `Read` are on the sender (send to `Read` is the round trip to the peer's read receipt),
link to received is on the receiver and includes the peer's own link and send. The phones' clocks are not
synchronized, so one-way latency is not measured.

| Run | Phone | Role | Result | Connect | Send to `Sent` | Send to `Read` | Link to received |
|---|---|---|---|---|---|---|---|
| `t136q-pi-cp-classical` | `ip15` | peripheral | pass | 6103 | – | – | 475525 |
| `t136q-pi-cp-classical` | `pixel6` | central | pass | 6099 | – | – | 761 |
| `t136q-pn-cp-classical-gatt` | `nothing2` | peripheral | pass | 8406 | – | – | 489 |
| `t136q-pn-cp-classical-gatt` | `pixel6` | central | pass | 9048 | – | – | 548 |
| `t136q-pi-pc-pq` | `ip15` | central | pass | 5877 | – | – | 135729 |
| `t136q-pi-pc-pq` | `pixel6` | peripheral | pass | 5779 | – | – | 7953 |
| `t136q-ip-cp-pq-gatt` | `ip15` | central | pass | 3604 | – | – | 10656 |
| `t136q-ip-cp-pq-gatt` | `pixel6` | peripheral | pass | 2806 | – | – | 130343 |
| `t136q-ip-pc-classical-gatt` | `ip15` | peripheral | pass | 45464 | – | – | 674 |
| `t136q-ip-pc-classical-gatt` | `pixel6` | central | pass | 44697 | – | – | 160320 |
| `t136q-np-pc-pq` | `nothing2` | peripheral | pass | 1876 | – | – | 355 |
| `t136q-np-pc-pq` | `pixel6` | central | pass | 1441 | – | – | 327 |
| `t136q-p10i-classical-r3` | `ip15` | peripheral | pass | 30170 | – | – | 468867 |
| `t136q-p10i-classical-r3` | `p10lite` | central | pass | 30207 | – | – | 1632 |
| `t136q-ip10-pq-r3` | `ip15` | peripheral | pass | 13039 | – | – | 285673 |
| `t136q-ip10-pq-r3` | `p10lite` | central | pass | 12354 | – | – | 286838 |

## Identity across relaunches

Each run relaunches the apps. A phone's NodeId is the one its partner recorded on linking, or in a mesh line
the one it recorded for itself.

| Phone | NodeIds seen | Across runs |
|---|---|---|
| `ip15` | `58e7d1351c54870d` | same |
| `pixel6` | `4568b8b286e5f544` | same |
| `nothing2` | `b1114649dab98256` | same |
| `p10lite` | `cc1195b2ac49c1b5` | same |

## Run details

### `t136q-pi-cp-classical`

- **Date:** 2026-12-14T08:35:03+01:00
- **Commit:** `b2029a53fcbd935eb5a2a8734b4ebaff1be525a6`
- **Method:** `python3 tools/lab/lab.py run --scenario link-stop --devices pixel6,ip15 --profile classical --roles central,peripheral --run-id t136q-pi-cp-classical`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 1200 s per phone

Link details:

- `ip15`: cycles=20 cancelled=5 slowest_stop_ms=55 slowest_relink_ms=41146 never_stopped=0
- `pixel6`: none

Launch arguments:

- `pixel6`: `scenario=link-stop role=central peer=ip15 mesh=lab-t136q-pi-cp-classical profile=classical run=t136q-pi-cp-classical duration=1200`
- `ip15`: `scenario=link-stop role=peripheral peer=pixel6 mesh=lab-t136q-pi-cp-classical profile=classical run=t136q-pi-cp-classical duration=1200 leaves=1`

```text
  ip15       pass       role=peripheral
  pixel6     pass       role=central
result: pass
```

Raw results:

- [`raw/t136q-pi-cp-classical/ip15.jsonl.gz`](raw/t136q-pi-cp-classical/ip15.jsonl.gz)
- [`raw/t136q-pi-cp-classical/pixel6.jsonl.gz`](raw/t136q-pi-cp-classical/pixel6.jsonl.gz)
- [`raw/t136q-pi-cp-classical/run.json`](raw/t136q-pi-cp-classical/run.json)

### `t136q-pn-cp-classical-gatt`

- **Date:** 2026-12-14T08:55:22+01:00
- **Commit:** `b2029a53fcbd935eb5a2a8734b4ebaff1be525a6`
- **Method:** `python3 tools/lab/lab.py run --scenario link-stop --devices pixel6,nothing2 --profile classical --roles central,peripheral --bearer gatt --run-id t136q-pn-cp-classical-gatt --no-build`
- **Profile:** `classical`, open mesh, 1200 s per phone

Link details:

- `nothing2`: cycles=20 cancelled=5 slowest_stop_ms=55 slowest_relink_ms=23822 never_stopped=0
- `pixel6`: none

Launch arguments:

- `pixel6`: `scenario=link-stop role=central peer=nothing2 mesh=lab-t136q-pn-cp-classical-gatt profile=classical run=t136q-pn-cp-classical-gatt duration=1200 bearer=gatt`
- `nothing2`: `scenario=link-stop role=peripheral peer=pixel6 mesh=lab-t136q-pn-cp-classical-gatt profile=classical run=t136q-pn-cp-classical-gatt duration=1200 bearer=gatt leaves=1`

```text
  nothing2   pass       role=peripheral
  pixel6     pass       role=central
result: pass
```

Raw results:

- [`raw/t136q-pn-cp-classical-gatt/nothing2.jsonl.gz`](raw/t136q-pn-cp-classical-gatt/nothing2.jsonl.gz)
- [`raw/t136q-pn-cp-classical-gatt/pixel6.jsonl.gz`](raw/t136q-pn-cp-classical-gatt/pixel6.jsonl.gz)
- [`raw/t136q-pn-cp-classical-gatt/run.json`](raw/t136q-pn-cp-classical-gatt/run.json)

### `t136q-pi-pc-pq`

- **Date:** 2026-12-14T09:15:37+01:00
- **Commit:** `b2029a53fcbd935eb5a2a8734b4ebaff1be525a6`
- **Method:** `python3 tools/lab/lab.py run --scenario link-stop --devices pixel6,ip15 --profile post-quantum --roles peripheral,central --run-id t136q-pi-pc-pq --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `post-quantum`, open mesh, 1200 s per phone

Link details:

- `ip15`: cycles=20 cancelled=5 slowest_stop_ms=55 slowest_relink_ms=31987 never_stopped=0
- `pixel6`: none

Launch arguments:

- `pixel6`: `scenario=link-stop role=peripheral peer=ip15 mesh=lab-t136q-pi-pc-pq profile=post-quantum run=t136q-pi-pc-pq duration=1200`
- `ip15`: `scenario=link-stop role=central peer=pixel6 mesh=lab-t136q-pi-pc-pq profile=post-quantum run=t136q-pi-pc-pq duration=1200 leaves=1`

```text
  ip15       pass       role=central
  pixel6     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t136q-pi-pc-pq/ip15.jsonl.gz`](raw/t136q-pi-pc-pq/ip15.jsonl.gz)
- [`raw/t136q-pi-pc-pq/pixel6.jsonl.gz`](raw/t136q-pi-pc-pq/pixel6.jsonl.gz)
- [`raw/t136q-pi-pc-pq/run.json`](raw/t136q-pi-pc-pq/run.json)

### `t136q-ip-cp-pq-gatt`

- **Date:** 2026-12-14T09:35:56+01:00
- **Commit:** `b2029a53fcbd935eb5a2a8734b4ebaff1be525a6`
- **Method:** `python3 tools/lab/lab.py run --scenario link-stop --devices ip15,pixel6 --profile post-quantum --roles central,peripheral --bearer gatt --run-id t136q-ip-cp-pq-gatt --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `post-quantum`, open mesh, 1200 s per phone

Link details:

- `ip15`: none
- `pixel6`: cycles=20 cancelled=5 slowest_stop_ms=82 slowest_relink_ms=21538 never_stopped=0

Launch arguments:

- `ip15`: `scenario=link-stop role=central peer=pixel6 mesh=lab-t136q-ip-cp-pq-gatt profile=post-quantum run=t136q-ip-cp-pq-gatt duration=1200 bearer=gatt`
- `pixel6`: `scenario=link-stop role=peripheral peer=ip15 mesh=lab-t136q-ip-cp-pq-gatt profile=post-quantum run=t136q-ip-cp-pq-gatt duration=1200 bearer=gatt leaves=1`

```text
  ip15       pass       role=central
  pixel6     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t136q-ip-cp-pq-gatt/ip15.jsonl.gz`](raw/t136q-ip-cp-pq-gatt/ip15.jsonl.gz)
- [`raw/t136q-ip-cp-pq-gatt/pixel6.jsonl.gz`](raw/t136q-ip-cp-pq-gatt/pixel6.jsonl.gz)
- [`raw/t136q-ip-cp-pq-gatt/run.json`](raw/t136q-ip-cp-pq-gatt/run.json)

### `t136q-ip-pc-classical-gatt`

- **Date:** 2026-12-14T09:56:12+01:00
- **Commit:** `b2029a53fcbd935eb5a2a8734b4ebaff1be525a6`
- **Method:** `python3 tools/lab/lab.py run --scenario link-stop --devices ip15,pixel6 --profile classical --roles peripheral,central --bearer gatt --run-id t136q-ip-pc-classical-gatt --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 1200 s per phone

Link details:

- `ip15`: none
- `pixel6`: cycles=20 cancelled=5 slowest_stop_ms=79 slowest_relink_ms=44381 never_stopped=0

Launch arguments:

- `ip15`: `scenario=link-stop role=peripheral peer=pixel6 mesh=lab-t136q-ip-pc-classical-gatt profile=classical run=t136q-ip-pc-classical-gatt duration=1200 bearer=gatt`
- `pixel6`: `scenario=link-stop role=central peer=ip15 mesh=lab-t136q-ip-pc-classical-gatt profile=classical run=t136q-ip-pc-classical-gatt duration=1200 bearer=gatt leaves=1`

```text
  ip15       pass       role=peripheral
  pixel6     pass       role=central
result: pass
```

Raw results:

- [`raw/t136q-ip-pc-classical-gatt/ip15.jsonl.gz`](raw/t136q-ip-pc-classical-gatt/ip15.jsonl.gz)
- [`raw/t136q-ip-pc-classical-gatt/pixel6.jsonl.gz`](raw/t136q-ip-pc-classical-gatt/pixel6.jsonl.gz)
- [`raw/t136q-ip-pc-classical-gatt/run.json`](raw/t136q-ip-pc-classical-gatt/run.json)

### `t136q-np-pc-pq`

- **Date:** 2026-12-14T10:16:32+01:00
- **Commit:** `b2029a53fcbd935eb5a2a8734b4ebaff1be525a6`
- **Method:** `python3 tools/lab/lab.py run --scenario link-stop --devices nothing2,pixel6 --profile post-quantum --roles peripheral,central --run-id t136q-np-pc-pq --no-build`
- **Profile:** `post-quantum`, open mesh, 1200 s per phone

Link details:

- `nothing2`: none
- `pixel6`: cycles=20 cancelled=5 slowest_stop_ms=76 slowest_relink_ms=44860 never_stopped=0

Launch arguments:

- `nothing2`: `scenario=link-stop role=peripheral peer=pixel6 mesh=lab-t136q-np-pc-pq profile=post-quantum run=t136q-np-pc-pq duration=1200`
- `pixel6`: `scenario=link-stop role=central peer=nothing2 mesh=lab-t136q-np-pc-pq profile=post-quantum run=t136q-np-pc-pq duration=1200 leaves=1`

```text
  nothing2   pass       role=peripheral
  pixel6     pass       role=central
result: pass
```

Raw results:

- [`raw/t136q-np-pc-pq/nothing2.jsonl.gz`](raw/t136q-np-pc-pq/nothing2.jsonl.gz)
- [`raw/t136q-np-pc-pq/pixel6.jsonl.gz`](raw/t136q-np-pc-pq/pixel6.jsonl.gz)
- [`raw/t136q-np-pc-pq/run.json`](raw/t136q-np-pc-pq/run.json)

### `t136q-p10i-classical-r3`

- **Date:** 2026-12-14T11:36:40+01:00
- **Commit:** `4fa96babce3293480c30964d95c538bcd5090df8`
- **Method:** `python3 tools/lab/lab.py run --scenario link-stop --devices p10lite,ip15 --profile classical --roles central,peripheral --run-id t136q-p10i-classical-r3 --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 1200 s per phone

Link details:

- `ip15`: cycles=20 cancelled=5 slowest_stop_ms=55 slowest_relink_ms=41764 never_stopped=0
- `p10lite`: none

Launch arguments:

- `p10lite`: `scenario=link-stop role=central peer=ip15 mesh=lab-t136q-p10i-classical-r3 profile=classical run=t136q-p10i-classical-r3 duration=1200`
- `ip15`: `scenario=link-stop role=peripheral peer=p10lite mesh=lab-t136q-p10i-classical-r3 profile=classical run=t136q-p10i-classical-r3 duration=1200 leaves=1`

```text
  ip15       pass       role=peripheral
  p10lite    pass       role=central
result: pass
```

Raw results:

- [`raw/t136q-p10i-classical-r3/ip15.jsonl.gz`](raw/t136q-p10i-classical-r3/ip15.jsonl.gz)
- [`raw/t136q-p10i-classical-r3/p10lite.jsonl.gz`](raw/t136q-p10i-classical-r3/p10lite.jsonl.gz)
- [`raw/t136q-p10i-classical-r3/run.json`](raw/t136q-p10i-classical-r3/run.json)

### `t136q-ip10-pq-r3`

- **Date:** 2026-12-14T11:56:57+01:00
- **Commit:** `4fa96babce3293480c30964d95c538bcd5090df8`
- **Method:** `python3 tools/lab/lab.py run --scenario link-stop --devices ip15,p10lite --profile post-quantum --roles peripheral,central --run-id t136q-ip10-pq-r3 --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `post-quantum`, open mesh, 1200 s per phone

Link details:

- `ip15`: none
- `p10lite`: cycles=20 cancelled=5 slowest_stop_ms=113 slowest_relink_ms=28042 never_stopped=0

Launch arguments:

- `ip15`: `scenario=link-stop role=peripheral peer=p10lite mesh=lab-t136q-ip10-pq-r3 profile=post-quantum run=t136q-ip10-pq-r3 duration=1200`
- `p10lite`: `scenario=link-stop role=central peer=ip15 mesh=lab-t136q-ip10-pq-r3 profile=post-quantum run=t136q-ip10-pq-r3 duration=1200 leaves=1`

```text
  ip15       pass       role=peripheral
  p10lite    pass       role=central
result: pass
```

Raw results:

- [`raw/t136q-ip10-pq-r3/ip15.jsonl.gz`](raw/t136q-ip10-pq-r3/ip15.jsonl.gz)
- [`raw/t136q-ip10-pq-r3/p10lite.jsonl.gz`](raw/t136q-ip10-pq-r3/p10lite.jsonl.gz)
- [`raw/t136q-ip10-pq-r3/run.json`](raw/t136q-ip10-pq-r3/run.json)
