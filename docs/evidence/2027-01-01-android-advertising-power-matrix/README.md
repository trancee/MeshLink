# Lab record `android-advertising-power-matrix`: `link-coc`

- **Date:** 2027-01-01T00:42:02+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`, `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Platform pairs:** android-ios
- **Runs:** 112
- **Result:** fail

Observed on real phones by the lab apps in `labapp/`. Bluetooth addresses are keyed pseudonyms that keep
the 2 address-type bits; the key stays on the lab Mac.

## A/B comparison

Ticket 142's cross-device check of the ADR 0010 amendment of 2026-12-31. Build A is `0d804ce5`, the Android
peripheral advertising at the platform default `TX_POWER_MEDIUM` (−7 dBm); build B is `b5a89a64`, the fix at
`TX_POWER_HIGH` (+1 dBm). Each pair ran `link-coc`, `classical`, 180 s, once per build, the Android phone as
peripheral and the iPhone as central, A and B back to back in alternating order with the apps stopped between.
One reverse control per Android ran build A with the Android as central, where its advertising power plays no
part. The phones stayed in their places on the lab bench. Time is the central's first `LinkOpened` (ML3001)
after its app started; the result is the run's verdict.

| Android | iPhone | A (−7 dBm) | B (+1 dBm) | Control (Android central, A) |
|---|---|---|---|---|
| `a16` | `ip12mini` | 7.3 s (pass) | 3.0 s (pass) | – |
| `a16` | `ip15` | 4.0 s (pass) | 10.1 s (pass) | 3.4 s (pass) |
| `a16` | `ipx` | 3.0 s (pass) | 8.2 s (pass) | – |
| `a16` | `se2016` | 4.9 s (pass) | 6.2 s (pass) | – |
| `a16` | `se2020` | 3.7 s (pass) | 4.0 s (pass) | – |
| `edge30` | `ip12mini` | 14.9 s (pass) | 2.3 s (pass) | – |
| `edge30` | `ip15` | 2.9 s (pass) | 4.2 s (pass) | – |
| `edge30` | `ipx` | 11.4 s (pass) | 8.8 s (pass) | – |
| `edge30` | `se2016` | 28.8 s (pass) | 12.2 s (pass) | no link (fail) |
| `edge30` | `se2020` | 4.1 s (pass) | 5.7 s (pass) | – |
| `mi8` | `ip12mini` | 4.0 s (pass) | 7.3 s (pass) | – |
| `mi8` | `ip15` | 6.6 s (pass) | 6.3 s (pass) | – |
| `mi8` | `ipx` | 3.8 s (pass) | 5.8 s (pass) | – |
| `mi8` | `se2016` | 3.4 s (fail) | 6.7 s (pass) | – |
| `mi8` | `se2020` | 12.2 s (pass) | 4.7 s (pass) | 12.1 s (pass) |
| `nothing2` | `ip12mini` | 4.4 s (pass) | 7.4 s (pass) | 2.8 s (pass) |
| `nothing2` | `ip15` | 2.1 s (pass) | 4.4 s (pass) | – |
| `nothing2` | `ipx` | 3.4 s (pass) | 1.9 s (pass) | – |
| `nothing2` | `se2016` | 1.4 s (pass) | 7.0 s (pass) | – |
| `nothing2` | `se2020` | 6.4 s (pass) | 6.0 s (pass) | – |
| `oneplus6` | `ip12mini` | no link (fail) | no link (fail) | – |
| `oneplus6` | `ip15` | no link (fail) | no link (fail) | – |
| `oneplus6` | `ipx` | no link (fail) | no link (fail) | no link (fail) |
| `oneplus6` | `se2016` | no link (fail) | no link (fail) | – |
| `oneplus6` | `se2020` | no link (fail) | no link (fail) | – |
| `p10lite` | `ip12mini` | no link (fail) | no link (fail) | – |
| `p10lite` | `ip15` | no link (fail) | no link (fail) | 24.0 s (pass) |
| `p10lite` | `ipx` | no link (fail) | no link (fail) | – |
| `p10lite` | `se2016` | no link (fail) | no link (fail) | – |
| `p10lite` | `se2020` | no link (fail) | no link (fail) | – |
| `pixel4a` | `ip12mini` | 5.5 s (pass) | 5.3 s (pass) | – |
| `pixel4a` | `ip15` | 8.3 s (pass) | 7.9 s (pass) | – |
| `pixel4a` | `ipx` | 12.4 s (pass) | 4.9 s (pass) | – |
| `pixel4a` | `se2016` | 6.6 s (pass) | 7.1 s (pass) | – |
| `pixel4a` | `se2020` | 15.3 s (pass) | 8.3 s (pass) | no link (fail) |
| `pixel6` | `ip12mini` | no link (fail) | 6.9 s (fail) | – |
| `pixel7pro` | `ip12mini` | 83.8 s (pass) | 5.4 s (pass) | – |
| `pixel7pro` | `ip15` | 7.9 s (pass) | 5.5 s (pass) | – |
| `pixel7pro` | `ipx` | 9.1 s (pass) | 3.2 s (pass) | 10.3 s (pass) |
| `pixel7pro` | `se2016` | no link (fail) | 2.0 s (pass) | – |
| `pixel7pro` | `se2020` | 12.1 s (pass) | 3.6 s (pass) | – |
| `s10e` | `ip12mini` | 8.8 s (pass) | 7.7 s (pass) | 4.5 s (pass) |
| `s10e` | `ip15` | 2.9 s (pass) | 9.4 s (pass) | – |
| `s10e` | `ipx` | 5.8 s (pass) | 8.0 s (pass) | – |
| `s10e` | `se2016` | 5.2 s (pass) | 10.9 s (pass) | – |
| `s10e` | `se2020` | 4.7 s (pass) | 7.7 s (pass) | – |
| `xiaomi12x` | `ip12mini` | no link (fail) | 4.4 s (pass) | – |
| `xiaomi12x` | `ip15` | 4.7 s (pass) | 3.8 s (pass) | – |
| `xiaomi12x` | `ipx` | 6.3 s (pass) | 12.2 s (pass) | – |
| `xiaomi12x` | `se2016` | 3.0 s (pass) | 11.1 s (pass) | 2.1 s (pass) |
| `xiaomi12x` | `se2020` | 5.0 s (pass) | 2.5 s (pass) | – |

Over the 41 pairs that could link (Pixel 6 control pair plus 8 Androids × 5 iPhones):

| | A (−7 dBm) | B (+1 dBm) |
|---|---|---|
| Median time to first link | 5.8 s | 6.2 s |
| Slowest | no link in 180 s | 12.2 s |
| Pairs over 30 s | 4 | 0 |

- At −7 dBm 4 pairs linked late or never: `pixel6` × `ip12mini`, `pixel7pro` × `se2016` and `xiaomi12x` ×
  `ip12mini` (no link in 180 s), `pixel7pro` × `ip12mini` (84 s). At +1 dBm each linked within 7 s.
- On pairs that linked promptly at −7 dBm, +1 dBm moved the time by −17 to +8 s; a single run per pair can't
  separate that from run-to-run spread.
- Left out: `p10lite` runs Android 8, which can't advertise (ticket 62, decision 3), so it linked only as
  central (control 24.0 s). `oneplus6` linked to no iPhone in any of its 11 runs, in either role (ticket 145).
- Failures with nothing to do with advertising power: the controls `edge30` → `se2016` (ticket 146) and `pixel4a`
  → `se2020` (ticket 147) never linked, and `mi8` × `se2016` at A linked in 3.4 s but its link ended on GATT
  (ticket 148).
- Runs whose setup failed (unsigned or untrusted iPhone apps) were rerun under a `-r2` run id; the record holds
  only runs with a result. `link-coc` records no sightings or diagnostics, so the runs that never linked show
  only that no peer linked.

## Devices

| Alias | Model | OS |
|---|---|---|
| `a16` | SM-A166B | Android 17 (API 37) |
| `ip12mini` | iPhone13,1 | iOS 27.2.1 |
| `ip15` | iPhone15,4 | iOS 17.6.1 |
| `ipx` | iPhone10,6 | iOS 16.7.16 |
| `se2016` | iPhone8,4 | iOS 15.8.8 |
| `se2020` | iPhone12,8 | iOS 18.7.8 |
| `edge30` | motorola edge 30 fusion | Android 14 (API 34) |
| `mi8` | MI 8 | Android 10 (API 29) |
| `nothing2` | A065 | Android 16 (API 36) |
| `oneplus6` | ONEPLUS A6003 | Android 11 (API 30) |
| `p10lite` | WAS-LX1A | Android 8.0.0 (API 26) |
| `pixel4a` | Pixel 4a | Android 13 (API 33) |
| `pixel6` | Pixel 6 | Android 17 (API 37) |
| `pixel7pro` | Pixel 7 Pro | Android 16 (API 36) |
| `s10e` | SM-G970U1 | Android 12 (API 31) |
| `xiaomi12x` | 2112123AG | Android 13 (API 33) |

## Runs

