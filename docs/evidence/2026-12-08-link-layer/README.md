# Lab record `link-layer`: `link-rotation`, `link-fragments`, `link-rekey`, `link-coc`, `link-phy`, `link-credit`, `link-proximity`

- **Date:** 2026-12-07T12:51:07+01:00
- **Commit:** `1abd7b367d9c1eced0287ffb5a5979a4b418ffe0`, `345a64a0157f79e8fae340062a3feedd12f0a98e`, `469bd19b360f7f8be42b88b4b60ab6f67887ebba`, `811b774da230a1b3accca60e8720a4f032ea05b0`, `b1ea6511959acfa33567c96031cd3d5d5282cace`, `c71c57d2aa911cd9f3597ed9745d71d30ed0024e`, `d1db1d08f043d047fb66a513e4c0671ad92249f5`, `f11b4837bd275bf69cb1f812462e3cd4878877b2`
- **Platform pairs:** android-ios and android-android and ios-ios
- **Runs:** 16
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
| `p10lite` | WAS-LX1A | Android 8.0.0 (API 26) |
| `se2016` | iPhone8,4 | iOS 15.8.8 |

## Runs

Times are in ms, each on the phone's own monotonic clock: connect is app start to first link, send to
`Sent` is on the sender, link to received is on the receiver and includes the peer's own link and send.
The phones' clocks are not synchronized, so one-way latency is not measured.

| Run | Phone | Role | Result | Connect | Send to `Sent` | Link to received |
|---|---|---|---|---|---|---|
| `t33-rotation-pi-2` | `ip15` | central | pass | 2225 | – | – |
| `t33-rotation-pi-2` | `pixel6` | peripheral | pass | 2752 | – | – |
| `t33-rotation-pi-gated` | `ip15` | peripheral | pass | 3423 | – | – |
| `t33-rotation-pi-gated` | `pixel6` | central | pass | 3834 | – | – |
| `t33-fragments-pn` | `nothing2` | central | pass | 4275 | – | 287 |
| `t33-fragments-pn` | `pixel6` | peripheral | pass | 4722 | – | 264 |
| `t33-fragments-pn-gatt` | `nothing2` | central | pass | 3073 | – | 172 |
| `t33-fragments-pn-gatt` | `pixel6` | peripheral | pass | 3620 | – | 19 |
| `t33-rekey-ii` | `ip12mini` | peripheral | pass | 1889 | – | 80 |
| `t33-rekey-ii` | `ip15` | central | pass | 2898 | – | 147 |
| `t33-coc-pi-2` | `ip15` | peripheral | pass | 3099 | – | – |
| `t33-coc-pi-2` | `pixel6` | central | pass | 3584 | – | – |
| `t33-coc-ii` | `ip12mini` | peripheral | pass | 1843 | – | – |
| `t33-coc-ii` | `ip15` | central | pass | 3118 | – | – |
| `t33-coc-p10-2` | `p10lite` | central | pass | 77563 | – | – |
| `t33-coc-p10-2` | `pixel6` | peripheral | pass | 77189 | – | – |
| `t33-coc-ip-fix` | `ip15` | central | pass | 4640 | – | – |
| `t33-coc-ip-fix` | `pixel6` | peripheral | pass | 3936 | – | – |
| `t33-coc-pn-2` | `nothing2` | peripheral | pass | 1127 | – | – |
| `t33-coc-pn-2` | `pixel6` | central | pass | 1479 | – | – |
| `t33-phy-p10-2` | `p10lite` | central | pass | 4017 | – | 437 |
| `t33-phy-p10-2` | `pixel6` | peripheral | pass | 3732 | – | 548 |
| `t33-phy-pn` | `nothing2` | peripheral | pass | 70696 | – | 40 |
| `t33-phy-pn` | `pixel6` | central | pass | 71113 | – | 77 |
| `t33-credit-ip-4` | `ip15` | peripheral | pass | 5518 | – | – |
| `t33-credit-ip-4` | `p10lite` | central | pass | 4174 | – | 1230 |
| `t33-credit-se-2` | `pixel6` | central | pass | 10387 | – | 1635 |
| `t33-credit-se-2` | `se2016` | peripheral | pass | 11113 | – | – |
| `t33-prox-pi-6` | `ip15` | peripheral | pass | 2656 | – | – |
| `t33-prox-pi-6` | `pixel6` | central | pass | 3418 | – | – |
| `t33-prox-pn-2` | `nothing2` | peripheral | pass | 846 | – | – |
| `t33-prox-pn-2` | `pixel6` | central | pass | 1422 | – | – |

