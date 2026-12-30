# Lab record `link-coc-interrupt`: `link-coc-interrupt`

- **Date:** 2026-12-30T00:19:22+01:00
- **Commit:** `76782ea3575252ac3981cf9ae8a97d4e35ed28cf`
- **Platform pairs:** ios-ios and android-ios
- **Runs:** 10
- **Result:** pass

Observed on real phones by the lab apps in `labapp/`. Bluetooth addresses are keyed pseudonyms that keep
the 2 address-type bits; the key stays on the lab Mac.

## Devices

| Alias | Model | OS |
|---|---|---|
| `ip15` | iPhone15,4 | iOS 17.6.1 |
| `ip12mini` | iPhone13,1 | iOS 27.2.1 |
| `pixel6` | Pixel 6 | Android 17 (API 37) |
| `nothing2` | A065 | Android 16 (API 36) |

## Runs

Times are in ms, each on the phone's own monotonic clock: connect is app start to first link, send to
`Sent` and send to `Read` are on the sender (send to `Read` is the round trip to the peer's read receipt),
link to received is on the receiver and includes the peer's own link and send. The phones' clocks are not
synchronized, so one-way latency is not measured.

| Run | Phone | Role | Result | Connect | Send to `Sent` | Send to `Read` | Link to received |
|---|---|---|---|---|---|---|---|
| `t137-ii-cen-classical-5` | `ip12mini` | central | pass | 2078 | – | – | – |
| `t137-ii-cen-classical-5` | `ip15` | peripheral | pass | 2484 | – | – | – |
| `t137-ii-per-classical-5` | `ip12mini` | peripheral | pass | 1722 | – | – | – |
| `t137-ii-per-classical-5` | `ip15` | central | pass | 2110 | – | – | – |
| `t137-ii-cen-pq-5` | `ip12mini` | central | pass | 2164 | – | – | – |
| `t137-ii-cen-pq-5` | `ip15` | peripheral | pass | 2498 | – | – | – |
| `t137-ii-per-pq-5` | `ip12mini` | peripheral | pass | 1841 | – | – | – |
| `t137-ii-per-pq-5` | `ip15` | central | pass | 2607 | – | – | – |
| `t137-ip6-cen-classical-5` | `ip15` | peripheral | pass | 3807 | – | – | – |
| `t137-ip6-cen-classical-5` | `pixel6` | central | pass | 2794 | – | – | – |
| `t137-in2-per-pq-5` | `ip15` | central | pass | 6314 | – | – | – |
| `t137-in2-per-pq-5` | `nothing2` | peripheral | pass | 5268 | – | – | – |
| `t137-n2m-per-classical-7` | `ip12mini` | peripheral | pass | 2654 | – | – | – |
| `t137-n2m-per-classical-7` | `nothing2` | central | pass | 2850 | – | – | – |
| `t137-p6m-cen-classical-1` | `ip12mini` | central | pass | 3382 | – | – | – |
| `t137-p6m-cen-classical-1` | `pixel6` | peripheral | pass | 3421 | – | – | – |
| `t137-p6m-cen-pq-9` | `ip12mini` | central | pass | 2166 | – | – | – |
| `t137-p6m-cen-pq-9` | `pixel6` | peripheral | pass | 2385 | – | – | – |
| `t137-p6m-per-pq-2` | `ip12mini` | peripheral | pass | 2674 | – | – | – |
| `t137-p6m-per-pq-2` | `pixel6` | central | pass | 2766 | – | – | – |

## Identity across relaunches

Each run relaunches the apps. A phone's NodeId is the one its partner recorded on linking, or in a mesh line
the one it recorded for itself.

| Phone | NodeIds seen | Across runs |
|---|---|---|
| `ip12mini` | `dd64e167f1f78232` | same |
| `ip15` | `58e7d1351c54870d` | same |
| `pixel6` | `4568b8b286e5f544` | same |
| `nothing2` | `b1114649dab98256` | same |

## Run details

### `t137-ii-cen-classical-5`

- **Date:** 2026-12-30T00:19:22+01:00
- **Commit:** `76782ea3575252ac3981cf9ae8a97d4e35ed28cf`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc-interrupt --devices ip15,ip12mini --profile classical --roles peripheral,central --run-id t137-ii-cen-classical-5`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 900 s per phone

Link details:

- `ip12mini`: cycles=6 drops=3 before_channel=6 slowest_clear_ms=29 slowest_relink_ms=17990 channels=1/0
- `ip15`: channels=1/1

Launch arguments:

- `ip15`: `scenario=link-coc-interrupt role=peripheral peer=ip12mini mesh=lab-t137-ii-cen-classical-5 profile=classical run=t137-ii-cen-classical-5 duration=900`
- `ip12mini`: `scenario=link-coc-interrupt role=central peer=ip15 mesh=lab-t137-ii-cen-classical-5 profile=classical run=t137-ii-cen-classical-5 duration=900 leaves=1`

```text
  ip12mini   pass       role=central
  ip15       pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t137-ii-cen-classical-5/ip12mini.jsonl`](raw/t137-ii-cen-classical-5/ip12mini.jsonl)
- [`raw/t137-ii-cen-classical-5/ip15.jsonl`](raw/t137-ii-cen-classical-5/ip15.jsonl)
- [`raw/t137-ii-cen-classical-5/run.json`](raw/t137-ii-cen-classical-5/run.json)

### `t137-ii-per-classical-5`

- **Date:** 2026-12-30T00:34:58+01:00
- **Commit:** `76782ea3575252ac3981cf9ae8a97d4e35ed28cf`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc-interrupt --devices ip15,ip12mini --profile classical --roles central,peripheral --run-id t137-ii-per-classical-5`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 900 s per phone

Link details:

- `ip12mini`: cycles=6 drops=0 before_channel=6 slowest_clear_ms=23 slowest_relink_ms=15920 channels=1/1
- `ip15`: channels=1/0

Launch arguments:

- `ip15`: `scenario=link-coc-interrupt role=central peer=ip12mini mesh=lab-t137-ii-per-classical-5 profile=classical run=t137-ii-per-classical-5 duration=900`
- `ip12mini`: `scenario=link-coc-interrupt role=peripheral peer=ip15 mesh=lab-t137-ii-per-classical-5 profile=classical run=t137-ii-per-classical-5 duration=900 leaves=1`

```text
  ip12mini   pass       role=peripheral
  ip15       pass       role=central
result: pass
```

Raw results:

- [`raw/t137-ii-per-classical-5/ip12mini.jsonl`](raw/t137-ii-per-classical-5/ip12mini.jsonl)
- [`raw/t137-ii-per-classical-5/ip15.jsonl`](raw/t137-ii-per-classical-5/ip15.jsonl)
- [`raw/t137-ii-per-classical-5/run.json`](raw/t137-ii-per-classical-5/run.json)

### `t137-ii-cen-pq-5`

- **Date:** 2026-12-30T00:50:31+01:00
- **Commit:** `76782ea3575252ac3981cf9ae8a97d4e35ed28cf`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc-interrupt --devices ip15,ip12mini --profile post-quantum --roles peripheral,central --run-id t137-ii-cen-pq-5`; iOS apps built with Xcode 27.3
- **Profile:** `post-quantum`, open mesh, 900 s per phone

Link details:

- `ip12mini`: cycles=6 drops=3 before_channel=6 slowest_clear_ms=29 slowest_relink_ms=3739 channels=1/0
- `ip15`: channels=1/1

Launch arguments:

- `ip15`: `scenario=link-coc-interrupt role=peripheral peer=ip12mini mesh=lab-t137-ii-cen-pq-5 profile=post-quantum run=t137-ii-cen-pq-5 duration=900`
- `ip12mini`: `scenario=link-coc-interrupt role=central peer=ip15 mesh=lab-t137-ii-cen-pq-5 profile=post-quantum run=t137-ii-cen-pq-5 duration=900 leaves=1`

```text
  ip12mini   pass       role=central
  ip15       pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t137-ii-cen-pq-5/ip12mini.jsonl`](raw/t137-ii-cen-pq-5/ip12mini.jsonl)
- [`raw/t137-ii-cen-pq-5/ip15.jsonl`](raw/t137-ii-cen-pq-5/ip15.jsonl)
- [`raw/t137-ii-cen-pq-5/run.json`](raw/t137-ii-cen-pq-5/run.json)

### `t137-ii-per-pq-5`

- **Date:** 2026-12-30T01:06:05+01:00
- **Commit:** `76782ea3575252ac3981cf9ae8a97d4e35ed28cf`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc-interrupt --devices ip15,ip12mini --profile post-quantum --roles central,peripheral --run-id t137-ii-per-pq-5`; iOS apps built with Xcode 27.3
- **Profile:** `post-quantum`, open mesh, 900 s per phone

Link details:

- `ip12mini`: cycles=6 drops=0 before_channel=6 slowest_clear_ms=22 slowest_relink_ms=15134 channels=1/1
- `ip15`: channels=1/0

Launch arguments:

- `ip15`: `scenario=link-coc-interrupt role=central peer=ip12mini mesh=lab-t137-ii-per-pq-5 profile=post-quantum run=t137-ii-per-pq-5 duration=900`
- `ip12mini`: `scenario=link-coc-interrupt role=peripheral peer=ip15 mesh=lab-t137-ii-per-pq-5 profile=post-quantum run=t137-ii-per-pq-5 duration=900 leaves=1`

```text
  ip12mini   pass       role=peripheral
  ip15       pass       role=central
result: pass
```

Raw results:

- [`raw/t137-ii-per-pq-5/ip12mini.jsonl`](raw/t137-ii-per-pq-5/ip12mini.jsonl)
- [`raw/t137-ii-per-pq-5/ip15.jsonl`](raw/t137-ii-per-pq-5/ip15.jsonl)
- [`raw/t137-ii-per-pq-5/run.json`](raw/t137-ii-per-pq-5/run.json)

### `t137-ip6-cen-classical-5`

- **Date:** 2026-12-30T01:21:47+01:00
- **Commit:** `76782ea3575252ac3981cf9ae8a97d4e35ed28cf`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc-interrupt --devices ip15,pixel6 --profile classical --roles peripheral,central --run-id t137-ip6-cen-classical-5`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 900 s per phone

Link details:

- `ip15`: channels=1/1
- `pixel6`: cycles=6 drops=3 before_channel=0 slowest_clear_ms=56 slowest_relink_ms=9631 channels=1/0

Launch arguments:

- `ip15`: `scenario=link-coc-interrupt role=peripheral peer=pixel6 mesh=lab-t137-ip6-cen-classical-5 profile=classical run=t137-ip6-cen-classical-5 duration=900`
- `pixel6`: `scenario=link-coc-interrupt role=central peer=ip15 mesh=lab-t137-ip6-cen-classical-5 profile=classical run=t137-ip6-cen-classical-5 duration=900 leaves=1`

```text
  ip15       pass       role=peripheral
  pixel6     pass       role=central
result: pass
```

Raw results:

- [`raw/t137-ip6-cen-classical-5/ip15.jsonl`](raw/t137-ip6-cen-classical-5/ip15.jsonl)
- [`raw/t137-ip6-cen-classical-5/pixel6.jsonl`](raw/t137-ip6-cen-classical-5/pixel6.jsonl)
- [`raw/t137-ip6-cen-classical-5/run.json`](raw/t137-ip6-cen-classical-5/run.json)

### `t137-in2-per-pq-5`

- **Date:** 2026-12-30T01:52:48+01:00
- **Commit:** `76782ea3575252ac3981cf9ae8a97d4e35ed28cf`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc-interrupt --devices ip15,nothing2 --profile post-quantum --roles central,peripheral --run-id t137-in2-per-pq-5`; iOS apps built with Xcode 27.3
- **Profile:** `post-quantum`, open mesh, 900 s per phone

Link details:

- `ip15`: channels=1/0
- `nothing2`: cycles=6 drops=0 before_channel=6 slowest_clear_ms=29 slowest_relink_ms=17900 channels=1/1

Launch arguments:

- `ip15`: `scenario=link-coc-interrupt role=central peer=nothing2 mesh=lab-t137-in2-per-pq-5 profile=post-quantum run=t137-in2-per-pq-5 duration=900`
- `nothing2`: `scenario=link-coc-interrupt role=peripheral peer=ip15 mesh=lab-t137-in2-per-pq-5 profile=post-quantum run=t137-in2-per-pq-5 duration=900 leaves=1`

```text
  ip15       pass       role=central
  nothing2   pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t137-in2-per-pq-5/ip15.jsonl`](raw/t137-in2-per-pq-5/ip15.jsonl)