Times are in ms, each on the phone's own monotonic clock: connect is app start to first link, send to
`Sent` and send to `Read` are on the sender (send to `Read` is the round trip to the peer's read receipt),
link to received is on the receiver and includes the peer's own link and send. The phones' clocks are not
synchronized, so one-way latency is not measured.

| Run | Phone | Role | Result | Connect | Send to `Sent` | Send to `Read` | Link to received |
|---|---|---|---|---|---|---|---|
| `t142x-a-a16-ip12mini-r2` | `a16` | peripheral | pass | 7152 | – | – | – |
| `t142x-a-a16-ip12mini-r2` | `ip12mini` | central | pass | 7344 | – | – | – |
| `t142x-a-a16-ip15` | `a16` | peripheral | pass | 5903 | – | – | – |
| `t142x-a-a16-ip15` | `ip15` | central | pass | 3956 | – | – | – |
| `t142x-a-a16-ipx-r2` | `a16` | peripheral | pass | 2718 | – | – | – |
| `t142x-a-a16-ipx-r2` | `ipx` | central | pass | 3008 | – | – | – |
| `t142x-a-a16-se2016-r2` | `a16` | peripheral | pass | 4627 | – | – | – |
| `t142x-a-a16-se2016-r2` | `se2016` | central | pass | 4937 | – | – | – |
| `t142x-a-a16-se2020-r2` | `a16` | peripheral | pass | 3383 | – | – | – |
| `t142x-a-a16-se2020-r2` | `se2020` | central | pass | 3693 | – | – | – |
| `t142x-a-edge30-ip12mini` | `edge30` | peripheral | pass | 14894 | – | – | – |
| `t142x-a-edge30-ip12mini` | `ip12mini` | central | pass | 14859 | – | – | – |
| `t142x-a-edge30-ip15` | `edge30` | peripheral | pass | 2903 | – | – | – |
| `t142x-a-edge30-ip15` | `ip15` | central | pass | 2936 | – | – | – |
| `t142x-a-edge30-ipx` | `edge30` | peripheral | pass | 11459 | – | – | – |
| `t142x-a-edge30-ipx` | `ipx` | central | pass | 11401 | – | – | – |
| `t142x-a-edge30-se2016` | `edge30` | peripheral | pass | 28748 | – | – | – |
| `t142x-a-edge30-se2016` | `se2016` | central | pass | 28814 | – | – | – |
| `t142x-a-edge30-se2020` | `edge30` | peripheral | pass | 4145 | – | – | – |
| `t142x-a-edge30-se2020` | `se2020` | central | pass | 4099 | – | – | – |
| `t142x-a-mi8-ip12mini` | `ip12mini` | central | pass | 4025 | – | – | – |
| `t142x-a-mi8-ip12mini` | `mi8` | peripheral | pass | 3043 | – | – | – |
| `t142x-a-mi8-ip15` | `ip15` | central | pass | 6594 | – | – | – |
| `t142x-a-mi8-ip15` | `mi8` | peripheral | pass | 5591 | – | – | – |
| `t142x-a-mi8-ipx-r2` | `ipx` | central | pass | 3775 | – | – | – |
| `t142x-a-mi8-ipx-r2` | `mi8` | peripheral | pass | 2750 | – | – | – |
| `t142x-a-mi8-se2016-r2` | `mi8` | peripheral | fail | 2396 | – | – | – |
| `t142x-a-mi8-se2016-r2` | `se2016` | central | fail | 3427 | – | – | – |
| `t142x-a-mi8-se2020-r2` | `mi8` | peripheral | pass | 11226 | – | – | – |
| `t142x-a-mi8-se2020-r2` | `se2020` | central | pass | 12196 | – | – | – |
| `t142x-a-nothing2-ip12mini` | `ip12mini` | central | pass | 4397 | – | – | – |
| `t142x-a-nothing2-ip12mini` | `nothing2` | peripheral | pass | 4300 | – | – | – |
| `t142x-a-nothing2-ip15` | `ip15` | central | pass | 2066 | – | – | – |
| `t142x-a-nothing2-ip15` | `nothing2` | peripheral | pass | 1988 | – | – | – |
| `t142x-a-nothing2-ipx-r2` | `ipx` | central | pass | 3368 | – | – | – |
| `t142x-a-nothing2-ipx-r2` | `nothing2` | peripheral | pass | 3416 | – | – | – |
| `t142x-a-nothing2-se2016-r2` | `nothing2` | peripheral | pass | 1474 | – | – | – |
| `t142x-a-nothing2-se2016-r2` | `se2016` | central | pass | 1456 | – | – | – |
| `t142x-a-nothing2-se2020-r2` | `nothing2` | peripheral | pass | 6399 | – | – | – |
| `t142x-a-nothing2-se2020-r2` | `se2020` | central | pass | 6428 | – | – | – |
| `t142x-a-oneplus6-ip12mini` | `ip12mini` | – | fail | – | – | – | – |
| `t142x-a-oneplus6-ip12mini` | `oneplus6` | – | fail | – | – | – | – |
| `t142x-a-oneplus6-ip15` | `ip15` | – | fail | – | – | – | – |
| `t142x-a-oneplus6-ip15` | `oneplus6` | – | fail | – | – | – | – |
| `t142x-a-oneplus6-ipx` | `ipx` | – | fail | – | – | – | – |
| `t142x-a-oneplus6-ipx` | `oneplus6` | – | fail | – | – | – | – |
| `t142x-a-oneplus6-se2016` | `oneplus6` | – | fail | – | – | – | – |
| `t142x-a-oneplus6-se2016` | `se2016` | – | fail | – | – | – | – |
| `t142x-a-oneplus6-se2020` | `oneplus6` | – | fail | – | – | – | – |
| `t142x-a-oneplus6-se2020` | `se2020` | – | fail | – | – | – | – |
| `t142x-a-p10lite-ip12mini` | `ip12mini` | – | fail | – | – | – | – |
| `t142x-a-p10lite-ip12mini` | `p10lite` | – | fail | – | – | – | – |
| `t142x-a-p10lite-ip15` | `ip15` | – | fail | – | – | – | – |
| `t142x-a-p10lite-ip15` | `p10lite` | – | fail | – | – | – | – |
| `t142x-a-p10lite-ipx` | `ipx` | – | fail | – | – | – | – |
| `t142x-a-p10lite-ipx` | `p10lite` | – | fail | – | – | – | – |
| `t142x-a-p10lite-se2016` | `p10lite` | – | fail | – | – | – | – |
| `t142x-a-p10lite-se2016` | `se2016` | – | fail | – | – | – | – |
| `t142x-a-p10lite-se2020` | `p10lite` | – | fail | – | – | – | – |
| `t142x-a-p10lite-se2020` | `se2020` | – | fail | – | – | – | – |
| `t142x-a-pixel4a-ip12mini` | `ip12mini` | central | pass | 5452 | – | – | – |
| `t142x-a-pixel4a-ip12mini` | `pixel4a` | peripheral | pass | 5163 | – | – | – |
| `t142x-a-pixel4a-ip15` | `ip15` | central | pass | 8259 | – | – | – |
| `t142x-a-pixel4a-ip15` | `pixel4a` | peripheral | pass | 7881 | – | – | – |
| `t142x-a-pixel4a-ipx` | `ipx` | central | pass | 12363 | – | – | – |
| `t142x-a-pixel4a-ipx` | `pixel4a` | peripheral | pass | 12062 | – | – | – |
| `t142x-a-pixel4a-se2016` | `pixel4a` | peripheral | pass | 6389 | – | – | – |
| `t142x-a-pixel4a-se2016` | `se2016` | central | pass | 6618 | – | – | – |
| `t142x-a-pixel4a-se2020` | `pixel4a` | peripheral | pass | 15053 | – | – | – |
| `t142x-a-pixel4a-se2020` | `se2020` | central | pass | 15342 | – | – | – |
| `t142x-a-pixel6-ip12mini` | `ip12mini` | – | fail | – | – | – | – |
| `t142x-a-pixel6-ip12mini` | `pixel6` | – | fail | – | – | – | – |
| `t142x-a-pixel7pro-ip12mini` | `ip12mini` | central | pass | 83790 | – | – | – |
| `t142x-a-pixel7pro-ip12mini` | `pixel7pro` | peripheral | pass | 83774 | – | – | – |
| `t142x-a-pixel7pro-ip15` | `ip15` | central | pass | 7883 | – | – | – |
| `t142x-a-pixel7pro-ip15` | `pixel7pro` | peripheral | pass | 8659 | – | – | – |
| `t142x-a-pixel7pro-ipx` | `ipx` | central | pass | 9063 | – | – | – |
| `t142x-a-pixel7pro-ipx` | `pixel7pro` | peripheral | pass | 9040 | – | – | – |
| `t142x-a-pixel7pro-se2016` | `pixel7pro` | – | fail | – | – | – | – |
| `t142x-a-pixel7pro-se2016` | `se2016` | – | fail | – | – | – | – |
| `t142x-a-pixel7pro-se2020` | `pixel7pro` | peripheral | pass | 12490 | – | – | – |
| `t142x-a-pixel7pro-se2020` | `se2020` | central | pass | 12141 | – | – | – |
| `t142x-a-s10e-ip12mini` | `ip12mini` | central | pass | 8784 | – | – | – |
| `t142x-a-s10e-ip12mini` | `s10e` | peripheral | pass | 8578 | – | – | – |
| `t142x-a-s10e-ip15` | `ip15` | central | pass | 2944 | – | – | – |
| `t142x-a-s10e-ip15` | `s10e` | peripheral | pass | 2699 | – | – | – |
| `t142x-a-s10e-ipx` | `ipx` | central | pass | 5762 | – | – | – |
| `t142x-a-s10e-ipx` | `s10e` | peripheral | pass | 5600 | – | – | – |
| `t142x-a-s10e-se2016` | `s10e` | peripheral | pass | 4930 | – | – | – |
| `t142x-a-s10e-se2016` | `se2016` | central | pass | 5211 | – | – | – |
| `t142x-a-s10e-se2020` | `s10e` | peripheral | pass | 4478 | – | – | – |
| `t142x-a-s10e-se2020` | `se2020` | central | pass | 4726 | – | – | – |
| `t142x-a-xiaomi12x-ip12mini` | `ip12mini` | – | fail | – | – | – | – |
| `t142x-a-xiaomi12x-ip12mini` | `xiaomi12x` | – | fail | – | – | – | – |
| `t142x-a-xiaomi12x-ip15` | `ip15` | central | pass | 4713 | – | – | – |
| `t142x-a-xiaomi12x-ip15` | `xiaomi12x` | peripheral | pass | 4548 | – | – | – |
| `t142x-a-xiaomi12x-ipx` | `ipx` | central | pass | 6284 | – | – | – |
| `t142x-a-xiaomi12x-ipx` | `xiaomi12x` | peripheral | pass | 6122 | – | – | – |
| `t142x-a-xiaomi12x-se2016` | `se2016` | central | pass | 3010 | – | – | – |
| `t142x-a-xiaomi12x-se2016` | `xiaomi12x` | peripheral | pass | 2769 | – | – | – |
| `t142x-a-xiaomi12x-se2020` | `se2020` | central | pass | 4994 | – | – | – |
| `t142x-a-xiaomi12x-se2020` | `xiaomi12x` | peripheral | pass | 4916 | – | – | – |
| `t142x-b-a16-ip12mini` | `a16` | peripheral | pass | 2819 | – | – | – |
| `t142x-b-a16-ip12mini` | `ip12mini` | central | pass | 3042 | – | – | – |
| `t142x-b-a16-ip15` | `a16` | peripheral | pass | 9744 | – | – | – |
| `t142x-b-a16-ip15` | `ip15` | central | pass | 10132 | – | – | – |
| `t142x-b-a16-ipx-r2` | `a16` | peripheral | pass | 7949 | – | – | – |
| `t142x-b-a16-ipx-r2` | `ipx` | central | pass | 8155 | – | – | – |
| `t142x-b-a16-se2016-r2` | `a16` | peripheral | pass | 5805 | – | – | – |
| `t142x-b-a16-se2016-r2` | `se2016` | central | pass | 6169 | – | – | – |
| `t142x-b-a16-se2020-r2` | `a16` | peripheral | pass | 3636 | – | – | – |
| `t142x-b-a16-se2020-r2` | `se2020` | central | pass | 3997 | – | – | – |
| `t142x-b-edge30-ip12mini` | `edge30` | peripheral | pass | 2317 | – | – | – |
| `t142x-b-edge30-ip12mini` | `ip12mini` | central | pass | 2300 | – | – | – |
| `t142x-b-edge30-ip15` | `edge30` | peripheral | pass | 4116 | – | – | – |
| `t142x-b-edge30-ip15` | `ip15` | central | pass | 4159 | – | – | – |
| `t142x-b-edge30-ipx` | `edge30` | peripheral | pass | 8905 | – | – | – |
| `t142x-b-edge30-ipx` | `ipx` | central | pass | 8834 | – | – | – |
| `t142x-b-edge30-se2016` | `edge30` | peripheral | pass | 12124 | – | – | – |
| `t142x-b-edge30-se2016` | `se2016` | central | pass | 12163 | – | – | – |
| `t142x-b-edge30-se2020` | `edge30` | peripheral | pass | 5751 | – | – | – |
| `t142x-b-edge30-se2020` | `se2020` | central | pass | 5697 | – | – | – |
| `t142x-b-mi8-ip12mini` | `ip12mini` | central | pass | 7280 | – | – | – |
| `t142x-b-mi8-ip12mini` | `mi8` | peripheral | pass | 6343 | – | – | – |
| `t142x-b-mi8-ip15` | `ip15` | central | pass | 6280 | – | – | – |
| `t142x-b-mi8-ip15` | `mi8` | peripheral | pass | 5254 | – | – | – |
| `t142x-b-mi8-ipx-r2` | `ipx` | central | pass | 5799 | – | – | – |
| `t142x-b-mi8-ipx-r2` | `mi8` | peripheral | pass | 4844 | – | – | – |
| `t142x-b-mi8-se2016-r2` | `mi8` | peripheral | pass | 5705 | – | – | – |
| `t142x-b-mi8-se2016-r2` | `se2016` | central | pass | 6724 | – | – | – |
| `t142x-b-mi8-se2020-r2` | `mi8` | peripheral | pass | 3788 | – | – | – |
| `t142x-b-mi8-se2020-r2` | `se2020` | central | pass | 4695 | – | – | – |
| `t142x-b-nothing2-ip12mini` | `ip12mini` | central | pass | 7454 | – | – | – |
| `t142x-b-nothing2-ip12mini` | `nothing2` | peripheral | pass | 7507 | – | – | – |
| `t142x-b-nothing2-ip15` | `ip15` | central | pass | 4360 | – | – | – |
| `t142x-b-nothing2-ip15` | `nothing2` | peripheral | pass | 4346 | – | – | – |
| `t142x-b-nothing2-ipx-r2` | `ipx` | central | pass | 1855 | – | – | – |
| `t142x-b-nothing2-ipx-r2` | `nothing2` | peripheral | pass | 1952 | – | – | – |
| `t142x-b-nothing2-se2016-r2` | `nothing2` | peripheral | pass | 7004 | – | – | – |
| `t142x-b-nothing2-se2016-r2` | `se2016` | central | pass | 7041 | – | – | – |
| `t142x-b-nothing2-se2020-r2` | `nothing2` | peripheral | pass | 5980 | – | – | – |
| `t142x-b-nothing2-se2020-r2` | `se2020` | central | pass | 6002 | – | – | – |
| `t142x-b-oneplus6-ip12mini` | `ip12mini` | – | fail | – | – | – | – |
| `t142x-b-oneplus6-ip12mini` | `oneplus6` | – | fail | – | – | – | – |
| `t142x-b-oneplus6-ip15` | `ip15` | – | fail | – | – | – | – |
| `t142x-b-oneplus6-ip15` | `oneplus6` | – | fail | – | – | – | – |
| `t142x-b-oneplus6-ipx` | `ipx` | – | fail | – | – | – | – |
| `t142x-b-oneplus6-ipx` | `oneplus6` | – | fail | – | – | – | – |
| `t142x-b-oneplus6-se2016` | `oneplus6` | – | fail | – | – | – | – |
| `t142x-b-oneplus6-se2016` | `se2016` | – | fail | – | – | – | – |
| `t142x-b-oneplus6-se2020` | `oneplus6` | – | fail | – | – | – | – |
| `t142x-b-oneplus6-se2020` | `se2020` | – | fail | – | – | – | – |
| `t142x-b-p10lite-ip12mini` | `ip12mini` | – | fail | – | – | – | – |
| `t142x-b-p10lite-ip12mini` | `p10lite` | – | fail | – | – | – | – |
| `t142x-b-p10lite-ip15` | `ip15` | – | fail | – | – | – | – |
| `t142x-b-p10lite-ip15` | `p10lite` | – | fail | – | – | – | – |
| `t142x-b-p10lite-ipx` | `ipx` | – | fail | – | – | – | – |
| `t142x-b-p10lite-ipx` | `p10lite` | – | fail | – | – | – | – |
| `t142x-b-p10lite-se2016` | `p10lite` | – | fail | – | – | – | – |
| `t142x-b-p10lite-se2016` | `se2016` | – | fail | – | – | – | – |
| `t142x-b-p10lite-se2020` | `p10lite` | – | fail | – | – | – | – |
| `t142x-b-p10lite-se2020` | `se2020` | – | fail | – | – | – | – |
| `t142x-b-pixel4a-ip12mini` | `ip12mini` | central | pass | 5315 | – | – | – |
| `t142x-b-pixel4a-ip12mini` | `pixel4a` | peripheral | pass | 5061 | – | – | – |
| `t142x-b-pixel4a-ip15` | `ip15` | central | pass | 7925 | – | – | – |
| `t142x-b-pixel4a-ip15` | `pixel4a` | peripheral | pass | 7618 | – | – | – |
| `t142x-b-pixel4a-ipx` | `ipx` | central | pass | 4915 | – | – | – |
| `t142x-b-pixel4a-ipx` | `pixel4a` | peripheral | pass | 4583 | – | – | – |
| `t142x-b-pixel4a-se2016` | `pixel4a` | peripheral | pass | 6814 | – | – | – |
| `t142x-b-pixel4a-se2016` | `se2016` | central | pass | 7149 | – | – | – |
| `t142x-b-pixel4a-se2020` | `pixel4a` | peripheral | pass | 8060 | – | – | – |
| `t142x-b-pixel4a-se2020` | `se2020` | central | pass | 8312 | – | – | – |
| `t142x-b-pixel6-ip12mini` | `ip12mini` | central | fail | 6892 | – | – | – |
| `t142x-b-pixel6-ip12mini` | `pixel6` | peripheral | fail | 6794 | – | – | – |
| `t142x-b-pixel7pro-ip12mini` | `ip12mini` | central | pass | 5400 | – | – | – |
| `t142x-b-pixel7pro-ip12mini` | `pixel7pro` | peripheral | pass | 5396 | – | – | – |
| `t142x-b-pixel7pro-ip15` | `ip15` | central | pass | 5484 | – | – | – |
| `t142x-b-pixel7pro-ip15` | `pixel7pro` | peripheral | pass | 5436 | – | – | – |
| `t142x-b-pixel7pro-ipx` | `ipx` | central | pass | 3205 | – | – | – |
| `t142x-b-pixel7pro-ipx` | `pixel7pro` | peripheral | pass | 3238 | – | – | – |
| `t142x-b-pixel7pro-se2016` | `pixel7pro` | peripheral | pass | 2010 | – | – | – |
| `t142x-b-pixel7pro-se2016` | `se2016` | central | pass | 2041 | – | – | – |
| `t142x-b-pixel7pro-se2020` | `pixel7pro` | peripheral | pass | 3491 | – | – | – |
| `t142x-b-pixel7pro-se2020` | `se2020` | central | pass | 3556 | – | – | – |
| `t142x-b-s10e-ip12mini` | `ip12mini` | central | pass | 7727 | – | – | – |
| `t142x-b-s10e-ip12mini` | `s10e` | peripheral | pass | 7544 | – | – | – |
| `t142x-b-s10e-ip15` | `ip15` | central | pass | 9359 | – | – | – |
| `t142x-b-s10e-ip15` | `s10e` | peripheral | pass | 9071 | – | – | – |
| `t142x-b-s10e-ipx` | `ipx` | central | pass | 7954 | – | – | – |
| `t142x-b-s10e-ipx` | `s10e` | peripheral | pass | 7853 | – | – | – |
| `t142x-b-s10e-se2016` | `s10e` | peripheral | pass | 10662 | – | – | – |
| `t142x-b-s10e-se2016` | `se2016` | central | pass | 10899 | – | – | – |
| `t142x-b-s10e-se2020` | `s10e` | peripheral | pass | 7510 | – | – | – |
| `t142x-b-s10e-se2020` | `se2020` | central | pass | 7659 | – | – | – |
| `t142x-b-xiaomi12x-ip12mini` | `ip12mini` | central | pass | 4449 | – | – | – |
| `t142x-b-xiaomi12x-ip12mini` | `xiaomi12x` | peripheral | pass | 4332 | – | – | – |
| `t142x-b-xiaomi12x-ip15` | `ip15` | central | pass | 3757 | – | – | – |
| `t142x-b-xiaomi12x-ip15` | `xiaomi12x` | peripheral | pass | 3511 | – | – | – |
| `t142x-b-xiaomi12x-ipx` | `ipx` | central | pass | 12194 | – | – | – |
| `t142x-b-xiaomi12x-ipx` | `xiaomi12x` | peripheral | pass | 12000 | – | – | – |
| `t142x-b-xiaomi12x-se2016` | `se2016` | central | pass | 11090 | – | – | – |
| `t142x-b-xiaomi12x-se2016` | `xiaomi12x` | peripheral | pass | 10869 | – | – | – |
| `t142x-b-xiaomi12x-se2020` | `se2020` | central | pass | 2546 | – | – | – |
| `t142x-b-xiaomi12x-se2020` | `xiaomi12x` | peripheral | pass | 2396 | – | – | – |
| `t142x-ctl-a16-ip15` | `a16` | central | pass | 3403 | – | – | – |
| `t142x-ctl-a16-ip15` | `ip15` | peripheral | pass | 3429 | – | – | – |
| `t142x-ctl-edge30-se2016` | `edge30` | – | fail | – | – | – | – |
| `t142x-ctl-edge30-se2016` | `se2016` | – | fail | – | – | – | – |
| `t142x-ctl-mi8-se2020-r2` | `mi8` | central | pass | 12115 | – | – | – |
| `t142x-ctl-mi8-se2020-r2` | `se2020` | peripheral | pass | 12945 | – | – | – |
| `t142x-ctl-nothing2-ip12mini` | `ip12mini` | peripheral | pass | 2763 | – | – | – |
| `t142x-ctl-nothing2-ip12mini` | `nothing2` | central | pass | 2839 | – | – | – |
| `t142x-ctl-oneplus6-ipx` | `ipx` | – | fail | – | – | – | – |
| `t142x-ctl-oneplus6-ipx` | `oneplus6` | – | fail | – | – | – | – |
| `t142x-ctl-p10lite-ip15` | `ip15` | peripheral | pass | 24028 | – | – | – |
| `t142x-ctl-p10lite-ip15` | `p10lite` | central | pass | 24044 | – | – | – |
| `t142x-ctl-pixel4a-se2020` | `pixel4a` | – | fail | – | – | – | – |
| `t142x-ctl-pixel4a-se2020` | `se2020` | – | fail | – | – | – | – |
| `t142x-ctl-pixel7pro-ipx` | `ipx` | peripheral | pass | 10215 | – | – | – |
| `t142x-ctl-pixel7pro-ipx` | `pixel7pro` | central | pass | 10286 | – | – | – |
| `t142x-ctl-s10e-ip12mini` | `ip12mini` | peripheral | pass | 4683 | – | – | – |
| `t142x-ctl-s10e-ip12mini` | `s10e` | central | pass | 4565 | – | – | – |
| `t142x-ctl-xiaomi12x-se2016` | `se2016` | peripheral | pass | 2278 | – | – | – |
| `t142x-ctl-xiaomi12x-se2016` | `xiaomi12x` | central | pass | 2151 | – | – | – |

## Identity across relaunches

Each run relaunches the apps. A phone's NodeId is the one its partner recorded on linking, or in a mesh line
the one it recorded for itself.

| Phone | NodeIds seen | Across runs |
|---|---|---|
| `a16` | `62e6bf89a6cd2936` | same |
| `ip12mini` | `dd64e167f1f78232` | same |
| `ip15` | `58e7d1351c54870d` | same |
| `ipx` | `05a64e1ea55e4072` | same |
| `se2016` | `b763df2b3c763e22` | same |
| `se2020` | `a163def748a81f6a` | same |
| `edge30` | `e3a1a1c18cdceb37` | same |
| `mi8` | `3e52a667ba8df0bf` | same |
| `nothing2` | `b1114649dab98256` | same |
| `oneplus6` |  | changed |
| `p10lite` | `cc1195b2ac49c1b5` | same |
| `pixel4a` | `8b85b21b85270c34` | same |
| `pixel6` | `4568b8b286e5f544` | same |
| `pixel7pro` | `d32669864707bbae` | same |
| `s10e` | `8f7e502141cebee7` | same |
| `xiaomi12x` | `097fdddc60a00df6` | same |

## Run details

### `t142x-a-a16-ip12mini-r2`

- **Date:** 2027-01-01T00:42:02+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices a16,ip12mini --profile classical --roles peripheral,central --run-id t142x-a-a16-ip12mini-r2`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `a16`: bearer=L2capCoc opened=2 switched=2
- `ip12mini`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `a16`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142x-a-a16-ip12mini-r2 profile=classical run=t142x-a-a16-ip12mini-r2 duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=central peer=a16 mesh=lab-t142x-a-a16-ip12mini-r2 profile=classical run=t142x-a-a16-ip12mini-r2 duration=180 expect=coc`

```text
  a16        pass       role=peripheral
  ip12mini   pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-a-a16-ip12mini-r2/a16.jsonl`](raw/t142x-a-a16-ip12mini-r2/a16.jsonl)
- [`raw/t142x-a-a16-ip12mini-r2/ip12mini.jsonl`](raw/t142x-a-a16-ip12mini-r2/ip12mini.jsonl)
- [`raw/t142x-a-a16-ip12mini-r2/run.json`](raw/t142x-a-a16-ip12mini-r2/run.json)

### `t142x-a-a16-ip15`

- **Date:** 2026-12-31T19:18:49+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices a16,ip15 --profile classical --roles peripheral,central --run-id t142x-a-a16-ip15`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `a16`: bearer=L2capCoc opened=2 switched=2
- `ip15`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `a16`: `scenario=link-coc role=peripheral peer=ip15 mesh=lab-t142x-a-a16-ip15 profile=classical run=t142x-a-a16-ip15 duration=180 expect=coc`
- `ip15`: `scenario=link-coc role=central peer=a16 mesh=lab-t142x-a-a16-ip15 profile=classical run=t142x-a-a16-ip15 duration=180 expect=coc`

```text
  a16        pass       role=peripheral
  ip15       pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-a-a16-ip15/a16.jsonl`](raw/t142x-a-a16-ip15/a16.jsonl)
- [`raw/t142x-a-a16-ip15/ip15.jsonl`](raw/t142x-a-a16-ip15/ip15.jsonl)
- [`raw/t142x-a-a16-ip15/run.json`](raw/t142x-a-a16-ip15/run.json)

### `t142x-a-a16-ipx-r2`

- **Date:** 2027-01-01T00:48:39+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices a16,ipx --profile classical --roles peripheral,central --run-id t142x-a-a16-ipx-r2`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `a16`: bearer=L2capCoc opened=2 switched=2
- `ipx`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `a16`: `scenario=link-coc role=peripheral peer=ipx mesh=lab-t142x-a-a16-ipx-r2 profile=classical run=t142x-a-a16-ipx-r2 duration=180 expect=coc`
- `ipx`: `scenario=link-coc role=central peer=a16 mesh=lab-t142x-a-a16-ipx-r2 profile=classical run=t142x-a-a16-ipx-r2 duration=180 expect=coc`

```text
  a16        pass       role=peripheral
  ipx        pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-a-a16-ipx-r2/a16.jsonl`](raw/t142x-a-a16-ipx-r2/a16.jsonl)
- [`raw/t142x-a-a16-ipx-r2/ipx.jsonl`](raw/t142x-a-a16-ipx-r2/ipx.jsonl)
- [`raw/t142x-a-a16-ipx-r2/run.json`](raw/t142x-a-a16-ipx-r2/run.json)

### `t142x-a-a16-se2016-r2`

- **Date:** 2027-01-01T00:51:59+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices a16,se2016 --profile classical --roles peripheral,central --run-id t142x-a-a16-se2016-r2`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `a16`: bearer=L2capCoc opened=2 switched=2
- `se2016`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `a16`: `scenario=link-coc role=peripheral peer=se2016 mesh=lab-t142x-a-a16-se2016-r2 profile=classical run=t142x-a-a16-se2016-r2 duration=180 expect=coc`
- `se2016`: `scenario=link-coc role=central peer=a16 mesh=lab-t142x-a-a16-se2016-r2 profile=classical run=t142x-a-a16-se2016-r2 duration=180 expect=coc`

```text
  a16        pass       role=peripheral
  se2016     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-a-a16-se2016-r2/a16.jsonl`](raw/t142x-a-a16-se2016-r2/a16.jsonl)
- [`raw/t142x-a-a16-se2016-r2/run.json`](raw/t142x-a-a16-se2016-r2/run.json)
- [`raw/t142x-a-a16-se2016-r2/se2016.jsonl`](raw/t142x-a-a16-se2016-r2/se2016.jsonl)

### `t142x-a-a16-se2020-r2`

- **Date:** 2027-01-01T00:38:46+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices a16,se2020 --profile classical --roles peripheral,central --run-id t142x-a-a16-se2020-r2`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `a16`: bearer=L2capCoc opened=2 switched=2
- `se2020`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `a16`: `scenario=link-coc role=peripheral peer=se2020 mesh=lab-t142x-a-a16-se2020-r2 profile=classical run=t142x-a-a16-se2020-r2 duration=180 expect=coc`
- `se2020`: `scenario=link-coc role=central peer=a16 mesh=lab-t142x-a-a16-se2020-r2 profile=classical run=t142x-a-a16-se2020-r2 duration=180 expect=coc`

```text
  a16        pass       role=peripheral
  se2020     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-a-a16-se2020-r2/a16.jsonl`](raw/t142x-a-a16-se2020-r2/a16.jsonl)
- [`raw/t142x-a-a16-se2020-r2/run.json`](raw/t142x-a-a16-se2020-r2/run.json)
- [`raw/t142x-a-a16-se2020-r2/se2020.jsonl`](raw/t142x-a-a16-se2020-r2/se2020.jsonl)

### `t142x-a-edge30-ip12mini`

- **Date:** 2026-12-31T21:06:25+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices edge30,ip12mini --profile classical --roles peripheral,central --run-id t142x-a-edge30-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `edge30`: bearer=L2capCoc opened=2 switched=2
- `ip12mini`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `edge30`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142x-a-edge30-ip12mini profile=classical run=t142x-a-edge30-ip12mini duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=central peer=edge30 mesh=lab-t142x-a-edge30-ip12mini profile=classical run=t142x-a-edge30-ip12mini duration=180 expect=coc`

```text
  edge30     pass       role=peripheral
  ip12mini   pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-a-edge30-ip12mini/edge30.jsonl`](raw/t142x-a-edge30-ip12mini/edge30.jsonl)
- [`raw/t142x-a-edge30-ip12mini/ip12mini.jsonl`](raw/t142x-a-edge30-ip12mini/ip12mini.jsonl)
- [`raw/t142x-a-edge30-ip12mini/run.json`](raw/t142x-a-edge30-ip12mini/run.json)

### `t142x-a-edge30-ip15`

- **Date:** 2026-12-31T20:53:16+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices edge30,ip15 --profile classical --roles peripheral,central --run-id t142x-a-edge30-ip15`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `edge30`: bearer=L2capCoc opened=2 switched=2
- `ip15`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `edge30`: `scenario=link-coc role=peripheral peer=ip15 mesh=lab-t142x-a-edge30-ip15 profile=classical run=t142x-a-edge30-ip15 duration=180 expect=coc`
- `ip15`: `scenario=link-coc role=central peer=edge30 mesh=lab-t142x-a-edge30-ip15 profile=classical run=t142x-a-edge30-ip15 duration=180 expect=coc`

