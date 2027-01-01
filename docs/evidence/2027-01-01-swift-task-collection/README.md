# Lab record `swift-task-collection`: `swift-task-collection`

- **Date:** 2027-01-01T13:27:53+01:00
- **Commit:** `931ca3e5651a1cf616f3b0c080ec0468c84624ea`
- **Platform pairs:** android-ios and ios-ios
- **Runs:** 8
- **Result:** pass

Observed on real phones by the lab apps in `labapp/`. Bluetooth addresses are keyed pseudonyms that keep
the 2 address-type bits; the key stays on the lab Mac.

## Devices

| Alias | Model | OS |
|---|---|---|
| `nothing2` | A065 | Android 16 (API 36) |
| `ip12mini` | iPhone13,1 | iOS 27.2.1 |
| `ip15` | iPhone15,4 | iOS 17.6.1 |

## Runs

Times are in ms, each on the phone's own monotonic clock: connect is app start to first link, send to
`Sent` and send to `Read` are on the sender (send to `Read` is the round trip to the peer's read receipt),
link to received is on the receiver and includes the peer's own link and send. The phones' clocks are not
synchronized, so one-way latency is not measured.

| Run | Phone | Role | Result | Connect | Send to `Sent` | Send to `Read` | Link to received |
|---|---|---|---|---|---|---|---|
| `t139-nothing2-ip12mini-central-classical-2` | `ip12mini` | – | pass | 43971 | – | – | 177 |
| `t139-nothing2-ip12mini-central-classical-2` | `nothing2` | central | pass | 44095 | – | – | – |
| `t139-nothing2-ip12mini-central-post-quantum` | `ip12mini` | – | pass | 3022 | – | – | 440 |
| `t139-nothing2-ip12mini-central-post-quantum` | `nothing2` | central | pass | 3114 | – | – | – |
| `t139-nothing2-ip12mini-peripheral-classical` | `ip12mini` | – | pass | 33945 | – | – | 152 |
| `t139-nothing2-ip12mini-peripheral-classical` | `nothing2` | peripheral | pass | 33955 | – | – | – |
| `t139-nothing2-ip12mini-peripheral-post-quantum` | `ip12mini` | – | pass | 6550 | – | – | 246 |
| `t139-nothing2-ip12mini-peripheral-post-quantum` | `nothing2` | peripheral | pass | 6623 | – | – | – |
| `t139-ip15-ip12mini-central-classical` | `ip12mini` | – | pass | 1811 | – | – | 119 |
| `t139-ip15-ip12mini-central-classical` | `ip15` | central | pass | 2219 | – | – | – |
| `t139-ip15-ip12mini-central-post-quantum` | `ip12mini` | – | pass | 1957 | – | – | 301 |
| `t139-ip15-ip12mini-central-post-quantum` | `ip15` | central | pass | 2342 | – | – | – |
| `t139-ip15-ip12mini-peripheral-classical` | `ip12mini` | – | pass | 2007 | – | – | 149 |
| `t139-ip15-ip12mini-peripheral-classical` | `ip15` | peripheral | pass | 2340 | – | – | – |
| `t139-ip15-ip12mini-peripheral-post-quantum` | `ip12mini` | – | pass | 2504 | – | – | 394 |
| `t139-ip15-ip12mini-peripheral-post-quantum` | `ip15` | peripheral | pass | 2847 | – | – | – |

## Identity across relaunches

Each run relaunches the apps. A phone's NodeId is the one its partner recorded on linking, or in a mesh line
the one it recorded for itself.

| Phone | NodeIds seen | Across runs |
|---|---|---|
| `ip12mini` | `45aa15ccb0e75eb7` | same |
| `nothing2` | `b1114649dab98256` | same |
| `ip15` | `58e7d1351c54870d` | same |

## Run details

### `t139-nothing2-ip12mini-central-classical-2`

- **Date:** 2027-01-01T13:27:53+01:00
- **Commit:** `931ca3e5651a1cf616f3b0c080ec0468c84624ea`
- **Method:** `python3 tools/lab/lab.py run --scenario swift-task-collection --devices nothing2,ip12mini --profile classical --roles central,any --run-id t139-nothing2-ip12mini-central-classical-2`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 300 s per phone

Link details:

- `ip12mini`: dismissals=48 cancelled_takes=1 cycles=116 early_ends=0 received=120
- `nothing2`: sent=120 delivered=120

Launch arguments:

- `nothing2`: `scenario=swift-task-collection role=central peer=ip12mini mesh=lab-t139-nothing2-ip12mini-central-classical-2 profile=classical run=t139-nothing2-ip12mini-central-classical-2 duration=300`
- `ip12mini`: `scenario=swift-task-collection role=any peer=nothing2 mesh=lab-t139-nothing2-ip12mini-central-classical-2 profile=classical run=t139-nothing2-ip12mini-central-classical-2 duration=300`

```text
  ip12mini   pass
  nothing2   pass       role=central
result: pass
```

Raw results:

- [`raw/t139-nothing2-ip12mini-central-classical-2/ip12mini.jsonl`](raw/t139-nothing2-ip12mini-central-classical-2/ip12mini.jsonl)
- [`raw/t139-nothing2-ip12mini-central-classical-2/nothing2.jsonl`](raw/t139-nothing2-ip12mini-central-classical-2/nothing2.jsonl)
- [`raw/t139-nothing2-ip12mini-central-classical-2/run.json`](raw/t139-nothing2-ip12mini-central-classical-2/run.json)

### `t139-nothing2-ip12mini-central-post-quantum`

- **Date:** 2027-01-01T13:33:23+01:00
- **Commit:** `931ca3e5651a1cf616f3b0c080ec0468c84624ea`
- **Method:** `python3 tools/lab/lab.py run --scenario swift-task-collection --devices nothing2,ip12mini --profile post-quantum --roles central,any --run-id t139-nothing2-ip12mini-central-post-quantum`; iOS apps built with Xcode 27.3
- **Profile:** `post-quantum`, open mesh, 300 s per phone

Link details:

- `ip12mini`: dismissals=49 cancelled_takes=0 cycles=125 early_ends=0 received=120
- `nothing2`: sent=120 delivered=120

Launch arguments:

- `nothing2`: `scenario=swift-task-collection role=central peer=ip12mini mesh=lab-t139-nothing2-ip12mini-central-post-quantum profile=post-quantum run=t139-nothing2-ip12mini-central-post-quantum duration=300`
- `ip12mini`: `scenario=swift-task-collection role=any peer=nothing2 mesh=lab-t139-nothing2-ip12mini-central-post-quantum profile=post-quantum run=t139-nothing2-ip12mini-central-post-quantum duration=300`

```text
  ip12mini   pass
  nothing2   pass       role=central
result: pass
```

Raw results:

- [`raw/t139-nothing2-ip12mini-central-post-quantum/ip12mini.jsonl`](raw/t139-nothing2-ip12mini-central-post-quantum/ip12mini.jsonl)
- [`raw/t139-nothing2-ip12mini-central-post-quantum/nothing2.jsonl`](raw/t139-nothing2-ip12mini-central-post-quantum/nothing2.jsonl)
- [`raw/t139-nothing2-ip12mini-central-post-quantum/run.json`](raw/t139-nothing2-ip12mini-central-post-quantum/run.json)

### `t139-nothing2-ip12mini-peripheral-classical`

- **Date:** 2027-01-01T13:38:48+01:00
- **Commit:** `931ca3e5651a1cf616f3b0c080ec0468c84624ea`
- **Method:** `python3 tools/lab/lab.py run --scenario swift-task-collection --devices nothing2,ip12mini --profile classical --roles peripheral,any --run-id t139-nothing2-ip12mini-peripheral-classical`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 300 s per phone

Link details:

- `ip12mini`: dismissals=50 cancelled_takes=0 cycles=118 early_ends=0 received=120
- `nothing2`: sent=120 delivered=120

Launch arguments:

- `nothing2`: `scenario=swift-task-collection role=peripheral peer=ip12mini mesh=lab-t139-nothing2-ip12mini-peripheral-classical profile=classical run=t139-nothing2-ip12mini-peripheral-classical duration=300`
- `ip12mini`: `scenario=swift-task-collection role=any peer=nothing2 mesh=lab-t139-nothing2-ip12mini-peripheral-classical profile=classical run=t139-nothing2-ip12mini-peripheral-classical duration=300`

```text
  ip12mini   pass
  nothing2   pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t139-nothing2-ip12mini-peripheral-classical/ip12mini.jsonl`](raw/t139-nothing2-ip12mini-peripheral-classical/ip12mini.jsonl)