- [`raw/t137-in2-per-pq-5/nothing2.jsonl`](raw/t137-in2-per-pq-5/nothing2.jsonl)
- [`raw/t137-in2-per-pq-5/run.json`](raw/t137-in2-per-pq-5/run.json)

### `t137-n2m-per-classical-7`

- **Date:** 2026-12-30T09:11:19+01:00
- **Commit:** `76782ea3575252ac3981cf9ae8a97d4e35ed28cf`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc-interrupt --devices nothing2,ip12mini --profile classical --roles central,peripheral --run-id t137-n2m-per-classical-7`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 900 s per phone

Link details:

- `ip12mini`: cycles=6 drops=0 before_channel=6 slowest_clear_ms=20 slowest_relink_ms=33389 channels=1/1
- `nothing2`: channels=1/0

Launch arguments:

- `nothing2`: `scenario=link-coc-interrupt role=central peer=ip12mini mesh=lab-t137-n2m-per-classical-7 profile=classical run=t137-n2m-per-classical-7 duration=900`
- `ip12mini`: `scenario=link-coc-interrupt role=peripheral peer=nothing2 mesh=lab-t137-n2m-per-classical-7 profile=classical run=t137-n2m-per-classical-7 duration=900 leaves=1`

```text
  ip12mini   pass       role=peripheral
  nothing2   pass       role=central