```text
  edge30     pass       role=peripheral
  ip15       pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-a-edge30-ip15/edge30.jsonl`](raw/t142x-a-edge30-ip15/edge30.jsonl)
- [`raw/t142x-a-edge30-ip15/ip15.jsonl`](raw/t142x-a-edge30-ip15/ip15.jsonl)
- [`raw/t142x-a-edge30-ip15/run.json`](raw/t142x-a-edge30-ip15/run.json)

### `t142x-a-edge30-ipx`

- **Date:** 2026-12-31T21:16:24+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices edge30,ipx --profile classical --roles peripheral,central --run-id t142x-a-edge30-ipx`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `edge30`: bearer=L2capCoc opened=2 switched=2
- `ipx`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `edge30`: `scenario=link-coc role=peripheral peer=ipx mesh=lab-t142x-a-edge30-ipx profile=classical run=t142x-a-edge30-ipx duration=180 expect=coc`
- `ipx`: `scenario=link-coc role=central peer=edge30 mesh=lab-t142x-a-edge30-ipx profile=classical run=t142x-a-edge30-ipx duration=180 expect=coc`

```text
  edge30     pass       role=peripheral
  ipx        pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-a-edge30-ipx/edge30.jsonl`](raw/t142x-a-edge30-ipx/edge30.jsonl)
- [`raw/t142x-a-edge30-ipx/ipx.jsonl`](raw/t142x-a-edge30-ipx/ipx.jsonl)
- [`raw/t142x-a-edge30-ipx/run.json`](raw/t142x-a-edge30-ipx/run.json)

### `t142x-a-edge30-se2016`

- **Date:** 2026-12-31T21:19:44+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices edge30,se2016 --profile classical --roles peripheral,central --run-id t142x-a-edge30-se2016`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `edge30`: bearer=L2capCoc opened=2 switched=2
- `se2016`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `edge30`: `scenario=link-coc role=peripheral peer=se2016 mesh=lab-t142x-a-edge30-se2016 profile=classical run=t142x-a-edge30-se2016 duration=180 expect=coc`
- `se2016`: `scenario=link-coc role=central peer=edge30 mesh=lab-t142x-a-edge30-se2016 profile=classical run=t142x-a-edge30-se2016 duration=180 expect=coc`

```text
  edge30     pass       role=peripheral
  se2016     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-a-edge30-se2016/edge30.jsonl`](raw/t142x-a-edge30-se2016/edge30.jsonl)
- [`raw/t142x-a-edge30-se2016/run.json`](raw/t142x-a-edge30-se2016/run.json)
- [`raw/t142x-a-edge30-se2016/se2016.jsonl`](raw/t142x-a-edge30-se2016/se2016.jsonl)

### `t142x-a-edge30-se2020`

- **Date:** 2026-12-31T21:03:08+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices edge30,se2020 --profile classical --roles peripheral,central --run-id t142x-a-edge30-se2020`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `edge30`: bearer=L2capCoc opened=2 switched=2
- `se2020`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `edge30`: `scenario=link-coc role=peripheral peer=se2020 mesh=lab-t142x-a-edge30-se2020 profile=classical run=t142x-a-edge30-se2020 duration=180 expect=coc`
- `se2020`: `scenario=link-coc role=central peer=edge30 mesh=lab-t142x-a-edge30-se2020 profile=classical run=t142x-a-edge30-se2020 duration=180 expect=coc`

```text
  edge30     pass       role=peripheral
  se2020     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-a-edge30-se2020/edge30.jsonl`](raw/t142x-a-edge30-se2020/edge30.jsonl)
- [`raw/t142x-a-edge30-se2020/run.json`](raw/t142x-a-edge30-se2020/run.json)
- [`raw/t142x-a-edge30-se2020/se2020.jsonl`](raw/t142x-a-edge30-se2020/se2020.jsonl)

### `t142x-a-mi8-ip12mini`

- **Date:** 2026-12-31T19:54:36+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices mi8,ip12mini --profile classical --roles peripheral,central --run-id t142x-a-mi8-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: bearer=L2capCoc opened=2 switched=2
- `mi8`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `mi8`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142x-a-mi8-ip12mini profile=classical run=t142x-a-mi8-ip12mini duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=central peer=mi8 mesh=lab-t142x-a-mi8-ip12mini profile=classical run=t142x-a-mi8-ip12mini duration=180 expect=coc`

```text
  ip12mini   pass       role=central
  mi8        pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-a-mi8-ip12mini/ip12mini.jsonl`](raw/t142x-a-mi8-ip12mini/ip12mini.jsonl)
- [`raw/t142x-a-mi8-ip12mini/mi8.jsonl`](raw/t142x-a-mi8-ip12mini/mi8.jsonl)
- [`raw/t142x-a-mi8-ip12mini/run.json`](raw/t142x-a-mi8-ip12mini/run.json)

### `t142x-a-mi8-ip15`

- **Date:** 2026-12-31T19:47:24+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices mi8,ip15 --profile classical --roles peripheral,central --run-id t142x-a-mi8-ip15`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip15`: bearer=L2capCoc opened=2 switched=2
- `mi8`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `mi8`: `scenario=link-coc role=peripheral peer=ip15 mesh=lab-t142x-a-mi8-ip15 profile=classical run=t142x-a-mi8-ip15 duration=180 expect=coc`
- `ip15`: `scenario=link-coc role=central peer=mi8 mesh=lab-t142x-a-mi8-ip15 profile=classical run=t142x-a-mi8-ip15 duration=180 expect=coc`

```text
  ip15       pass       role=central
  mi8        pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-a-mi8-ip15/ip15.jsonl`](raw/t142x-a-mi8-ip15/ip15.jsonl)
- [`raw/t142x-a-mi8-ip15/mi8.jsonl`](raw/t142x-a-mi8-ip15/mi8.jsonl)
- [`raw/t142x-a-mi8-ip15/run.json`](raw/t142x-a-mi8-ip15/run.json)

### `t142x-a-mi8-ipx-r2`

- **Date:** 2027-01-01T01:05:06+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices mi8,ipx --profile classical --roles peripheral,central --run-id t142x-a-mi8-ipx-r2`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ipx`: bearer=L2capCoc opened=2 switched=2
- `mi8`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `mi8`: `scenario=link-coc role=peripheral peer=ipx mesh=lab-t142x-a-mi8-ipx-r2 profile=classical run=t142x-a-mi8-ipx-r2 duration=180 expect=coc`
- `ipx`: `scenario=link-coc role=central peer=mi8 mesh=lab-t142x-a-mi8-ipx-r2 profile=classical run=t142x-a-mi8-ipx-r2 duration=180 expect=coc`

```text
  ipx        pass       role=central
  mi8        pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-a-mi8-ipx-r2/ipx.jsonl`](raw/t142x-a-mi8-ipx-r2/ipx.jsonl)
- [`raw/t142x-a-mi8-ipx-r2/mi8.jsonl`](raw/t142x-a-mi8-ipx-r2/mi8.jsonl)
- [`raw/t142x-a-mi8-ipx-r2/run.json`](raw/t142x-a-mi8-ipx-r2/run.json)

### `t142x-a-mi8-se2016-r2`

- **Date:** 2027-01-01T01:15:04+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices mi8,se2016 --profile classical --roles peripheral,central --run-id t142x-a-mi8-se2016-r2`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `mi8`: bearer=Gatt opened=2 switched=1
- `se2016`: bearer=Gatt opened=2 switched=1

Launch arguments:

- `mi8`: `scenario=link-coc role=peripheral peer=se2016 mesh=lab-t142x-a-mi8-se2016-r2 profile=classical run=t142x-a-mi8-se2016-r2 duration=180 expect=coc`
- `se2016`: `scenario=link-coc role=central peer=mi8 mesh=lab-t142x-a-mi8-se2016-r2 profile=classical run=t142x-a-mi8-se2016-r2 duration=180 expect=coc`

```text
  mi8        fail       role=peripheral 1 switches on 2 links; the link ended on Gatt
  se2016     fail       role=central no CoC channel to drop; 1 switches on 2 links; the link ended on Gatt
result: fail
```

Raw results:

- [`raw/t142x-a-mi8-se2016-r2/mi8.jsonl`](raw/t142x-a-mi8-se2016-r2/mi8.jsonl)
- [`raw/t142x-a-mi8-se2016-r2/run.json`](raw/t142x-a-mi8-se2016-r2/run.json)
- [`raw/t142x-a-mi8-se2016-r2/se2016.jsonl`](raw/t142x-a-mi8-se2016-r2/se2016.jsonl)

### `t142x-a-mi8-se2020-r2`

- **Date:** 2027-01-01T00:58:35+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices mi8,se2020 --profile classical --roles peripheral,central --run-id t142x-a-mi8-se2020-r2`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `mi8`: bearer=L2capCoc opened=2 switched=2
- `se2020`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `mi8`: `scenario=link-coc role=peripheral peer=se2020 mesh=lab-t142x-a-mi8-se2020-r2 profile=classical run=t142x-a-mi8-se2020-r2 duration=180 expect=coc`
- `se2020`: `scenario=link-coc role=central peer=mi8 mesh=lab-t142x-a-mi8-se2020-r2 profile=classical run=t142x-a-mi8-se2020-r2 duration=180 expect=coc`

```text
  mi8        pass       role=peripheral
  se2020     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-a-mi8-se2020-r2/mi8.jsonl`](raw/t142x-a-mi8-se2020-r2/mi8.jsonl)
- [`raw/t142x-a-mi8-se2020-r2/run.json`](raw/t142x-a-mi8-se2020-r2/run.json)
- [`raw/t142x-a-mi8-se2020-r2/se2020.jsonl`](raw/t142x-a-mi8-se2020-r2/se2020.jsonl)

### `t142x-a-nothing2-ip12mini`

- **Date:** 2026-12-31T20:05:40+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices nothing2,ip12mini --profile classical --roles peripheral,central --run-id t142x-a-nothing2-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: bearer=L2capCoc opened=2 switched=2
- `nothing2`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `nothing2`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142x-a-nothing2-ip12mini profile=classical run=t142x-a-nothing2-ip12mini duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=central peer=nothing2 mesh=lab-t142x-a-nothing2-ip12mini profile=classical run=t142x-a-nothing2-ip12mini duration=180 expect=coc`

```text
  ip12mini   pass       role=central
  nothing2   pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-a-nothing2-ip12mini/ip12mini.jsonl`](raw/t142x-a-nothing2-ip12mini/ip12mini.jsonl)
- [`raw/t142x-a-nothing2-ip12mini/nothing2.jsonl`](raw/t142x-a-nothing2-ip12mini/nothing2.jsonl)
- [`raw/t142x-a-nothing2-ip12mini/run.json`](raw/t142x-a-nothing2-ip12mini/run.json)

### `t142x-a-nothing2-ip15`

- **Date:** 2026-12-31T19:58:42+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices nothing2,ip15 --profile classical --roles peripheral,central --run-id t142x-a-nothing2-ip15`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip15`: bearer=L2capCoc opened=2 switched=2
- `nothing2`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `nothing2`: `scenario=link-coc role=peripheral peer=ip15 mesh=lab-t142x-a-nothing2-ip15 profile=classical run=t142x-a-nothing2-ip15 duration=180 expect=coc`
- `ip15`: `scenario=link-coc role=central peer=nothing2 mesh=lab-t142x-a-nothing2-ip15 profile=classical run=t142x-a-nothing2-ip15 duration=180 expect=coc`

```text
  ip15       pass       role=central
  nothing2   pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-a-nothing2-ip15/ip15.jsonl`](raw/t142x-a-nothing2-ip15/ip15.jsonl)
- [`raw/t142x-a-nothing2-ip15/nothing2.jsonl`](raw/t142x-a-nothing2-ip15/nothing2.jsonl)
- [`raw/t142x-a-nothing2-ip15/run.json`](raw/t142x-a-nothing2-ip15/run.json)

### `t142x-a-nothing2-ipx-r2`

- **Date:** 2027-01-01T01:31:39+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices nothing2,ipx --profile classical --roles peripheral,central --run-id t142x-a-nothing2-ipx-r2`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ipx`: bearer=L2capCoc opened=2 switched=2
- `nothing2`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `nothing2`: `scenario=link-coc role=peripheral peer=ipx mesh=lab-t142x-a-nothing2-ipx-r2 profile=classical run=t142x-a-nothing2-ipx-r2 duration=180 expect=coc`
- `ipx`: `scenario=link-coc role=central peer=nothing2 mesh=lab-t142x-a-nothing2-ipx-r2 profile=classical run=t142x-a-nothing2-ipx-r2 duration=180 expect=coc`

```text
  ipx        pass       role=central
  nothing2   pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-a-nothing2-ipx-r2/ipx.jsonl`](raw/t142x-a-nothing2-ipx-r2/ipx.jsonl)
- [`raw/t142x-a-nothing2-ipx-r2/nothing2.jsonl`](raw/t142x-a-nothing2-ipx-r2/nothing2.jsonl)
- [`raw/t142x-a-nothing2-ipx-r2/run.json`](raw/t142x-a-nothing2-ipx-r2/run.json)

### `t142x-a-nothing2-se2016-r2`

- **Date:** 2027-01-01T01:34:57+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices nothing2,se2016 --profile classical --roles peripheral,central --run-id t142x-a-nothing2-se2016-r2`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `nothing2`: bearer=L2capCoc opened=2 switched=2
- `se2016`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `nothing2`: `scenario=link-coc role=peripheral peer=se2016 mesh=lab-t142x-a-nothing2-se2016-r2 profile=classical run=t142x-a-nothing2-se2016-r2 duration=180 expect=coc`
- `se2016`: `scenario=link-coc role=central peer=nothing2 mesh=lab-t142x-a-nothing2-se2016-r2 profile=classical run=t142x-a-nothing2-se2016-r2 duration=180 expect=coc`

```text
  nothing2   pass       role=peripheral
  se2016     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-a-nothing2-se2016-r2/nothing2.jsonl`](raw/t142x-a-nothing2-se2016-r2/nothing2.jsonl)
- [`raw/t142x-a-nothing2-se2016-r2/run.json`](raw/t142x-a-nothing2-se2016-r2/run.json)
- [`raw/t142x-a-nothing2-se2016-r2/se2016.jsonl`](raw/t142x-a-nothing2-se2016-r2/se2016.jsonl)

### `t142x-a-nothing2-se2020-r2`

- **Date:** 2027-01-01T01:25:05+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices nothing2,se2020 --profile classical --roles peripheral,central --run-id t142x-a-nothing2-se2020-r2`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `nothing2`: bearer=L2capCoc opened=2 switched=2
- `se2020`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `nothing2`: `scenario=link-coc role=peripheral peer=se2020 mesh=lab-t142x-a-nothing2-se2020-r2 profile=classical run=t142x-a-nothing2-se2020-r2 duration=180 expect=coc`
- `se2020`: `scenario=link-coc role=central peer=nothing2 mesh=lab-t142x-a-nothing2-se2020-r2 profile=classical run=t142x-a-nothing2-se2020-r2 duration=180 expect=coc`

```text
  nothing2   pass       role=peripheral
  se2020     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-a-nothing2-se2020-r2/nothing2.jsonl`](raw/t142x-a-nothing2-se2020-r2/nothing2.jsonl)
- [`raw/t142x-a-nothing2-se2020-r2/run.json`](raw/t142x-a-nothing2-se2020-r2/run.json)
- [`raw/t142x-a-nothing2-se2020-r2/se2020.jsonl`](raw/t142x-a-nothing2-se2020-r2/se2020.jsonl)

### `t142x-a-oneplus6-ip12mini`

- **Date:** 2026-12-31T23:33:57+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices oneplus6,ip12mini --profile classical --roles peripheral,central --run-id t142x-a-oneplus6-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: none
- `oneplus6`: none

Launch arguments:

- `oneplus6`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142x-a-oneplus6-ip12mini profile=classical run=t142x-a-oneplus6-ip12mini duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=central peer=oneplus6 mesh=lab-t142x-a-oneplus6-ip12mini profile=classical run=t142x-a-oneplus6-ip12mini duration=180 expect=coc`

```text
  ip12mini   fail       no peer linked
  oneplus6   fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-a-oneplus6-ip12mini/ip12mini.jsonl`](raw/t142x-a-oneplus6-ip12mini/ip12mini.jsonl)
- [`raw/t142x-a-oneplus6-ip12mini/oneplus6.jsonl`](raw/t142x-a-oneplus6-ip12mini/oneplus6.jsonl)
- [`raw/t142x-a-oneplus6-ip12mini/run.json`](raw/t142x-a-oneplus6-ip12mini/run.json)

### `t142x-a-oneplus6-ip15`

- **Date:** 2026-12-31T23:20:21+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices oneplus6,ip15 --profile classical --roles peripheral,central --run-id t142x-a-oneplus6-ip15`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip15`: none
- `oneplus6`: none

Launch arguments:

- `oneplus6`: `scenario=link-coc role=peripheral peer=ip15 mesh=lab-t142x-a-oneplus6-ip15 profile=classical run=t142x-a-oneplus6-ip15 duration=180 expect=coc`
- `ip15`: `scenario=link-coc role=central peer=oneplus6 mesh=lab-t142x-a-oneplus6-ip15 profile=classical run=t142x-a-oneplus6-ip15 duration=180 expect=coc`

```text
  ip15       fail       no peer linked
  oneplus6   fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-a-oneplus6-ip15/ip15.jsonl`](raw/t142x-a-oneplus6-ip15/ip15.jsonl)
- [`raw/t142x-a-oneplus6-ip15/oneplus6.jsonl`](raw/t142x-a-oneplus6-ip15/oneplus6.jsonl)
- [`raw/t142x-a-oneplus6-ip15/run.json`](raw/t142x-a-oneplus6-ip15/run.json)

### `t142x-a-oneplus6-ipx`

- **Date:** 2026-12-31T23:44:16+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices oneplus6,ipx --profile classical --roles peripheral,central --run-id t142x-a-oneplus6-ipx`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ipx`: none
- `oneplus6`: none

Launch arguments:

- `oneplus6`: `scenario=link-coc role=peripheral peer=ipx mesh=lab-t142x-a-oneplus6-ipx profile=classical run=t142x-a-oneplus6-ipx duration=180 expect=coc`
- `ipx`: `scenario=link-coc role=central peer=oneplus6 mesh=lab-t142x-a-oneplus6-ipx profile=classical run=t142x-a-oneplus6-ipx duration=180 expect=coc`

```text
  ipx        fail       no peer linked
  oneplus6   fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-a-oneplus6-ipx/ipx.jsonl`](raw/t142x-a-oneplus6-ipx/ipx.jsonl)
- [`raw/t142x-a-oneplus6-ipx/oneplus6.jsonl`](raw/t142x-a-oneplus6-ipx/oneplus6.jsonl)
- [`raw/t142x-a-oneplus6-ipx/run.json`](raw/t142x-a-oneplus6-ipx/run.json)

### `t142x-a-oneplus6-se2016`

- **Date:** 2026-12-31T23:47:46+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices oneplus6,se2016 --profile classical --roles peripheral,central --run-id t142x-a-oneplus6-se2016`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `oneplus6`: none
- `se2016`: none

Launch arguments:

- `oneplus6`: `scenario=link-coc role=peripheral peer=se2016 mesh=lab-t142x-a-oneplus6-se2016 profile=classical run=t142x-a-oneplus6-se2016 duration=180 expect=coc`
- `se2016`: `scenario=link-coc role=central peer=oneplus6 mesh=lab-t142x-a-oneplus6-se2016 profile=classical run=t142x-a-oneplus6-se2016 duration=180 expect=coc`

```text
  oneplus6   fail       no peer linked
  se2016     fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-a-oneplus6-se2016/oneplus6.jsonl`](raw/t142x-a-oneplus6-se2016/oneplus6.jsonl)
- [`raw/t142x-a-oneplus6-se2016/run.json`](raw/t142x-a-oneplus6-se2016/run.json)
- [`raw/t142x-a-oneplus6-se2016/se2016.jsonl`](raw/t142x-a-oneplus6-se2016/se2016.jsonl)

### `t142x-a-oneplus6-se2020`

- **Date:** 2026-12-31T23:30:34+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices oneplus6,se2020 --profile classical --roles peripheral,central --run-id t142x-a-oneplus6-se2020`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `oneplus6`: none
- `se2020`: none

