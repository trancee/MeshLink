# Lab record `mesh-line`: `mesh-line-unicast`, `mesh-line-broadcast`, `mesh-line-churn`

- **Date:** 2026-12-08T19:40:40+01:00
- **Commit:** `1e40747bdbdb96dc2deb6fe3fb18253f2d5c80bc`, `30837ca2c77e548ba4c55733a59b1d1dad11f521`
- **Platform pairs:** android-android-ios-ios
- **Runs:** 4
- **Result:** pass

Observed on real phones by the lab apps in `labapp/`. Bluetooth addresses are keyed pseudonyms that keep
the 2 address-type bits; the key stays on the lab Mac.

## Devices

| Alias | Model | OS |
|---|---|---|
| `pixel6` | Pixel 6 | Android 17 (API 37) |
| `ip15` | iPhone15,4 | iOS 17.6.1 |
| `nothing2` | A065 | Android 16 (API 36) |
| `ip12mini` | iPhone13,1 | iOS 27.2.1 |

## Runs

Times are in ms, each on the phone's own monotonic clock: connect is app start to first link, send to
`Sent` is on the sender, link to received is on the receiver and includes the peer's own link and send.
The phones' clocks are not synchronized, so one-way latency is not measured.

| Run | Phone | Role | Result | Connect | Send to `Sent` | Link to received |
|---|---|---|---|---|---|---|
| `t43-unicast-2` | `ip12mini` | – | pass | – | – | – |
| `t43-unicast-2` | `ip15` | – | pass | – | – | – |
| `t43-unicast-2` | `nothing2` | – | pass | – | – | – |
| `t43-unicast-2` | `pixel6` | – | pass | – | – | – |
| `t43-unicast-1` | `ip12mini` | – | pass | – | – | – |
| `t43-unicast-1` | `ip15` | – | pass | – | – | – |
| `t43-unicast-1` | `nothing2` | – | pass | – | – | – |
| `t43-unicast-1` | `pixel6` | – | pass | – | – | – |
| `t43-broadcast-1` | `ip12mini` | – | pass | – | – | – |
| `t43-broadcast-1` | `ip15` | – | pass | – | – | – |
| `t43-broadcast-1` | `nothing2` | – | pass | – | – | – |
| `t43-broadcast-1` | `pixel6` | – | pass | – | – | – |
| `t43-churn-1` | `ip12mini` | – | pass | – | – | – |
| `t43-churn-1` | `ip15` | – | pass | – | – | – |
| `t43-churn-1` | `nothing2` | – | pass | – | – | – |
| `t43-churn-1` | `pixel6` | – | pass | – | – | – |

## Identity across relaunches

Each run relaunches the apps. A phone's NodeId is the one its partner recorded on linking, or in a mesh line
the one it recorded for itself.

| Phone | NodeIds seen | Across runs |
|---|---|---|
| `ip12mini` | `dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad` | same |
| `ip15` | `58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a` | same |
| `nothing2` | `b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421` | same |
| `pixel6` | `4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c` | same |

## Run details

### `t43-unicast-2`

- **Date:** 2026-12-08T19:40:40+01:00
- **Commit:** `1e40747bdbdb96dc2deb6fe3fb18253f2d5c80bc`
- **Method:** `python3 tools/lab/lab.py run --scenario mesh-line-unicast --devices pixel6,ip15,nothing2,ip12mini --profile unsecured --run-id t43-unicast-2`; iOS apps built with Xcode 16.4
- **Profile:** `unsecured`, open mesh, 600 s per phone

Link details:

- `ip12mini`: position=3 sent=15 received=15 refused=1:1/62ms
- `ip15`: position=1 sent=15 received=15 refused=3:1/60ms
- `nothing2`: position=2 sent=15 received=15 refused=0:3/68ms
- `pixel6`: position=0 sent=15 received=15 refused=2:3/62ms

Unicast send to `Delivered`, in ms on the sender's clock, over every phone:

| Hops | Delivered | Median | p95 |
|---|---|---|---|
| 1 | 30 | 737 | 841 |
| 2 | 20 | 806 | 888 |
| 3 | 10 | 825 | 1085 |

Launch arguments:

- `pixel6`: `scenario=mesh-line-unicast role=any peer=line mesh=lab-t43-unicast-2 profile=unsecured run=t43-unicast-2 duration=600 line=4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=0`
- `ip15`: `scenario=mesh-line-unicast role=any peer=line mesh=lab-t43-unicast-2 profile=unsecured run=t43-unicast-2 duration=600 line=4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=1`
- `nothing2`: `scenario=mesh-line-unicast role=any peer=line mesh=lab-t43-unicast-2 profile=unsecured run=t43-unicast-2 duration=600 line=4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=2`
- `ip12mini`: `scenario=mesh-line-unicast role=any peer=line mesh=lab-t43-unicast-2 profile=unsecured run=t43-unicast-2 duration=600 line=4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=3`

```text
  ip12mini   pass
  ip15       pass
  nothing2   pass
  pixel6     pass
result: pass
```

Raw results:

- [`raw/t43-unicast-2/ip12mini.jsonl`](raw/t43-unicast-2/ip12mini.jsonl)
- [`raw/t43-unicast-2/ip15.jsonl`](raw/t43-unicast-2/ip15.jsonl)
- [`raw/t43-unicast-2/nothing2.jsonl`](raw/t43-unicast-2/nothing2.jsonl)
- [`raw/t43-unicast-2/pixel6.jsonl`](raw/t43-unicast-2/pixel6.jsonl)
- [`raw/t43-unicast-2/run.json`](raw/t43-unicast-2/run.json)

### `t43-unicast-1`

- **Date:** 2026-12-08T18:31:59+01:00
- **Commit:** `30837ca2c77e548ba4c55733a59b1d1dad11f521`
- **Method:** `python3 tools/lab/lab.py run --scenario mesh-line-unicast --devices pixel6,ip15,nothing2,ip12mini --profile unsecured --run-id t43-unicast-1`; iOS apps built with Xcode 27.2
- **Profile:** `unsecured`, open mesh, 600 s per phone

Link details:

- `ip12mini`: position=3 sent=15 received=15
- `ip15`: position=1 sent=15 received=15
- `nothing2`: position=2 sent=15 received=15
- `pixel6`: position=0 sent=15 received=15

Unicast send to `Delivered`, in ms on the sender's clock, over every phone:

| Hops | Delivered | Median | p95 |
|---|---|---|---|
| 1 | 30 | 646 | 1588 |
| 2 | 20 | 1539 | 2061 |
| 3 | 10 | 1536 | 2276 |

Launch arguments:

- `pixel6`: `scenario=mesh-line-unicast role=any peer=line mesh=lab-t43-unicast-1 profile=unsecured run=t43-unicast-1 duration=600 line=4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=0`
- `ip15`: `scenario=mesh-line-unicast role=any peer=line mesh=lab-t43-unicast-1 profile=unsecured run=t43-unicast-1 duration=600 line=4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=1`
- `nothing2`: `scenario=mesh-line-unicast role=any peer=line mesh=lab-t43-unicast-1 profile=unsecured run=t43-unicast-1 duration=600 line=4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=2`
- `ip12mini`: `scenario=mesh-line-unicast role=any peer=line mesh=lab-t43-unicast-1 profile=unsecured run=t43-unicast-1 duration=600 line=4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=3`

```text
  ip12mini   pass
  ip15       pass
  nothing2   pass
  pixel6     pass
result: pass
```

Raw results:

- [`raw/t43-unicast-1/ip12mini.jsonl`](raw/t43-unicast-1/ip12mini.jsonl)
- [`raw/t43-unicast-1/ip15.jsonl`](raw/t43-unicast-1/ip15.jsonl)
- [`raw/t43-unicast-1/nothing2.jsonl`](raw/t43-unicast-1/nothing2.jsonl)
- [`raw/t43-unicast-1/pixel6.jsonl`](raw/t43-unicast-1/pixel6.jsonl)
- [`raw/t43-unicast-1/run.json`](raw/t43-unicast-1/run.json)

### `t43-broadcast-1`

- **Date:** 2026-12-08T18:42:38+01:00
- **Commit:** `30837ca2c77e548ba4c55733a59b1d1dad11f521`
- **Method:** `python3 tools/lab/lab.py run --scenario mesh-line-broadcast --devices pixel6,ip15,nothing2,ip12mini --profile unsecured --run-id t43-broadcast-1`; iOS apps built with Xcode 27.2
- **Profile:** `unsecured`, open mesh, 600 s per phone

