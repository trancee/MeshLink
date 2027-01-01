# Lab record `android-advertising-power`: `link-coc`, `link-stop`

- **Date:** 2026-12-31T18:07:15+01:00
- **Commit:** `504c7622d6112009b805e69a3bf3bced17a52121`
- **Platform pairs:** android-ios
- **Runs:** 4
- **Result:** fail

Observed on real phones by the lab apps in `labapp/`. Bluetooth addresses are keyed pseudonyms that keep
the 2 address-type bits; the key stays on the lab Mac.

## Devices

| Alias | Model | OS |
|---|---|---|
| `pixel6` | Pixel 6 | Android 17 (API 37) |
| `ip12mini` | iPhone13,1 | iOS 27.2.1 |

## Runs

Times are in ms, each on the phone's own monotonic clock: connect is app start to first link, send to
`Sent` and send to `Read` are on the sender (send to `Read` is the round trip to the peer's read receipt),
link to received is on the receiver and includes the peer's own link and send. The phones' clocks are not
synchronized, so one-way latency is not measured.

| Run | Phone | Role | Result | Connect | Send to `Sent` | Send to `Read` | Link to received |
|---|---|---|---|---|---|---|---|
| `t142-fix-coc-1` | `ip12mini` | central | pass | 41869 | – | – | – |
| `t142-fix-coc-1` | `pixel6` | peripheral | pass | 41870 | – | – | – |
| `t142-fix-coc-2` | `ip12mini` | central | pass | 12365 | – | – | – |
| `t142-fix-coc-2` | `pixel6` | peripheral | pass | 12457 | – | – | – |
| `t142-fix-stop-1` | `ip12mini` | central | pass | 6495 | – | – | 418 |
| `t142-fix-stop-1` | `pixel6` | peripheral | pass | 6601 | – | – | 414 |
| `t142-fix-stop-2` | `ip12mini` | central | fail | 4337 | – | – | 333 |
| `t142-fix-stop-2` | `pixel6` | peripheral | pass | 4336 | – | – | 313 |

## Identity across relaunches

Each run relaunches the apps. A phone's NodeId is the one its partner recorded on linking, or in a mesh line
the one it recorded for itself.

| Phone | NodeIds seen | Across runs |
|---|---|---|
| `ip12mini` | `dd64e167f1f78232` | same |
| `pixel6` | `4568b8b286e5f544` | same |

## Run details

### `t142-fix-coc-1`

- **Date:** 2026-12-31T18:07:15+01:00
- **Commit:** `504c7622d6112009b805e69a3bf3bced17a52121`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel6,ip12mini --profile classical --roles peripheral,central --run-id t142-fix-coc-1`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: bearer=L2capCoc opened=2 switched=2
- `pixel6`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel6`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142-fix-coc-1 profile=classical run=t142-fix-coc-1 duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=central peer=pixel6 mesh=lab-t142-fix-coc-1 profile=classical run=t142-fix-coc-1 duration=180 expect=coc`

```text
  ip12mini   pass       role=central
  pixel6     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142-fix-coc-1/ip12mini.jsonl`](raw/t142-fix-coc-1/ip12mini.jsonl)
- [`raw/t142-fix-coc-1/pixel6.jsonl`](raw/t142-fix-coc-1/pixel6.jsonl)
- [`raw/t142-fix-coc-1/run.json`](raw/t142-fix-coc-1/run.json)

### `t142-fix-coc-2`

- **Date:** 2026-12-31T18:10:27+01:00
- **Commit:** `504c7622d6112009b805e69a3bf3bced17a52121`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel6,ip12mini --profile classical --roles peripheral,central --run-id t142-fix-coc-2 --no-build`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: bearer=L2capCoc opened=2 switched=2
- `pixel6`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel6`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142-fix-coc-2 profile=classical run=t142-fix-coc-2 duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=central peer=pixel6 mesh=lab-t142-fix-coc-2 profile=classical run=t142-fix-coc-2 duration=180 expect=coc`

```text
  ip12mini   pass       role=central
  pixel6     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142-fix-coc-2/ip12mini.jsonl`](raw/t142-fix-coc-2/ip12mini.jsonl)
- [`raw/t142-fix-coc-2/pixel6.jsonl`](raw/t142-fix-coc-2/pixel6.jsonl)
- [`raw/t142-fix-coc-2/run.json`](raw/t142-fix-coc-2/run.json)

### `t142-fix-stop-1`

- **Date:** 2026-12-31T18:13:44+01:00
- **Commit:** `504c7622d6112009b805e69a3bf3bced17a52121`
- **Method:** `python3 tools/lab/lab.py run --scenario link-stop --devices pixel6,ip12mini --profile classical --roles peripheral,central --run-id t142-fix-stop-1 --no-build`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 1200 s per phone

Link details:

- `ip12mini`: cycles=20 cancelled=5 slowest_stop_ms=53 slowest_relink_ms=40764 never_stopped=0
- `pixel6`: none

Launch arguments:

- `pixel6`: `scenario=link-stop role=peripheral peer=ip12mini mesh=lab-t142-fix-stop-1 profile=classical run=t142-fix-stop-1 duration=1200`
- `ip12mini`: `scenario=link-stop role=central peer=pixel6 mesh=lab-t142-fix-stop-1 profile=classical run=t142-fix-stop-1 duration=1200 leaves=1`

```text
  ip12mini   pass       role=central
  pixel6     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142-fix-stop-1/ip12mini.jsonl.gz`](raw/t142-fix-stop-1/ip12mini.jsonl.gz)
- [`raw/t142-fix-stop-1/pixel6.jsonl.gz`](raw/t142-fix-stop-1/pixel6.jsonl.gz)
- [`raw/t142-fix-stop-1/run.json`](raw/t142-fix-stop-1/run.json)

### `t142-fix-stop-2`

- **Date:** 2026-12-31T18:33:55+01:00
- **Commit:** `504c7622d6112009b805e69a3bf3bced17a52121`
- **Method:** `python3 tools/lab/lab.py run --scenario link-stop --devices pixel6,ip12mini --profile classical --roles peripheral,central --run-id t142-fix-stop-2 --no-build`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 1200 s per phone

Link details:

- `ip12mini`: cycles=20 cancelled=5 slowest_stop_ms=53 slowest_relink_ms=37431 never_stopped=0
- `pixel6`: none

Launch arguments:

- `pixel6`: `scenario=link-stop role=peripheral peer=ip12mini mesh=lab-t142-fix-stop-2 profile=classical run=t142-fix-stop-2 duration=1200`
- `ip12mini`: `scenario=link-stop role=central peer=pixel6 mesh=lab-t142-fix-stop-2 profile=classical run=t142-fix-stop-2 duration=1200 leaves=1`

```text
  ip12mini   fail       role=central cycle 8 (cancelled stop): the peer did not relink within 1m
  pixel6     pass       role=peripheral
result: fail
```

Raw results:

- [`raw/t142-fix-stop-2/ip12mini.jsonl.gz`](raw/t142-fix-stop-2/ip12mini.jsonl.gz)
- [`raw/t142-fix-stop-2/pixel6.jsonl.gz`](raw/t142-fix-stop-2/pixel6.jsonl.gz)
- [`raw/t142-fix-stop-2/run.json`](raw/t142-fix-stop-2/run.json)