Launch arguments:

- `oneplus6`: `scenario=link-coc role=peripheral peer=se2020 mesh=lab-t142x-a-oneplus6-se2020 profile=classical run=t142x-a-oneplus6-se2020 duration=180 expect=coc`
- `se2020`: `scenario=link-coc role=central peer=oneplus6 mesh=lab-t142x-a-oneplus6-se2020 profile=classical run=t142x-a-oneplus6-se2020 duration=180 expect=coc`

```text
  oneplus6   fail       no peer linked
  se2020     fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-a-oneplus6-se2020/oneplus6.jsonl`](raw/t142x-a-oneplus6-se2020/oneplus6.jsonl)
- [`raw/t142x-a-oneplus6-se2020/run.json`](raw/t142x-a-oneplus6-se2020/run.json)
- [`raw/t142x-a-oneplus6-se2020/se2020.jsonl`](raw/t142x-a-oneplus6-se2020/se2020.jsonl)

### `t142x-a-p10lite-ip12mini`

- **Date:** 2026-12-31T21:47:14+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices p10lite,ip12mini --profile classical --roles peripheral,central --run-id t142x-a-p10lite-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: none
- `p10lite`: none

Launch arguments:

- `p10lite`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142x-a-p10lite-ip12mini profile=classical run=t142x-a-p10lite-ip12mini duration=180 expect=gatt`
- `ip12mini`: `scenario=link-coc role=central peer=p10lite mesh=lab-t142x-a-p10lite-ip12mini profile=classical run=t142x-a-p10lite-ip12mini duration=180 expect=gatt`

```text
  ip12mini   fail       no peer linked
  p10lite    fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-a-p10lite-ip12mini/ip12mini.jsonl`](raw/t142x-a-p10lite-ip12mini/ip12mini.jsonl)
- [`raw/t142x-a-p10lite-ip12mini/p10lite.jsonl`](raw/t142x-a-p10lite-ip12mini/p10lite.jsonl)
- [`raw/t142x-a-p10lite-ip12mini/run.json`](raw/t142x-a-p10lite-ip12mini/run.json)

### `t142x-a-p10lite-ip15`

- **Date:** 2026-12-31T21:33:18+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices p10lite,ip15 --profile classical --roles peripheral,central --run-id t142x-a-p10lite-ip15`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip15`: none
- `p10lite`: none

Launch arguments:

- `p10lite`: `scenario=link-coc role=peripheral peer=ip15 mesh=lab-t142x-a-p10lite-ip15 profile=classical run=t142x-a-p10lite-ip15 duration=180 expect=gatt`
- `ip15`: `scenario=link-coc role=central peer=p10lite mesh=lab-t142x-a-p10lite-ip15 profile=classical run=t142x-a-p10lite-ip15 duration=180 expect=gatt`

```text
  ip15       fail       no peer linked
  p10lite    fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-a-p10lite-ip15/ip15.jsonl`](raw/t142x-a-p10lite-ip15/ip15.jsonl)
- [`raw/t142x-a-p10lite-ip15/p10lite.jsonl`](raw/t142x-a-p10lite-ip15/p10lite.jsonl)
- [`raw/t142x-a-p10lite-ip15/run.json`](raw/t142x-a-p10lite-ip15/run.json)

### `t142x-a-p10lite-ipx`

- **Date:** 2026-12-31T21:50:46+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices p10lite,ipx --profile classical --roles peripheral,central --run-id t142x-a-p10lite-ipx`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ipx`: none
- `p10lite`: none

Launch arguments:

- `p10lite`: `scenario=link-coc role=peripheral peer=ipx mesh=lab-t142x-a-p10lite-ipx profile=classical run=t142x-a-p10lite-ipx duration=180 expect=gatt`
- `ipx`: `scenario=link-coc role=central peer=p10lite mesh=lab-t142x-a-p10lite-ipx profile=classical run=t142x-a-p10lite-ipx duration=180 expect=gatt`

```text
  ipx        fail       no peer linked
  p10lite    fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-a-p10lite-ipx/ipx.jsonl`](raw/t142x-a-p10lite-ipx/ipx.jsonl)
- [`raw/t142x-a-p10lite-ipx/p10lite.jsonl`](raw/t142x-a-p10lite-ipx/p10lite.jsonl)
- [`raw/t142x-a-p10lite-ipx/run.json`](raw/t142x-a-p10lite-ipx/run.json)

### `t142x-a-p10lite-se2016`

- **Date:** 2026-12-31T22:01:03+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices p10lite,se2016 --profile classical --roles peripheral,central --run-id t142x-a-p10lite-se2016`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `p10lite`: none
- `se2016`: none

Launch arguments:

- `p10lite`: `scenario=link-coc role=peripheral peer=se2016 mesh=lab-t142x-a-p10lite-se2016 profile=classical run=t142x-a-p10lite-se2016 duration=180 expect=gatt`
- `se2016`: `scenario=link-coc role=central peer=p10lite mesh=lab-t142x-a-p10lite-se2016 profile=classical run=t142x-a-p10lite-se2016 duration=180 expect=gatt`

```text
  p10lite    fail       no peer linked
  se2016     fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-a-p10lite-se2016/p10lite.jsonl`](raw/t142x-a-p10lite-se2016/p10lite.jsonl)
- [`raw/t142x-a-p10lite-se2016/run.json`](raw/t142x-a-p10lite-se2016/run.json)
- [`raw/t142x-a-p10lite-se2016/se2016.jsonl`](raw/t142x-a-p10lite-se2016/se2016.jsonl)

### `t142x-a-p10lite-se2020`

- **Date:** 2026-12-31T21:36:50+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices p10lite,se2020 --profile classical --roles peripheral,central --run-id t142x-a-p10lite-se2020`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `p10lite`: none
- `se2020`: none

Launch arguments:

- `p10lite`: `scenario=link-coc role=peripheral peer=se2020 mesh=lab-t142x-a-p10lite-se2020 profile=classical run=t142x-a-p10lite-se2020 duration=180 expect=gatt`
- `se2020`: `scenario=link-coc role=central peer=p10lite mesh=lab-t142x-a-p10lite-se2020 profile=classical run=t142x-a-p10lite-se2020 duration=180 expect=gatt`

```text
  p10lite    fail       no peer linked
  se2020     fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-a-p10lite-se2020/p10lite.jsonl`](raw/t142x-a-p10lite-se2020/p10lite.jsonl)
- [`raw/t142x-a-p10lite-se2020/run.json`](raw/t142x-a-p10lite-se2020/run.json)
- [`raw/t142x-a-p10lite-se2020/se2020.jsonl`](raw/t142x-a-p10lite-se2020/se2020.jsonl)

### `t142x-a-pixel4a-ip12mini`

- **Date:** 2026-12-31T22:21:07+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel4a,ip12mini --profile classical --roles peripheral,central --run-id t142x-a-pixel4a-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: bearer=L2capCoc opened=2 switched=2
- `pixel4a`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel4a`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142x-a-pixel4a-ip12mini profile=classical run=t142x-a-pixel4a-ip12mini duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=central peer=pixel4a mesh=lab-t142x-a-pixel4a-ip12mini profile=classical run=t142x-a-pixel4a-ip12mini duration=180 expect=coc`

```text
  ip12mini   pass       role=central
  pixel4a    pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-a-pixel4a-ip12mini/ip12mini.jsonl`](raw/t142x-a-pixel4a-ip12mini/ip12mini.jsonl)
- [`raw/t142x-a-pixel4a-ip12mini/pixel4a.jsonl`](raw/t142x-a-pixel4a-ip12mini/pixel4a.jsonl)
- [`raw/t142x-a-pixel4a-ip12mini/run.json`](raw/t142x-a-pixel4a-ip12mini/run.json)

### `t142x-a-pixel4a-ip15`

- **Date:** 2026-12-31T22:07:46+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel4a,ip15 --profile classical --roles peripheral,central --run-id t142x-a-pixel4a-ip15`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip15`: bearer=L2capCoc opened=2 switched=2
- `pixel4a`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel4a`: `scenario=link-coc role=peripheral peer=ip15 mesh=lab-t142x-a-pixel4a-ip15 profile=classical run=t142x-a-pixel4a-ip15 duration=180 expect=coc`
- `ip15`: `scenario=link-coc role=central peer=pixel4a mesh=lab-t142x-a-pixel4a-ip15 profile=classical run=t142x-a-pixel4a-ip15 duration=180 expect=coc`

```text
  ip15       pass       role=central
  pixel4a    pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-a-pixel4a-ip15/ip15.jsonl`](raw/t142x-a-pixel4a-ip15/ip15.jsonl)
- [`raw/t142x-a-pixel4a-ip15/pixel4a.jsonl`](raw/t142x-a-pixel4a-ip15/pixel4a.jsonl)
- [`raw/t142x-a-pixel4a-ip15/run.json`](raw/t142x-a-pixel4a-ip15/run.json)

### `t142x-a-pixel4a-ipx`

- **Date:** 2026-12-31T22:31:11+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel4a,ipx --profile classical --roles peripheral,central --run-id t142x-a-pixel4a-ipx`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ipx`: bearer=L2capCoc opened=2 switched=2
- `pixel4a`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel4a`: `scenario=link-coc role=peripheral peer=ipx mesh=lab-t142x-a-pixel4a-ipx profile=classical run=t142x-a-pixel4a-ipx duration=180 expect=coc`
- `ipx`: `scenario=link-coc role=central peer=pixel4a mesh=lab-t142x-a-pixel4a-ipx profile=classical run=t142x-a-pixel4a-ipx duration=180 expect=coc`

```text
  ipx        pass       role=central
  pixel4a    pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-a-pixel4a-ipx/ipx.jsonl`](raw/t142x-a-pixel4a-ipx/ipx.jsonl)
- [`raw/t142x-a-pixel4a-ipx/pixel4a.jsonl`](raw/t142x-a-pixel4a-ipx/pixel4a.jsonl)
- [`raw/t142x-a-pixel4a-ipx/run.json`](raw/t142x-a-pixel4a-ipx/run.json)

### `t142x-a-pixel4a-se2016`

- **Date:** 2026-12-31T22:34:29+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel4a,se2016 --profile classical --roles peripheral,central --run-id t142x-a-pixel4a-se2016`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `pixel4a`: bearer=L2capCoc opened=2 switched=2
- `se2016`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel4a`: `scenario=link-coc role=peripheral peer=se2016 mesh=lab-t142x-a-pixel4a-se2016 profile=classical run=t142x-a-pixel4a-se2016 duration=180 expect=coc`
- `se2016`: `scenario=link-coc role=central peer=pixel4a mesh=lab-t142x-a-pixel4a-se2016 profile=classical run=t142x-a-pixel4a-se2016 duration=180 expect=coc`

```text
  pixel4a    pass       role=peripheral
  se2016     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-a-pixel4a-se2016/pixel4a.jsonl`](raw/t142x-a-pixel4a-se2016/pixel4a.jsonl)
- [`raw/t142x-a-pixel4a-se2016/run.json`](raw/t142x-a-pixel4a-se2016/run.json)
- [`raw/t142x-a-pixel4a-se2016/se2016.jsonl`](raw/t142x-a-pixel4a-se2016/se2016.jsonl)

### `t142x-a-pixel4a-se2020`

- **Date:** 2026-12-31T22:17:46+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel4a,se2020 --profile classical --roles peripheral,central --run-id t142x-a-pixel4a-se2020`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `pixel4a`: bearer=L2capCoc opened=2 switched=2
- `se2020`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel4a`: `scenario=link-coc role=peripheral peer=se2020 mesh=lab-t142x-a-pixel4a-se2020 profile=classical run=t142x-a-pixel4a-se2020 duration=180 expect=coc`
- `se2020`: `scenario=link-coc role=central peer=pixel4a mesh=lab-t142x-a-pixel4a-se2020 profile=classical run=t142x-a-pixel4a-se2020 duration=180 expect=coc`

```text
  pixel4a    pass       role=peripheral
  se2020     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-a-pixel4a-se2020/pixel4a.jsonl`](raw/t142x-a-pixel4a-se2020/pixel4a.jsonl)
- [`raw/t142x-a-pixel4a-se2020/run.json`](raw/t142x-a-pixel4a-se2020/run.json)
- [`raw/t142x-a-pixel4a-se2020/se2020.jsonl`](raw/t142x-a-pixel4a-se2020/se2020.jsonl)

### `t142x-a-pixel6-ip12mini`

- **Date:** 2026-12-31T19:27:03+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel6,ip12mini --profile classical --roles peripheral,central --run-id t142x-a-pixel6-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: none
- `pixel6`: none

Launch arguments:

- `pixel6`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142x-a-pixel6-ip12mini profile=classical run=t142x-a-pixel6-ip12mini duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=central peer=pixel6 mesh=lab-t142x-a-pixel6-ip12mini profile=classical run=t142x-a-pixel6-ip12mini duration=180 expect=coc`

```text
  ip12mini   fail       no peer linked
  pixel6     fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-a-pixel6-ip12mini/ip12mini.jsonl`](raw/t142x-a-pixel6-ip12mini/ip12mini.jsonl)
- [`raw/t142x-a-pixel6-ip12mini/pixel6.jsonl`](raw/t142x-a-pixel6-ip12mini/pixel6.jsonl)
- [`raw/t142x-a-pixel6-ip12mini/run.json`](raw/t142x-a-pixel6-ip12mini/run.json)

### `t142x-a-pixel7pro-ip12mini`

- **Date:** 2026-12-31T20:33:20+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel7pro,ip12mini --profile classical --roles peripheral,central --run-id t142x-a-pixel7pro-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: bearer=L2capCoc opened=2 switched=2
- `pixel7pro`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel7pro`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142x-a-pixel7pro-ip12mini profile=classical run=t142x-a-pixel7pro-ip12mini duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=central peer=pixel7pro mesh=lab-t142x-a-pixel7pro-ip12mini profile=classical run=t142x-a-pixel7pro-ip12mini duration=180 expect=coc`

```text
  ip12mini   pass       role=central
  pixel7pro  pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-a-pixel7pro-ip12mini/ip12mini.jsonl`](raw/t142x-a-pixel7pro-ip12mini/ip12mini.jsonl)
- [`raw/t142x-a-pixel7pro-ip12mini/pixel7pro.jsonl`](raw/t142x-a-pixel7pro-ip12mini/pixel7pro.jsonl)
- [`raw/t142x-a-pixel7pro-ip12mini/run.json`](raw/t142x-a-pixel7pro-ip12mini/run.json)

### `t142x-a-pixel7pro-ip15`

- **Date:** 2026-12-31T20:19:46+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel7pro,ip15 --profile classical --roles peripheral,central --run-id t142x-a-pixel7pro-ip15`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip15`: bearer=L2capCoc opened=2 switched=2
- `pixel7pro`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel7pro`: `scenario=link-coc role=peripheral peer=ip15 mesh=lab-t142x-a-pixel7pro-ip15 profile=classical run=t142x-a-pixel7pro-ip15 duration=180 expect=coc`
- `ip15`: `scenario=link-coc role=central peer=pixel7pro mesh=lab-t142x-a-pixel7pro-ip15 profile=classical run=t142x-a-pixel7pro-ip15 duration=180 expect=coc`

```text
  ip15       pass       role=central
  pixel7pro  pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-a-pixel7pro-ip15/ip15.jsonl`](raw/t142x-a-pixel7pro-ip15/ip15.jsonl)
- [`raw/t142x-a-pixel7pro-ip15/pixel7pro.jsonl`](raw/t142x-a-pixel7pro-ip15/pixel7pro.jsonl)
- [`raw/t142x-a-pixel7pro-ip15/run.json`](raw/t142x-a-pixel7pro-ip15/run.json)

### `t142x-a-pixel7pro-ipx`

- **Date:** 2026-12-31T20:36:36+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel7pro,ipx --profile classical --roles peripheral,central --run-id t142x-a-pixel7pro-ipx`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ipx`: bearer=L2capCoc opened=2 switched=2
- `pixel7pro`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel7pro`: `scenario=link-coc role=peripheral peer=ipx mesh=lab-t142x-a-pixel7pro-ipx profile=classical run=t142x-a-pixel7pro-ipx duration=180 expect=coc`
- `ipx`: `scenario=link-coc role=central peer=pixel7pro mesh=lab-t142x-a-pixel7pro-ipx profile=classical run=t142x-a-pixel7pro-ipx duration=180 expect=coc`

```text
  ipx        pass       role=central
  pixel7pro  pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-a-pixel7pro-ipx/ipx.jsonl`](raw/t142x-a-pixel7pro-ipx/ipx.jsonl)
- [`raw/t142x-a-pixel7pro-ipx/pixel7pro.jsonl`](raw/t142x-a-pixel7pro-ipx/pixel7pro.jsonl)
- [`raw/t142x-a-pixel7pro-ipx/run.json`](raw/t142x-a-pixel7pro-ipx/run.json)

### `t142x-a-pixel7pro-se2016`

- **Date:** 2026-12-31T20:46:37+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel7pro,se2016 --profile classical --roles peripheral,central --run-id t142x-a-pixel7pro-se2016`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `pixel7pro`: none
- `se2016`: none

Launch arguments:

- `pixel7pro`: `scenario=link-coc role=peripheral peer=se2016 mesh=lab-t142x-a-pixel7pro-se2016 profile=classical run=t142x-a-pixel7pro-se2016 duration=180 expect=coc`
- `se2016`: `scenario=link-coc role=central peer=pixel7pro mesh=lab-t142x-a-pixel7pro-se2016 profile=classical run=t142x-a-pixel7pro-se2016 duration=180 expect=coc`

```text
  pixel7pro  fail       no peer linked
  se2016     fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-a-pixel7pro-se2016/pixel7pro.jsonl`](raw/t142x-a-pixel7pro-se2016/pixel7pro.jsonl)
- [`raw/t142x-a-pixel7pro-se2016/run.json`](raw/t142x-a-pixel7pro-se2016/run.json)
- [`raw/t142x-a-pixel7pro-se2016/se2016.jsonl`](raw/t142x-a-pixel7pro-se2016/se2016.jsonl)

### `t142x-a-pixel7pro-se2020`

- **Date:** 2026-12-31T20:23:06+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel7pro,se2020 --profile classical --roles peripheral,central --run-id t142x-a-pixel7pro-se2020`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `pixel7pro`: bearer=L2capCoc opened=2 switched=2
- `se2020`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel7pro`: `scenario=link-coc role=peripheral peer=se2020 mesh=lab-t142x-a-pixel7pro-se2020 profile=classical run=t142x-a-pixel7pro-se2020 duration=180 expect=coc`
- `se2020`: `scenario=link-coc role=central peer=pixel7pro mesh=lab-t142x-a-pixel7pro-se2020 profile=classical run=t142x-a-pixel7pro-se2020 duration=180 expect=coc`

```text
  pixel7pro  pass       role=peripheral
  se2020     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-a-pixel7pro-se2020/pixel7pro.jsonl`](raw/t142x-a-pixel7pro-se2020/pixel7pro.jsonl)
- [`raw/t142x-a-pixel7pro-se2020/run.json`](raw/t142x-a-pixel7pro-se2020/run.json)
- [`raw/t142x-a-pixel7pro-se2020/se2020.jsonl`](raw/t142x-a-pixel7pro-se2020/se2020.jsonl)

### `t142x-a-s10e-ip12mini`

- **Date:** 2026-12-31T23:00:33+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices s10e,ip12mini --profile classical --roles peripheral,central --run-id t142x-a-s10e-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: bearer=L2capCoc opened=2 switched=2
- `s10e`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `s10e`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142x-a-s10e-ip12mini profile=classical run=t142x-a-s10e-ip12mini duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=central peer=s10e mesh=lab-t142x-a-s10e-ip12mini profile=classical run=t142x-a-s10e-ip12mini duration=180 expect=coc`

```text
  ip12mini   pass       role=central
  s10e       pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-a-s10e-ip12mini/ip12mini.jsonl`](raw/t142x-a-s10e-ip12mini/ip12mini.jsonl)
- [`raw/t142x-a-s10e-ip12mini/run.json`](raw/t142x-a-s10e-ip12mini/run.json)
- [`raw/t142x-a-s10e-ip12mini/s10e.jsonl`](raw/t142x-a-s10e-ip12mini/s10e.jsonl)