result: pass
```

Raw results:

- [`raw/t137-n2m-per-classical-7/ip12mini.jsonl`](raw/t137-n2m-per-classical-7/ip12mini.jsonl)
- [`raw/t137-n2m-per-classical-7/nothing2.jsonl`](raw/t137-n2m-per-classical-7/nothing2.jsonl)
- [`raw/t137-n2m-per-classical-7/run.json`](raw/t137-n2m-per-classical-7/run.json)

### `t137-p6m-cen-classical-1`

- **Date:** 2026-12-30T18:27:34+01:00
- **Commit:** `76782ea3575252ac3981cf9ae8a97d4e35ed28cf`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc-interrupt --devices pixel6,ip12mini --profile classical --roles peripheral,central --run-id t137-p6m-cen-classical-1`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 900 s per phone

Link details:

- `ip12mini`: cycles=6 drops=3 before_channel=6 slowest_clear_ms=31 slowest_relink_ms=3827 channels=1/0
- `pixel6`: channels=1/1

Launch arguments:

- `pixel6`: `scenario=link-coc-interrupt role=peripheral peer=ip12mini mesh=lab-t137-p6m-cen-classical-1 profile=classical run=t137-p6m-cen-classical-1 duration=900`
- `ip12mini`: `scenario=link-coc-interrupt role=central peer=pixel6 mesh=lab-t137-p6m-cen-classical-1 profile=classical run=t137-p6m-cen-classical-1 duration=900 leaves=1`

