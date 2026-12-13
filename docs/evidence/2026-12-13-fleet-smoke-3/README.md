# Lab record `fleet-smoke-3`: `fleet-smoke`

- **Date:** 2026-12-13T19:00:22+01:00
- **Commit:** `7407441f0655c501dcc1448c90460b1c319b4c9e`
- **Platform pairs:** android-android-ios
- **Runs:** 1
- **Result:** pass

Observed on real phones by the lab apps in `labapp/`. Bluetooth addresses are keyed pseudonyms that keep
the 2 address-type bits; the key stays on the lab Mac.

## Devices

| Alias | Model | OS |
|---|---|---|
| `pixel6` | Pixel 6 | Android 17 (API 37) |
| `nothing2` | A065 | Android 16 (API 36) |
| `ip15` | iPhone15,4 | iOS 17.6.1 |

## Runs

Times are in ms, each on the phone's own monotonic clock: connect is app start to first link, send to
`Sent` and send to `Read` are on the sender (send to `Read` is the round trip to the peer's read receipt),
link to received is on the receiver and includes the peer's own link and send. The phones' clocks are not
synchronized, so one-way latency is not measured.

| Run | Phone | Role | Result | Connect | Send to `Sent` | Send to `Read` | Link to received |
|---|---|---|---|---|---|---|---|
| `f135-fleet-3-1` | `ip15` | – | pass | – | – | – | – |
| `f135-fleet-3-1` | `nothing2` | – | pass | – | – | – | – |
| `f135-fleet-3-1` | `pixel6` | – | pass | – | – | – | – |

## Identity across relaunches

Each run relaunches the apps. A phone's NodeId is the one its partner recorded on linking, or in a mesh line
the one it recorded for itself.

| Phone | NodeIds seen | Across runs |
|---|---|---|
| `ip15` |  | changed |
| `nothing2` |  | changed |
| `pixel6` |  | changed |

## Run details

### `f135-fleet-3-1`

- **Date:** 2026-12-13T19:00:22+01:00
- **Commit:** `7407441f0655c501dcc1448c90460b1c319b4c9e`
- **Method:** `python3 tools/lab/lab.py run --scenario fleet-smoke --devices pixel6,nothing2,ip15 --profile classical --duration 600 --run-id f135-fleet-3-1`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 600 s per phone

Link details:

- `ip15`: position=2 sent=13 delivered=12 received=14 crashes=None anrs=None codes=ML1001,ML2001,ML3001,ML3002,ML3003,ML3010 most_links=2
- `nothing2`: position=1 sent=13 delivered=12 received=14 crashes=0 anrs=0 codes=ML1001,ML2001,ML3001,ML3002,ML3003,ML3010 most_links=2
- `pixel6`: position=0 sent=13 delivered=12 received=14 crashes=0 anrs=0 codes=ML1001,ML2001,ML3001,ML3002,ML3003,ML3010 most_links=2

Launch arguments:

- `pixel6`: `scenario=fleet-smoke role=any peer=line mesh=lab-f135-fleet-3-1 profile=classical run=f135-fleet-3-1 duration=600 line=4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a position=0`
- `nothing2`: `scenario=fleet-smoke role=any peer=line mesh=lab-f135-fleet-3-1 profile=classical run=f135-fleet-3-1 duration=600 line=4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a position=1`
- `ip15`: `scenario=fleet-smoke role=any peer=line mesh=lab-f135-fleet-3-1 profile=classical run=f135-fleet-3-1 duration=600 line=4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a position=2`

```text
  ip15       pass
  nothing2   pass
  pixel6     pass
result: pass
```

Raw results:

- [`raw/f135-fleet-3-1/ip15.jsonl`](raw/f135-fleet-3-1/ip15.jsonl)
- [`raw/f135-fleet-3-1/nothing2.jsonl`](raw/f135-fleet-3-1/nothing2.jsonl)
- [`raw/f135-fleet-3-1/pixel6.jsonl`](raw/f135-fleet-3-1/pixel6.jsonl)
- [`raw/f135-fleet-3-1/run.json`](raw/f135-fleet-3-1/run.json)