### `t142x-a-s10e-ip15`

- **Date:** 2026-12-31T22:47:34+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices s10e,ip15 --profile classical --roles peripheral,central --run-id t142x-a-s10e-ip15`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip15`: bearer=L2capCoc opened=2 switched=2
- `s10e`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `s10e`: `scenario=link-coc role=peripheral peer=ip15 mesh=lab-t142x-a-s10e-ip15 profile=classical run=t142x-a-s10e-ip15 duration=180 expect=coc`
- `ip15`: `scenario=link-coc role=central peer=s10e mesh=lab-t142x-a-s10e-ip15 profile=classical run=t142x-a-s10e-ip15 duration=180 expect=coc`

```text
  ip15       pass       role=central
  s10e       pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-a-s10e-ip15/ip15.jsonl`](raw/t142x-a-s10e-ip15/ip15.jsonl)
- [`raw/t142x-a-s10e-ip15/run.json`](raw/t142x-a-s10e-ip15/run.json)
- [`raw/t142x-a-s10e-ip15/s10e.jsonl`](raw/t142x-a-s10e-ip15/s10e.jsonl)

### `t142x-a-s10e-ipx`

- **Date:** 2026-12-31T23:03:50+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices s10e,ipx --profile classical --roles peripheral,central --run-id t142x-a-s10e-ipx`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ipx`: bearer=L2capCoc opened=2 switched=2
- `s10e`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `s10e`: `scenario=link-coc role=peripheral peer=ipx mesh=lab-t142x-a-s10e-ipx profile=classical run=t142x-a-s10e-ipx duration=180 expect=coc`
- `ipx`: `scenario=link-coc role=central peer=s10e mesh=lab-t142x-a-s10e-ipx profile=classical run=t142x-a-s10e-ipx duration=180 expect=coc`

```text
  ipx        pass       role=central
  s10e       pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-a-s10e-ipx/ipx.jsonl`](raw/t142x-a-s10e-ipx/ipx.jsonl)
- [`raw/t142x-a-s10e-ipx/run.json`](raw/t142x-a-s10e-ipx/run.json)
- [`raw/t142x-a-s10e-ipx/s10e.jsonl`](raw/t142x-a-s10e-ipx/s10e.jsonl)

### `t142x-a-s10e-se2016`

- **Date:** 2026-12-31T23:13:48+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices s10e,se2016 --profile classical --roles peripheral,central --run-id t142x-a-s10e-se2016`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `s10e`: bearer=L2capCoc opened=2 switched=2
- `se2016`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `s10e`: `scenario=link-coc role=peripheral peer=se2016 mesh=lab-t142x-a-s10e-se2016 profile=classical run=t142x-a-s10e-se2016 duration=180 expect=coc`
- `se2016`: `scenario=link-coc role=central peer=s10e mesh=lab-t142x-a-s10e-se2016 profile=classical run=t142x-a-s10e-se2016 duration=180 expect=coc`

```text
  s10e       pass       role=peripheral
  se2016     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-a-s10e-se2016/run.json`](raw/t142x-a-s10e-se2016/run.json)
- [`raw/t142x-a-s10e-se2016/s10e.jsonl`](raw/t142x-a-s10e-se2016/s10e.jsonl)
- [`raw/t142x-a-s10e-se2016/se2016.jsonl`](raw/t142x-a-s10e-se2016/se2016.jsonl)

### `t142x-a-s10e-se2020`

- **Date:** 2026-12-31T22:50:47+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices s10e,se2020 --profile classical --roles peripheral,central --run-id t142x-a-s10e-se2020`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `s10e`: bearer=L2capCoc opened=2 switched=2
- `se2020`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `s10e`: `scenario=link-coc role=peripheral peer=se2020 mesh=lab-t142x-a-s10e-se2020 profile=classical run=t142x-a-s10e-se2020 duration=180 expect=coc`
- `se2020`: `scenario=link-coc role=central peer=s10e mesh=lab-t142x-a-s10e-se2020 profile=classical run=t142x-a-s10e-se2020 duration=180 expect=coc`

```text
  s10e       pass       role=peripheral
  se2020     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-a-s10e-se2020/run.json`](raw/t142x-a-s10e-se2020/run.json)
- [`raw/t142x-a-s10e-se2020/s10e.jsonl`](raw/t142x-a-s10e-se2020/s10e.jsonl)
- [`raw/t142x-a-s10e-se2020/se2020.jsonl`](raw/t142x-a-s10e-se2020/se2020.jsonl)

### `t142x-a-xiaomi12x-ip12mini`

- **Date:** 2027-01-01T00:14:30+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices xiaomi12x,ip12mini --profile classical --roles peripheral,central --run-id t142x-a-xiaomi12x-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: none
- `xiaomi12x`: none

Launch arguments:

- `xiaomi12x`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142x-a-xiaomi12x-ip12mini profile=classical run=t142x-a-xiaomi12x-ip12mini duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=central peer=xiaomi12x mesh=lab-t142x-a-xiaomi12x-ip12mini profile=classical run=t142x-a-xiaomi12x-ip12mini duration=180 expect=coc`

```text
  ip12mini   fail       no peer linked
  xiaomi12x  fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-a-xiaomi12x-ip12mini/ip12mini.jsonl`](raw/t142x-a-xiaomi12x-ip12mini/ip12mini.jsonl)
- [`raw/t142x-a-xiaomi12x-ip12mini/run.json`](raw/t142x-a-xiaomi12x-ip12mini/run.json)
- [`raw/t142x-a-xiaomi12x-ip12mini/xiaomi12x.jsonl`](raw/t142x-a-xiaomi12x-ip12mini/xiaomi12x.jsonl)

### `t142x-a-xiaomi12x-ip15`

- **Date:** 2027-01-01T00:01:19+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices xiaomi12x,ip15 --profile classical --roles peripheral,central --run-id t142x-a-xiaomi12x-ip15`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip15`: bearer=L2capCoc opened=2 switched=2
- `xiaomi12x`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `xiaomi12x`: `scenario=link-coc role=peripheral peer=ip15 mesh=lab-t142x-a-xiaomi12x-ip15 profile=classical run=t142x-a-xiaomi12x-ip15 duration=180 expect=coc`
- `ip15`: `scenario=link-coc role=central peer=xiaomi12x mesh=lab-t142x-a-xiaomi12x-ip15 profile=classical run=t142x-a-xiaomi12x-ip15 duration=180 expect=coc`

```text
  ip15       pass       role=central
  xiaomi12x  pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-a-xiaomi12x-ip15/ip15.jsonl`](raw/t142x-a-xiaomi12x-ip15/ip15.jsonl)
- [`raw/t142x-a-xiaomi12x-ip15/run.json`](raw/t142x-a-xiaomi12x-ip15/run.json)
- [`raw/t142x-a-xiaomi12x-ip15/xiaomi12x.jsonl`](raw/t142x-a-xiaomi12x-ip15/xiaomi12x.jsonl)

### `t142x-a-xiaomi12x-ipx`

- **Date:** 2027-01-01T00:17:54+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices xiaomi12x,ipx --profile classical --roles peripheral,central --run-id t142x-a-xiaomi12x-ipx`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ipx`: bearer=L2capCoc opened=2 switched=2
- `xiaomi12x`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `xiaomi12x`: `scenario=link-coc role=peripheral peer=ipx mesh=lab-t142x-a-xiaomi12x-ipx profile=classical run=t142x-a-xiaomi12x-ipx duration=180 expect=coc`
- `ipx`: `scenario=link-coc role=central peer=xiaomi12x mesh=lab-t142x-a-xiaomi12x-ipx profile=classical run=t142x-a-xiaomi12x-ipx duration=180 expect=coc`

```text
  ipx        pass       role=central
  xiaomi12x  pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-a-xiaomi12x-ipx/ipx.jsonl`](raw/t142x-a-xiaomi12x-ipx/ipx.jsonl)
- [`raw/t142x-a-xiaomi12x-ipx/run.json`](raw/t142x-a-xiaomi12x-ipx/run.json)
- [`raw/t142x-a-xiaomi12x-ipx/xiaomi12x.jsonl`](raw/t142x-a-xiaomi12x-ipx/xiaomi12x.jsonl)

### `t142x-a-xiaomi12x-se2016`

- **Date:** 2027-01-01T00:27:50+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices xiaomi12x,se2016 --profile classical --roles peripheral,central --run-id t142x-a-xiaomi12x-se2016`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `se2016`: bearer=L2capCoc opened=2 switched=2
- `xiaomi12x`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `xiaomi12x`: `scenario=link-coc role=peripheral peer=se2016 mesh=lab-t142x-a-xiaomi12x-se2016 profile=classical run=t142x-a-xiaomi12x-se2016 duration=180 expect=coc`
- `se2016`: `scenario=link-coc role=central peer=xiaomi12x mesh=lab-t142x-a-xiaomi12x-se2016 profile=classical run=t142x-a-xiaomi12x-se2016 duration=180 expect=coc`

```text
  se2016     pass       role=central
  xiaomi12x  pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-a-xiaomi12x-se2016/run.json`](raw/t142x-a-xiaomi12x-se2016/run.json)
- [`raw/t142x-a-xiaomi12x-se2016/se2016.jsonl`](raw/t142x-a-xiaomi12x-se2016/se2016.jsonl)
- [`raw/t142x-a-xiaomi12x-se2016/xiaomi12x.jsonl`](raw/t142x-a-xiaomi12x-se2016/xiaomi12x.jsonl)

### `t142x-a-xiaomi12x-se2020`

- **Date:** 2027-01-01T00:04:42+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices xiaomi12x,se2020 --profile classical --roles peripheral,central --run-id t142x-a-xiaomi12x-se2020`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `se2020`: bearer=L2capCoc opened=2 switched=2
- `xiaomi12x`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `xiaomi12x`: `scenario=link-coc role=peripheral peer=se2020 mesh=lab-t142x-a-xiaomi12x-se2020 profile=classical run=t142x-a-xiaomi12x-se2020 duration=180 expect=coc`
- `se2020`: `scenario=link-coc role=central peer=xiaomi12x mesh=lab-t142x-a-xiaomi12x-se2020 profile=classical run=t142x-a-xiaomi12x-se2020 duration=180 expect=coc`

```text
  se2020     pass       role=central
  xiaomi12x  pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-a-xiaomi12x-se2020/run.json`](raw/t142x-a-xiaomi12x-se2020/run.json)
- [`raw/t142x-a-xiaomi12x-se2020/se2020.jsonl`](raw/t142x-a-xiaomi12x-se2020/se2020.jsonl)
- [`raw/t142x-a-xiaomi12x-se2020/xiaomi12x.jsonl`](raw/t142x-a-xiaomi12x-se2020/xiaomi12x.jsonl)

### `t142x-b-a16-ip12mini`

- **Date:** 2026-12-31T19:36:52+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices a16,ip12mini --profile classical --roles peripheral,central --run-id t142x-b-a16-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `a16`: bearer=L2capCoc opened=2 switched=2
- `ip12mini`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `a16`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142x-b-a16-ip12mini profile=classical run=t142x-b-a16-ip12mini duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=central peer=a16 mesh=lab-t142x-b-a16-ip12mini profile=classical run=t142x-b-a16-ip12mini duration=180 expect=coc`

```text
  a16        pass       role=peripheral
  ip12mini   pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-b-a16-ip12mini/a16.jsonl`](raw/t142x-b-a16-ip12mini/a16.jsonl)
- [`raw/t142x-b-a16-ip12mini/ip12mini.jsonl`](raw/t142x-b-a16-ip12mini/ip12mini.jsonl)
- [`raw/t142x-b-a16-ip12mini/run.json`](raw/t142x-b-a16-ip12mini/run.json)

### `t142x-b-a16-ip15`

- **Date:** 2026-12-31T19:23:19+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices a16,ip15 --profile classical --roles peripheral,central --run-id t142x-b-a16-ip15`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `a16`: bearer=L2capCoc opened=2 switched=2
- `ip15`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `a16`: `scenario=link-coc role=peripheral peer=ip15 mesh=lab-t142x-b-a16-ip15 profile=classical run=t142x-b-a16-ip15 duration=180 expect=coc`
- `ip15`: `scenario=link-coc role=central peer=a16 mesh=lab-t142x-b-a16-ip15 profile=classical run=t142x-b-a16-ip15 duration=180 expect=coc`

```text
  a16        pass       role=peripheral
  ip15       pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-b-a16-ip15/a16.jsonl`](raw/t142x-b-a16-ip15/a16.jsonl)
- [`raw/t142x-b-a16-ip15/ip15.jsonl`](raw/t142x-b-a16-ip15/ip15.jsonl)
- [`raw/t142x-b-a16-ip15/run.json`](raw/t142x-b-a16-ip15/run.json)

### `t142x-b-a16-ipx-r2`

- **Date:** 2027-01-01T00:45:17+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices a16,ipx --profile classical --roles peripheral,central --run-id t142x-b-a16-ipx-r2`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `a16`: bearer=L2capCoc opened=2 switched=2
- `ipx`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `a16`: `scenario=link-coc role=peripheral peer=ipx mesh=lab-t142x-b-a16-ipx-r2 profile=classical run=t142x-b-a16-ipx-r2 duration=180 expect=coc`
- `ipx`: `scenario=link-coc role=central peer=a16 mesh=lab-t142x-b-a16-ipx-r2 profile=classical run=t142x-b-a16-ipx-r2 duration=180 expect=coc`

```text
  a16        pass       role=peripheral
  ipx        pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-b-a16-ipx-r2/a16.jsonl`](raw/t142x-b-a16-ipx-r2/a16.jsonl)
- [`raw/t142x-b-a16-ipx-r2/ipx.jsonl`](raw/t142x-b-a16-ipx-r2/ipx.jsonl)
- [`raw/t142x-b-a16-ipx-r2/run.json`](raw/t142x-b-a16-ipx-r2/run.json)

### `t142x-b-a16-se2016-r2`

- **Date:** 2027-01-01T00:55:18+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices a16,se2016 --profile classical --roles peripheral,central --run-id t142x-b-a16-se2016-r2`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `a16`: bearer=L2capCoc opened=2 switched=2
- `se2016`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `a16`: `scenario=link-coc role=peripheral peer=se2016 mesh=lab-t142x-b-a16-se2016-r2 profile=classical run=t142x-b-a16-se2016-r2 duration=180 expect=coc`
- `se2016`: `scenario=link-coc role=central peer=a16 mesh=lab-t142x-b-a16-se2016-r2 profile=classical run=t142x-b-a16-se2016-r2 duration=180 expect=coc`

```text
  a16        pass       role=peripheral
  se2016     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-b-a16-se2016-r2/a16.jsonl`](raw/t142x-b-a16-se2016-r2/a16.jsonl)
- [`raw/t142x-b-a16-se2016-r2/run.json`](raw/t142x-b-a16-se2016-r2/run.json)
- [`raw/t142x-b-a16-se2016-r2/se2016.jsonl`](raw/t142x-b-a16-se2016-r2/se2016.jsonl)

### `t142x-b-a16-se2020-r2`

- **Date:** 2027-01-01T00:35:25+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices a16,se2020 --profile classical --roles peripheral,central --run-id t142x-b-a16-se2020-r2`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `a16`: bearer=L2capCoc opened=2 switched=2
- `se2020`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `a16`: `scenario=link-coc role=peripheral peer=se2020 mesh=lab-t142x-b-a16-se2020-r2 profile=classical run=t142x-b-a16-se2020-r2 duration=180 expect=coc`
- `se2020`: `scenario=link-coc role=central peer=a16 mesh=lab-t142x-b-a16-se2020-r2 profile=classical run=t142x-b-a16-se2020-r2 duration=180 expect=coc`

```text
  a16        pass       role=peripheral
  se2020     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-b-a16-se2020-r2/a16.jsonl`](raw/t142x-b-a16-se2020-r2/a16.jsonl)
- [`raw/t142x-b-a16-se2020-r2/run.json`](raw/t142x-b-a16-se2020-r2/run.json)
- [`raw/t142x-b-a16-se2020-r2/se2020.jsonl`](raw/t142x-b-a16-se2020-r2/se2020.jsonl)

### `t142x-b-edge30-ip12mini`

- **Date:** 2026-12-31T21:09:41+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices edge30,ip12mini --profile classical --roles peripheral,central --run-id t142x-b-edge30-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `edge30`: bearer=L2capCoc opened=2 switched=2
- `ip12mini`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `edge30`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142x-b-edge30-ip12mini profile=classical run=t142x-b-edge30-ip12mini duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=central peer=edge30 mesh=lab-t142x-b-edge30-ip12mini profile=classical run=t142x-b-edge30-ip12mini duration=180 expect=coc`

```text
  edge30     pass       role=peripheral
  ip12mini   pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-b-edge30-ip12mini/edge30.jsonl`](raw/t142x-b-edge30-ip12mini/edge30.jsonl)
- [`raw/t142x-b-edge30-ip12mini/ip12mini.jsonl`](raw/t142x-b-edge30-ip12mini/ip12mini.jsonl)
- [`raw/t142x-b-edge30-ip12mini/run.json`](raw/t142x-b-edge30-ip12mini/run.json)

### `t142x-b-edge30-ip15`

- **Date:** 2026-12-31T20:56:36+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices edge30,ip15 --profile classical --roles peripheral,central --run-id t142x-b-edge30-ip15`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `edge30`: bearer=L2capCoc opened=2 switched=2
- `ip15`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `edge30`: `scenario=link-coc role=peripheral peer=ip15 mesh=lab-t142x-b-edge30-ip15 profile=classical run=t142x-b-edge30-ip15 duration=180 expect=coc`
- `ip15`: `scenario=link-coc role=central peer=edge30 mesh=lab-t142x-b-edge30-ip15 profile=classical run=t142x-b-edge30-ip15 duration=180 expect=coc`

```text
  edge30     pass       role=peripheral
  ip15       pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-b-edge30-ip15/edge30.jsonl`](raw/t142x-b-edge30-ip15/edge30.jsonl)
- [`raw/t142x-b-edge30-ip15/ip15.jsonl`](raw/t142x-b-edge30-ip15/ip15.jsonl)
- [`raw/t142x-b-edge30-ip15/run.json`](raw/t142x-b-edge30-ip15/run.json)

### `t142x-b-edge30-ipx`

- **Date:** 2026-12-31T21:13:05+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices edge30,ipx --profile classical --roles peripheral,central --run-id t142x-b-edge30-ipx`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `edge30`: bearer=L2capCoc opened=2 switched=2
- `ipx`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `edge30`: `scenario=link-coc role=peripheral peer=ipx mesh=lab-t142x-b-edge30-ipx profile=classical run=t142x-b-edge30-ipx duration=180 expect=coc`
- `ipx`: `scenario=link-coc role=central peer=edge30 mesh=lab-t142x-b-edge30-ipx profile=classical run=t142x-b-edge30-ipx duration=180 expect=coc`

```text
  edge30     pass       role=peripheral
  ipx        pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-b-edge30-ipx/edge30.jsonl`](raw/t142x-b-edge30-ipx/edge30.jsonl)
- [`raw/t142x-b-edge30-ipx/ipx.jsonl`](raw/t142x-b-edge30-ipx/ipx.jsonl)
- [`raw/t142x-b-edge30-ipx/run.json`](raw/t142x-b-edge30-ipx/run.json)

### `t142x-b-edge30-se2016`

- **Date:** 2026-12-31T21:23:03+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices edge30,se2016 --profile classical --roles peripheral,central --run-id t142x-b-edge30-se2016`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `edge30`: bearer=L2capCoc opened=2 switched=2
- `se2016`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `edge30`: `scenario=link-coc role=peripheral peer=se2016 mesh=lab-t142x-b-edge30-se2016 profile=classical run=t142x-b-edge30-se2016 duration=180 expect=coc`
- `se2016`: `scenario=link-coc role=central peer=edge30 mesh=lab-t142x-b-edge30-se2016 profile=classical run=t142x-b-edge30-se2016 duration=180 expect=coc`

```text
  edge30     pass       role=peripheral
  se2016     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-b-edge30-se2016/edge30.jsonl`](raw/t142x-b-edge30-se2016/edge30.jsonl)
- [`raw/t142x-b-edge30-se2016/run.json`](raw/t142x-b-edge30-se2016/run.json)
- [`raw/t142x-b-edge30-se2016/se2016.jsonl`](raw/t142x-b-edge30-se2016/se2016.jsonl)

### `t142x-b-edge30-se2020`