## Identity across relaunches

Each run relaunches both apps. A phone's NodeId is the one its partner recorded on linking.

| Phone | NodeIds seen | Across runs |
|---|---|---|
| `ip15` | `58e7d1351c54870d` | same |
| `pixel6` | `4568b8b286e5f544` | same |
| `nothing2` | `b1114649dab98256` | same |
| `ip12mini` | `dd64e167f1f78232` | same |
| `p10lite` | `cc1195b2ac49c1b5` | same |
| `se2016` | `b763df2b3c763e22` | same |

## Run details

### `t33-rotation-pi-2`

- **Date:** 2026-12-07T12:51:07+01:00
- **Commit:** `469bd19b360f7f8be42b88b4b60ab6f67887ebba`
- **Method:** `python3 tools/lab/lab.py run --scenario link-rotation --devices pixel6,ip15 --profile classical --run-id t33-rotation-pi-2`; iOS apps built with Xcode 16.4
- **Profile:** `classical`, open mesh, 1500 s per phone

Link details:

- `ip15`: rotations=8 announced=0 learned=0
- `pixel6`: rotations=5 announced=0 learned=0

Launch arguments:

- `pixel6`: `scenario=link-rotation role=any peer=ip15 mesh=lab-t33-rotation-pi-2 profile=classical run=t33-rotation-pi-2 duration=1500`
- `ip15`: `scenario=link-rotation role=any peer=pixel6 mesh=lab-t33-rotation-pi-2 profile=classical run=t33-rotation-pi-2 duration=1500`

```text
  ip15       pass       role=central
  pixel6     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t33-rotation-pi-2/ip15.jsonl`](raw/t33-rotation-pi-2/ip15.jsonl)
- [`raw/t33-rotation-pi-2/pixel6.jsonl`](raw/t33-rotation-pi-2/pixel6.jsonl)
- [`raw/t33-rotation-pi-2/run.json`](raw/t33-rotation-pi-2/run.json)

### `t33-rotation-pi-gated`

- **Date:** 2026-12-08T13:11:15+01:00
- **Commit:** `345a64a0157f79e8fae340062a3feedd12f0a98e`
- **Method:** `python3 tools/lab/lab.py run --scenario link-rotation --devices pixel6,ip15 --profile classical --gated --run-id t33-rotation-pi-gated`; iOS apps built with Xcode 16.4
- **Profile:** `classical`, gated mesh, 1500 s per phone

Link details:

- `ip15`: rotations=8 announced=1 learned=2
- `pixel6`: rotations=5 announced=1 learned=2

Launch arguments:

- `pixel6`: `scenario=link-rotation role=any peer=ip15 mesh=lab-t33-rotation-pi-gated profile=classical meshkey=<hidden> run=t33-rotation-pi-gated duration=1500`
- `ip15`: `scenario=link-rotation role=any peer=pixel6 mesh=lab-t33-rotation-pi-gated profile=classical meshkey=<hidden> run=t33-rotation-pi-gated duration=1500`

```text
  ip15       pass       role=peripheral
  pixel6     pass       role=central
result: pass
```

Raw results:

- [`raw/t33-rotation-pi-gated/ip15.jsonl`](raw/t33-rotation-pi-gated/ip15.jsonl)
- [`raw/t33-rotation-pi-gated/pixel6.jsonl`](raw/t33-rotation-pi-gated/pixel6.jsonl)
- [`raw/t33-rotation-pi-gated/run.json`](raw/t33-rotation-pi-gated/run.json)