Link details:

- `ip12mini`: position=3 sent=10 received=10
- `ip15`: position=1 sent=0 received=20
- `nothing2`: position=2 sent=0 received=20
- `pixel6`: position=0 sent=10 received=10

Launch arguments:

- `pixel6`: `scenario=mesh-line-broadcast role=any peer=line mesh=lab-t43-broadcast-1 profile=unsecured run=t43-broadcast-1 duration=600 line=4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=0`
- `ip15`: `scenario=mesh-line-broadcast role=any peer=line mesh=lab-t43-broadcast-1 profile=unsecured run=t43-broadcast-1 duration=600 line=4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=1`
- `nothing2`: `scenario=mesh-line-broadcast role=any peer=line mesh=lab-t43-broadcast-1 profile=unsecured run=t43-broadcast-1 duration=600 line=4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=2`
- `ip12mini`: `scenario=mesh-line-broadcast role=any peer=line mesh=lab-t43-broadcast-1 profile=unsecured run=t43-broadcast-1 duration=600 line=4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=3`

```text
  ip12mini   pass
  ip15       pass
  nothing2   pass
  pixel6     pass
result: pass
```

Raw results:

- [`raw/t43-broadcast-1/ip12mini.jsonl`](raw/t43-broadcast-1/ip12mini.jsonl)
- [`raw/t43-broadcast-1/ip15.jsonl`](raw/t43-broadcast-1/ip15.jsonl)
- [`raw/t43-broadcast-1/nothing2.jsonl`](raw/t43-broadcast-1/nothing2.jsonl)
- [`raw/t43-broadcast-1/pixel6.jsonl`](raw/t43-broadcast-1/pixel6.jsonl)
- [`raw/t43-broadcast-1/run.json`](raw/t43-broadcast-1/run.json)

### `t43-churn-1`

- **Date:** 2026-12-08T18:53:22+01:00
- **Commit:** `30837ca2c77e548ba4c55733a59b1d1dad11f521`
- **Method:** `python3 tools/lab/lab.py run --scenario mesh-line-churn --devices pixel6,ip15,nothing2,ip12mini --profile unsecured --run-id t43-churn-1`; iOS apps built with Xcode 27.2
- **Profile:** `unsecured`, open mesh, 900 s per phone

Link details:

- `ip12mini`: position=3 sent=23 received=23
- `ip15`: position=1 sent=0 received=0
- `nothing2`: position=2 sent=0 received=0 relinked_after_ms=[4050, 1341]
- `pixel6`: position=0 sent=23 received=23

Unicast send to `Delivered`, in ms on the sender's clock, over every phone:

| Hops | Delivered | Median | p95 |
|---|---|---|---|
| 3 | 46 | 726 | 816 |

Launch arguments:

- `pixel6`: `scenario=mesh-line-churn role=any peer=line mesh=lab-t43-churn-1 profile=unsecured run=t43-churn-1 duration=900 line=4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=0`
- `ip15`: `scenario=mesh-line-churn role=any peer=line mesh=lab-t43-churn-1 profile=unsecured run=t43-churn-1 duration=900 line=4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=1`
- `nothing2`: `scenario=mesh-line-churn role=any peer=line mesh=lab-t43-churn-1 profile=unsecured run=t43-churn-1 duration=900 line=4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=2`
- `ip12mini`: `scenario=mesh-line-churn role=any peer=line mesh=lab-t43-churn-1 profile=unsecured run=t43-churn-1 duration=900 line=4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=3`

```text
  ip12mini   pass
  ip15       pass
  nothing2   pass
  pixel6     pass
result: pass
```

Raw results:

- [`raw/t43-churn-1/ip12mini.jsonl`](raw/t43-churn-1/ip12mini.jsonl)
- [`raw/t43-churn-1/ip15.jsonl`](raw/t43-churn-1/ip15.jsonl)
- [`raw/t43-churn-1/nothing2.jsonl`](raw/t43-churn-1/nothing2.jsonl)
- [`raw/t43-churn-1/pixel6.jsonl`](raw/t43-churn-1/pixel6.jsonl)
- [`raw/t43-churn-1/run.json`](raw/t43-churn-1/run.json)