- **Date:** 2026-12-31T20:59:52+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices edge30,se2020 --profile classical --roles peripheral,central --run-id t142x-b-edge30-se2020`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `edge30`: bearer=L2capCoc opened=2 switched=2
- `se2020`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `edge30`: `scenario=link-coc role=peripheral peer=se2020 mesh=lab-t142x-b-edge30-se2020 profile=classical run=t142x-b-edge30-se2020 duration=180 expect=coc`
- `se2020`: `scenario=link-coc role=central peer=edge30 mesh=lab-t142x-b-edge30-se2020 profile=classical run=t142x-b-edge30-se2020 duration=180 expect=coc`

```text
  edge30     pass       role=peripheral
  se2020     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-b-edge30-se2020/edge30.jsonl`](raw/t142x-b-edge30-se2020/edge30.jsonl)
- [`raw/t142x-b-edge30-se2020/run.json`](raw/t142x-b-edge30-se2020/run.json)
- [`raw/t142x-b-edge30-se2020/se2020.jsonl`](raw/t142x-b-edge30-se2020/se2020.jsonl)

### `t142x-b-mi8-ip12mini`

- **Date:** 2026-12-31T19:51:09+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices mi8,ip12mini --profile classical --roles peripheral,central --run-id t142x-b-mi8-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: bearer=L2capCoc opened=2 switched=2
- `mi8`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `mi8`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142x-b-mi8-ip12mini profile=classical run=t142x-b-mi8-ip12mini duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=central peer=mi8 mesh=lab-t142x-b-mi8-ip12mini profile=classical run=t142x-b-mi8-ip12mini duration=180 expect=coc`

```text
  ip12mini   pass       role=central
  mi8        pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-b-mi8-ip12mini/ip12mini.jsonl`](raw/t142x-b-mi8-ip12mini/ip12mini.jsonl)
- [`raw/t142x-b-mi8-ip12mini/mi8.jsonl`](raw/t142x-b-mi8-ip12mini/mi8.jsonl)
- [`raw/t142x-b-mi8-ip12mini/run.json`](raw/t142x-b-mi8-ip12mini/run.json)

### `t142x-b-mi8-ip15`

- **Date:** 2026-12-31T19:44:04+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices mi8,ip15 --profile classical --roles peripheral,central --run-id t142x-b-mi8-ip15`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip15`: bearer=L2capCoc opened=2 switched=2
- `mi8`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `mi8`: `scenario=link-coc role=peripheral peer=ip15 mesh=lab-t142x-b-mi8-ip15 profile=classical run=t142x-b-mi8-ip15 duration=180 expect=coc`
- `ip15`: `scenario=link-coc role=central peer=mi8 mesh=lab-t142x-b-mi8-ip15 profile=classical run=t142x-b-mi8-ip15 duration=180 expect=coc`

```text
  ip15       pass       role=central
  mi8        pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-b-mi8-ip15/ip15.jsonl`](raw/t142x-b-mi8-ip15/ip15.jsonl)
- [`raw/t142x-b-mi8-ip15/mi8.jsonl`](raw/t142x-b-mi8-ip15/mi8.jsonl)
- [`raw/t142x-b-mi8-ip15/run.json`](raw/t142x-b-mi8-ip15/run.json)

### `t142x-b-mi8-ipx-r2`

- **Date:** 2027-01-01T01:08:25+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices mi8,ipx --profile classical --roles peripheral,central --run-id t142x-b-mi8-ipx-r2`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ipx`: bearer=L2capCoc opened=2 switched=2
- `mi8`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `mi8`: `scenario=link-coc role=peripheral peer=ipx mesh=lab-t142x-b-mi8-ipx-r2 profile=classical run=t142x-b-mi8-ipx-r2 duration=180 expect=coc`
- `ipx`: `scenario=link-coc role=central peer=mi8 mesh=lab-t142x-b-mi8-ipx-r2 profile=classical run=t142x-b-mi8-ipx-r2 duration=180 expect=coc`

```text
  ipx        pass       role=central
  mi8        pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-b-mi8-ipx-r2/ipx.jsonl`](raw/t142x-b-mi8-ipx-r2/ipx.jsonl)
- [`raw/t142x-b-mi8-ipx-r2/mi8.jsonl`](raw/t142x-b-mi8-ipx-r2/mi8.jsonl)
- [`raw/t142x-b-mi8-ipx-r2/run.json`](raw/t142x-b-mi8-ipx-r2/run.json)

### `t142x-b-mi8-se2016-r2`

- **Date:** 2027-01-01T01:11:44+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices mi8,se2016 --profile classical --roles peripheral,central --run-id t142x-b-mi8-se2016-r2`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `mi8`: bearer=L2capCoc opened=2 switched=2
- `se2016`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `mi8`: `scenario=link-coc role=peripheral peer=se2016 mesh=lab-t142x-b-mi8-se2016-r2 profile=classical run=t142x-b-mi8-se2016-r2 duration=180 expect=coc`
- `se2016`: `scenario=link-coc role=central peer=mi8 mesh=lab-t142x-b-mi8-se2016-r2 profile=classical run=t142x-b-mi8-se2016-r2 duration=180 expect=coc`

```text
  mi8        pass       role=peripheral
  se2016     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-b-mi8-se2016-r2/mi8.jsonl`](raw/t142x-b-mi8-se2016-r2/mi8.jsonl)
- [`raw/t142x-b-mi8-se2016-r2/run.json`](raw/t142x-b-mi8-se2016-r2/run.json)
- [`raw/t142x-b-mi8-se2016-r2/se2016.jsonl`](raw/t142x-b-mi8-se2016-r2/se2016.jsonl)

### `t142x-b-mi8-se2020-r2`

- **Date:** 2027-01-01T01:01:48+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices mi8,se2020 --profile classical --roles peripheral,central --run-id t142x-b-mi8-se2020-r2`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `mi8`: bearer=L2capCoc opened=2 switched=2
- `se2020`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `mi8`: `scenario=link-coc role=peripheral peer=se2020 mesh=lab-t142x-b-mi8-se2020-r2 profile=classical run=t142x-b-mi8-se2020-r2 duration=180 expect=coc`
- `se2020`: `scenario=link-coc role=central peer=mi8 mesh=lab-t142x-b-mi8-se2020-r2 profile=classical run=t142x-b-mi8-se2020-r2 duration=180 expect=coc`

```text
  mi8        pass       role=peripheral
  se2020     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-b-mi8-se2020-r2/mi8.jsonl`](raw/t142x-b-mi8-se2020-r2/mi8.jsonl)
- [`raw/t142x-b-mi8-se2020-r2/run.json`](raw/t142x-b-mi8-se2020-r2/run.json)
- [`raw/t142x-b-mi8-se2020-r2/se2020.jsonl`](raw/t142x-b-mi8-se2020-r2/se2020.jsonl)

### `t142x-b-nothing2-ip12mini`

- **Date:** 2026-12-31T20:08:55+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices nothing2,ip12mini --profile classical --roles peripheral,central --run-id t142x-b-nothing2-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: bearer=L2capCoc opened=2 switched=2
- `nothing2`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `nothing2`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142x-b-nothing2-ip12mini profile=classical run=t142x-b-nothing2-ip12mini duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=central peer=nothing2 mesh=lab-t142x-b-nothing2-ip12mini profile=classical run=t142x-b-nothing2-ip12mini duration=180 expect=coc`

```text
  ip12mini   pass       role=central
  nothing2   pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-b-nothing2-ip12mini/ip12mini.jsonl`](raw/t142x-b-nothing2-ip12mini/ip12mini.jsonl)
- [`raw/t142x-b-nothing2-ip12mini/nothing2.jsonl`](raw/t142x-b-nothing2-ip12mini/nothing2.jsonl)
- [`raw/t142x-b-nothing2-ip12mini/run.json`](raw/t142x-b-nothing2-ip12mini/run.json)

### `t142x-b-nothing2-ip15`

- **Date:** 2026-12-31T20:02:03+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices nothing2,ip15 --profile classical --roles peripheral,central --run-id t142x-b-nothing2-ip15`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip15`: bearer=L2capCoc opened=2 switched=2
- `nothing2`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `nothing2`: `scenario=link-coc role=peripheral peer=ip15 mesh=lab-t142x-b-nothing2-ip15 profile=classical run=t142x-b-nothing2-ip15 duration=180 expect=coc`
- `ip15`: `scenario=link-coc role=central peer=nothing2 mesh=lab-t142x-b-nothing2-ip15 profile=classical run=t142x-b-nothing2-ip15 duration=180 expect=coc`

```text
  ip15       pass       role=central
  nothing2   pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-b-nothing2-ip15/ip15.jsonl`](raw/t142x-b-nothing2-ip15/ip15.jsonl)
- [`raw/t142x-b-nothing2-ip15/nothing2.jsonl`](raw/t142x-b-nothing2-ip15/nothing2.jsonl)
- [`raw/t142x-b-nothing2-ip15/run.json`](raw/t142x-b-nothing2-ip15/run.json)

### `t142x-b-nothing2-ipx-r2`

- **Date:** 2027-01-01T01:28:21+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices nothing2,ipx --profile classical --roles peripheral,central --run-id t142x-b-nothing2-ipx-r2`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ipx`: bearer=L2capCoc opened=2 switched=2
- `nothing2`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `nothing2`: `scenario=link-coc role=peripheral peer=ipx mesh=lab-t142x-b-nothing2-ipx-r2 profile=classical run=t142x-b-nothing2-ipx-r2 duration=180 expect=coc`
- `ipx`: `scenario=link-coc role=central peer=nothing2 mesh=lab-t142x-b-nothing2-ipx-r2 profile=classical run=t142x-b-nothing2-ipx-r2 duration=180 expect=coc`

```text
  ipx        pass       role=central
  nothing2   pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-b-nothing2-ipx-r2/ipx.jsonl`](raw/t142x-b-nothing2-ipx-r2/ipx.jsonl)
- [`raw/t142x-b-nothing2-ipx-r2/nothing2.jsonl`](raw/t142x-b-nothing2-ipx-r2/nothing2.jsonl)
- [`raw/t142x-b-nothing2-ipx-r2/run.json`](raw/t142x-b-nothing2-ipx-r2/run.json)

### `t142x-b-nothing2-se2016-r2`

- **Date:** 2027-01-01T01:38:15+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices nothing2,se2016 --profile classical --roles peripheral,central --run-id t142x-b-nothing2-se2016-r2`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `nothing2`: bearer=L2capCoc opened=2 switched=2
- `se2016`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `nothing2`: `scenario=link-coc role=peripheral peer=se2016 mesh=lab-t142x-b-nothing2-se2016-r2 profile=classical run=t142x-b-nothing2-se2016-r2 duration=180 expect=coc`
- `se2016`: `scenario=link-coc role=central peer=nothing2 mesh=lab-t142x-b-nothing2-se2016-r2 profile=classical run=t142x-b-nothing2-se2016-r2 duration=180 expect=coc`

```text
  nothing2   pass       role=peripheral
  se2016     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-b-nothing2-se2016-r2/nothing2.jsonl`](raw/t142x-b-nothing2-se2016-r2/nothing2.jsonl)
- [`raw/t142x-b-nothing2-se2016-r2/run.json`](raw/t142x-b-nothing2-se2016-r2/run.json)
- [`raw/t142x-b-nothing2-se2016-r2/se2016.jsonl`](raw/t142x-b-nothing2-se2016-r2/se2016.jsonl)

### `t142x-b-nothing2-se2020-r2`

- **Date:** 2027-01-01T01:21:45+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices nothing2,se2020 --profile classical --roles peripheral,central --run-id t142x-b-nothing2-se2020-r2`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `nothing2`: bearer=L2capCoc opened=2 switched=2
- `se2020`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `nothing2`: `scenario=link-coc role=peripheral peer=se2020 mesh=lab-t142x-b-nothing2-se2020-r2 profile=classical run=t142x-b-nothing2-se2020-r2 duration=180 expect=coc`
- `se2020`: `scenario=link-coc role=central peer=nothing2 mesh=lab-t142x-b-nothing2-se2020-r2 profile=classical run=t142x-b-nothing2-se2020-r2 duration=180 expect=coc`

```text
  nothing2   pass       role=peripheral
  se2020     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-b-nothing2-se2020-r2/nothing2.jsonl`](raw/t142x-b-nothing2-se2020-r2/nothing2.jsonl)
- [`raw/t142x-b-nothing2-se2020-r2/run.json`](raw/t142x-b-nothing2-se2020-r2/run.json)
- [`raw/t142x-b-nothing2-se2020-r2/se2020.jsonl`](raw/t142x-b-nothing2-se2020-r2/se2020.jsonl)

### `t142x-b-oneplus6-ip12mini`

- **Date:** 2026-12-31T23:37:21+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices oneplus6,ip12mini --profile classical --roles peripheral,central --run-id t142x-b-oneplus6-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: none
- `oneplus6`: none

Launch arguments:

- `oneplus6`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142x-b-oneplus6-ip12mini profile=classical run=t142x-b-oneplus6-ip12mini duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=central peer=oneplus6 mesh=lab-t142x-b-oneplus6-ip12mini profile=classical run=t142x-b-oneplus6-ip12mini duration=180 expect=coc`

```text
  ip12mini   fail       no peer linked
  oneplus6   fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-b-oneplus6-ip12mini/ip12mini.jsonl`](raw/t142x-b-oneplus6-ip12mini/ip12mini.jsonl)
- [`raw/t142x-b-oneplus6-ip12mini/oneplus6.jsonl`](raw/t142x-b-oneplus6-ip12mini/oneplus6.jsonl)
- [`raw/t142x-b-oneplus6-ip12mini/run.json`](raw/t142x-b-oneplus6-ip12mini/run.json)

### `t142x-b-oneplus6-ip15`

- **Date:** 2026-12-31T23:23:43+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices oneplus6,ip15 --profile classical --roles peripheral,central --run-id t142x-b-oneplus6-ip15`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip15`: none
- `oneplus6`: none

Launch arguments:

- `oneplus6`: `scenario=link-coc role=peripheral peer=ip15 mesh=lab-t142x-b-oneplus6-ip15 profile=classical run=t142x-b-oneplus6-ip15 duration=180 expect=coc`
- `ip15`: `scenario=link-coc role=central peer=oneplus6 mesh=lab-t142x-b-oneplus6-ip15 profile=classical run=t142x-b-oneplus6-ip15 duration=180 expect=coc`

```text
  ip15       fail       no peer linked
  oneplus6   fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-b-oneplus6-ip15/ip15.jsonl`](raw/t142x-b-oneplus6-ip15/ip15.jsonl)
- [`raw/t142x-b-oneplus6-ip15/oneplus6.jsonl`](raw/t142x-b-oneplus6-ip15/oneplus6.jsonl)
- [`raw/t142x-b-oneplus6-ip15/run.json`](raw/t142x-b-oneplus6-ip15/run.json)

### `t142x-b-oneplus6-ipx`

- **Date:** 2026-12-31T23:40:48+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices oneplus6,ipx --profile classical --roles peripheral,central --run-id t142x-b-oneplus6-ipx`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ipx`: none
- `oneplus6`: none

Launch arguments:

- `oneplus6`: `scenario=link-coc role=peripheral peer=ipx mesh=lab-t142x-b-oneplus6-ipx profile=classical run=t142x-b-oneplus6-ipx duration=180 expect=coc`
- `ipx`: `scenario=link-coc role=central peer=oneplus6 mesh=lab-t142x-b-oneplus6-ipx profile=classical run=t142x-b-oneplus6-ipx duration=180 expect=coc`

```text
  ipx        fail       no peer linked
  oneplus6   fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-b-oneplus6-ipx/ipx.jsonl`](raw/t142x-b-oneplus6-ipx/ipx.jsonl)
- [`raw/t142x-b-oneplus6-ipx/oneplus6.jsonl`](raw/t142x-b-oneplus6-ipx/oneplus6.jsonl)
- [`raw/t142x-b-oneplus6-ipx/run.json`](raw/t142x-b-oneplus6-ipx/run.json)

### `t142x-b-oneplus6-se2016`

- **Date:** 2026-12-31T23:51:15+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices oneplus6,se2016 --profile classical --roles peripheral,central --run-id t142x-b-oneplus6-se2016`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `oneplus6`: none
- `se2016`: none

Launch arguments:

- `oneplus6`: `scenario=link-coc role=peripheral peer=se2016 mesh=lab-t142x-b-oneplus6-se2016 profile=classical run=t142x-b-oneplus6-se2016 duration=180 expect=coc`
- `se2016`: `scenario=link-coc role=central peer=oneplus6 mesh=lab-t142x-b-oneplus6-se2016 profile=classical run=t142x-b-oneplus6-se2016 duration=180 expect=coc`

```text
  oneplus6   fail       no peer linked
  se2016     fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-b-oneplus6-se2016/oneplus6.jsonl`](raw/t142x-b-oneplus6-se2016/oneplus6.jsonl)
- [`raw/t142x-b-oneplus6-se2016/run.json`](raw/t142x-b-oneplus6-se2016/run.json)
- [`raw/t142x-b-oneplus6-se2016/se2016.jsonl`](raw/t142x-b-oneplus6-se2016/se2016.jsonl)

### `t142x-b-oneplus6-se2020`

- **Date:** 2026-12-31T23:27:11+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices oneplus6,se2020 --profile classical --roles peripheral,central --run-id t142x-b-oneplus6-se2020`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `oneplus6`: none
- `se2020`: none

Launch arguments:

- `oneplus6`: `scenario=link-coc role=peripheral peer=se2020 mesh=lab-t142x-b-oneplus6-se2020 profile=classical run=t142x-b-oneplus6-se2020 duration=180 expect=coc`
- `se2020`: `scenario=link-coc role=central peer=oneplus6 mesh=lab-t142x-b-oneplus6-se2020 profile=classical run=t142x-b-oneplus6-se2020 duration=180 expect=coc`

```text
  oneplus6   fail       no peer linked
  se2020     fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-b-oneplus6-se2020/oneplus6.jsonl`](raw/t142x-b-oneplus6-se2020/oneplus6.jsonl)
- [`raw/t142x-b-oneplus6-se2020/run.json`](raw/t142x-b-oneplus6-se2020/run.json)
- [`raw/t142x-b-oneplus6-se2020/se2020.jsonl`](raw/t142x-b-oneplus6-se2020/se2020.jsonl)

### `t142x-b-p10lite-ip12mini`

- **Date:** 2026-12-31T21:43:43+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices p10lite,ip12mini --profile classical --roles peripheral,central --run-id t142x-b-p10lite-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: none
- `p10lite`: none

Launch arguments:

- `p10lite`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142x-b-p10lite-ip12mini profile=classical run=t142x-b-p10lite-ip12mini duration=180 expect=gatt`
- `ip12mini`: `scenario=link-coc role=central peer=p10lite mesh=lab-t142x-b-p10lite-ip12mini profile=classical run=t142x-b-p10lite-ip12mini duration=180 expect=gatt`

```text
  ip12mini   fail       no peer linked
  p10lite    fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-b-p10lite-ip12mini/ip12mini.jsonl`](raw/t142x-b-p10lite-ip12mini/ip12mini.jsonl)
- [`raw/t142x-b-p10lite-ip12mini/p10lite.jsonl`](raw/t142x-b-p10lite-ip12mini/p10lite.jsonl)
- [`raw/t142x-b-p10lite-ip12mini/run.json`](raw/t142x-b-p10lite-ip12mini/run.json)

### `t142x-b-p10lite-ip15`

- **Date:** 2026-12-31T21:29:48+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices p10lite,ip15 --profile classical --roles peripheral,central --run-id t142x-b-p10lite-ip15`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip15`: none
- `p10lite`: none

Launch arguments:

- `p10lite`: `scenario=link-coc role=peripheral peer=ip15 mesh=lab-t142x-b-p10lite-ip15 profile=classical run=t142x-b-p10lite-ip15 duration=180 expect=gatt`
- `ip15`: `scenario=link-coc role=central peer=p10lite mesh=lab-t142x-b-p10lite-ip15 profile=classical run=t142x-b-p10lite-ip15 duration=180 expect=gatt`

```text
  ip15       fail       no peer linked
  p10lite    fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-b-p10lite-ip15/ip15.jsonl`](raw/t142x-b-p10lite-ip15/ip15.jsonl)
- [`raw/t142x-b-p10lite-ip15/p10lite.jsonl`](raw/t142x-b-p10lite-ip15/p10lite.jsonl)
- [`raw/t142x-b-p10lite-ip15/run.json`](raw/t142x-b-p10lite-ip15/run.json)

### `t142x-b-p10lite-ipx`

- **Date:** 2026-12-31T21:54:12+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices p10lite,ipx --profile classical --roles peripheral,central --run-id t142x-b-p10lite-ipx`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ipx`: none
- `p10lite`: none

Launch arguments:

- `p10lite`: `scenario=link-coc role=peripheral peer=ipx mesh=lab-t142x-b-p10lite-ipx profile=classical run=t142x-b-p10lite-ipx duration=180 expect=gatt`
- `ipx`: `scenario=link-coc role=central peer=p10lite mesh=lab-t142x-b-p10lite-ipx profile=classical run=t142x-b-p10lite-ipx duration=180 expect=gatt`

```text
  ipx        fail       no peer linked
  p10lite    fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-b-p10lite-ipx/ipx.jsonl`](raw/t142x-b-p10lite-ipx/ipx.jsonl)
- [`raw/t142x-b-p10lite-ipx/p10lite.jsonl`](raw/t142x-b-p10lite-ipx/p10lite.jsonl)
- [`raw/t142x-b-p10lite-ipx/run.json`](raw/t142x-b-p10lite-ipx/run.json)

### `t142x-b-p10lite-se2016`

- **Date:** 2026-12-31T21:57:38+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices p10lite,se2016 --profile classical --roles peripheral,central --run-id t142x-b-p10lite-se2016`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `p10lite`: none
- `se2016`: none