- [`raw/t139-nothing2-ip12mini-peripheral-classical/nothing2.jsonl`](raw/t139-nothing2-ip12mini-peripheral-classical/nothing2.jsonl)
- [`raw/t139-nothing2-ip12mini-peripheral-classical/run.json`](raw/t139-nothing2-ip12mini-peripheral-classical/run.json)

### `t139-nothing2-ip12mini-peripheral-post-quantum`

- **Date:** 2027-01-01T13:44:05+01:00
- **Commit:** `931ca3e5651a1cf616f3b0c080ec0468c84624ea`
- **Method:** `python3 tools/lab/lab.py run --scenario swift-task-collection --devices nothing2,ip12mini --profile post-quantum --roles peripheral,any --run-id t139-nothing2-ip12mini-peripheral-post-quantum`; iOS apps built with Xcode 27.3
- **Profile:** `post-quantum`, open mesh, 300 s per phone

Link details:

- `ip12mini`: dismissals=54 cancelled_takes=0 cycles=126 early_ends=0 received=120
- `nothing2`: sent=120 delivered=120

Launch arguments:

- `nothing2`: `scenario=swift-task-collection role=peripheral peer=ip12mini mesh=lab-t139-nothing2-ip12mini-peripheral-post-quantum profile=post-quantum run=t139-nothing2-ip12mini-peripheral-post-quantum duration=300`
- `ip12mini`: `scenario=swift-task-collection role=any peer=nothing2 mesh=lab-t139-nothing2-ip12mini-peripheral-post-quantum profile=post-quantum run=t139-nothing2-ip12mini-peripheral-post-quantum duration=300`

