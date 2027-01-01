# Lab record `link-fragment-break`: `link-fragment-break`

- **Date:** 2027-01-01T18:48:55+01:00
- **Commit:** `b8a20f70c96fa63c70cec8a179b8574b2bc8f241`
- **Platform pairs:** android-ios
- **Runs:** 8
- **Result:** pass

Observed on real phones by the lab apps in `labapp/`. Bluetooth addresses are keyed pseudonyms that keep
the 2 address-type bits; the key stays on the lab Mac.

## Devices

| Alias | Model | OS |
|---|---|---|
| `nothing2` | A065 | Android 16 (API 36) |
| `ip12mini` | iPhone13,1 | iOS 27.2.1 |

## Runs

Times are in ms, each on the phone's own monotonic clock: connect is app start to first link, send to
`Sent` and send to `Read` are on the sender (send to `Read` is the round trip to the peer's read receipt),
link to received is on the receiver and includes the peer's own link and send. The phones' clocks are not
synchronized, so one-way latency is not measured.

| Run | Phone | Role | Result | Connect | Send to `Sent` | Send to `Read` | Link to received |
|---|---|---|---|---|---|---|---|
| `t140-nothing2-ip12mini-central-classical-coc-2` | `ip12mini` | peripheral | pass | 2896 | – | – | 89 |
| `t140-nothing2-ip12mini-central-classical-coc-2` | `nothing2` | central | pass | 3039 | – | – | – |
| `t140-nothing2-ip12mini-central-classical-gatt-2` | `ip12mini` | peripheral | pass | 3381 | – | – | 9094 |
| `t140-nothing2-ip12mini-central-classical-gatt-2` | `nothing2` | central | pass | 3649 | – | – | – |
| `t140-nothing2-ip12mini-central-post-quantum-coc-2` | `ip12mini` | peripheral | pass | 2927 | – | – | 208 |
| `t140-nothing2-ip12mini-central-post-quantum-coc-2` | `nothing2` | central | pass | 3020 | – | – | – |
| `t140-nothing2-ip12mini-central-post-quantum-gatt-2` | `ip12mini` | peripheral | pass | 20763 | – | – | 6420 |
| `t140-nothing2-ip12mini-central-post-quantum-gatt-2` | `nothing2` | central | pass | 20890 | – | – | – |
| `t140-nothing2-ip12mini-peripheral-classical-coc-2` | `ip12mini` | central | pass | 5317 | – | – | 62 |
| `t140-nothing2-ip12mini-peripheral-classical-coc-2` | `nothing2` | peripheral | pass | 5277 | – | – | – |
| `t140-nothing2-ip12mini-peripheral-classical-gatt-2` | `ip12mini` | central | pass | 6040 | – | – | 10740 |
| `t140-nothing2-ip12mini-peripheral-classical-gatt-2` | `nothing2` | peripheral | pass | 6063 | – | – | – |
| `t140-nothing2-ip12mini-peripheral-post-quantum-coc-2` | `ip12mini` | central | pass | 7124 | – | – | 297 |
| `t140-nothing2-ip12mini-peripheral-post-quantum-coc-2` | `nothing2` | peripheral | pass | 7125 | – | – | – |
| `t140-nothing2-ip12mini-peripheral-post-quantum-gatt-2` | `ip12mini` | central | pass | 14836 | – | – | 5470 |
| `t140-nothing2-ip12mini-peripheral-post-quantum-gatt-2` | `nothing2` | peripheral | pass | 14821 | – | – | – |

## Identity across relaunches

Each run relaunches the apps. A phone's NodeId is the one its partner recorded on linking, or in a mesh line
the one it recorded for itself.

| Phone | NodeIds seen | Across runs |
|---|---|---|
| `ip12mini` | `dd64e167f1f78232` | same |
| `nothing2` | `b1114649dab98256` | same |

## Run details

### `t140-nothing2-ip12mini-central-classical-coc-2`

- **Date:** 2027-01-01T18:48:55+01:00
- **Commit:** `b8a20f70c96fa63c70cec8a179b8574b2bc8f241`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragment-break --devices nothing2,ip12mini --profile classical --roles central,any --run-id t140-nothing2-ip12mini-central-classical-coc-2`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 420 s per phone

Link details:

- `ip12mini`: wake_taken=10 wake_records=11 broke_first=True first_broadcasts=0 second_broadcasts=1
- `nothing2`: switch_wakes=1 broke=True resent_bytes=33931 first_broadcast=Queued-Expired

Launch arguments:

- `nothing2`: `scenario=link-fragment-break role=central peer=ip12mini mesh=lab-t140-nothing2-ip12mini-central-classical-coc-2 profile=classical run=t140-nothing2-ip12mini-central-classical-coc-2 duration=420`
- `ip12mini`: `scenario=link-fragment-break role=any peer=nothing2 mesh=lab-t140-nothing2-ip12mini-central-classical-coc-2 profile=classical run=t140-nothing2-ip12mini-central-classical-coc-2 duration=420 leaves=1`

```text
  ip12mini   pass       role=peripheral
  nothing2   pass       role=central
result: pass
```

Raw results:

- [`raw/t140-nothing2-ip12mini-central-classical-coc-2/ip12mini.jsonl`](raw/t140-nothing2-ip12mini-central-classical-coc-2/ip12mini.jsonl)
- [`raw/t140-nothing2-ip12mini-central-classical-coc-2/nothing2.jsonl`](raw/t140-nothing2-ip12mini-central-classical-coc-2/nothing2.jsonl)
- [`raw/t140-nothing2-ip12mini-central-classical-coc-2/run.json`](raw/t140-nothing2-ip12mini-central-classical-coc-2/run.json)

### `t140-nothing2-ip12mini-central-classical-gatt-2`

- **Date:** 2027-01-01T18:56:20+01:00
- **Commit:** `b8a20f70c96fa63c70cec8a179b8574b2bc8f241`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragment-break --devices nothing2,ip12mini --profile classical --roles central,any --bearer gatt --run-id t140-nothing2-ip12mini-central-classical-gatt-2 --no-build`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 420 s per phone

Link details:

- `ip12mini`: wake_taken=0 wake_records=0 broke_first=True first_broadcasts=0 second_broadcasts=1
- `nothing2`: switch_wakes=0 broke=True resent_bytes=34185 first_broadcast=Queued-Expired

Launch arguments:

- `nothing2`: `scenario=link-fragment-break role=central peer=ip12mini mesh=lab-t140-nothing2-ip12mini-central-classical-gatt-2 profile=classical run=t140-nothing2-ip12mini-central-classical-gatt-2 duration=420 bearer=gatt`
- `ip12mini`: `scenario=link-fragment-break role=any peer=nothing2 mesh=lab-t140-nothing2-ip12mini-central-classical-gatt-2 profile=classical run=t140-nothing2-ip12mini-central-classical-gatt-2 duration=420 bearer=gatt leaves=1`

```text
  ip12mini   pass       role=peripheral
  nothing2   pass       role=central
result: pass
```

Raw results:

- [`raw/t140-nothing2-ip12mini-central-classical-gatt-2/ip12mini.jsonl`](raw/t140-nothing2-ip12mini-central-classical-gatt-2/ip12mini.jsonl)
- [`raw/t140-nothing2-ip12mini-central-classical-gatt-2/nothing2.jsonl`](raw/t140-nothing2-ip12mini-central-classical-gatt-2/nothing2.jsonl)
- [`raw/t140-nothing2-ip12mini-central-classical-gatt-2/run.json`](raw/t140-nothing2-ip12mini-central-classical-gatt-2/run.json)

### `t140-nothing2-ip12mini-central-post-quantum-coc-2`

- **Date:** 2027-01-01T19:03:33+01:00
- **Commit:** `b8a20f70c96fa63c70cec8a179b8574b2bc8f241`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragment-break --devices nothing2,ip12mini --profile post-quantum --roles central,any --run-id t140-nothing2-ip12mini-central-post-quantum-coc-2 --no-build`; iOS apps built with Xcode 27.3
- **Profile:** `post-quantum`, open mesh, 420 s per phone

Link details:

- `ip12mini`: wake_taken=10 wake_records=15 broke_first=True first_broadcasts=0 second_broadcasts=1
- `nothing2`: switch_wakes=1 broke=True resent_bytes=36351 first_broadcast=Queued-Expired

Launch arguments:

- `nothing2`: `scenario=link-fragment-break role=central peer=ip12mini mesh=lab-t140-nothing2-ip12mini-central-post-quantum-coc-2 profile=post-quantum run=t140-nothing2-ip12mini-central-post-quantum-coc-2 duration=420`
- `ip12mini`: `scenario=link-fragment-break role=any peer=nothing2 mesh=lab-t140-nothing2-ip12mini-central-post-quantum-coc-2 profile=post-quantum run=t140-nothing2-ip12mini-central-post-quantum-coc-2 duration=420 leaves=1`

```text
  ip12mini   pass       role=peripheral
  nothing2   pass       role=central
result: pass
```

Raw results:

- [`raw/t140-nothing2-ip12mini-central-post-quantum-coc-2/ip12mini.jsonl`](raw/t140-nothing2-ip12mini-central-post-quantum-coc-2/ip12mini.jsonl)
- [`raw/t140-nothing2-ip12mini-central-post-quantum-coc-2/nothing2.jsonl`](raw/t140-nothing2-ip12mini-central-post-quantum-coc-2/nothing2.jsonl)
- [`raw/t140-nothing2-ip12mini-central-post-quantum-coc-2/run.json`](raw/t140-nothing2-ip12mini-central-post-quantum-coc-2/run.json)

### `t140-nothing2-ip12mini-central-post-quantum-gatt-2`

- **Date:** 2027-01-01T19:10:48+01:00
- **Commit:** `b8a20f70c96fa63c70cec8a179b8574b2bc8f241`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragment-break --devices nothing2,ip12mini --profile post-quantum --roles central,any --bearer gatt --run-id t140-nothing2-ip12mini-central-post-quantum-gatt-2 --no-build`; iOS apps built with Xcode 27.3
- **Profile:** `post-quantum`, open mesh, 420 s per phone

Link details:

- `ip12mini`: wake_taken=0 wake_records=0 broke_first=True first_broadcasts=0 second_broadcasts=1
- `nothing2`: switch_wakes=0 broke=True resent_bytes=40244 first_broadcast=Queued-Expired

Launch arguments:

- `nothing2`: `scenario=link-fragment-break role=central peer=ip12mini mesh=lab-t140-nothing2-ip12mini-central-post-quantum-gatt-2 profile=post-quantum run=t140-nothing2-ip12mini-central-post-quantum-gatt-2 duration=420 bearer=gatt`
- `ip12mini`: `scenario=link-fragment-break role=any peer=nothing2 mesh=lab-t140-nothing2-ip12mini-central-post-quantum-gatt-2 profile=post-quantum run=t140-nothing2-ip12mini-central-post-quantum-gatt-2 duration=420 bearer=gatt leaves=1`

```text
  ip12mini   pass       role=peripheral
  nothing2   pass       role=central
result: pass
```

Raw results:

- [`raw/t140-nothing2-ip12mini-central-post-quantum-gatt-2/ip12mini.jsonl`](raw/t140-nothing2-ip12mini-central-post-quantum-gatt-2/ip12mini.jsonl)
- [`raw/t140-nothing2-ip12mini-central-post-quantum-gatt-2/nothing2.jsonl`](raw/t140-nothing2-ip12mini-central-post-quantum-gatt-2/nothing2.jsonl)
- [`raw/t140-nothing2-ip12mini-central-post-quantum-gatt-2/run.json`](raw/t140-nothing2-ip12mini-central-post-quantum-gatt-2/run.json)

### `t140-nothing2-ip12mini-peripheral-classical-coc-2`

- **Date:** 2027-01-01T19:18:01+01:00
- **Commit:** `b8a20f70c96fa63c70cec8a179b8574b2bc8f241`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragment-break --devices nothing2,ip12mini --profile classical --roles peripheral,any --run-id t140-nothing2-ip12mini-peripheral-classical-coc-2 --no-build`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 420 s per phone

Link details:

- `ip12mini`: wake_taken=10 wake_records=14 broke_first=True first_broadcasts=0 second_broadcasts=1
- `nothing2`: switch_wakes=1 broke=True resent_bytes=34027 first_broadcast=Queued-Expired

Launch arguments:

- `nothing2`: `scenario=link-fragment-break role=peripheral peer=ip12mini mesh=lab-t140-nothing2-ip12mini-peripheral-classical-coc-2 profile=classical run=t140-nothing2-ip12mini-peripheral-classical-coc-2 duration=420`
- `ip12mini`: `scenario=link-fragment-break role=any peer=nothing2 mesh=lab-t140-nothing2-ip12mini-peripheral-classical-coc-2 profile=classical run=t140-nothing2-ip12mini-peripheral-classical-coc-2 duration=420 leaves=1`

```text
  ip12mini   pass       role=central
  nothing2   pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t140-nothing2-ip12mini-peripheral-classical-coc-2/ip12mini.jsonl`](raw/t140-nothing2-ip12mini-peripheral-classical-coc-2/ip12mini.jsonl)
- [`raw/t140-nothing2-ip12mini-peripheral-classical-coc-2/nothing2.jsonl`](raw/t140-nothing2-ip12mini-peripheral-classical-coc-2/nothing2.jsonl)
- [`raw/t140-nothing2-ip12mini-peripheral-classical-coc-2/run.json`](raw/t140-nothing2-ip12mini-peripheral-classical-coc-2/run.json)

### `t140-nothing2-ip12mini-peripheral-classical-gatt-2`

- **Date:** 2027-01-01T19:25:13+01:00
- **Commit:** `b8a20f70c96fa63c70cec8a179b8574b2bc8f241`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragment-break --devices nothing2,ip12mini --profile classical --roles peripheral,any --bearer gatt --run-id t140-nothing2-ip12mini-peripheral-classical-gatt-2 --no-build`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 420 s per phone

Link details:

- `ip12mini`: wake_taken=0 wake_records=0 broke_first=True first_broadcasts=0 second_broadcasts=1
- `nothing2`: switch_wakes=0 broke=True resent_bytes=34216 first_broadcast=Queued-Expired

Launch arguments:

- `nothing2`: `scenario=link-fragment-break role=peripheral peer=ip12mini mesh=lab-t140-nothing2-ip12mini-peripheral-classical-gatt-2 profile=classical run=t140-nothing2-ip12mini-peripheral-classical-gatt-2 duration=420 bearer=gatt`
- `ip12mini`: `scenario=link-fragment-break role=any peer=nothing2 mesh=lab-t140-nothing2-ip12mini-peripheral-classical-gatt-2 profile=classical run=t140-nothing2-ip12mini-peripheral-classical-gatt-2 duration=420 bearer=gatt leaves=1`

```text
  ip12mini   pass       role=central
  nothing2   pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t140-nothing2-ip12mini-peripheral-classical-gatt-2/ip12mini.jsonl`](raw/t140-nothing2-ip12mini-peripheral-classical-gatt-2/ip12mini.jsonl)
