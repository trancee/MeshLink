# Lab record `inbox-full`: `inbox-full`

- **Date:** 2026-12-31T14:58:03+01:00
- **Commit:** `ea9e61eee9bd56ff324bc856cd06b3b10f936bbb`
- **Platform pairs:** android-ios
- **Runs:** 4
- **Result:** pass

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
| `t138-p6m-cen-classical-3` | `ip12mini` | peripheral | pass | 68834 | – | – | 446 |
| `t138-p6m-cen-classical-3` | `pixel6` | central | pass | 68901 | – | – | – |
| `t138-p6m-per-classical-3` | `ip12mini` | central | pass | 429335 | – | – | 238 |
| `t138-p6m-per-classical-3` | `pixel6` | peripheral | pass | 429339 | – | – | – |
| `t138-mp6-cen-pq-3` | `ip12mini` | central | pass | 125171 | – | – | – |
| `t138-mp6-cen-pq-3` | `pixel6` | peripheral | pass | 124477 | – | – | 685 |
| `t138-mp6-per-pq-3` | `ip12mini` | peripheral | pass | 29939 | – | – | – |
| `t138-mp6-per-pq-3` | `pixel6` | central | pass | 29323 | – | – | 961 |

## Identity across relaunches

Each run relaunches the apps. A phone's NodeId is the one its partner recorded on linking, or in a mesh line
the one it recorded for itself.

| Phone | NodeIds seen | Across runs |
|---|---|---|
| `ip12mini` | `dd64e167f1f78232` | same |
| `pixel6` | `4568b8b286e5f544` | same |

## Run details

### `t138-p6m-cen-classical-3`

- **Date:** 2026-12-31T14:58:03+01:00
- **Commit:** `ea9e61eee9bd56ff324bc856cd06b3b10f936bbb`
- **Method:** `python3 tools/lab/lab.py run --scenario inbox-full --devices pixel6,ip12mini --profile classical --roles central,peripheral --run-id t138-p6m-cen-classical-3`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 1200 s per phone

Link details:

- `ip12mini`: drains=4 refusals=[1, 2, 1, 2] waited_ms=[0, 19395, 0, 18763] taken=260
- `pixel6`: warm_up=Delivered fills=4 delivered=260/260 slowest_early_ms=36117 slowest_late_ms=76087

Launch arguments:

- `pixel6`: `scenario=inbox-full role=central peer=ip12mini mesh=lab-t138-p6m-cen-classical-3 profile=classical run=t138-p6m-cen-classical-3 duration=1200`
- `ip12mini`: `scenario=inbox-full role=peripheral peer=pixel6 mesh=lab-t138-p6m-cen-classical-3 profile=classical run=t138-p6m-cen-classical-3 duration=1200 leaves=1`

```text
  ip12mini   pass       role=peripheral
  pixel6     pass       role=central
result: pass
```

Raw results:

- [`raw/t138-p6m-cen-classical-3/ip12mini.jsonl.gz`](raw/t138-p6m-cen-classical-3/ip12mini.jsonl.gz)
- [`raw/t138-p6m-cen-classical-3/pixel6.jsonl.gz`](raw/t138-p6m-cen-classical-3/pixel6.jsonl.gz)
- [`raw/t138-p6m-cen-classical-3/run.json`](raw/t138-p6m-cen-classical-3/run.json)

### `t138-p6m-per-classical-3`

- **Date:** 2026-12-31T15:18:23+01:00
- **Commit:** `ea9e61eee9bd56ff324bc856cd06b3b10f936bbb`
- **Method:** `python3 tools/lab/lab.py run --scenario inbox-full --devices pixel6,ip12mini --profile classical --roles peripheral,central --run-id t138-p6m-per-classical-3`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 1200 s per phone

Link details:

- `ip12mini`: drains=4 refusals=[1, 2, 1, 2] waited_ms=[0, 10002, 0, 10000] taken=260
- `pixel6`: warm_up=Delivered fills=4 delivered=260/260 slowest_early_ms=15723 slowest_late_ms=35716

Launch arguments:

- `pixel6`: `scenario=inbox-full role=peripheral peer=ip12mini mesh=lab-t138-p6m-per-classical-3 profile=classical run=t138-p6m-per-classical-3 duration=1200`
- `ip12mini`: `scenario=inbox-full role=central peer=pixel6 mesh=lab-t138-p6m-per-classical-3 profile=classical run=t138-p6m-per-classical-3 duration=1200 leaves=1`