```text
  ip12mini   pass       role=central
  pixel6     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t137-p6m-cen-classical-1/ip12mini.jsonl`](raw/t137-p6m-cen-classical-1/ip12mini.jsonl)
- [`raw/t137-p6m-cen-classical-1/pixel6.jsonl`](raw/t137-p6m-cen-classical-1/pixel6.jsonl)
- [`raw/t137-p6m-cen-classical-1/run.json`](raw/t137-p6m-cen-classical-1/run.json)

### `t137-p6m-cen-pq-9`

- **Date:** 2026-12-30T18:11:16+01:00
- **Commit:** `76782ea3575252ac3981cf9ae8a97d4e35ed28cf`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc-interrupt --devices pixel6,ip12mini --profile post-quantum --roles peripheral,central --run-id t137-p6m-cen-pq-9`; iOS apps built with Xcode 27.3
- **Profile:** `post-quantum`, open mesh, 900 s per phone

Link details:

- `ip12mini`: cycles=6 drops=3 before_channel=6 slowest_clear_ms=31 slowest_relink_ms=10358 channels=1/0
- `pixel6`: channels=1/1

Launch arguments:

- `pixel6`: `scenario=link-coc-interrupt role=peripheral peer=ip12mini mesh=lab-t137-p6m-cen-pq-9 profile=post-quantum run=t137-p6m-cen-pq-9 duration=900`
- `ip12mini`: `scenario=link-coc-interrupt role=central peer=pixel6 mesh=lab-t137-p6m-cen-pq-9 profile=post-quantum run=t137-p6m-cen-pq-9 duration=900 leaves=1`

```text
  ip12mini   pass       role=central
  pixel6     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t137-p6m-cen-pq-9/ip12mini.jsonl`](raw/t137-p6m-cen-pq-9/ip12mini.jsonl)
- [`raw/t137-p6m-cen-pq-9/pixel6.jsonl`](raw/t137-p6m-cen-pq-9/pixel6.jsonl)
- [`raw/t137-p6m-cen-pq-9/run.json`](raw/t137-p6m-cen-pq-9/run.json)

### `t137-p6m-per-pq-2`

- **Date:** 2026-12-30T19:00:54+01:00
- **Commit:** `76782ea3575252ac3981cf9ae8a97d4e35ed28cf`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc-interrupt --devices pixel6,ip12mini --profile post-quantum --roles central,peripheral --run-id t137-p6m-per-pq-2`; iOS apps built with Xcode 27.3
- **Profile:** `post-quantum`, open mesh, 900 s per phone

Link details:

- `ip12mini`: cycles=6 drops=0 before_channel=6 slowest_clear_ms=23 slowest_relink_ms=16297 channels=1/1
- `pixel6`: channels=1/0

Launch arguments:

- `pixel6`: `scenario=link-coc-interrupt role=central peer=ip12mini mesh=lab-t137-p6m-per-pq-2 profile=post-quantum run=t137-p6m-per-pq-2 duration=900`
- `ip12mini`: `scenario=link-coc-interrupt role=peripheral peer=pixel6 mesh=lab-t137-p6m-per-pq-2 profile=post-quantum run=t137-p6m-per-pq-2 duration=900 leaves=1`

```text
  ip12mini   pass       role=peripheral
  pixel6     pass       role=central
result: pass
```

Raw results:

- [`raw/t137-p6m-per-pq-2/ip12mini.jsonl`](raw/t137-p6m-per-pq-2/ip12mini.jsonl)
- [`raw/t137-p6m-per-pq-2/pixel6.jsonl`](raw/t137-p6m-per-pq-2/pixel6.jsonl)
- [`raw/t137-p6m-per-pq-2/run.json`](raw/t137-p6m-per-pq-2/run.json)