- [`raw/t140-nothing2-ip12mini-peripheral-classical-gatt-2/nothing2.jsonl`](raw/t140-nothing2-ip12mini-peripheral-classical-gatt-2/nothing2.jsonl)
- [`raw/t140-nothing2-ip12mini-peripheral-classical-gatt-2/run.json`](raw/t140-nothing2-ip12mini-peripheral-classical-gatt-2/run.json)

### `t140-nothing2-ip12mini-peripheral-post-quantum-coc-2`

- **Date:** 2027-01-01T19:32:25+01:00
- **Commit:** `b8a20f70c96fa63c70cec8a179b8574b2bc8f241`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragment-break --devices nothing2,ip12mini --profile post-quantum --roles peripheral,any --run-id t140-nothing2-ip12mini-peripheral-post-quantum-coc-2 --no-build`; iOS apps built with Xcode 27.3
- **Profile:** `post-quantum`, open mesh, 420 s per phone

Link details:

- `ip12mini`: wake_taken=8 wake_records=16 broke_first=True first_broadcasts=0 second_broadcasts=1
- `nothing2`: switch_wakes=1 broke=True resent_bytes=36363 first_broadcast=Queued-Expired

Launch arguments:

- `nothing2`: `scenario=link-fragment-break role=peripheral peer=ip12mini mesh=lab-t140-nothing2-ip12mini-peripheral-post-quantum-coc-2 profile=post-quantum run=t140-nothing2-ip12mini-peripheral-post-quantum-coc-2 duration=420`
- `ip12mini`: `scenario=link-fragment-break role=any peer=nothing2 mesh=lab-t140-nothing2-ip12mini-peripheral-post-quantum-coc-2 profile=post-quantum run=t140-nothing2-ip12mini-peripheral-post-quantum-coc-2 duration=420 leaves=1`

```text
  ip12mini   pass       role=central
  nothing2   pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t140-nothing2-ip12mini-peripheral-post-quantum-coc-2/ip12mini.jsonl`](raw/t140-nothing2-ip12mini-peripheral-post-quantum-coc-2/ip12mini.jsonl)
- [`raw/t140-nothing2-ip12mini-peripheral-post-quantum-coc-2/nothing2.jsonl`](raw/t140-nothing2-ip12mini-peripheral-post-quantum-coc-2/nothing2.jsonl)
- [`raw/t140-nothing2-ip12mini-peripheral-post-quantum-coc-2/run.json`](raw/t140-nothing2-ip12mini-peripheral-post-quantum-coc-2/run.json)

### `t140-nothing2-ip12mini-peripheral-post-quantum-gatt-2`

- **Date:** 2027-01-01T19:39:37+01:00
- **Commit:** `b8a20f70c96fa63c70cec8a179b8574b2bc8f241`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragment-break --devices nothing2,ip12mini --profile post-quantum --roles peripheral,any --bearer gatt --run-id t140-nothing2-ip12mini-peripheral-post-quantum-gatt-2 --no-build`; iOS apps built with Xcode 27.3
- **Profile:** `post-quantum`, open mesh, 420 s per phone