```text
  ip12mini   pass       role=central
  pixel6     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t138-p6m-per-classical-3/ip12mini.jsonl.gz`](raw/t138-p6m-per-classical-3/ip12mini.jsonl.gz)
- [`raw/t138-p6m-per-classical-3/pixel6.jsonl.gz`](raw/t138-p6m-per-classical-3/pixel6.jsonl.gz)
- [`raw/t138-p6m-per-classical-3/run.json`](raw/t138-p6m-per-classical-3/run.json)

### `t138-mp6-cen-pq-3`

- **Date:** 2026-12-31T15:38:38+01:00
- **Commit:** `ea9e61eee9bd56ff324bc856cd06b3b10f936bbb`
- **Method:** `python3 tools/lab/lab.py run --scenario inbox-full --devices ip12mini,pixel6 --profile post-quantum --roles central,peripheral --run-id t138-mp6-cen-pq-3`; iOS apps built with Xcode 27.3
- **Profile:** `post-quantum`, open mesh, 1200 s per phone

Link details:

- `ip12mini`: warm_up=Delivered fills=4 delivered=260/260 slowest_early_ms=15841 slowest_late_ms=35730
- `pixel6`: drains=4 refusals=[1, 2, 1, 2] waited_ms=[0, 10002, 0, 10009] taken=260

Launch arguments:

- `ip12mini`: `scenario=inbox-full role=central peer=pixel6 mesh=lab-t138-mp6-cen-pq-3 profile=post-quantum run=t138-mp6-cen-pq-3 duration=1200`
- `pixel6`: `scenario=inbox-full role=peripheral peer=ip12mini mesh=lab-t138-mp6-cen-pq-3 profile=post-quantum run=t138-mp6-cen-pq-3 duration=1200 leaves=1`

```text
  ip12mini   pass       role=central
  pixel6     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t138-mp6-cen-pq-3/ip12mini.jsonl.gz`](raw/t138-mp6-cen-pq-3/ip12mini.jsonl.gz)
- [`raw/t138-mp6-cen-pq-3/pixel6.jsonl.gz`](raw/t138-mp6-cen-pq-3/pixel6.jsonl.gz)
- [`raw/t138-mp6-cen-pq-3/run.json`](raw/t138-mp6-cen-pq-3/run.json)

### `t138-mp6-per-pq-3`

- **Date:** 2026-12-31T15:58:58+01:00
- **Commit:** `ea9e61eee9bd56ff324bc856cd06b3b10f936bbb`
- **Method:** `python3 tools/lab/lab.py run --scenario inbox-full --devices ip12mini,pixel6 --profile post-quantum --roles peripheral,central --run-id t138-mp6-per-pq-3`; iOS apps built with Xcode 27.3
- **Profile:** `post-quantum`, open mesh, 1200 s per phone

Link details:

- `ip12mini`: warm_up=Delivered fills=4 delivered=260/260 slowest_early_ms=35955 slowest_late_ms=37801
- `pixel6`: drains=4 refusals=[1, 2, 1, 1] waited_ms=[0, 10011, 0, 20004] taken=260

Launch arguments:

- `ip12mini`: `scenario=inbox-full role=peripheral peer=pixel6 mesh=lab-t138-mp6-per-pq-3 profile=post-quantum run=t138-mp6-per-pq-3 duration=1200`
- `pixel6`: `scenario=inbox-full role=central peer=ip12mini mesh=lab-t138-mp6-per-pq-3 profile=post-quantum run=t138-mp6-per-pq-3 duration=1200 leaves=1`

```text
  ip12mini   pass       role=peripheral
  pixel6     pass       role=central
result: pass
```

Raw results:

- [`raw/t138-mp6-per-pq-3/ip12mini.jsonl.gz`](raw/t138-mp6-per-pq-3/ip12mini.jsonl.gz)
- [`raw/t138-mp6-per-pq-3/pixel6.jsonl.gz`](raw/t138-mp6-per-pq-3/pixel6.jsonl.gz)
- [`raw/t138-mp6-per-pq-3/run.json`](raw/t138-mp6-per-pq-3/run.json)