```text
  ip12mini   pass
  nothing2   pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t139-nothing2-ip12mini-peripheral-post-quantum/ip12mini.jsonl`](raw/t139-nothing2-ip12mini-peripheral-post-quantum/ip12mini.jsonl)
- [`raw/t139-nothing2-ip12mini-peripheral-post-quantum/nothing2.jsonl`](raw/t139-nothing2-ip12mini-peripheral-post-quantum/nothing2.jsonl)
- [`raw/t139-nothing2-ip12mini-peripheral-post-quantum/run.json`](raw/t139-nothing2-ip12mini-peripheral-post-quantum/run.json)

### `t139-ip15-ip12mini-central-classical`

- **Date:** 2027-01-01T13:50:26+01:00
- **Commit:** `931ca3e5651a1cf616f3b0c080ec0468c84624ea`
- **Method:** `python3 tools/lab/lab.py run --scenario swift-task-collection --devices ip15,ip12mini --profile classical --roles central,any --run-id t139-ip15-ip12mini-central-classical`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 300 s per phone

Link details:

- `ip12mini`: dismissals=50 cancelled_takes=0 cycles=124 early_ends=0 received=120
- `ip15`: sent=120 delivered=120

Launch arguments:

- `ip15`: `scenario=swift-task-collection role=central peer=ip12mini mesh=lab-t139-ip15-ip12mini-central-classical profile=classical run=t139-ip15-ip12mini-central-classical duration=300`
- `ip12mini`: `scenario=swift-task-collection role=any peer=ip15 mesh=lab-t139-ip15-ip12mini-central-classical profile=classical run=t139-ip15-ip12mini-central-classical duration=300`

```text
  ip12mini   pass
  ip15       pass       role=central
result: pass
```

Raw results:

- [`raw/t139-ip15-ip12mini-central-classical/ip12mini.jsonl`](raw/t139-ip15-ip12mini-central-classical/ip12mini.jsonl)
- [`raw/t139-ip15-ip12mini-central-classical/ip15.jsonl`](raw/t139-ip15-ip12mini-central-classical/ip15.jsonl)
- [`raw/t139-ip15-ip12mini-central-classical/run.json`](raw/t139-ip15-ip12mini-central-classical/run.json)

### `t139-ip15-ip12mini-central-post-quantum`

- **Date:** 2027-01-01T13:55:49+01:00
- **Commit:** `931ca3e5651a1cf616f3b0c080ec0468c84624ea`
- **Method:** `python3 tools/lab/lab.py run --scenario swift-task-collection --devices ip15,ip12mini --profile post-quantum --roles central,any --run-id t139-ip15-ip12mini-central-post-quantum`; iOS apps built with Xcode 27.3
- **Profile:** `post-quantum`, open mesh, 300 s per phone

Link details:

- `ip12mini`: dismissals=47 cancelled_takes=0 cycles=120 early_ends=0 received=120
- `ip15`: sent=120 delivered=120

Launch arguments:

- `ip15`: `scenario=swift-task-collection role=central peer=ip12mini mesh=lab-t139-ip15-ip12mini-central-post-quantum profile=post-quantum run=t139-ip15-ip12mini-central-post-quantum duration=300`
- `ip12mini`: `scenario=swift-task-collection role=any peer=ip15 mesh=lab-t139-ip15-ip12mini-central-post-quantum profile=post-quantum run=t139-ip15-ip12mini-central-post-quantum duration=300`

```text
  ip12mini   pass
  ip15       pass       role=central
result: pass
```

Raw results:

- [`raw/t139-ip15-ip12mini-central-post-quantum/ip12mini.jsonl`](raw/t139-ip15-ip12mini-central-post-quantum/ip12mini.jsonl)
- [`raw/t139-ip15-ip12mini-central-post-quantum/ip15.jsonl`](raw/t139-ip15-ip12mini-central-post-quantum/ip15.jsonl)
- [`raw/t139-ip15-ip12mini-central-post-quantum/run.json`](raw/t139-ip15-ip12mini-central-post-quantum/run.json)

### `t139-ip15-ip12mini-peripheral-classical`

- **Date:** 2027-01-01T14:01:14+01:00
- **Commit:** `931ca3e5651a1cf616f3b0c080ec0468c84624ea`
- **Method:** `python3 tools/lab/lab.py run --scenario swift-task-collection --devices ip15,ip12mini --profile classical --roles peripheral,any --run-id t139-ip15-ip12mini-peripheral-classical`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 300 s per phone

Link details:

- `ip12mini`: dismissals=47 cancelled_takes=0 cycles=118 early_ends=0 received=120
- `ip15`: sent=120 delivered=120

Launch arguments:

- `ip15`: `scenario=swift-task-collection role=peripheral peer=ip12mini mesh=lab-t139-ip15-ip12mini-peripheral-classical profile=classical run=t139-ip15-ip12mini-peripheral-classical duration=300`
- `ip12mini`: `scenario=swift-task-collection role=any peer=ip15 mesh=lab-t139-ip15-ip12mini-peripheral-classical profile=classical run=t139-ip15-ip12mini-peripheral-classical duration=300`

```text
  ip12mini   pass
  ip15       pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t139-ip15-ip12mini-peripheral-classical/ip12mini.jsonl`](raw/t139-ip15-ip12mini-peripheral-classical/ip12mini.jsonl)
- [`raw/t139-ip15-ip12mini-peripheral-classical/ip15.jsonl`](raw/t139-ip15-ip12mini-peripheral-classical/ip15.jsonl)
- [`raw/t139-ip15-ip12mini-peripheral-classical/run.json`](raw/t139-ip15-ip12mini-peripheral-classical/run.json)

### `t139-ip15-ip12mini-peripheral-post-quantum`

- **Date:** 2027-01-01T14:06:37+01:00
- **Commit:** `931ca3e5651a1cf616f3b0c080ec0468c84624ea`
- **Method:** `python3 tools/lab/lab.py run --scenario swift-task-collection --devices ip15,ip12mini --profile post-quantum --roles peripheral,any --run-id t139-ip15-ip12mini-peripheral-post-quantum`; iOS apps built with Xcode 27.3
- **Profile:** `post-quantum`, open mesh, 300 s per phone

Link details:

- `ip12mini`: dismissals=51 cancelled_takes=0 cycles=125 early_ends=0 received=120
- `ip15`: sent=120 delivered=120

Launch arguments:

- `ip15`: `scenario=swift-task-collection role=peripheral peer=ip12mini mesh=lab-t139-ip15-ip12mini-peripheral-post-quantum profile=post-quantum run=t139-ip15-ip12mini-peripheral-post-quantum duration=300`
- `ip12mini`: `scenario=swift-task-collection role=any peer=ip15 mesh=lab-t139-ip15-ip12mini-peripheral-post-quantum profile=post-quantum run=t139-ip15-ip12mini-peripheral-post-quantum duration=300`

```text
  ip12mini   pass
  ip15       pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t139-ip15-ip12mini-peripheral-post-quantum/ip12mini.jsonl`](raw/t139-ip15-ip12mini-peripheral-post-quantum/ip12mini.jsonl)
- [`raw/t139-ip15-ip12mini-peripheral-post-quantum/ip15.jsonl`](raw/t139-ip15-ip12mini-peripheral-post-quantum/ip15.jsonl)
- [`raw/t139-ip15-ip12mini-peripheral-post-quantum/run.json`](raw/t139-ip15-ip12mini-peripheral-post-quantum/run.json)