### `t33-fragments-pn`

- **Date:** 2026-12-07T13:17:15+01:00
- **Commit:** `469bd19b360f7f8be42b88b4b60ab6f67887ebba`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices pixel6,nothing2 --profile classical --run-id t33-fragments-pn`
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `nothing2`: bearer=L2capCoc busy=0 throughput_bps=27989
- `pixel6`: bearer=L2capCoc busy=0 throughput_bps=5120

Launch arguments:

- `pixel6`: `scenario=link-fragments role=any peer=nothing2 mesh=lab-t33-fragments-pn profile=classical run=t33-fragments-pn duration=240`
- `nothing2`: `scenario=link-fragments role=any peer=pixel6 mesh=lab-t33-fragments-pn profile=classical run=t33-fragments-pn duration=240`

```text
  nothing2   pass       role=central
  pixel6     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t33-fragments-pn/nothing2.jsonl`](raw/t33-fragments-pn/nothing2.jsonl)
- [`raw/t33-fragments-pn/pixel6.jsonl`](raw/t33-fragments-pn/pixel6.jsonl)
- [`raw/t33-fragments-pn/run.json`](raw/t33-fragments-pn/run.json)

### `t33-fragments-pn-gatt`

- **Date:** 2026-12-08T13:39:24+01:00
- **Commit:** `345a64a0157f79e8fae340062a3feedd12f0a98e`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices pixel6,nothing2 --profile classical --bearer gatt --run-id t33-fragments-pn-gatt`
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `nothing2`: bearer=Gatt busy=0 throughput_bps=6801
- `pixel6`: bearer=Gatt busy=0 throughput_bps=6944

Launch arguments:

- `pixel6`: `scenario=link-fragments role=any peer=nothing2 mesh=lab-t33-fragments-pn-gatt profile=classical run=t33-fragments-pn-gatt duration=240 bearer=gatt`
- `nothing2`: `scenario=link-fragments role=any peer=pixel6 mesh=lab-t33-fragments-pn-gatt profile=classical run=t33-fragments-pn-gatt duration=240 bearer=gatt`

```text
  nothing2   pass       role=central
  pixel6     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t33-fragments-pn-gatt/nothing2.jsonl`](raw/t33-fragments-pn-gatt/nothing2.jsonl)
- [`raw/t33-fragments-pn-gatt/pixel6.jsonl`](raw/t33-fragments-pn-gatt/pixel6.jsonl)
- [`raw/t33-fragments-pn-gatt/run.json`](raw/t33-fragments-pn-gatt/run.json)

### `t33-rekey-ii`

- **Date:** 2026-12-07T21:28:46+01:00
- **Commit:** `811b774da230a1b3accca60e8720a4f032ea05b0`
- **Method:** `python3 tools/lab/lab.py run --scenario link-rekey --devices ip15,ip12mini --profile classical --run-id t33-rekey-ii`; iOS apps built with Xcode 16.4
- **Profile:** `classical`, open mesh, 4200 s per phone

Link details:

- `ip12mini`: rekeys_at_s=[3603]
- `ip15`: rekeys_at_s=[3604]

Launch arguments:

- `ip15`: `scenario=link-rekey role=any peer=ip12mini mesh=lab-t33-rekey-ii profile=classical run=t33-rekey-ii duration=4200`
- `ip12mini`: `scenario=link-rekey role=any peer=ip15 mesh=lab-t33-rekey-ii profile=classical run=t33-rekey-ii duration=4200`

```text
  ip12mini   pass       role=peripheral
  ip15       pass       role=central
result: pass
```

Raw results:

- [`raw/t33-rekey-ii/ip12mini.jsonl.gz`](raw/t33-rekey-ii/ip12mini.jsonl.gz)
- [`raw/t33-rekey-ii/ip15.jsonl.gz`](raw/t33-rekey-ii/ip15.jsonl.gz)
- [`raw/t33-rekey-ii/run.json`](raw/t33-rekey-ii/run.json)