Link details:

- `ip12mini`: wake_taken=0 wake_records=0 broke_first=True first_broadcasts=0 second_broadcasts=1
- `nothing2`: switch_wakes=0 broke=True resent_bytes=40211 first_broadcast=Queued-Expired

Launch arguments:

- `nothing2`: `scenario=link-fragment-break role=peripheral peer=ip12mini mesh=lab-t140-nothing2-ip12mini-peripheral-post-quantum-gatt-2 profile=post-quantum run=t140-nothing2-ip12mini-peripheral-post-quantum-gatt-2 duration=420 bearer=gatt`
- `ip12mini`: `scenario=link-fragment-break role=any peer=nothing2 mesh=lab-t140-nothing2-ip12mini-peripheral-post-quantum-gatt-2 profile=post-quantum run=t140-nothing2-ip12mini-peripheral-post-quantum-gatt-2 duration=420 bearer=gatt leaves=1`

```text
  ip12mini   pass       role=central
  nothing2   pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t140-nothing2-ip12mini-peripheral-post-quantum-gatt-2/ip12mini.jsonl`](raw/t140-nothing2-ip12mini-peripheral-post-quantum-gatt-2/ip12mini.jsonl)
- [`raw/t140-nothing2-ip12mini-peripheral-post-quantum-gatt-2/nothing2.jsonl`](raw/t140-nothing2-ip12mini-peripheral-post-quantum-gatt-2/nothing2.jsonl)
- [`raw/t140-nothing2-ip12mini-peripheral-post-quantum-gatt-2/run.json`](raw/t140-nothing2-ip12mini-peripheral-post-quantum-gatt-2/run.json)