Launch arguments:

- `p10lite`: `scenario=link-coc role=peripheral peer=se2016 mesh=lab-t142x-b-p10lite-se2016 profile=classical run=t142x-b-p10lite-se2016 duration=180 expect=gatt`
- `se2016`: `scenario=link-coc role=central peer=p10lite mesh=lab-t142x-b-p10lite-se2016 profile=classical run=t142x-b-p10lite-se2016 duration=180 expect=gatt`

```text
  p10lite    fail       no peer linked
  se2016     fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-b-p10lite-se2016/p10lite.jsonl`](raw/t142x-b-p10lite-se2016/p10lite.jsonl)
- [`raw/t142x-b-p10lite-se2016/run.json`](raw/t142x-b-p10lite-se2016/run.json)
- [`raw/t142x-b-p10lite-se2016/se2016.jsonl`](raw/t142x-b-p10lite-se2016/se2016.jsonl)

### `t142x-b-p10lite-se2020`

- **Date:** 2026-12-31T21:40:12+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices p10lite,se2020 --profile classical --roles peripheral,central --run-id t142x-b-p10lite-se2020`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `p10lite`: none
- `se2020`: none

Launch arguments:

- `p10lite`: `scenario=link-coc role=peripheral peer=se2020 mesh=lab-t142x-b-p10lite-se2020 profile=classical run=t142x-b-p10lite-se2020 duration=180 expect=gatt`
- `se2020`: `scenario=link-coc role=central peer=p10lite mesh=lab-t142x-b-p10lite-se2020 profile=classical run=t142x-b-p10lite-se2020 duration=180 expect=gatt`

```text
  p10lite    fail       no peer linked
  se2020     fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-b-p10lite-se2020/p10lite.jsonl`](raw/t142x-b-p10lite-se2020/p10lite.jsonl)
- [`raw/t142x-b-p10lite-se2020/run.json`](raw/t142x-b-p10lite-se2020/run.json)
- [`raw/t142x-b-p10lite-se2020/se2020.jsonl`](raw/t142x-b-p10lite-se2020/se2020.jsonl)

### `t142x-b-pixel4a-ip12mini`

- **Date:** 2026-12-31T22:24:28+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel4a,ip12mini --profile classical --roles peripheral,central --run-id t142x-b-pixel4a-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: bearer=L2capCoc opened=2 switched=2
- `pixel4a`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel4a`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142x-b-pixel4a-ip12mini profile=classical run=t142x-b-pixel4a-ip12mini duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=central peer=pixel4a mesh=lab-t142x-b-pixel4a-ip12mini profile=classical run=t142x-b-pixel4a-ip12mini duration=180 expect=coc`

```text
  ip12mini   pass       role=central
  pixel4a    pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-b-pixel4a-ip12mini/ip12mini.jsonl`](raw/t142x-b-pixel4a-ip12mini/ip12mini.jsonl)
- [`raw/t142x-b-pixel4a-ip12mini/pixel4a.jsonl`](raw/t142x-b-pixel4a-ip12mini/pixel4a.jsonl)
- [`raw/t142x-b-pixel4a-ip12mini/run.json`](raw/t142x-b-pixel4a-ip12mini/run.json)

### `t142x-b-pixel4a-ip15`

- **Date:** 2026-12-31T22:11:07+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel4a,ip15 --profile classical --roles peripheral,central --run-id t142x-b-pixel4a-ip15`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip15`: bearer=L2capCoc opened=2 switched=2
- `pixel4a`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel4a`: `scenario=link-coc role=peripheral peer=ip15 mesh=lab-t142x-b-pixel4a-ip15 profile=classical run=t142x-b-pixel4a-ip15 duration=180 expect=coc`
- `ip15`: `scenario=link-coc role=central peer=pixel4a mesh=lab-t142x-b-pixel4a-ip15 profile=classical run=t142x-b-pixel4a-ip15 duration=180 expect=coc`

```text
  ip15       pass       role=central
  pixel4a    pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-b-pixel4a-ip15/ip15.jsonl`](raw/t142x-b-pixel4a-ip15/ip15.jsonl)
- [`raw/t142x-b-pixel4a-ip15/pixel4a.jsonl`](raw/t142x-b-pixel4a-ip15/pixel4a.jsonl)
- [`raw/t142x-b-pixel4a-ip15/run.json`](raw/t142x-b-pixel4a-ip15/run.json)

### `t142x-b-pixel4a-ipx`

- **Date:** 2026-12-31T22:27:53+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel4a,ipx --profile classical --roles peripheral,central --run-id t142x-b-pixel4a-ipx`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ipx`: bearer=L2capCoc opened=2 switched=2
- `pixel4a`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel4a`: `scenario=link-coc role=peripheral peer=ipx mesh=lab-t142x-b-pixel4a-ipx profile=classical run=t142x-b-pixel4a-ipx duration=180 expect=coc`
- `ipx`: `scenario=link-coc role=central peer=pixel4a mesh=lab-t142x-b-pixel4a-ipx profile=classical run=t142x-b-pixel4a-ipx duration=180 expect=coc`

```text
  ipx        pass       role=central
  pixel4a    pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-b-pixel4a-ipx/ipx.jsonl`](raw/t142x-b-pixel4a-ipx/ipx.jsonl)
- [`raw/t142x-b-pixel4a-ipx/pixel4a.jsonl`](raw/t142x-b-pixel4a-ipx/pixel4a.jsonl)
- [`raw/t142x-b-pixel4a-ipx/run.json`](raw/t142x-b-pixel4a-ipx/run.json)

### `t142x-b-pixel4a-se2016`

- **Date:** 2026-12-31T22:37:47+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel4a,se2016 --profile classical --roles peripheral,central --run-id t142x-b-pixel4a-se2016`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `pixel4a`: bearer=L2capCoc opened=2 switched=2
- `se2016`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel4a`: `scenario=link-coc role=peripheral peer=se2016 mesh=lab-t142x-b-pixel4a-se2016 profile=classical run=t142x-b-pixel4a-se2016 duration=180 expect=coc`
- `se2016`: `scenario=link-coc role=central peer=pixel4a mesh=lab-t142x-b-pixel4a-se2016 profile=classical run=t142x-b-pixel4a-se2016 duration=180 expect=coc`

```text
  pixel4a    pass       role=peripheral
  se2016     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-b-pixel4a-se2016/pixel4a.jsonl`](raw/t142x-b-pixel4a-se2016/pixel4a.jsonl)
- [`raw/t142x-b-pixel4a-se2016/run.json`](raw/t142x-b-pixel4a-se2016/run.json)
- [`raw/t142x-b-pixel4a-se2016/se2016.jsonl`](raw/t142x-b-pixel4a-se2016/se2016.jsonl)

### `t142x-b-pixel4a-se2020`

- **Date:** 2026-12-31T22:14:26+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel4a,se2020 --profile classical --roles peripheral,central --run-id t142x-b-pixel4a-se2020`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `pixel4a`: bearer=L2capCoc opened=2 switched=2
- `se2020`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel4a`: `scenario=link-coc role=peripheral peer=se2020 mesh=lab-t142x-b-pixel4a-se2020 profile=classical run=t142x-b-pixel4a-se2020 duration=180 expect=coc`
- `se2020`: `scenario=link-coc role=central peer=pixel4a mesh=lab-t142x-b-pixel4a-se2020 profile=classical run=t142x-b-pixel4a-se2020 duration=180 expect=coc`

```text
  pixel4a    pass       role=peripheral
  se2020     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-b-pixel4a-se2020/pixel4a.jsonl`](raw/t142x-b-pixel4a-se2020/pixel4a.jsonl)
- [`raw/t142x-b-pixel4a-se2020/run.json`](raw/t142x-b-pixel4a-se2020/run.json)
- [`raw/t142x-b-pixel4a-se2020/se2020.jsonl`](raw/t142x-b-pixel4a-se2020/se2020.jsonl)

### `t142x-b-pixel6-ip12mini`

- **Date:** 2026-12-31T19:30:25+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel6,ip12mini --profile classical --roles peripheral,central --run-id t142x-b-pixel6-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: bearer=L2capCoc opened=3 switched=3
- `pixel6`: bearer=L2capCoc opened=3 switched=3

Launch arguments:

- `pixel6`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142x-b-pixel6-ip12mini profile=classical run=t142x-b-pixel6-ip12mini duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=central peer=pixel6 mesh=lab-t142x-b-pixel6-ip12mini profile=classical run=t142x-b-pixel6-ip12mini duration=180 expect=coc`

```text
  ip12mini   fail       role=central the link opened 3 times, expected 2; the link closed 2 times, expected 1
  pixel6     fail       role=peripheral the link opened 3 times, expected 2; the link closed 2 times, expected 1
result: fail
```

Raw results:

- [`raw/t142x-b-pixel6-ip12mini/ip12mini.jsonl`](raw/t142x-b-pixel6-ip12mini/ip12mini.jsonl)
- [`raw/t142x-b-pixel6-ip12mini/pixel6.jsonl`](raw/t142x-b-pixel6-ip12mini/pixel6.jsonl)
- [`raw/t142x-b-pixel6-ip12mini/run.json`](raw/t142x-b-pixel6-ip12mini/run.json)

### `t142x-b-pixel7pro-ip12mini`

- **Date:** 2026-12-31T20:29:57+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel7pro,ip12mini --profile classical --roles peripheral,central --run-id t142x-b-pixel7pro-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: bearer=L2capCoc opened=2 switched=2
- `pixel7pro`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel7pro`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142x-b-pixel7pro-ip12mini profile=classical run=t142x-b-pixel7pro-ip12mini duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=central peer=pixel7pro mesh=lab-t142x-b-pixel7pro-ip12mini profile=classical run=t142x-b-pixel7pro-ip12mini duration=180 expect=coc`

```text
  ip12mini   pass       role=central
  pixel7pro  pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-b-pixel7pro-ip12mini/ip12mini.jsonl`](raw/t142x-b-pixel7pro-ip12mini/ip12mini.jsonl)
- [`raw/t142x-b-pixel7pro-ip12mini/pixel7pro.jsonl`](raw/t142x-b-pixel7pro-ip12mini/pixel7pro.jsonl)
- [`raw/t142x-b-pixel7pro-ip12mini/run.json`](raw/t142x-b-pixel7pro-ip12mini/run.json)

### `t142x-b-pixel7pro-ip15`

- **Date:** 2026-12-31T20:16:13+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel7pro,ip15 --profile classical --roles peripheral,central --run-id t142x-b-pixel7pro-ip15`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip15`: bearer=L2capCoc opened=2 switched=2
- `pixel7pro`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel7pro`: `scenario=link-coc role=peripheral peer=ip15 mesh=lab-t142x-b-pixel7pro-ip15 profile=classical run=t142x-b-pixel7pro-ip15 duration=180 expect=coc`
- `ip15`: `scenario=link-coc role=central peer=pixel7pro mesh=lab-t142x-b-pixel7pro-ip15 profile=classical run=t142x-b-pixel7pro-ip15 duration=180 expect=coc`

```text
  ip15       pass       role=central
  pixel7pro  pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-b-pixel7pro-ip15/ip15.jsonl`](raw/t142x-b-pixel7pro-ip15/ip15.jsonl)
- [`raw/t142x-b-pixel7pro-ip15/pixel7pro.jsonl`](raw/t142x-b-pixel7pro-ip15/pixel7pro.jsonl)
- [`raw/t142x-b-pixel7pro-ip15/run.json`](raw/t142x-b-pixel7pro-ip15/run.json)

### `t142x-b-pixel7pro-ipx`

- **Date:** 2026-12-31T20:39:56+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel7pro,ipx --profile classical --roles peripheral,central --run-id t142x-b-pixel7pro-ipx`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ipx`: bearer=L2capCoc opened=2 switched=2
- `pixel7pro`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel7pro`: `scenario=link-coc role=peripheral peer=ipx mesh=lab-t142x-b-pixel7pro-ipx profile=classical run=t142x-b-pixel7pro-ipx duration=180 expect=coc`
- `ipx`: `scenario=link-coc role=central peer=pixel7pro mesh=lab-t142x-b-pixel7pro-ipx profile=classical run=t142x-b-pixel7pro-ipx duration=180 expect=coc`

```text
  ipx        pass       role=central
  pixel7pro  pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-b-pixel7pro-ipx/ipx.jsonl`](raw/t142x-b-pixel7pro-ipx/ipx.jsonl)
- [`raw/t142x-b-pixel7pro-ipx/pixel7pro.jsonl`](raw/t142x-b-pixel7pro-ipx/pixel7pro.jsonl)
- [`raw/t142x-b-pixel7pro-ipx/run.json`](raw/t142x-b-pixel7pro-ipx/run.json)

### `t142x-b-pixel7pro-se2016`

- **Date:** 2026-12-31T20:43:17+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel7pro,se2016 --profile classical --roles peripheral,central --run-id t142x-b-pixel7pro-se2016`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `pixel7pro`: bearer=L2capCoc opened=2 switched=2
- `se2016`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel7pro`: `scenario=link-coc role=peripheral peer=se2016 mesh=lab-t142x-b-pixel7pro-se2016 profile=classical run=t142x-b-pixel7pro-se2016 duration=180 expect=coc`
- `se2016`: `scenario=link-coc role=central peer=pixel7pro mesh=lab-t142x-b-pixel7pro-se2016 profile=classical run=t142x-b-pixel7pro-se2016 duration=180 expect=coc`

```text
  pixel7pro  pass       role=peripheral
  se2016     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-b-pixel7pro-se2016/pixel7pro.jsonl`](raw/t142x-b-pixel7pro-se2016/pixel7pro.jsonl)
- [`raw/t142x-b-pixel7pro-se2016/run.json`](raw/t142x-b-pixel7pro-se2016/run.json)
- [`raw/t142x-b-pixel7pro-se2016/se2016.jsonl`](raw/t142x-b-pixel7pro-se2016/se2016.jsonl)

### `t142x-b-pixel7pro-se2020`

- **Date:** 2026-12-31T20:26:30+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel7pro,se2020 --profile classical --roles peripheral,central --run-id t142x-b-pixel7pro-se2020`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `pixel7pro`: bearer=L2capCoc opened=2 switched=2
- `se2020`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel7pro`: `scenario=link-coc role=peripheral peer=se2020 mesh=lab-t142x-b-pixel7pro-se2020 profile=classical run=t142x-b-pixel7pro-se2020 duration=180 expect=coc`
- `se2020`: `scenario=link-coc role=central peer=pixel7pro mesh=lab-t142x-b-pixel7pro-se2020 profile=classical run=t142x-b-pixel7pro-se2020 duration=180 expect=coc`

```text
  pixel7pro  pass       role=peripheral
  se2020     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-b-pixel7pro-se2020/pixel7pro.jsonl`](raw/t142x-b-pixel7pro-se2020/pixel7pro.jsonl)
- [`raw/t142x-b-pixel7pro-se2020/run.json`](raw/t142x-b-pixel7pro-se2020/run.json)
- [`raw/t142x-b-pixel7pro-se2020/se2020.jsonl`](raw/t142x-b-pixel7pro-se2020/se2020.jsonl)

### `t142x-b-s10e-ip12mini`

- **Date:** 2026-12-31T22:57:20+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices s10e,ip12mini --profile classical --roles peripheral,central --run-id t142x-b-s10e-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: bearer=L2capCoc opened=2 switched=2
- `s10e`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `s10e`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142x-b-s10e-ip12mini profile=classical run=t142x-b-s10e-ip12mini duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=central peer=s10e mesh=lab-t142x-b-s10e-ip12mini profile=classical run=t142x-b-s10e-ip12mini duration=180 expect=coc`

```text
  ip12mini   pass       role=central
  s10e       pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-b-s10e-ip12mini/ip12mini.jsonl`](raw/t142x-b-s10e-ip12mini/ip12mini.jsonl)
- [`raw/t142x-b-s10e-ip12mini/run.json`](raw/t142x-b-s10e-ip12mini/run.json)
- [`raw/t142x-b-s10e-ip12mini/s10e.jsonl`](raw/t142x-b-s10e-ip12mini/s10e.jsonl)

### `t142x-b-s10e-ip15`

- **Date:** 2026-12-31T22:44:20+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices s10e,ip15 --profile classical --roles peripheral,central --run-id t142x-b-s10e-ip15`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip15`: bearer=L2capCoc opened=2 switched=2
- `s10e`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `s10e`: `scenario=link-coc role=peripheral peer=ip15 mesh=lab-t142x-b-s10e-ip15 profile=classical run=t142x-b-s10e-ip15 duration=180 expect=coc`
- `ip15`: `scenario=link-coc role=central peer=s10e mesh=lab-t142x-b-s10e-ip15 profile=classical run=t142x-b-s10e-ip15 duration=180 expect=coc`

```text
  ip15       pass       role=central
  s10e       pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-b-s10e-ip15/ip15.jsonl`](raw/t142x-b-s10e-ip15/ip15.jsonl)
- [`raw/t142x-b-s10e-ip15/run.json`](raw/t142x-b-s10e-ip15/run.json)
- [`raw/t142x-b-s10e-ip15/s10e.jsonl`](raw/t142x-b-s10e-ip15/s10e.jsonl)

### `t142x-b-s10e-ipx`

- **Date:** 2026-12-31T23:07:09+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices s10e,ipx --profile classical --roles peripheral,central --run-id t142x-b-s10e-ipx`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ipx`: bearer=L2capCoc opened=2 switched=2
- `s10e`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `s10e`: `scenario=link-coc role=peripheral peer=ipx mesh=lab-t142x-b-s10e-ipx profile=classical run=t142x-b-s10e-ipx duration=180 expect=coc`
- `ipx`: `scenario=link-coc role=central peer=s10e mesh=lab-t142x-b-s10e-ipx profile=classical run=t142x-b-s10e-ipx duration=180 expect=coc`

```text
  ipx        pass       role=central
  s10e       pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-b-s10e-ipx/ipx.jsonl`](raw/t142x-b-s10e-ipx/ipx.jsonl)
- [`raw/t142x-b-s10e-ipx/run.json`](raw/t142x-b-s10e-ipx/run.json)
- [`raw/t142x-b-s10e-ipx/s10e.jsonl`](raw/t142x-b-s10e-ipx/s10e.jsonl)

### `t142x-b-s10e-se2016`

- **Date:** 2026-12-31T23:10:28+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices s10e,se2016 --profile classical --roles peripheral,central --run-id t142x-b-s10e-se2016`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `s10e`: bearer=L2capCoc opened=2 switched=2
- `se2016`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `s10e`: `scenario=link-coc role=peripheral peer=se2016 mesh=lab-t142x-b-s10e-se2016 profile=classical run=t142x-b-s10e-se2016 duration=180 expect=coc`
- `se2016`: `scenario=link-coc role=central peer=s10e mesh=lab-t142x-b-s10e-se2016 profile=classical run=t142x-b-s10e-se2016 duration=180 expect=coc`

```text
  s10e       pass       role=peripheral
  se2016     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-b-s10e-se2016/run.json`](raw/t142x-b-s10e-se2016/run.json)