### `t33-coc-pi-2`

- **Date:** 2026-12-07T14:37:16+01:00
- **Commit:** `d1db1d08f043d047fb66a513e4c0671ad92249f5`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel6,ip15 --profile classical --roles central,peripheral --hci-snoop --run-id t33-coc-pi-2`; iOS apps built with Xcode 16.4
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip15`: bearer=L2capCoc opened=2 switched=2
- `pixel6`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel6`: `scenario=link-coc role=central peer=ip15 mesh=lab-t33-coc-pi-2 profile=classical run=t33-coc-pi-2 duration=180 expect=coc`
- `ip15`: `scenario=link-coc role=peripheral peer=pixel6 mesh=lab-t33-coc-pi-2 profile=classical run=t33-coc-pi-2 duration=180 expect=coc`

```text
  ip15       pass       role=peripheral
  pixel6     pass       role=central
result: pass
  pixel6     hci trace: as expected (2 logs, 142229 B)
```

Raw results:

- [`raw/t33-coc-pi-2/ip15.jsonl`](raw/t33-coc-pi-2/ip15.jsonl)
- [`raw/t33-coc-pi-2/pixel6.jsonl`](raw/t33-coc-pi-2/pixel6.jsonl)
- [`raw/t33-coc-pi-2/run.json`](raw/t33-coc-pi-2/run.json)

### `t33-coc-ii`

- **Date:** 2026-12-07T18:24:45+01:00
- **Commit:** `c71c57d2aa911cd9f3597ed9745d71d30ed0024e`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices ip15,ip12mini --profile classical --roles central,peripheral --run-id t33-coc-ii`; iOS apps built with Xcode 16.4
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: bearer=L2capCoc opened=2 switched=2
- `ip15`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `ip15`: `scenario=link-coc role=central peer=ip12mini mesh=lab-t33-coc-ii profile=classical run=t33-coc-ii duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=peripheral peer=ip15 mesh=lab-t33-coc-ii profile=classical run=t33-coc-ii duration=180 expect=coc`

```text
  ip12mini   pass       role=peripheral
  ip15       pass       role=central
result: pass
```

Raw results:

- [`raw/t33-coc-ii/ip12mini.jsonl`](raw/t33-coc-ii/ip12mini.jsonl)
- [`raw/t33-coc-ii/ip15.jsonl`](raw/t33-coc-ii/ip15.jsonl)
- [`raw/t33-coc-ii/run.json`](raw/t33-coc-ii/run.json)

### `t33-coc-p10-2`

- **Date:** 2026-12-07T18:18:16+01:00
- **Commit:** `c71c57d2aa911cd9f3597ed9745d71d30ed0024e`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices p10lite,pixel6 --profile classical --roles central,peripheral --hci-snoop --duration 120 --run-id t33-coc-p10-2`
- **Profile:** `classical`, open mesh, 120 s per phone

Link details:

- `p10lite`: bearer=Gatt opened=1 switched=0
- `pixel6`: bearer=Gatt opened=1 switched=0

Launch arguments:

- `p10lite`: `scenario=link-coc role=central peer=pixel6 mesh=lab-t33-coc-p10-2 profile=classical run=t33-coc-p10-2 duration=120 expect=gatt`
- `pixel6`: `scenario=link-coc role=peripheral peer=p10lite mesh=lab-t33-coc-p10-2 profile=classical run=t33-coc-p10-2 duration=120 expect=gatt`

```text
  p10lite    pass       role=central
  pixel6     pass       role=peripheral
result: pass
  p10lite    hci trace: as expected (1 logs, 182069 B)
  pixel6     hci trace: as expected (2 logs, 5838 B)