- [`raw/t142x-b-s10e-se2016/s10e.jsonl`](raw/t142x-b-s10e-se2016/s10e.jsonl)
- [`raw/t142x-b-s10e-se2016/se2016.jsonl`](raw/t142x-b-s10e-se2016/se2016.jsonl)

### `t142x-b-s10e-se2020`

- **Date:** 2026-12-31T22:54:03+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices s10e,se2020 --profile classical --roles peripheral,central --run-id t142x-b-s10e-se2020`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `s10e`: bearer=L2capCoc opened=2 switched=2
- `se2020`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `s10e`: `scenario=link-coc role=peripheral peer=se2020 mesh=lab-t142x-b-s10e-se2020 profile=classical run=t142x-b-s10e-se2020 duration=180 expect=coc`
- `se2020`: `scenario=link-coc role=central peer=s10e mesh=lab-t142x-b-s10e-se2020 profile=classical run=t142x-b-s10e-se2020 duration=180 expect=coc`

```text
  s10e       pass       role=peripheral
  se2020     pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-b-s10e-se2020/run.json`](raw/t142x-b-s10e-se2020/run.json)
- [`raw/t142x-b-s10e-se2020/s10e.jsonl`](raw/t142x-b-s10e-se2020/s10e.jsonl)
- [`raw/t142x-b-s10e-se2020/se2020.jsonl`](raw/t142x-b-s10e-se2020/se2020.jsonl)

### `t142x-b-xiaomi12x-ip12mini`

- **Date:** 2027-01-01T00:11:17+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices xiaomi12x,ip12mini --profile classical --roles peripheral,central --run-id t142x-b-xiaomi12x-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: bearer=L2capCoc opened=2 switched=2
- `xiaomi12x`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `xiaomi12x`: `scenario=link-coc role=peripheral peer=ip12mini mesh=lab-t142x-b-xiaomi12x-ip12mini profile=classical run=t142x-b-xiaomi12x-ip12mini duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=central peer=xiaomi12x mesh=lab-t142x-b-xiaomi12x-ip12mini profile=classical run=t142x-b-xiaomi12x-ip12mini duration=180 expect=coc`

```text
  ip12mini   pass       role=central
  xiaomi12x  pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-b-xiaomi12x-ip12mini/ip12mini.jsonl`](raw/t142x-b-xiaomi12x-ip12mini/ip12mini.jsonl)
- [`raw/t142x-b-xiaomi12x-ip12mini/run.json`](raw/t142x-b-xiaomi12x-ip12mini/run.json)
- [`raw/t142x-b-xiaomi12x-ip12mini/xiaomi12x.jsonl`](raw/t142x-b-xiaomi12x-ip12mini/xiaomi12x.jsonl)

### `t142x-b-xiaomi12x-ip15`

- **Date:** 2026-12-31T23:57:59+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices xiaomi12x,ip15 --profile classical --roles peripheral,central --run-id t142x-b-xiaomi12x-ip15`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip15`: bearer=L2capCoc opened=2 switched=2
- `xiaomi12x`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `xiaomi12x`: `scenario=link-coc role=peripheral peer=ip15 mesh=lab-t142x-b-xiaomi12x-ip15 profile=classical run=t142x-b-xiaomi12x-ip15 duration=180 expect=coc`
- `ip15`: `scenario=link-coc role=central peer=xiaomi12x mesh=lab-t142x-b-xiaomi12x-ip15 profile=classical run=t142x-b-xiaomi12x-ip15 duration=180 expect=coc`

```text
  ip15       pass       role=central
  xiaomi12x  pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-b-xiaomi12x-ip15/ip15.jsonl`](raw/t142x-b-xiaomi12x-ip15/ip15.jsonl)
- [`raw/t142x-b-xiaomi12x-ip15/run.json`](raw/t142x-b-xiaomi12x-ip15/run.json)
- [`raw/t142x-b-xiaomi12x-ip15/xiaomi12x.jsonl`](raw/t142x-b-xiaomi12x-ip15/xiaomi12x.jsonl)

### `t142x-b-xiaomi12x-ipx`

- **Date:** 2027-01-01T00:21:13+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices xiaomi12x,ipx --profile classical --roles peripheral,central --run-id t142x-b-xiaomi12x-ipx`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ipx`: bearer=L2capCoc opened=2 switched=2
- `xiaomi12x`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `xiaomi12x`: `scenario=link-coc role=peripheral peer=ipx mesh=lab-t142x-b-xiaomi12x-ipx profile=classical run=t142x-b-xiaomi12x-ipx duration=180 expect=coc`
- `ipx`: `scenario=link-coc role=central peer=xiaomi12x mesh=lab-t142x-b-xiaomi12x-ipx profile=classical run=t142x-b-xiaomi12x-ipx duration=180 expect=coc`

```text
  ipx        pass       role=central
  xiaomi12x  pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-b-xiaomi12x-ipx/ipx.jsonl`](raw/t142x-b-xiaomi12x-ipx/ipx.jsonl)
- [`raw/t142x-b-xiaomi12x-ipx/run.json`](raw/t142x-b-xiaomi12x-ipx/run.json)
- [`raw/t142x-b-xiaomi12x-ipx/xiaomi12x.jsonl`](raw/t142x-b-xiaomi12x-ipx/xiaomi12x.jsonl)

### `t142x-b-xiaomi12x-se2016`

- **Date:** 2027-01-01T00:24:31+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices xiaomi12x,se2016 --profile classical --roles peripheral,central --run-id t142x-b-xiaomi12x-se2016`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `se2016`: bearer=L2capCoc opened=2 switched=2
- `xiaomi12x`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `xiaomi12x`: `scenario=link-coc role=peripheral peer=se2016 mesh=lab-t142x-b-xiaomi12x-se2016 profile=classical run=t142x-b-xiaomi12x-se2016 duration=180 expect=coc`
- `se2016`: `scenario=link-coc role=central peer=xiaomi12x mesh=lab-t142x-b-xiaomi12x-se2016 profile=classical run=t142x-b-xiaomi12x-se2016 duration=180 expect=coc`

```text
  se2016     pass       role=central
  xiaomi12x  pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-b-xiaomi12x-se2016/run.json`](raw/t142x-b-xiaomi12x-se2016/run.json)
- [`raw/t142x-b-xiaomi12x-se2016/se2016.jsonl`](raw/t142x-b-xiaomi12x-se2016/se2016.jsonl)
- [`raw/t142x-b-xiaomi12x-se2016/xiaomi12x.jsonl`](raw/t142x-b-xiaomi12x-se2016/xiaomi12x.jsonl)

### `t142x-b-xiaomi12x-se2020`

- **Date:** 2027-01-01T00:08:03+01:00
- **Commit:** `b5a89a64ca9fb422cb489b9cc14fa634c8d00692`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices xiaomi12x,se2020 --profile classical --roles peripheral,central --run-id t142x-b-xiaomi12x-se2020`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `se2020`: bearer=L2capCoc opened=2 switched=2
- `xiaomi12x`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `xiaomi12x`: `scenario=link-coc role=peripheral peer=se2020 mesh=lab-t142x-b-xiaomi12x-se2020 profile=classical run=t142x-b-xiaomi12x-se2020 duration=180 expect=coc`
- `se2020`: `scenario=link-coc role=central peer=xiaomi12x mesh=lab-t142x-b-xiaomi12x-se2020 profile=classical run=t142x-b-xiaomi12x-se2020 duration=180 expect=coc`

```text
  se2020     pass       role=central
  xiaomi12x  pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-b-xiaomi12x-se2020/run.json`](raw/t142x-b-xiaomi12x-se2020/run.json)
- [`raw/t142x-b-xiaomi12x-se2020/se2020.jsonl`](raw/t142x-b-xiaomi12x-se2020/se2020.jsonl)
- [`raw/t142x-b-xiaomi12x-se2020/xiaomi12x.jsonl`](raw/t142x-b-xiaomi12x-se2020/xiaomi12x.jsonl)

### `t142x-ctl-a16-ip15`

- **Date:** 2026-12-31T19:40:42+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices a16,ip15 --profile classical --roles central,peripheral --run-id t142x-ctl-a16-ip15`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `a16`: bearer=L2capCoc opened=2 switched=2
- `ip15`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `a16`: `scenario=link-coc role=central peer=ip15 mesh=lab-t142x-ctl-a16-ip15 profile=classical run=t142x-ctl-a16-ip15 duration=180 expect=coc`
- `ip15`: `scenario=link-coc role=peripheral peer=a16 mesh=lab-t142x-ctl-a16-ip15 profile=classical run=t142x-ctl-a16-ip15 duration=180 expect=coc`

```text
  a16        pass       role=central
  ip15       pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-ctl-a16-ip15/a16.jsonl`](raw/t142x-ctl-a16-ip15/a16.jsonl)
- [`raw/t142x-ctl-a16-ip15/ip15.jsonl`](raw/t142x-ctl-a16-ip15/ip15.jsonl)
- [`raw/t142x-ctl-a16-ip15/run.json`](raw/t142x-ctl-a16-ip15/run.json)

### `t142x-ctl-edge30-se2016`

- **Date:** 2026-12-31T21:26:22+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices edge30,se2016 --profile classical --roles central,peripheral --run-id t142x-ctl-edge30-se2016`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `edge30`: none
- `se2016`: none

Launch arguments:

- `edge30`: `scenario=link-coc role=central peer=se2016 mesh=lab-t142x-ctl-edge30-se2016 profile=classical run=t142x-ctl-edge30-se2016 duration=180 expect=coc`
- `se2016`: `scenario=link-coc role=peripheral peer=edge30 mesh=lab-t142x-ctl-edge30-se2016 profile=classical run=t142x-ctl-edge30-se2016 duration=180 expect=coc`

```text
  edge30     fail       no peer linked
  se2016     fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-ctl-edge30-se2016/edge30.jsonl`](raw/t142x-ctl-edge30-se2016/edge30.jsonl)
- [`raw/t142x-ctl-edge30-se2016/run.json`](raw/t142x-ctl-edge30-se2016/run.json)
- [`raw/t142x-ctl-edge30-se2016/se2016.jsonl`](raw/t142x-ctl-edge30-se2016/se2016.jsonl)

### `t142x-ctl-mi8-se2020-r2`

- **Date:** 2027-01-01T01:18:22+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices mi8,se2020 --profile classical --roles central,peripheral --run-id t142x-ctl-mi8-se2020-r2`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `mi8`: bearer=L2capCoc opened=2 switched=2
- `se2020`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `mi8`: `scenario=link-coc role=central peer=se2020 mesh=lab-t142x-ctl-mi8-se2020-r2 profile=classical run=t142x-ctl-mi8-se2020-r2 duration=180 expect=coc`
- `se2020`: `scenario=link-coc role=peripheral peer=mi8 mesh=lab-t142x-ctl-mi8-se2020-r2 profile=classical run=t142x-ctl-mi8-se2020-r2 duration=180 expect=coc`

```text
  mi8        pass       role=central
  se2020     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t142x-ctl-mi8-se2020-r2/mi8.jsonl`](raw/t142x-ctl-mi8-se2020-r2/mi8.jsonl)
- [`raw/t142x-ctl-mi8-se2020-r2/run.json`](raw/t142x-ctl-mi8-se2020-r2/run.json)
- [`raw/t142x-ctl-mi8-se2020-r2/se2020.jsonl`](raw/t142x-ctl-mi8-se2020-r2/se2020.jsonl)

### `t142x-ctl-nothing2-ip12mini`

- **Date:** 2026-12-31T20:12:47+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices nothing2,ip12mini --profile classical --roles central,peripheral --run-id t142x-ctl-nothing2-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: bearer=L2capCoc opened=2 switched=2
- `nothing2`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `nothing2`: `scenario=link-coc role=central peer=ip12mini mesh=lab-t142x-ctl-nothing2-ip12mini profile=classical run=t142x-ctl-nothing2-ip12mini duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=peripheral peer=nothing2 mesh=lab-t142x-ctl-nothing2-ip12mini profile=classical run=t142x-ctl-nothing2-ip12mini duration=180 expect=coc`

```text
  ip12mini   pass       role=peripheral
  nothing2   pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-ctl-nothing2-ip12mini/ip12mini.jsonl`](raw/t142x-ctl-nothing2-ip12mini/ip12mini.jsonl)
- [`raw/t142x-ctl-nothing2-ip12mini/nothing2.jsonl`](raw/t142x-ctl-nothing2-ip12mini/nothing2.jsonl)
- [`raw/t142x-ctl-nothing2-ip12mini/run.json`](raw/t142x-ctl-nothing2-ip12mini/run.json)

### `t142x-ctl-oneplus6-ipx`

- **Date:** 2026-12-31T23:54:43+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices oneplus6,ipx --profile classical --roles central,peripheral --run-id t142x-ctl-oneplus6-ipx`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ipx`: none
- `oneplus6`: none

Launch arguments:

- `oneplus6`: `scenario=link-coc role=central peer=ipx mesh=lab-t142x-ctl-oneplus6-ipx profile=classical run=t142x-ctl-oneplus6-ipx duration=180 expect=coc`
- `ipx`: `scenario=link-coc role=peripheral peer=oneplus6 mesh=lab-t142x-ctl-oneplus6-ipx profile=classical run=t142x-ctl-oneplus6-ipx duration=180 expect=coc`

```text
  ipx        fail       no peer linked
  oneplus6   fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-ctl-oneplus6-ipx/ipx.jsonl`](raw/t142x-ctl-oneplus6-ipx/ipx.jsonl)
- [`raw/t142x-ctl-oneplus6-ipx/oneplus6.jsonl`](raw/t142x-ctl-oneplus6-ipx/oneplus6.jsonl)
- [`raw/t142x-ctl-oneplus6-ipx/run.json`](raw/t142x-ctl-oneplus6-ipx/run.json)

### `t142x-ctl-p10lite-ip15`

- **Date:** 2026-12-31T22:04:27+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices p10lite,ip15 --profile classical --roles central,peripheral --run-id t142x-ctl-p10lite-ip15`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip15`: bearer=Gatt opened=1 switched=0
- `p10lite`: bearer=Gatt opened=1 switched=0

Launch arguments:

- `p10lite`: `scenario=link-coc role=central peer=ip15 mesh=lab-t142x-ctl-p10lite-ip15 profile=classical run=t142x-ctl-p10lite-ip15 duration=180 expect=gatt`
- `ip15`: `scenario=link-coc role=peripheral peer=p10lite mesh=lab-t142x-ctl-p10lite-ip15 profile=classical run=t142x-ctl-p10lite-ip15 duration=180 expect=gatt`

```text
  ip15       pass       role=peripheral
  p10lite    pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-ctl-p10lite-ip15/ip15.jsonl`](raw/t142x-ctl-p10lite-ip15/ip15.jsonl)
- [`raw/t142x-ctl-p10lite-ip15/p10lite.jsonl`](raw/t142x-ctl-p10lite-ip15/p10lite.jsonl)
- [`raw/t142x-ctl-p10lite-ip15/run.json`](raw/t142x-ctl-p10lite-ip15/run.json)

### `t142x-ctl-pixel4a-se2020`

- **Date:** 2026-12-31T22:41:04+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel4a,se2020 --profile classical --roles central,peripheral --run-id t142x-ctl-pixel4a-se2020`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `pixel4a`: none
- `se2020`: none

Launch arguments:

- `pixel4a`: `scenario=link-coc role=central peer=se2020 mesh=lab-t142x-ctl-pixel4a-se2020 profile=classical run=t142x-ctl-pixel4a-se2020 duration=180 expect=coc`
- `se2020`: `scenario=link-coc role=peripheral peer=pixel4a mesh=lab-t142x-ctl-pixel4a-se2020 profile=classical run=t142x-ctl-pixel4a-se2020 duration=180 expect=coc`

```text
  pixel4a    fail       no peer linked
  se2020     fail       no peer linked
result: fail
```

Raw results:

- [`raw/t142x-ctl-pixel4a-se2020/pixel4a.jsonl`](raw/t142x-ctl-pixel4a-se2020/pixel4a.jsonl)
- [`raw/t142x-ctl-pixel4a-se2020/run.json`](raw/t142x-ctl-pixel4a-se2020/run.json)
- [`raw/t142x-ctl-pixel4a-se2020/se2020.jsonl`](raw/t142x-ctl-pixel4a-se2020/se2020.jsonl)

### `t142x-ctl-pixel7pro-ipx`

- **Date:** 2026-12-31T20:49:57+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices pixel7pro,ipx --profile classical --roles central,peripheral --run-id t142x-ctl-pixel7pro-ipx`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ipx`: bearer=L2capCoc opened=2 switched=2
- `pixel7pro`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `pixel7pro`: `scenario=link-coc role=central peer=ipx mesh=lab-t142x-ctl-pixel7pro-ipx profile=classical run=t142x-ctl-pixel7pro-ipx duration=180 expect=coc`
- `ipx`: `scenario=link-coc role=peripheral peer=pixel7pro mesh=lab-t142x-ctl-pixel7pro-ipx profile=classical run=t142x-ctl-pixel7pro-ipx duration=180 expect=coc`

```text
  ipx        pass       role=peripheral
  pixel7pro  pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-ctl-pixel7pro-ipx/ipx.jsonl`](raw/t142x-ctl-pixel7pro-ipx/ipx.jsonl)
- [`raw/t142x-ctl-pixel7pro-ipx/pixel7pro.jsonl`](raw/t142x-ctl-pixel7pro-ipx/pixel7pro.jsonl)
- [`raw/t142x-ctl-pixel7pro-ipx/run.json`](raw/t142x-ctl-pixel7pro-ipx/run.json)

### `t142x-ctl-s10e-ip12mini`

- **Date:** 2026-12-31T23:17:06+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices s10e,ip12mini --profile classical --roles central,peripheral --run-id t142x-ctl-s10e-ip12mini`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `ip12mini`: bearer=L2capCoc opened=2 switched=2
- `s10e`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `s10e`: `scenario=link-coc role=central peer=ip12mini mesh=lab-t142x-ctl-s10e-ip12mini profile=classical run=t142x-ctl-s10e-ip12mini duration=180 expect=coc`
- `ip12mini`: `scenario=link-coc role=peripheral peer=s10e mesh=lab-t142x-ctl-s10e-ip12mini profile=classical run=t142x-ctl-s10e-ip12mini duration=180 expect=coc`

```text
  ip12mini   pass       role=peripheral
  s10e       pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-ctl-s10e-ip12mini/ip12mini.jsonl`](raw/t142x-ctl-s10e-ip12mini/ip12mini.jsonl)
- [`raw/t142x-ctl-s10e-ip12mini/run.json`](raw/t142x-ctl-s10e-ip12mini/run.json)
- [`raw/t142x-ctl-s10e-ip12mini/s10e.jsonl`](raw/t142x-ctl-s10e-ip12mini/s10e.jsonl)

### `t142x-ctl-xiaomi12x-se2016`

- **Date:** 2027-01-01T00:31:08+01:00
- **Commit:** `0d804ce534ec261b6a53af52ea32d6add571d483`
- **Method:** `python3 tools/lab/lab.py run --scenario link-coc --devices xiaomi12x,se2016 --profile classical --roles central,peripheral --run-id t142x-ctl-xiaomi12x-se2016`; iOS apps built with Xcode 27.3
- **Profile:** `classical`, open mesh, 180 s per phone

Link details:

- `se2016`: bearer=L2capCoc opened=2 switched=2
- `xiaomi12x`: bearer=L2capCoc opened=2 switched=2

Launch arguments:

- `xiaomi12x`: `scenario=link-coc role=central peer=se2016 mesh=lab-t142x-ctl-xiaomi12x-se2016 profile=classical run=t142x-ctl-xiaomi12x-se2016 duration=180 expect=coc`
- `se2016`: `scenario=link-coc role=peripheral peer=xiaomi12x mesh=lab-t142x-ctl-xiaomi12x-se2016 profile=classical run=t142x-ctl-xiaomi12x-se2016 duration=180 expect=coc`

```text
  se2016     pass       role=peripheral
  xiaomi12x  pass       role=central
result: pass
```

Raw results:

- [`raw/t142x-ctl-xiaomi12x-se2016/run.json`](raw/t142x-ctl-xiaomi12x-se2016/run.json)
- [`raw/t142x-ctl-xiaomi12x-se2016/se2016.jsonl`](raw/t142x-ctl-xiaomi12x-se2016/se2016.jsonl)
- [`raw/t142x-ctl-xiaomi12x-se2016/xiaomi12x.jsonl`](raw/t142x-ctl-xiaomi12x-se2016/xiaomi12x.jsonl)