```

Raw results:

- [`raw/t33-coc-p10-2/p10lite.jsonl`](raw/t33-coc-p10-2/p10lite.jsonl)
- [`raw/t33-coc-p10-2/pixel6.jsonl`](raw/t33-coc-p10-2/pixel6.jsonl)
- [`raw/t33-coc-p10-2/run.json`](raw/t33-coc-p10-2/run.json)

### `t33-coc-ip-fix`

- **Date:** 2026-12-07T14:25:45+01:00
- **Commit:** `d1db1d08f043d047fb66a513e4c0671ad92249f5`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices ip15,pixel6 --profile classical --roles central,peripheral --hci-snoop --run-id t33-coc-ip-fix`; iOS apps built with Xcode 16.4
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip15`: bearer=L2capCoc opened=2 switched=2
- `pixel6`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `ip15`: `scenario=link-coc role=central peer=pixel6 mesh=lab-t33-coc-ip-fix profile=classical run=t33-coc-ip-fix duration=180 expect=coc`
- `pixel6`: `scenario=link-coc role=peripheral peer=ip15 mesh=lab-t33-coc-ip-fix profile=classical run=t33-coc-ip-fix duration=180 expect=coc`

```text
  ip15       pass       role=central
  pixel6     pass       role=peripheral
result: pass
  pixel6     hci trace: as expected (2 logs, 11812 B)
```

Raw results:

- [`raw/t33-coc-ip-fix/ip15.jsonl`](raw/t33-coc-ip-fix/ip15.jsonl)
- [`raw/t33-coc-ip-fix/pixel6.jsonl`](raw/t33-coc-ip-fix/pixel6.jsonl)
- [`raw/t33-coc-ip-fix/run.json`](raw/t33-coc-ip-fix/run.json)

### `t33-coc-pn-2`

- **Date:** 2026-12-08T12:55:30+01:00
- **Commit:** `345a64a0157f79e8fae340062a3feedd12f0a98e`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel6,nothing2 --profile classical --roles central,peripheral --hci-snoop --run-id t33-coc-pn-2`
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `nothing2`: bearer=L2capCoc opened=2 switched=2
- `pixel6`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel6`: `scenario=link-coc role=central peer=nothing2 mesh=lab-t33-coc-pn-2 profile=classical run=t33-coc-pn-2 duration=180 expect=coc`
- `nothing2`: `scenario=link-coc role=peripheral peer=pixel6 mesh=lab-t33-coc-pn-2 profile=classical run=t33-coc-pn-2 duration=180 expect=coc`

```text
  nothing2   pass       role=peripheral
  pixel6     pass       role=central
result: pass
  pixel6     hci trace: as expected (2 logs, 86374 B)
  nothing2   hci trace: as expected (2 logs, 327860 B)
```

Raw results:

- [`raw/t33-coc-pn-2/nothing2.jsonl`](raw/t33-coc-pn-2/nothing2.jsonl)
- [`raw/t33-coc-pn-2/pixel6.jsonl`](raw/t33-coc-pn-2/pixel6.jsonl)
- [`raw/t33-coc-pn-2/run.json`](raw/t33-coc-pn-2/run.json)

### `t33-phy-p10-2`

- **Date:** 2026-12-07T12:38:19+01:00
- **Commit:** `f11b4837bd275bf69cb1f812462e3cd4878877b2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-phy --devices p10lite,pixel6 --profile classical --roles central,peripheral --hci-snoop --run-id t33-phy-p10-2`
- **Profile:** `classical`, open mesh, 120 s per phone

Link details:

- `p10lite`: phy=None bearer=Gatt mtu=517
- `pixel6`: phy=None bearer=None mtu=None

Launch arguments:

- `p10lite`: `scenario=link-phy role=central peer=pixel6 mesh=lab-t33-phy-p10-2 profile=classical run=t33-phy-p10-2 duration=120`
- `pixel6`: `scenario=link-phy role=peripheral peer=p10lite mesh=lab-t33-phy-p10-2 profile=classical run=t33-phy-p10-2 duration=120`

```text
  p10lite    pass       role=central
  pixel6     pass       role=peripheral
result: pass
  p10lite    hci trace: as expected (1 logs, 160330 B)
```

Raw results:

- [`raw/t33-phy-p10-2/p10lite.jsonl`](raw/t33-phy-p10-2/p10lite.jsonl)
- [`raw/t33-phy-p10-2/pixel6.jsonl`](raw/t33-phy-p10-2/pixel6.jsonl)
- [`raw/t33-phy-p10-2/run.json`](raw/t33-phy-p10-2/run.json)

### `t33-phy-pn`

- **Date:** 2026-12-07T19:33:02+01:00
- **Commit:** `1abd7b367d9c1eced0287ffb5a5979a4b418ffe0`
- **Method:** `python3 tools/lab/lab.py run --scenario link-phy --devices pixel6,nothing2 --profile classical --roles central,peripheral --hci-snoop --run-id t33-phy-pn`
- **Profile:** `classical`, open mesh, 120 s per phone

Link details:

- `nothing2`: phy=Le2M bearer=L2capCoc mtu=517
- `pixel6`: phy=Le2M bearer=L2capCoc mtu=517

Launch arguments:

- `pixel6`: `scenario=link-phy role=central peer=nothing2 mesh=lab-t33-phy-pn profile=classical run=t33-phy-pn duration=120`
- `nothing2`: `scenario=link-phy role=peripheral peer=pixel6 mesh=lab-t33-phy-pn profile=classical run=t33-phy-pn duration=120`

```text
  nothing2   pass       role=peripheral
  pixel6     pass       role=central
result: pass
  pixel6     hci trace: as expected (2 logs, 88141 B)
```

Raw results:

- [`raw/t33-phy-pn/nothing2.jsonl`](raw/t33-phy-pn/nothing2.jsonl)
- [`raw/t33-phy-pn/pixel6.jsonl`](raw/t33-phy-pn/pixel6.jsonl)
- [`raw/t33-phy-pn/run.json`](raw/t33-phy-pn/run.json)

### `t33-credit-ip-4`

- **Date:** 2026-12-08T13:05:30+01:00
- **Commit:** `345a64a0157f79e8fae340062a3feedd12f0a98e`
- **Method:** `python3 tools/lab/lab.py run --scenario link-credit --devices ip15,p10lite --profile classical --roles peripheral,central --run-id t33-credit-ip-4`; iOS apps built with Xcode 16.4
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip15`: granted=524 notifications=519
- `p10lite`: granted=524 notifications=519

Launch arguments:

- `ip15`: `scenario=link-credit role=peripheral peer=p10lite mesh=lab-t33-credit-ip-4 profile=classical run=t33-credit-ip-4 duration=180 bearer=gatt`
- `p10lite`: `scenario=link-credit role=central peer=ip15 mesh=lab-t33-credit-ip-4 profile=classical run=t33-credit-ip-4 duration=180 bearer=gatt`

```text
  ip15       pass       role=peripheral
  p10lite    pass       role=central
result: pass
```

Raw results:

- [`raw/t33-credit-ip-4/ip15.jsonl`](raw/t33-credit-ip-4/ip15.jsonl)
- [`raw/t33-credit-ip-4/p10lite.jsonl`](raw/t33-credit-ip-4/p10lite.jsonl)
- [`raw/t33-credit-ip-4/run.json`](raw/t33-credit-ip-4/run.json)

### `t33-credit-se-2`

- **Date:** 2026-12-07T21:25:19+01:00
- **Commit:** `811b774da230a1b3accca60e8720a4f032ea05b0`
- **Method:** `python3 tools/lab/lab.py run --scenario link-credit --devices se2016,pixel6 --profile classical --roles peripheral,central --run-id t33-credit-se-2`; iOS apps built with Xcode 16.4
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `pixel6`: granted=524 notifications=519
- `se2016`: granted=524 notifications=519

Launch arguments:

- `se2016`: `scenario=link-credit role=peripheral peer=pixel6 mesh=lab-t33-credit-se-2 profile=classical run=t33-credit-se-2 duration=180 bearer=gatt`
- `pixel6`: `scenario=link-credit role=central peer=se2016 mesh=lab-t33-credit-se-2 profile=classical run=t33-credit-se-2 duration=180 bearer=gatt`

```text
  pixel6     pass       role=central
  se2016     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t33-credit-se-2/pixel6.jsonl`](raw/t33-credit-se-2/pixel6.jsonl)
- [`raw/t33-credit-se-2/run.json`](raw/t33-credit-se-2/run.json)
- [`raw/t33-credit-se-2/se2016.jsonl`](raw/t33-credit-se-2/se2016.jsonl)

### `t33-prox-pi-6`

- **Date:** 2026-12-08T10:50:50+01:00
- **Commit:** `b1ea6511959acfa33567c96031cd3d5d5282cace`
- **Method:** `python3 tools/lab/lab.py run --scenario link-proximity --devices pixel6,ip15 --profile classical --run-id t33-prox-pi-6 --no-build`; iOS apps built with Xcode 16.4
- **Profile:** `classical`, open mesh, 320 s per phone

Link details:

- `ip15`: rssi=['-54.68156562408879', '-78.5574147357984', '-90.3620633573668'] buckets=['Immediate', 'Far', 'Far']
- `pixel6`: rssi=['-36.831473577363234', '-61.42747455615554', '-74.20389037818921'] buckets=['Immediate', 'Near', 'Near'] peer_left_after_ms=2076

Launch arguments:

- `pixel6`: `scenario=link-proximity role=any peer=ip15 mesh=lab-t33-prox-pi-6 profile=classical run=t33-prox-pi-6 duration=320`
- `ip15`: `scenario=link-proximity role=any peer=pixel6 mesh=lab-t33-prox-pi-6 profile=classical run=t33-prox-pi-6 duration=320 leaves=1`

```text
  ip15       pass       role=peripheral
  pixel6     pass       role=central
result: pass
```

Raw results:

- [`raw/t33-prox-pi-6/ip15.jsonl`](raw/t33-prox-pi-6/ip15.jsonl)
- [`raw/t33-prox-pi-6/pixel6.jsonl`](raw/t33-prox-pi-6/pixel6.jsonl)
- [`raw/t33-prox-pi-6/run.json`](raw/t33-prox-pi-6/run.json)

### `t33-prox-pn-2`

- **Date:** 2026-12-08T10:56:42+01:00
- **Commit:** `b1ea6511959acfa33567c96031cd3d5d5282cace`
- **Method:** `python3 tools/lab/lab.py run --scenario link-proximity --devices pixel6,nothing2 --profile classical --run-id t33-prox-pn-2 --no-build`
- **Profile:** `classical`, open mesh, 320 s per phone

Link details:

- `nothing2`: rssi=['-68.2737559142769', '-77.65318924501358', '-94.90056037386786'] buckets=['Near', 'Far', 'Far']
- `pixel6`: rssi=['-62.37269979942126', '-70.40784486152052', '-83.81153766134418'] buckets=['Near', 'Near', 'Far'] peer_left_after_ms=1343

Launch arguments:

- `pixel6`: `scenario=link-proximity role=any peer=nothing2 mesh=lab-t33-prox-pn-2 profile=classical run=t33-prox-pn-2 duration=320`
- `nothing2`: `scenario=link-proximity role=any peer=pixel6 mesh=lab-t33-prox-pn-2 profile=classical run=t33-prox-pn-2 duration=320 leaves=1`

```text
  nothing2   pass       role=peripheral
  pixel6     pass       role=central
result: pass
```

Raw results:

- [`raw/t33-prox-pn-2/nothing2.jsonl`](raw/t33-prox-pn-2/nothing2.jsonl)
- [`raw/t33-prox-pn-2/pixel6.jsonl`](raw/t33-prox-pn-2/pixel6.jsonl)
- [`raw/t33-prox-pn-2/run.json`](raw/t33-prox-pn-2/run.json)
