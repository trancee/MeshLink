# Lab record `release-0.1.0`: `direct-message`, `link-fragments`, `mesh-line-broadcast`, `mesh-line-churn`, `mesh-line-store`, `mesh-line-unicast`

- **Date:** 2026-12-13T12:08:40+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Platform pairs:** ios-ios and android-android-android-android-ios-ios-ios-ios and android-ios and android-android
- **Runs:** 76
- **Result:** pass

Observed on real phones by the lab apps in `labapp/`. Bluetooth addresses are keyed pseudonyms that keep
the 2 address-type bits; the key stays on the lab Mac.

## Scope

This record is the 0.1.0 baseline (P4) for latency, throughput and connect time per scenario and pair.
Its runs cover ticket 62's matrix at one commit: 8 pairs, each run twice with roles swapped,
`direct-message` under every profile, a 128 KiB message over GATT and over L2CAP CoC where both phones
support it, and the 4 mesh scenarios on all 8 phones in a line. `p10lite` (Android 8) can't advertise,
so it is central in both runs of each of its pairs.

- **Density:** this record does not cover medium and high density. That evidence is from the simulator
  ([routing simulation](../2026-11-routing-simulation/README.md)); on hardware it is unverified.
- **Background behavior:** every run kept the lab app in the foreground, so background behavior is
  unverified.
- **Misses and reruns:** the matrix passed 71 of 76 runs on its first pass. The 5 misses passed on
  rerun, and this record holds the reruns (`-r2`):
  - `xcover4`–`nothing2` `1-dm-unsecured` and `p10lite`–`ip12mini` `2-dm-unsecured`: no link formed.
  - `mesh-line-broadcast`, `mesh-line-store` and `mesh-line-churn`: links to `p10lite` or `ip15` came
    up late and dropped repeatedly. In the broadcast run, `p10lite` linked only after it had sent all 10
    broadcasts, so they went out in one burst. The relay rate limit (`ML5005`) held the last 4 at
    `ip15`, and they hadn't reached the rest of the line when the run ended.

  The mesh misses came from `p10lite`'s Bluetooth stack degrading over the long matrix. Before a
  reboot, two `link-credit` runs with `ip15` linked after 80 and 130 s and one of them failed; after
  the reboot, two runs linked within 5 and 15 s and passed (ticket 62, decision 8). A 32-run
  `direct-message` loop (`d62b`) then reproduced the `p10lite`–`ip12mini` miss 3 times. Its MTU
  callback never came, so each connect waited 30 s (fixed by D-87). One of those runs also lost a read
  receipt batched across a link drop (fixed by D-88). The `xcover4`–`nothing2` miss did not reproduce
  in 16 runs.
- **Changes after this commit:** two fixes merged after `4be04fe8`: D-87 (PR #275) bounds an Android 8
  central's MTU exchange and service discovery by 5 s, and D-88 (PR #276) sends a read receipt that no
  link wrote once a link opens. Neither changes the wire. The same 32-run loop at `ddd8821b`
  (`d62c`) passed 31 of 32, all 16 `p10lite`–`ip12mini` runs included. The one miss,
  `xcover4`–`nothing2` with no link, ended every connect with HCI reason `0x3E` (connection failed to
  be established) from the controller: an external link-layer refusal that the library retried as
  designed (ticket 62, decision 8). The owner accepted this record with that delta as the release
  evidence (option A, 2026-12-13).

## Devices

| Alias | Model | OS |
|---|---|---|
| `ipx` | iPhone10,6 | iOS 16.7.16 |
| `ip15` | iPhone15,4 | iOS 17.6.1 |
| `p10lite` | WAS-LX1A | Android 8.0.0 (API 26) |
| `xcover4` | SM-G390F | Android 9 (API 28) |
| `se2016` | iPhone8,4 | iOS 15.8.8 |
| `pixel6` | Pixel 6 | Android 17 (API 37) |
| `nothing2` | A065 | Android 16 (API 36) |
| `ip12mini` | iPhone13,1 | iOS 27.2.1 |

## Runs

Times are in ms, each on the phone's own monotonic clock: connect is app start to first link, send to
`Sent` and send to `Read` are on the sender (send to `Read` is the round trip to the peer's read receipt),
link to received is on the receiver and includes the peer's own link and send. The phones' clocks are not
synchronized, so one-way latency is not measured.

| Run | Phone | Role | Result | Connect | Send to `Sent` | Send to `Read` | Link to received |
|---|---|---|---|---|---|---|---|
| `t62f-ipx-ip15-1-dm-classical` | `ip15` | peripheral | pass | 1590 | 65 | 2157 | 64 |
| `t62f-ipx-ip15-1-dm-classical` | `ipx` | central | pass | 1855 | 5 | 2072 | 98 |
| `t62f-ipx-ip15-1-dm-post-quantum` | `ip15` | peripheral | pass | 1673 | 73 | 2365 | 333 |
| `t62f-ipx-ip15-1-dm-post-quantum` | `ipx` | central | pass | 1925 | 20 | 2462 | 311 |
| `t62f-ipx-ip15-1-dm-unsecured` | `ip15` | peripheral | pass | 2132 | 64 | 2156 | 63 |
| `t62f-ipx-ip15-1-dm-unsecured` | `ipx` | central | pass | 2390 | 4 | 2066 | 89 |
| `t62f-ipx-ip15-1-frag-coc` | `ip15` | peripheral | pass | 1714 | – | – | 272 |
| `t62f-ipx-ip15-1-frag-coc` | `ipx` | central | pass | 1985 | – | – | 229 |
| `t62f-ipx-ip15-1-frag-gatt` | `ip15` | peripheral | pass | 1591 | – | – | 63 |
| `t62f-ipx-ip15-1-frag-gatt` | `ipx` | central | pass | 1857 | – | – | 63 |
| `t62f-ipx-ip15-2-dm-classical` | `ip15` | central | pass | 1911 | 3 | 2069 | 65 |
| `t62f-ipx-ip15-2-dm-classical` | `ipx` | peripheral | pass | 1571 | 67 | 2122 | 65 |
| `t62f-ipx-ip15-2-dm-post-quantum` | `ip15` | central | pass | 2079 | 9 | 2338 | 304 |
| `t62f-ipx-ip15-2-dm-post-quantum` | `ipx` | peripheral | pass | 1746 | 88 | 2461 | 332 |
| `t62f-ipx-ip15-2-dm-unsecured` | `ip15` | central | pass | 1955 | 1 | 2065 | 61 |
| `t62f-ipx-ip15-2-dm-unsecured` | `ipx` | peripheral | pass | 1581 | 61 | 2121 | 61 |
| `t62f-ipx-ip15-2-frag-coc` | `ip15` | central | pass | 2014 | – | – | 240 |
| `t62f-ipx-ip15-2-frag-coc` | `ipx` | peripheral | pass | 1642 | – | – | 269 |
| `t62f-ipx-ip15-2-frag-gatt` | `ip15` | central | pass | 2484 | – | – | 63 |
| `t62f-ipx-ip15-2-frag-gatt` | `ipx` | peripheral | pass | 2130 | – | – | 59 |
| `t62f-mesh-broadcast-r2` | `ip12mini` | – | pass | – | – | – | – |
| `t62f-mesh-broadcast-r2` | `ip15` | – | pass | – | – | – | – |
| `t62f-mesh-broadcast-r2` | `ipx` | – | pass | – | – | – | – |
| `t62f-mesh-broadcast-r2` | `nothing2` | – | pass | – | – | – | – |
| `t62f-mesh-broadcast-r2` | `p10lite` | – | pass | – | – | – | – |
| `t62f-mesh-broadcast-r2` | `pixel6` | – | pass | – | – | – | – |
| `t62f-mesh-broadcast-r2` | `se2016` | – | pass | – | – | – | – |
| `t62f-mesh-broadcast-r2` | `xcover4` | – | pass | – | – | – | – |
| `t62f-mesh-churn-r2` | `ip12mini` | – | pass | – | – | – | – |
| `t62f-mesh-churn-r2` | `ip15` | – | pass | – | – | – | – |
| `t62f-mesh-churn-r2` | `ipx` | – | pass | – | – | – | – |
| `t62f-mesh-churn-r2` | `nothing2` | – | pass | – | – | – | – |
| `t62f-mesh-churn-r2` | `p10lite` | – | pass | – | – | – | – |
| `t62f-mesh-churn-r2` | `pixel6` | – | pass | – | – | – | – |
| `t62f-mesh-churn-r2` | `se2016` | – | pass | – | – | – | – |
| `t62f-mesh-churn-r2` | `xcover4` | – | pass | – | – | – | – |
| `t62f-mesh-store-r2` | `ip12mini` | – | pass | – | – | – | – |
| `t62f-mesh-store-r2` | `ip15` | – | pass | – | – | – | – |
| `t62f-mesh-store-r2` | `ipx` | – | pass | – | – | – | – |
| `t62f-mesh-store-r2` | `nothing2` | – | pass | – | – | – | – |
| `t62f-mesh-store-r2` | `p10lite` | – | pass | – | – | – | – |
| `t62f-mesh-store-r2` | `pixel6` | – | pass | – | – | – | – |
| `t62f-mesh-store-r2` | `se2016` | – | pass | – | – | – | – |
| `t62f-mesh-store-r2` | `xcover4` | – | pass | – | – | – | – |
| `t62f-mesh-unicast` | `ip12mini` | – | pass | – | – | – | – |
| `t62f-mesh-unicast` | `ip15` | – | pass | – | – | – | – |
| `t62f-mesh-unicast` | `ipx` | – | pass | – | – | – | – |
| `t62f-mesh-unicast` | `nothing2` | – | pass | – | – | – | – |
| `t62f-mesh-unicast` | `p10lite` | – | pass | – | – | – | – |
| `t62f-mesh-unicast` | `pixel6` | – | pass | – | – | – | – |
| `t62f-mesh-unicast` | `se2016` | – | pass | – | – | – | – |
| `t62f-mesh-unicast` | `xcover4` | – | pass | – | – | – | – |
| `t62f-nothing2-ip15-1-dm-classical` | `ip15` | peripheral | pass | 5805 | 94 | 2277 | 154 |
| `t62f-nothing2-ip15-1-dm-classical` | `nothing2` | central | pass | 5933 | 8 | 2132 | 169 |
| `t62f-nothing2-ip15-1-dm-post-quantum` | `ip15` | peripheral | pass | 2838 | 68 | 2698 | 478 |
| `t62f-nothing2-ip15-1-dm-post-quantum` | `nothing2` | central | pass | 2931 | 19 | 2478 | 445 |
| `t62f-nothing2-ip15-1-dm-unsecured` | `ip15` | peripheral | pass | 2153 | 61 | 2154 | 87 |
| `t62f-nothing2-ip15-1-dm-unsecured` | `nothing2` | central | pass | 2206 | 9 | 2082 | 78 |
| `t62f-nothing2-ip15-1-frag-coc` | `ip15` | peripheral | pass | 2143 | – | – | 332 |
| `t62f-nothing2-ip15-1-frag-coc` | `nothing2` | central | pass | 2213 | – | – | 206 |
| `t62f-nothing2-ip15-1-frag-gatt` | `ip15` | peripheral | pass | 2108 | – | – | 94 |
| `t62f-nothing2-ip15-1-frag-gatt` | `nothing2` | central | pass | 2091 | – | – | 86 |
| `t62f-nothing2-ip15-2-dm-classical` | `ip15` | central | pass | 5891 | 3 | 2072 | 66 |
| `t62f-nothing2-ip15-2-dm-classical` | `nothing2` | peripheral | pass | 4947 | 82 | 2139 | 79 |
| `t62f-nothing2-ip15-2-dm-post-quantum` | `ip15` | central | pass | 4925 | 10 | 2554 | 396 |
| `t62f-nothing2-ip15-2-dm-post-quantum` | `nothing2` | peripheral | pass | 4172 | 62 | 2453 | 428 |
| `t62f-nothing2-ip15-2-dm-unsecured` | `ip15` | central | pass | 3033 | 2 | 2066 | 89 |
| `t62f-nothing2-ip15-2-dm-unsecured` | `nothing2` | peripheral | pass | 2205 | 45 | 2143 | 42 |
| `t62f-nothing2-ip15-2-frag-coc` | `ip15` | central | pass | 3370 | – | – | 272 |
| `t62f-nothing2-ip15-2-frag-coc` | `nothing2` | peripheral | pass | 2546 | – | – | 285 |
| `t62f-nothing2-ip15-2-frag-gatt` | `ip15` | central | pass | 4980 | – | – | 95 |
| `t62f-nothing2-ip15-2-frag-gatt` | `nothing2` | peripheral | pass | 3982 | – | – | 72 |
| `t62f-p10lite-ip12mini-1-dm-classical` | `ip12mini` | peripheral | pass | 52346 | 101 | 2842 | 451 |
| `t62f-p10lite-ip12mini-1-dm-classical` | `p10lite` | central | pass | 52479 | 33 | 2887 | 420 |
| `t62f-p10lite-ip12mini-1-dm-post-quantum` | `ip12mini` | peripheral | pass | 16992 | 122 | 3545 | 1754 |
| `t62f-p10lite-ip12mini-1-dm-post-quantum` | `p10lite` | central | pass | 17099 | 92 | 3850 | 1276 |
| `t62f-p10lite-ip12mini-1-dm-unsecured` | `ip12mini` | peripheral | pass | 50463 | 100 | 2493 | 298 |
| `t62f-p10lite-ip12mini-1-dm-unsecured` | `p10lite` | central | pass | 50848 | 32 | 2426 | 252 |
| `t62f-p10lite-ip12mini-1-frag-gatt` | `ip12mini` | peripheral | pass | 109181 | – | – | 347 |
| `t62f-p10lite-ip12mini-1-frag-gatt` | `p10lite` | central | pass | 109275 | – | – | 187 |
| `t62f-p10lite-ip12mini-2-dm-classical` | `ip12mini` | peripheral | pass | 20059 | 198 | 2590 | 495 |
| `t62f-p10lite-ip12mini-2-dm-classical` | `p10lite` | central | pass | 20220 | 48 | 2817 | 187 |
| `t62f-p10lite-ip12mini-2-dm-post-quantum` | `ip12mini` | peripheral | pass | 44417 | 120 | 2696 | 1301 |
| `t62f-p10lite-ip12mini-2-dm-post-quantum` | `p10lite` | central | pass | 44551 | 92 | 3336 | 517 |
| `t62f-p10lite-ip12mini-2-dm-unsecured-r2` | `ip12mini` | peripheral | pass | 2542 | 98 | 2296 | 195 |
| `t62f-p10lite-ip12mini-2-dm-unsecured-r2` | `p10lite` | central | pass | 2672 | 27 | 2278 | 88 |
| `t62f-p10lite-ip12mini-2-frag-gatt` | `ip12mini` | peripheral | pass | 11507 | – | – | 388 |
| `t62f-p10lite-ip12mini-2-frag-gatt` | `p10lite` | central | pass | 11594 | – | – | 356 |
| `t62f-p10lite-pixel6-1-dm-classical` | `p10lite` | central | pass | 5648 | 27 | 2466 | 157 |
| `t62f-p10lite-pixel6-1-dm-classical` | `pixel6` | peripheral | pass | 5141 | 68 | 2736 | 302 |
| `t62f-p10lite-pixel6-1-dm-post-quantum` | `p10lite` | central | pass | 20169 | 91 | 3904 | 1007 |
| `t62f-p10lite-pixel6-1-dm-post-quantum` | `pixel6` | peripheral | pass | 19488 | 283 | 5802 | 1874 |
| `t62f-p10lite-pixel6-1-dm-unsecured` | `p10lite` | central | pass | 27648 | 32 | 2157 | 86 |
| `t62f-p10lite-pixel6-1-dm-unsecured` | `pixel6` | peripheral | pass | 27008 | 79 | 2223 | 181 |
| `t62f-p10lite-pixel6-1-frag-gatt` | `p10lite` | central | pass | 35522 | – | – | 258 |
| `t62f-p10lite-pixel6-1-frag-gatt` | `pixel6` | peripheral | pass | 34969 | – | – | 285 |
| `t62f-p10lite-pixel6-2-dm-classical` | `p10lite` | central | pass | 43726 | 36 | 2460 | 226 |
| `t62f-p10lite-pixel6-2-dm-classical` | `pixel6` | peripheral | pass | 43174 | 86 | 2939 | 283 |
| `t62f-p10lite-pixel6-2-dm-post-quantum` | `p10lite` | central | pass | 4664 | 70 | 3802 | 759 |
| `t62f-p10lite-pixel6-2-dm-post-quantum` | `pixel6` | peripheral | pass | 4071 | 156 | 5316 | 1684 |
| `t62f-p10lite-pixel6-2-dm-unsecured` | `p10lite` | central | pass | 38047 | 28 | 2433 | 92 |
| `t62f-p10lite-pixel6-2-dm-unsecured` | `pixel6` | peripheral | pass | 37582 | 42 | 2391 | 214 |
| `t62f-p10lite-pixel6-2-frag-gatt` | `p10lite` | central | pass | 4058 | – | – | 605 |
| `t62f-p10lite-pixel6-2-frag-gatt` | `pixel6` | peripheral | pass | 3543 | – | – | 553 |
| `t62f-pixel6-se2016-1-dm-classical` | `pixel6` | central | pass | 14335 | 37 | 2498 | 269 |
| `t62f-pixel6-se2016-1-dm-classical` | `se2016` | peripheral | pass | 14264 | 92 | 2508 | 355 |
| `t62f-pixel6-se2016-1-dm-post-quantum` | `pixel6` | central | pass | 3425 | 69 | 3868 | 1065 |
| `t62f-pixel6-se2016-1-dm-post-quantum` | `se2016` | peripheral | pass | 3226 | 107 | 3178 | 1066 |
| `t62f-pixel6-se2016-1-dm-unsecured` | `pixel6` | central | pass | 11139 | 10 | 2366 | 268 |
| `t62f-pixel6-se2016-1-dm-unsecured` | `se2016` | peripheral | pass | 10986 | 138 | 2466 | 353 |
| `t62f-pixel6-se2016-1-frag-coc` | `pixel6` | central | pass | 6491 | – | – | 834 |
| `t62f-pixel6-se2016-1-frag-coc` | `se2016` | peripheral | pass | 6357 | – | – | 988 |
| `t62f-pixel6-se2016-1-frag-gatt` | `pixel6` | central | pass | 2935 | – | – | 224 |
| `t62f-pixel6-se2016-1-frag-gatt` | `se2016` | peripheral | pass | 2874 | – | – | 266 |
| `t62f-pixel6-se2016-2-dm-classical` | `pixel6` | peripheral | pass | 2329 | 61 | 2346 | 193 |
| `t62f-pixel6-se2016-2-dm-classical` | `se2016` | central | pass | 3053 | 12 | 2277 | 182 |
| `t62f-pixel6-se2016-2-dm-post-quantum` | `pixel6` | peripheral | pass | 19260 | 137 | 3530 | 941 |
| `t62f-pixel6-se2016-2-dm-post-quantum` | `se2016` | central | pass | 19979 | 209 | 2942 | 819 |
| `t62f-pixel6-se2016-2-dm-unsecured` | `pixel6` | peripheral | pass | 7523 | 49 | 2143 | 106 |
| `t62f-pixel6-se2016-2-dm-unsecured` | `se2016` | central | pass | 8180 | 14 | 2127 | 117 |
| `t62f-pixel6-se2016-2-frag-coc` | `pixel6` | peripheral | pass | 6682 | – | – | 453 |
| `t62f-pixel6-se2016-2-frag-coc` | `se2016` | central | pass | 7447 | – | – | 387 |
| `t62f-pixel6-se2016-2-frag-gatt` | `pixel6` | peripheral | pass | 2407 | – | – | 147 |
| `t62f-pixel6-se2016-2-frag-gatt` | `se2016` | central | pass | 3112 | – | – | 178 |
| `t62f-se2016-ip12mini-1-dm-classical` | `ip12mini` | peripheral | pass | 1370 | 64 | 2278 | 209 |
| `t62f-se2016-ip12mini-1-dm-classical` | `se2016` | central | pass | 1644 | 16 | 2251 | 213 |
| `t62f-se2016-ip12mini-1-dm-post-quantum` | `ip12mini` | peripheral | pass | 2050 | 94 | 2965 | 870 |
| `t62f-se2016-ip12mini-1-dm-post-quantum` | `se2016` | central | pass | 2330 | 152 | 3483 | 875 |
| `t62f-se2016-ip12mini-1-dm-unsecured` | `ip12mini` | peripheral | pass | 1231 | 62 | 2182 | 83 |
| `t62f-se2016-ip12mini-1-dm-unsecured` | `se2016` | central | pass | 1897 | 12 | 2094 | 117 |
| `t62f-se2016-ip12mini-1-frag-coc` | `ip12mini` | peripheral | pass | 1323 | – | – | 357 |
| `t62f-se2016-ip12mini-1-frag-coc` | `se2016` | central | pass | 1599 | – | – | 303 |
| `t62f-se2016-ip12mini-1-frag-gatt` | `ip12mini` | peripheral | pass | 1259 | – | – | 202 |
| `t62f-se2016-ip12mini-1-frag-gatt` | `se2016` | central | pass | 1573 | – | – | 148 |
| `t62f-se2016-ip12mini-2-dm-classical` | `ip12mini` | central | pass | 1676 | 3 | 2159 | 178 |
| `t62f-se2016-ip12mini-2-dm-classical` | `se2016` | peripheral | pass | 1390 | 66 | 2244 | 149 |
| `t62f-se2016-ip12mini-2-dm-post-quantum` | `ip12mini` | central | pass | 2383 | 16 | 3027 | 960 |
| `t62f-se2016-ip12mini-2-dm-post-quantum` | `se2016` | peripheral | pass | 2045 | 264 | 3750 | 965 |
| `t62f-se2016-ip12mini-2-dm-unsecured` | `ip12mini` | central | pass | 1577 | 2 | 2100 | 117 |
| `t62f-se2016-ip12mini-2-dm-unsecured` | `se2016` | peripheral | pass | 1277 | 65 | 2181 | 83 |
| `t62f-se2016-ip12mini-2-frag-coc` | `ip12mini` | central | pass | 2318 | – | – | 452 |
| `t62f-se2016-ip12mini-2-frag-coc` | `se2016` | peripheral | pass | 2030 | – | – | 473 |
| `t62f-se2016-ip12mini-2-frag-gatt` | `ip12mini` | central | pass | 1780 | – | – | 208 |
| `t62f-se2016-ip12mini-2-frag-gatt` | `se2016` | peripheral | pass | 1491 | – | – | 205 |
| `t62f-xcover4-ipx-1-dm-classical` | `ipx` | peripheral | pass | 10893 | 137 | 2469 | 320 |
| `t62f-xcover4-ipx-1-dm-classical` | `xcover4` | central | pass | 6804 | 45 | 2342 | 304 |
| `t62f-xcover4-ipx-1-dm-post-quantum` | `ipx` | peripheral | pass | 11549 | 118 | 3054 | 914 |
| `t62f-xcover4-ipx-1-dm-post-quantum` | `xcover4` | central | pass | 7436 | 165 | 2930 | 894 |
| `t62f-xcover4-ipx-1-dm-unsecured` | `ipx` | peripheral | pass | 15763 | 135 | 2286 | 175 |
| `t62f-xcover4-ipx-1-dm-unsecured` | `xcover4` | central | pass | 11050 | 45 | 2109 | 143 |
| `t62f-xcover4-ipx-1-frag-gatt` | `ipx` | peripheral | pass | 20941 | – | – | 319 |
| `t62f-xcover4-ipx-1-frag-gatt` | `xcover4` | central | pass | 16694 | – | – | 269 |
| `t62f-xcover4-ipx-2-dm-classical` | `ipx` | central | pass | 10041 | 9 | 2163 | 216 |
| `t62f-xcover4-ipx-2-dm-classical` | `xcover4` | peripheral | pass | 5025 | 156 | 2337 | 139 |
| `t62f-xcover4-ipx-2-dm-post-quantum` | `ipx` | central | pass | 10834 | 23 | 3127 | 668 |
| `t62f-xcover4-ipx-2-dm-post-quantum` | `xcover4` | peripheral | pass | 5828 | 138 | 2789 | 671 |
| `t62f-xcover4-ipx-2-dm-unsecured` | `ipx` | central | pass | 11926 | 27 | 2216 | 209 |
| `t62f-xcover4-ipx-2-dm-unsecured` | `xcover4` | peripheral | pass | 6934 | 87 | 2228 | 161 |
| `t62f-xcover4-ipx-2-frag-gatt` | `ipx` | central | pass | 11138 | – | – | 301 |
| `t62f-xcover4-ipx-2-frag-gatt` | `xcover4` | peripheral | pass | 6068 | – | – | 169 |
| `t62f-xcover4-nothing2-1-dm-classical` | `nothing2` | peripheral | pass | 10213 | 65 | 2340 | 252 |
| `t62f-xcover4-nothing2-1-dm-classical` | `xcover4` | central | pass | 6564 | 134 | 2286 | 130 |
| `t62f-xcover4-nothing2-1-dm-post-quantum` | `nothing2` | peripheral | pass | 16965 | 141 | 2780 | 587 |
| `t62f-xcover4-nothing2-1-dm-post-quantum` | `xcover4` | central | pass | 13362 | 123 | 2613 | 583 |
| `t62f-xcover4-nothing2-1-dm-unsecured-r2` | `nothing2` | peripheral | pass | 27690 | 125 | 2333 | 167 |
| `t62f-xcover4-nothing2-1-dm-unsecured-r2` | `xcover4` | central | pass | 24212 | 44 | 2147 | 136 |
| `t62f-xcover4-nothing2-1-frag-gatt` | `nothing2` | peripheral | pass | 10320 | – | – | 523 |
| `t62f-xcover4-nothing2-1-frag-gatt` | `xcover4` | central | pass | 6625 | – | – | 164 |
| `t62f-xcover4-nothing2-2-dm-classical` | `nothing2` | central | pass | 10170 | 7 | 2167 | 131 |
| `t62f-xcover4-nothing2-2-dm-classical` | `xcover4` | peripheral | pass | 5351 | 122 | 2211 | 107 |
| `t62f-xcover4-nothing2-2-dm-post-quantum` | `nothing2` | central | pass | 11526 | 37 | 2700 | 447 |
| `t62f-xcover4-nothing2-2-dm-post-quantum` | `xcover4` | peripheral | pass | 6778 | 140 | 2555 | 252 |
| `t62f-xcover4-nothing2-2-dm-unsecured` | `nothing2` | central | pass | 21188 | 13 | 2159 | 59 |
| `t62f-xcover4-nothing2-2-dm-unsecured` | `xcover4` | peripheral | pass | 15949 | 90 | 2180 | 130 |
| `t62f-xcover4-nothing2-2-frag-gatt` | `nothing2` | central | pass | 10844 | – | – | 195 |
| `t62f-xcover4-nothing2-2-frag-gatt` | `xcover4` | peripheral | pass | 6045 | – | – | 198 |

## Identity across relaunches

Each run relaunches the apps. A phone's NodeId is the one its partner recorded on linking, or in a mesh line
the one it recorded for itself.

| Phone | NodeIds seen | Across runs |
|---|---|---|
| `ip15` | `58e7d1351c54870d`, `58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a` | changed |
| `ipx` | `05a64e1ea55e4072`, `05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a` | changed |
| `ip12mini` | `dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad`, `dd64e167f1f78232` | changed |
| `nothing2` | `b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421`, `b1114649dab98256` | changed |
| `p10lite` | `cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a`, `cc1195b2ac49c1b5` | changed |
| `pixel6` | `4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c`, `4568b8b286e5f544` | changed |
| `se2016` | `b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b`, `b763df2b3c763e22` | changed |
| `xcover4` | `edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7`, `edde26466d025397` | changed |

## Run details

### `t62f-ipx-ip15-1-dm-classical`

- **Date:** 2026-12-13T12:08:40+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices ipx,ip15 --profile classical --roles central,peripheral --run-id t62f-ipx-ip15-1-dm-classical --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 60 s per phone

Launch arguments:

- `ipx`: `scenario=direct-message role=central peer=ip15 mesh=lab-t62f-ipx-ip15-1-dm-classical profile=classical run=t62f-ipx-ip15-1-dm-classical duration=60`
- `ip15`: `scenario=direct-message role=peripheral peer=ipx mesh=lab-t62f-ipx-ip15-1-dm-classical profile=classical run=t62f-ipx-ip15-1-dm-classical duration=60`

```text
  ip15       pass       role=peripheral
  ipx        pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-ipx-ip15-1-dm-classical/ip15.jsonl`](raw/t62f-ipx-ip15-1-dm-classical/ip15.jsonl)
- [`raw/t62f-ipx-ip15-1-dm-classical/ipx.jsonl`](raw/t62f-ipx-ip15-1-dm-classical/ipx.jsonl)
- [`raw/t62f-ipx-ip15-1-dm-classical/run.json`](raw/t62f-ipx-ip15-1-dm-classical/run.json)

### `t62f-ipx-ip15-1-dm-post-quantum`

- **Date:** 2026-12-13T12:10:01+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices ipx,ip15 --profile post-quantum --roles central,peripheral --run-id t62f-ipx-ip15-1-dm-post-quantum --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `post-quantum`, open mesh, 60 s per phone

Launch arguments:

- `ipx`: `scenario=direct-message role=central peer=ip15 mesh=lab-t62f-ipx-ip15-1-dm-post-quantum profile=post-quantum run=t62f-ipx-ip15-1-dm-post-quantum duration=60`
- `ip15`: `scenario=direct-message role=peripheral peer=ipx mesh=lab-t62f-ipx-ip15-1-dm-post-quantum profile=post-quantum run=t62f-ipx-ip15-1-dm-post-quantum duration=60`

```text
  ip15       pass       role=peripheral
  ipx        pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-ipx-ip15-1-dm-post-quantum/ip15.jsonl`](raw/t62f-ipx-ip15-1-dm-post-quantum/ip15.jsonl)
- [`raw/t62f-ipx-ip15-1-dm-post-quantum/ipx.jsonl`](raw/t62f-ipx-ip15-1-dm-post-quantum/ipx.jsonl)
- [`raw/t62f-ipx-ip15-1-dm-post-quantum/run.json`](raw/t62f-ipx-ip15-1-dm-post-quantum/run.json)

### `t62f-ipx-ip15-1-dm-unsecured`

- **Date:** 2026-12-13T12:07:20+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices ipx,ip15 --profile unsecured --roles central,peripheral --run-id t62f-ipx-ip15-1-dm-unsecured --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `unsecured`, open mesh, 60 s per phone

Launch arguments:

- `ipx`: `scenario=direct-message role=central peer=ip15 mesh=lab-t62f-ipx-ip15-1-dm-unsecured profile=unsecured run=t62f-ipx-ip15-1-dm-unsecured duration=60`
- `ip15`: `scenario=direct-message role=peripheral peer=ipx mesh=lab-t62f-ipx-ip15-1-dm-unsecured profile=unsecured run=t62f-ipx-ip15-1-dm-unsecured duration=60`

```text
  ip15       pass       role=peripheral
  ipx        pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-ipx-ip15-1-dm-unsecured/ip15.jsonl`](raw/t62f-ipx-ip15-1-dm-unsecured/ip15.jsonl)
- [`raw/t62f-ipx-ip15-1-dm-unsecured/ipx.jsonl`](raw/t62f-ipx-ip15-1-dm-unsecured/ipx.jsonl)
- [`raw/t62f-ipx-ip15-1-dm-unsecured/run.json`](raw/t62f-ipx-ip15-1-dm-unsecured/run.json)

### `t62f-ipx-ip15-1-frag-coc`

- **Date:** 2026-12-13T12:15:35+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices ipx,ip15 --profile classical --roles central,peripheral --bearer any --run-id t62f-ipx-ip15-1-frag-coc --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `ip15`: bearer=L2capCoc busy=0 throughput_bps=12254
- `ipx`: bearer=L2capCoc busy=0 throughput_bps=12273

Launch arguments:

- `ipx`: `scenario=link-fragments role=central peer=ip15 mesh=lab-t62f-ipx-ip15-1-frag-coc profile=classical run=t62f-ipx-ip15-1-frag-coc duration=240`
- `ip15`: `scenario=link-fragments role=peripheral peer=ipx mesh=lab-t62f-ipx-ip15-1-frag-coc profile=classical run=t62f-ipx-ip15-1-frag-coc duration=240`

```text
  ip15       pass       role=peripheral
  ipx        pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-ipx-ip15-1-frag-coc/ip15.jsonl`](raw/t62f-ipx-ip15-1-frag-coc/ip15.jsonl)
- [`raw/t62f-ipx-ip15-1-frag-coc/ipx.jsonl`](raw/t62f-ipx-ip15-1-frag-coc/ipx.jsonl)
- [`raw/t62f-ipx-ip15-1-frag-coc/run.json`](raw/t62f-ipx-ip15-1-frag-coc/run.json)

### `t62f-ipx-ip15-1-frag-gatt`

- **Date:** 2026-12-13T12:11:21+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices ipx,ip15 --profile classical --roles central,peripheral --bearer gatt --run-id t62f-ipx-ip15-1-frag-gatt --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `ip15`: bearer=Gatt busy=0 throughput_bps=11976
- `ipx`: bearer=Gatt busy=0 throughput_bps=13646

Launch arguments:

- `ipx`: `scenario=link-fragments role=central peer=ip15 mesh=lab-t62f-ipx-ip15-1-frag-gatt profile=classical run=t62f-ipx-ip15-1-frag-gatt duration=240 bearer=gatt`
- `ip15`: `scenario=link-fragments role=peripheral peer=ipx mesh=lab-t62f-ipx-ip15-1-frag-gatt profile=classical run=t62f-ipx-ip15-1-frag-gatt duration=240 bearer=gatt`

```text
  ip15       pass       role=peripheral
  ipx        pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-ipx-ip15-1-frag-gatt/ip15.jsonl`](raw/t62f-ipx-ip15-1-frag-gatt/ip15.jsonl)
- [`raw/t62f-ipx-ip15-1-frag-gatt/ipx.jsonl`](raw/t62f-ipx-ip15-1-frag-gatt/ipx.jsonl)
- [`raw/t62f-ipx-ip15-1-frag-gatt/run.json`](raw/t62f-ipx-ip15-1-frag-gatt/run.json)

### `t62f-ipx-ip15-2-dm-classical`

- **Date:** 2026-12-13T12:21:09+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices ip15,ipx --profile classical --roles central,peripheral --run-id t62f-ipx-ip15-2-dm-classical --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 60 s per phone

Launch arguments:

- `ip15`: `scenario=direct-message role=central peer=ipx mesh=lab-t62f-ipx-ip15-2-dm-classical profile=classical run=t62f-ipx-ip15-2-dm-classical duration=60`
- `ipx`: `scenario=direct-message role=peripheral peer=ip15 mesh=lab-t62f-ipx-ip15-2-dm-classical profile=classical run=t62f-ipx-ip15-2-dm-classical duration=60`

```text
  ip15       pass       role=central
  ipx        pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-ipx-ip15-2-dm-classical/ip15.jsonl`](raw/t62f-ipx-ip15-2-dm-classical/ip15.jsonl)
- [`raw/t62f-ipx-ip15-2-dm-classical/ipx.jsonl`](raw/t62f-ipx-ip15-2-dm-classical/ipx.jsonl)
- [`raw/t62f-ipx-ip15-2-dm-classical/run.json`](raw/t62f-ipx-ip15-2-dm-classical/run.json)

### `t62f-ipx-ip15-2-dm-post-quantum`

- **Date:** 2026-12-13T12:22:29+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices ip15,ipx --profile post-quantum --roles central,peripheral --run-id t62f-ipx-ip15-2-dm-post-quantum --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `post-quantum`, open mesh, 60 s per phone

Launch arguments:

- `ip15`: `scenario=direct-message role=central peer=ipx mesh=lab-t62f-ipx-ip15-2-dm-post-quantum profile=post-quantum run=t62f-ipx-ip15-2-dm-post-quantum duration=60`
- `ipx`: `scenario=direct-message role=peripheral peer=ip15 mesh=lab-t62f-ipx-ip15-2-dm-post-quantum profile=post-quantum run=t62f-ipx-ip15-2-dm-post-quantum duration=60`

```text
  ip15       pass       role=central
  ipx        pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-ipx-ip15-2-dm-post-quantum/ip15.jsonl`](raw/t62f-ipx-ip15-2-dm-post-quantum/ip15.jsonl)
- [`raw/t62f-ipx-ip15-2-dm-post-quantum/ipx.jsonl`](raw/t62f-ipx-ip15-2-dm-post-quantum/ipx.jsonl)
- [`raw/t62f-ipx-ip15-2-dm-post-quantum/run.json`](raw/t62f-ipx-ip15-2-dm-post-quantum/run.json)

### `t62f-ipx-ip15-2-dm-unsecured`

- **Date:** 2026-12-13T12:19:49+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices ip15,ipx --profile unsecured --roles central,peripheral --run-id t62f-ipx-ip15-2-dm-unsecured --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `unsecured`, open mesh, 60 s per phone

Launch arguments:

- `ip15`: `scenario=direct-message role=central peer=ipx mesh=lab-t62f-ipx-ip15-2-dm-unsecured profile=unsecured run=t62f-ipx-ip15-2-dm-unsecured duration=60`
- `ipx`: `scenario=direct-message role=peripheral peer=ip15 mesh=lab-t62f-ipx-ip15-2-dm-unsecured profile=unsecured run=t62f-ipx-ip15-2-dm-unsecured duration=60`

```text
  ip15       pass       role=central
  ipx        pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-ipx-ip15-2-dm-unsecured/ip15.jsonl`](raw/t62f-ipx-ip15-2-dm-unsecured/ip15.jsonl)
- [`raw/t62f-ipx-ip15-2-dm-unsecured/ipx.jsonl`](raw/t62f-ipx-ip15-2-dm-unsecured/ipx.jsonl)
- [`raw/t62f-ipx-ip15-2-dm-unsecured/run.json`](raw/t62f-ipx-ip15-2-dm-unsecured/run.json)

### `t62f-ipx-ip15-2-frag-coc`

- **Date:** 2026-12-13T12:28:02+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices ip15,ipx --profile classical --roles central,peripheral --bearer any --run-id t62f-ipx-ip15-2-frag-coc --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `ip15`: bearer=L2capCoc busy=0 throughput_bps=11055
- `ipx`: bearer=L2capCoc busy=0 throughput_bps=11012

Launch arguments:

- `ip15`: `scenario=link-fragments role=central peer=ipx mesh=lab-t62f-ipx-ip15-2-frag-coc profile=classical run=t62f-ipx-ip15-2-frag-coc duration=240`
- `ipx`: `scenario=link-fragments role=peripheral peer=ip15 mesh=lab-t62f-ipx-ip15-2-frag-coc profile=classical run=t62f-ipx-ip15-2-frag-coc duration=240`

```text
  ip15       pass       role=central
  ipx        pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-ipx-ip15-2-frag-coc/ip15.jsonl`](raw/t62f-ipx-ip15-2-frag-coc/ip15.jsonl)
- [`raw/t62f-ipx-ip15-2-frag-coc/ipx.jsonl`](raw/t62f-ipx-ip15-2-frag-coc/ipx.jsonl)
- [`raw/t62f-ipx-ip15-2-frag-coc/run.json`](raw/t62f-ipx-ip15-2-frag-coc/run.json)

### `t62f-ipx-ip15-2-frag-gatt`

- **Date:** 2026-12-13T12:23:49+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices ip15,ipx --profile classical --roles central,peripheral --bearer gatt --run-id t62f-ipx-ip15-2-frag-gatt --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `ip15`: bearer=Gatt busy=0 throughput_bps=12821
- `ipx`: bearer=Gatt busy=0 throughput_bps=11542

Launch arguments:

- `ip15`: `scenario=link-fragments role=central peer=ipx mesh=lab-t62f-ipx-ip15-2-frag-gatt profile=classical run=t62f-ipx-ip15-2-frag-gatt duration=240 bearer=gatt`
- `ipx`: `scenario=link-fragments role=peripheral peer=ip15 mesh=lab-t62f-ipx-ip15-2-frag-gatt profile=classical run=t62f-ipx-ip15-2-frag-gatt duration=240 bearer=gatt`

```text
  ip15       pass       role=central
  ipx        pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-ipx-ip15-2-frag-gatt/ip15.jsonl`](raw/t62f-ipx-ip15-2-frag-gatt/ip15.jsonl)
- [`raw/t62f-ipx-ip15-2-frag-gatt/ipx.jsonl`](raw/t62f-ipx-ip15-2-frag-gatt/ipx.jsonl)
- [`raw/t62f-ipx-ip15-2-frag-gatt/run.json`](raw/t62f-ipx-ip15-2-frag-gatt/run.json)

### `t62f-mesh-broadcast-r2`

- **Date:** 2026-12-13T13:55:29+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario mesh-line-broadcast --devices p10lite,ip15,xcover4,se2016,pixel6,ipx,nothing2,ip12mini --profile classical --run-id t62f-mesh-broadcast-r2 --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 600 s per phone

Link details:

- `ip12mini`: position=7 sent=10 received=10 refused=0:3/551ms,1:5/152ms,2:5/190ms,3:6/1410ms,4:6/150ms,5:6/123ms
- `ip15`: position=1 sent=0 received=20 refused=3:6/241ms,4:5/180ms,5:5/210ms,6:5/282ms,7:5/181ms
- `ipx`: position=5 sent=0 received=20 refused=0:3/653ms,1:5/213ms,2:6/252ms,3:4/411ms,7:6/124ms
- `nothing2`: position=6 sent=0 received=20 refused=0:3/342ms,1:5/197ms,2:5/189ms,3:6/521ms,4:6/277ms
- `p10lite`: position=0 sent=10 received=10 refused=2:2/499ms,3:3/552ms,4:3/1347ms,5:3/649ms,6:3/352ms,7:3/500ms
- `pixel6`: position=4 sent=0 received=20 refused=0:3/1319ms,1:5/188ms,2:6/926ms,6:6/280ms,7:6/177ms
- `se2016`: position=3 sent=0 received=20 refused=0:3/553ms,1:6/242ms,5:4/384ms,6:6/483ms,7:6/1410ms
- `xcover4`: position=2 sent=0 received=20 refused=0:2/509ms,4:6/956ms,5:6/281ms,6:5/182ms,7:6/223ms

Launch arguments:

- `p10lite`: `scenario=mesh-line-broadcast role=any peer=line mesh=lab-t62f-mesh-broadcast-r2 profile=classical run=t62f-mesh-broadcast-r2 duration=600 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=0`
- `ip15`: `scenario=mesh-line-broadcast role=any peer=line mesh=lab-t62f-mesh-broadcast-r2 profile=classical run=t62f-mesh-broadcast-r2 duration=600 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=1`
- `xcover4`: `scenario=mesh-line-broadcast role=any peer=line mesh=lab-t62f-mesh-broadcast-r2 profile=classical run=t62f-mesh-broadcast-r2 duration=600 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=2`
- `se2016`: `scenario=mesh-line-broadcast role=any peer=line mesh=lab-t62f-mesh-broadcast-r2 profile=classical run=t62f-mesh-broadcast-r2 duration=600 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=3`
- `pixel6`: `scenario=mesh-line-broadcast role=any peer=line mesh=lab-t62f-mesh-broadcast-r2 profile=classical run=t62f-mesh-broadcast-r2 duration=600 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=4`
- `ipx`: `scenario=mesh-line-broadcast role=any peer=line mesh=lab-t62f-mesh-broadcast-r2 profile=classical run=t62f-mesh-broadcast-r2 duration=600 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=5`
- `nothing2`: `scenario=mesh-line-broadcast role=any peer=line mesh=lab-t62f-mesh-broadcast-r2 profile=classical run=t62f-mesh-broadcast-r2 duration=600 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=6`
- `ip12mini`: `scenario=mesh-line-broadcast role=any peer=line mesh=lab-t62f-mesh-broadcast-r2 profile=classical run=t62f-mesh-broadcast-r2 duration=600 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=7`

```text
  ip12mini   pass
  ip15       pass
  ipx        pass
  nothing2   pass
  p10lite    pass
  pixel6     pass
  se2016     pass
  xcover4    pass
result: pass
```

Raw results:

- [`raw/t62f-mesh-broadcast-r2/ip12mini.jsonl`](raw/t62f-mesh-broadcast-r2/ip12mini.jsonl)
- [`raw/t62f-mesh-broadcast-r2/ip15.jsonl.gz`](raw/t62f-mesh-broadcast-r2/ip15.jsonl.gz)
- [`raw/t62f-mesh-broadcast-r2/ipx.jsonl.gz`](raw/t62f-mesh-broadcast-r2/ipx.jsonl.gz)
- [`raw/t62f-mesh-broadcast-r2/nothing2.jsonl.gz`](raw/t62f-mesh-broadcast-r2/nothing2.jsonl.gz)
- [`raw/t62f-mesh-broadcast-r2/p10lite.jsonl`](raw/t62f-mesh-broadcast-r2/p10lite.jsonl)
- [`raw/t62f-mesh-broadcast-r2/pixel6.jsonl.gz`](raw/t62f-mesh-broadcast-r2/pixel6.jsonl.gz)
- [`raw/t62f-mesh-broadcast-r2/run.json`](raw/t62f-mesh-broadcast-r2/run.json)
- [`raw/t62f-mesh-broadcast-r2/se2016.jsonl.gz`](raw/t62f-mesh-broadcast-r2/se2016.jsonl.gz)
- [`raw/t62f-mesh-broadcast-r2/xcover4.jsonl.gz`](raw/t62f-mesh-broadcast-r2/xcover4.jsonl.gz)

### `t62f-mesh-churn-r2`

- **Date:** 2026-12-13T14:23:23+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario mesh-line-churn --devices p10lite,ip15,xcover4,se2016,pixel6,ipx,nothing2,ip12mini --profile classical --run-id t62f-mesh-churn-r2 --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 900 s per phone

Link details:

- `ip12mini`: position=7 sent=19 received=19 refused=0:4/453ms,1:8/152ms,2:7/369ms,3:9/361ms,4:7/336ms,5:8/181ms
- `ip15`: position=1 sent=0 received=0 refused=3:8/302ms,4:7/241ms,5:8/389ms,6:7/361ms,7:8/181ms
- `ipx`: position=5 sent=0 received=0 refused=0:4/602ms,1:8/394ms,2:8/522ms,3:8/1146ms,7:8/183ms
- `nothing2`: position=6 sent=0 received=0 refused=0:4/458ms,1:7/362ms,2:6/994ms,3:9/1948ms,4:7/305ms relinked_after_ms=[15432, 1625]
- `p10lite`: position=0 sent=19 received=19 refused=2:3/446ms,3:4/1000ms,4:3/642ms,5:4/593ms,6:4/549ms,7:4/445ms
- `pixel6`: position=4 sent=0 received=0 refused=0:3/607ms,1:7/235ms,2:6/525ms,6:7/306ms,7:7/357ms
- `se2016`: position=3 sent=0 received=0 refused=0:4/1052ms,1:8/244ms,5:8/1171ms,6:9/1952ms,7:9/421ms
- `xcover4`: position=2 sent=0 received=0 refused=0:3/558ms,4:6/534ms,5:8/637ms,6:6/1301ms,7:7/374ms

Unicast send to `Delivered`, in ms on the sender's clock, over every phone:

| Hops | Delivered | Median | p95 |
|---|---|---|---|
| 7 | 38 | 2411 | 17193 |

Launch arguments:

- `p10lite`: `scenario=mesh-line-churn role=any peer=line mesh=lab-t62f-mesh-churn-r2 profile=classical run=t62f-mesh-churn-r2 duration=900 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=0`
- `ip15`: `scenario=mesh-line-churn role=any peer=line mesh=lab-t62f-mesh-churn-r2 profile=classical run=t62f-mesh-churn-r2 duration=900 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=1`
- `xcover4`: `scenario=mesh-line-churn role=any peer=line mesh=lab-t62f-mesh-churn-r2 profile=classical run=t62f-mesh-churn-r2 duration=900 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=2`
- `se2016`: `scenario=mesh-line-churn role=any peer=line mesh=lab-t62f-mesh-churn-r2 profile=classical run=t62f-mesh-churn-r2 duration=900 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=3`
- `pixel6`: `scenario=mesh-line-churn role=any peer=line mesh=lab-t62f-mesh-churn-r2 profile=classical run=t62f-mesh-churn-r2 duration=900 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=4`
- `ipx`: `scenario=mesh-line-churn role=any peer=line mesh=lab-t62f-mesh-churn-r2 profile=classical run=t62f-mesh-churn-r2 duration=900 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=5`
- `nothing2`: `scenario=mesh-line-churn role=any peer=line mesh=lab-t62f-mesh-churn-r2 profile=classical run=t62f-mesh-churn-r2 duration=900 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=6`
- `ip12mini`: `scenario=mesh-line-churn role=any peer=line mesh=lab-t62f-mesh-churn-r2 profile=classical run=t62f-mesh-churn-r2 duration=900 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=7`

```text
  ip12mini   pass
  ip15       pass
  ipx        pass
  nothing2   pass
  p10lite    pass
  pixel6     pass
  se2016     pass
  xcover4    pass
result: pass
```

Raw results:

- [`raw/t62f-mesh-churn-r2/ip12mini.jsonl.gz`](raw/t62f-mesh-churn-r2/ip12mini.jsonl.gz)
- [`raw/t62f-mesh-churn-r2/ip15.jsonl.gz`](raw/t62f-mesh-churn-r2/ip15.jsonl.gz)
- [`raw/t62f-mesh-churn-r2/ipx.jsonl.gz`](raw/t62f-mesh-churn-r2/ipx.jsonl.gz)
- [`raw/t62f-mesh-churn-r2/nothing2.jsonl.gz`](raw/t62f-mesh-churn-r2/nothing2.jsonl.gz)
- [`raw/t62f-mesh-churn-r2/p10lite.jsonl.gz`](raw/t62f-mesh-churn-r2/p10lite.jsonl.gz)
- [`raw/t62f-mesh-churn-r2/pixel6.jsonl.gz`](raw/t62f-mesh-churn-r2/pixel6.jsonl.gz)
- [`raw/t62f-mesh-churn-r2/run.json`](raw/t62f-mesh-churn-r2/run.json)
- [`raw/t62f-mesh-churn-r2/se2016.jsonl.gz`](raw/t62f-mesh-churn-r2/se2016.jsonl.gz)
- [`raw/t62f-mesh-churn-r2/xcover4.jsonl.gz`](raw/t62f-mesh-churn-r2/xcover4.jsonl.gz)

### `t62f-mesh-store-r2`

- **Date:** 2026-12-13T14:06:59+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario mesh-line-store --devices p10lite,ip15,xcover4,se2016,pixel6,ipx,nothing2,ip12mini --profile classical --run-id t62f-mesh-store-r2 --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 900 s per phone

Link details:

- `ip12mini`: position=7 sent=19 received=19 refused=0:4/597ms,1:8/210ms,2:7/360ms,3:8/1417ms,4:8/193ms,5:8/330ms
- `ip15`: position=1 sent=0 received=0 refused=3:9/1442ms,4:9/270ms,5:10/213ms,6:10/426ms,7:8/241ms relinked_after_ms=[23532]
- `ipx`: position=5 sent=0 received=0 refused=0:4/753ms,1:10/180ms,2:8/1864ms,3:7/271ms,7:8/180ms
- `nothing2`: position=6 sent=0 received=0 refused=0:4/494ms,1:10/430ms,2:8/267ms,3:8/385ms,4:8/371ms
- `p10lite`: position=0 sent=19 received=19 refused=2:4/498ms,3:4/702ms,4:4/1995ms,5:4/747ms,6:4/494ms,7:4/594ms
- `pixel6`: position=4 sent=0 received=0 refused=0:4/1952ms,1:9/250ms,2:8/589ms,6:8/353ms,7:8/200ms
- `se2016`: position=3 sent=0 received=0 refused=0:4/750ms,1:9/1351ms,5:7/272ms,6:8/391ms,7:8/1261ms
- `xcover4`: position=2 sent=0 received=0 refused=0:4/505ms,4:8/543ms,5:8/1988ms,6:8/278ms,7:7/310ms

Unicast send to `Delivered`, in ms on the sender's clock, over every phone:

| Hops | Delivered | Median | p95 |
|---|---|---|---|
| 7 | 38 | 10025 | 198507 |

Launch arguments:

- `p10lite`: `scenario=mesh-line-store role=any peer=line mesh=lab-t62f-mesh-store-r2 profile=classical run=t62f-mesh-store-r2 duration=900 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=0`
- `ip15`: `scenario=mesh-line-store role=any peer=line mesh=lab-t62f-mesh-store-r2 profile=classical run=t62f-mesh-store-r2 duration=900 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=1`
- `xcover4`: `scenario=mesh-line-store role=any peer=line mesh=lab-t62f-mesh-store-r2 profile=classical run=t62f-mesh-store-r2 duration=900 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=2`
- `se2016`: `scenario=mesh-line-store role=any peer=line mesh=lab-t62f-mesh-store-r2 profile=classical run=t62f-mesh-store-r2 duration=900 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=3`
- `pixel6`: `scenario=mesh-line-store role=any peer=line mesh=lab-t62f-mesh-store-r2 profile=classical run=t62f-mesh-store-r2 duration=900 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=4`
- `ipx`: `scenario=mesh-line-store role=any peer=line mesh=lab-t62f-mesh-store-r2 profile=classical run=t62f-mesh-store-r2 duration=900 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=5`
- `nothing2`: `scenario=mesh-line-store role=any peer=line mesh=lab-t62f-mesh-store-r2 profile=classical run=t62f-mesh-store-r2 duration=900 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=6`
- `ip12mini`: `scenario=mesh-line-store role=any peer=line mesh=lab-t62f-mesh-store-r2 profile=classical run=t62f-mesh-store-r2 duration=900 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=7`

```text
  ip12mini   pass
  ip15       pass
  ipx        pass
  nothing2   pass
  p10lite    pass
  pixel6     pass
  se2016     pass
  xcover4    pass
result: pass
```

Raw results:

- [`raw/t62f-mesh-store-r2/ip12mini.jsonl.gz`](raw/t62f-mesh-store-r2/ip12mini.jsonl.gz)
- [`raw/t62f-mesh-store-r2/ip15.jsonl.gz`](raw/t62f-mesh-store-r2/ip15.jsonl.gz)
- [`raw/t62f-mesh-store-r2/ipx.jsonl.gz`](raw/t62f-mesh-store-r2/ipx.jsonl.gz)
- [`raw/t62f-mesh-store-r2/nothing2.jsonl.gz`](raw/t62f-mesh-store-r2/nothing2.jsonl.gz)
- [`raw/t62f-mesh-store-r2/p10lite.jsonl.gz`](raw/t62f-mesh-store-r2/p10lite.jsonl.gz)
- [`raw/t62f-mesh-store-r2/pixel6.jsonl.gz`](raw/t62f-mesh-store-r2/pixel6.jsonl.gz)
- [`raw/t62f-mesh-store-r2/run.json`](raw/t62f-mesh-store-r2/run.json)
- [`raw/t62f-mesh-store-r2/se2016.jsonl.gz`](raw/t62f-mesh-store-r2/se2016.jsonl.gz)
- [`raw/t62f-mesh-store-r2/xcover4.jsonl.gz`](raw/t62f-mesh-store-r2/xcover4.jsonl.gz)

### `t62f-mesh-unicast`

- **Date:** 2026-12-13T12:33:09+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario mesh-line-unicast --devices p10lite,ip15,xcover4,se2016,pixel6,ipx,nothing2,ip12mini --profile classical --run-id t62f-mesh-unicast --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 600 s per phone

Link details:

- `ip12mini`: position=7 sent=35 received=35 refused=0:3/541ms,1:6/240ms,2:6/247ms,3:7/1038ms,4:6/179ms,5:6/152ms
- `ip15`: position=1 sent=35 received=35 refused=3:6/1262ms,4:5/211ms,5:6/238ms,6:6/265ms,7:6/242ms
- `ipx`: position=5 sent=35 received=35 refused=0:3/651ms,1:6/304ms,2:6/391ms,3:5/366ms,7:6/180ms
- `nothing2`: position=6 sent=35 received=35 refused=0:2/350ms,1:6/269ms,2:6/245ms,3:5/286ms,4:6/272ms
- `p10lite`: position=0 sent=35 received=35 refused=2:2/395ms,3:3/2838ms,4:2/974ms,5:3/591ms,6:2/344ms,7:3/543ms
- `pixel6`: position=4 sent=35 received=35 refused=0:2/912ms,1:5/167ms,2:6/2007ms,6:6/218ms,7:6/153ms
- `se2016`: position=3 sent=35 received=35 refused=0:3/2837ms,1:6/1442ms,5:5/366ms,6:5/271ms,7:7/1035ms
- `xcover4`: position=2 sent=35 received=35 refused=0:3/411ms,4:6/1395ms,5:6/401ms,6:6/266ms,7:6/235ms

Unicast send to `Delivered`, in ms on the sender's clock, over every phone:

| Hops | Delivered | Median | p95 |
|---|---|---|---|
| 1 | 70 | 848 | 107547 |
| 2 | 60 | 1905 | 184382 |
| 3 | 50 | 2548 | 145708 |
| 4 | 40 | 7926 | 195728 |
| 5 | 30 | 91728 | 259927 |
| 6 | 20 | 132732 | 260074 |
| 7 | 10 | 137017 | 260909 |

Launch arguments:

- `p10lite`: `scenario=mesh-line-unicast role=any peer=line mesh=lab-t62f-mesh-unicast profile=classical run=t62f-mesh-unicast duration=600 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=0`
- `ip15`: `scenario=mesh-line-unicast role=any peer=line mesh=lab-t62f-mesh-unicast profile=classical run=t62f-mesh-unicast duration=600 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=1`
- `xcover4`: `scenario=mesh-line-unicast role=any peer=line mesh=lab-t62f-mesh-unicast profile=classical run=t62f-mesh-unicast duration=600 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=2`
- `se2016`: `scenario=mesh-line-unicast role=any peer=line mesh=lab-t62f-mesh-unicast profile=classical run=t62f-mesh-unicast duration=600 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=3`
- `pixel6`: `scenario=mesh-line-unicast role=any peer=line mesh=lab-t62f-mesh-unicast profile=classical run=t62f-mesh-unicast duration=600 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=4`
- `ipx`: `scenario=mesh-line-unicast role=any peer=line mesh=lab-t62f-mesh-unicast profile=classical run=t62f-mesh-unicast duration=600 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=5`
- `nothing2`: `scenario=mesh-line-unicast role=any peer=line mesh=lab-t62f-mesh-unicast profile=classical run=t62f-mesh-unicast duration=600 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=6`
- `ip12mini`: `scenario=mesh-line-unicast role=any peer=line mesh=lab-t62f-mesh-unicast profile=classical run=t62f-mesh-unicast duration=600 line=cc1195b2ac49c1b5031c04abfc7ef7b3f0a33e1205badd2e8d481354ede1852a-58e7d1351c54870d32d3d837e878bb68733588eff3e26fe469c7f8fd82401f8a-edde26466d02539745444aee032ce1ee6bde38452fbe57d817a9ef8a4b1763f7-b763df2b3c763e2292e41ab7b69b9b56e2c9400ce324d8aae1baccfe2e065c8b-4568b8b286e5f544bbde58537271a78eda5f8e7d2fd5789dabfd71baa0e52f2c-05a64e1ea55e4072b1cf30f22db68ab2ffeb1f31f9698c9bb8078275d4ec7b6a-b1114649dab98256938bef804f85d154201ae89de80205d8a5fa0209448f7421-dd64e167f1f78232330a0879d14dbf26ef579e8cdec2fe075ab0563bcf4a62ad position=7`

```text
  ip12mini   pass
  ip15       pass
  ipx        pass
  nothing2   pass
  p10lite    pass
  pixel6     pass
  se2016     pass
  xcover4    pass
result: pass
```

Raw results:

- [`raw/t62f-mesh-unicast/ip12mini.jsonl.gz`](raw/t62f-mesh-unicast/ip12mini.jsonl.gz)
- [`raw/t62f-mesh-unicast/ip15.jsonl.gz`](raw/t62f-mesh-unicast/ip15.jsonl.gz)
- [`raw/t62f-mesh-unicast/ipx.jsonl.gz`](raw/t62f-mesh-unicast/ipx.jsonl.gz)
- [`raw/t62f-mesh-unicast/nothing2.jsonl.gz`](raw/t62f-mesh-unicast/nothing2.jsonl.gz)
- [`raw/t62f-mesh-unicast/p10lite.jsonl.gz`](raw/t62f-mesh-unicast/p10lite.jsonl.gz)
- [`raw/t62f-mesh-unicast/pixel6.jsonl.gz`](raw/t62f-mesh-unicast/pixel6.jsonl.gz)
- [`raw/t62f-mesh-unicast/run.json`](raw/t62f-mesh-unicast/run.json)
- [`raw/t62f-mesh-unicast/se2016.jsonl.gz`](raw/t62f-mesh-unicast/se2016.jsonl.gz)
- [`raw/t62f-mesh-unicast/xcover4.jsonl.gz`](raw/t62f-mesh-unicast/xcover4.jsonl.gz)

### `t62f-nothing2-ip15-1-dm-classical`

- **Date:** 2026-12-13T11:18:43+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices nothing2,ip15 --profile classical --roles central,peripheral --run-id t62f-nothing2-ip15-1-dm-classical --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 60 s per phone

Launch arguments:

- `nothing2`: `scenario=direct-message role=central peer=ip15 mesh=lab-t62f-nothing2-ip15-1-dm-classical profile=classical run=t62f-nothing2-ip15-1-dm-classical duration=60`
- `ip15`: `scenario=direct-message role=peripheral peer=nothing2 mesh=lab-t62f-nothing2-ip15-1-dm-classical profile=classical run=t62f-nothing2-ip15-1-dm-classical duration=60`

```text
  ip15       pass       role=peripheral
  nothing2   pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-nothing2-ip15-1-dm-classical/ip15.jsonl`](raw/t62f-nothing2-ip15-1-dm-classical/ip15.jsonl)
- [`raw/t62f-nothing2-ip15-1-dm-classical/nothing2.jsonl`](raw/t62f-nothing2-ip15-1-dm-classical/nothing2.jsonl)
- [`raw/t62f-nothing2-ip15-1-dm-classical/run.json`](raw/t62f-nothing2-ip15-1-dm-classical/run.json)

### `t62f-nothing2-ip15-1-dm-post-quantum`

- **Date:** 2026-12-13T11:20:03+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices nothing2,ip15 --profile post-quantum --roles central,peripheral --run-id t62f-nothing2-ip15-1-dm-post-quantum --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `post-quantum`, open mesh, 60 s per phone

Launch arguments:

- `nothing2`: `scenario=direct-message role=central peer=ip15 mesh=lab-t62f-nothing2-ip15-1-dm-post-quantum profile=post-quantum run=t62f-nothing2-ip15-1-dm-post-quantum duration=60`
- `ip15`: `scenario=direct-message role=peripheral peer=nothing2 mesh=lab-t62f-nothing2-ip15-1-dm-post-quantum profile=post-quantum run=t62f-nothing2-ip15-1-dm-post-quantum duration=60`

```text
  ip15       pass       role=peripheral
  nothing2   pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-nothing2-ip15-1-dm-post-quantum/ip15.jsonl`](raw/t62f-nothing2-ip15-1-dm-post-quantum/ip15.jsonl)
- [`raw/t62f-nothing2-ip15-1-dm-post-quantum/nothing2.jsonl`](raw/t62f-nothing2-ip15-1-dm-post-quantum/nothing2.jsonl)
- [`raw/t62f-nothing2-ip15-1-dm-post-quantum/run.json`](raw/t62f-nothing2-ip15-1-dm-post-quantum/run.json)

### `t62f-nothing2-ip15-1-dm-unsecured`

- **Date:** 2026-12-13T11:17:22+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices nothing2,ip15 --profile unsecured --roles central,peripheral --run-id t62f-nothing2-ip15-1-dm-unsecured --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `unsecured`, open mesh, 60 s per phone

Launch arguments:

- `nothing2`: `scenario=direct-message role=central peer=ip15 mesh=lab-t62f-nothing2-ip15-1-dm-unsecured profile=unsecured run=t62f-nothing2-ip15-1-dm-unsecured duration=60`
- `ip15`: `scenario=direct-message role=peripheral peer=nothing2 mesh=lab-t62f-nothing2-ip15-1-dm-unsecured profile=unsecured run=t62f-nothing2-ip15-1-dm-unsecured duration=60`

```text
  ip15       pass       role=peripheral
  nothing2   pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-nothing2-ip15-1-dm-unsecured/ip15.jsonl`](raw/t62f-nothing2-ip15-1-dm-unsecured/ip15.jsonl)
- [`raw/t62f-nothing2-ip15-1-dm-unsecured/nothing2.jsonl`](raw/t62f-nothing2-ip15-1-dm-unsecured/nothing2.jsonl)
- [`raw/t62f-nothing2-ip15-1-dm-unsecured/run.json`](raw/t62f-nothing2-ip15-1-dm-unsecured/run.json)

### `t62f-nothing2-ip15-1-frag-coc`

- **Date:** 2026-12-13T11:25:45+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices nothing2,ip15 --profile classical --roles central,peripheral --bearer any --run-id t62f-nothing2-ip15-1-frag-coc --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `ip15`: bearer=L2capCoc busy=0 throughput_bps=9518
- `nothing2`: bearer=L2capCoc busy=0 throughput_bps=9414

Launch arguments:

- `nothing2`: `scenario=link-fragments role=central peer=ip15 mesh=lab-t62f-nothing2-ip15-1-frag-coc profile=classical run=t62f-nothing2-ip15-1-frag-coc duration=240`
- `ip15`: `scenario=link-fragments role=peripheral peer=nothing2 mesh=lab-t62f-nothing2-ip15-1-frag-coc profile=classical run=t62f-nothing2-ip15-1-frag-coc duration=240`

```text
  ip15       pass       role=peripheral
  nothing2   pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-nothing2-ip15-1-frag-coc/ip15.jsonl`](raw/t62f-nothing2-ip15-1-frag-coc/ip15.jsonl)
- [`raw/t62f-nothing2-ip15-1-frag-coc/nothing2.jsonl`](raw/t62f-nothing2-ip15-1-frag-coc/nothing2.jsonl)
- [`raw/t62f-nothing2-ip15-1-frag-coc/run.json`](raw/t62f-nothing2-ip15-1-frag-coc/run.json)

### `t62f-nothing2-ip15-1-frag-gatt`

- **Date:** 2026-12-13T11:21:24+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices nothing2,ip15 --profile classical --roles central,peripheral --bearer gatt --run-id t62f-nothing2-ip15-1-frag-gatt --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `ip15`: bearer=Gatt busy=0 throughput_bps=5727
- `nothing2`: bearer=Gatt busy=0 throughput_bps=5708

Launch arguments:

- `nothing2`: `scenario=link-fragments role=central peer=ip15 mesh=lab-t62f-nothing2-ip15-1-frag-gatt profile=classical run=t62f-nothing2-ip15-1-frag-gatt duration=240 bearer=gatt`
- `ip15`: `scenario=link-fragments role=peripheral peer=nothing2 mesh=lab-t62f-nothing2-ip15-1-frag-gatt profile=classical run=t62f-nothing2-ip15-1-frag-gatt duration=240 bearer=gatt`

```text
  ip15       pass       role=peripheral
  nothing2   pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-nothing2-ip15-1-frag-gatt/ip15.jsonl`](raw/t62f-nothing2-ip15-1-frag-gatt/ip15.jsonl)
- [`raw/t62f-nothing2-ip15-1-frag-gatt/nothing2.jsonl`](raw/t62f-nothing2-ip15-1-frag-gatt/nothing2.jsonl)
- [`raw/t62f-nothing2-ip15-1-frag-gatt/run.json`](raw/t62f-nothing2-ip15-1-frag-gatt/run.json)

### `t62f-nothing2-ip15-2-dm-classical`

- **Date:** 2026-12-13T11:31:17+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices ip15,nothing2 --profile classical --roles central,peripheral --run-id t62f-nothing2-ip15-2-dm-classical --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 60 s per phone

Launch arguments:

- `ip15`: `scenario=direct-message role=central peer=nothing2 mesh=lab-t62f-nothing2-ip15-2-dm-classical profile=classical run=t62f-nothing2-ip15-2-dm-classical duration=60`
- `nothing2`: `scenario=direct-message role=peripheral peer=ip15 mesh=lab-t62f-nothing2-ip15-2-dm-classical profile=classical run=t62f-nothing2-ip15-2-dm-classical duration=60`

```text
  ip15       pass       role=central
  nothing2   pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-nothing2-ip15-2-dm-classical/ip15.jsonl`](raw/t62f-nothing2-ip15-2-dm-classical/ip15.jsonl)
- [`raw/t62f-nothing2-ip15-2-dm-classical/nothing2.jsonl`](raw/t62f-nothing2-ip15-2-dm-classical/nothing2.jsonl)
- [`raw/t62f-nothing2-ip15-2-dm-classical/run.json`](raw/t62f-nothing2-ip15-2-dm-classical/run.json)

### `t62f-nothing2-ip15-2-dm-post-quantum`

- **Date:** 2026-12-13T11:32:32+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices ip15,nothing2 --profile post-quantum --roles central,peripheral --run-id t62f-nothing2-ip15-2-dm-post-quantum --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `post-quantum`, open mesh, 60 s per phone

Launch arguments:

- `ip15`: `scenario=direct-message role=central peer=nothing2 mesh=lab-t62f-nothing2-ip15-2-dm-post-quantum profile=post-quantum run=t62f-nothing2-ip15-2-dm-post-quantum duration=60`
- `nothing2`: `scenario=direct-message role=peripheral peer=ip15 mesh=lab-t62f-nothing2-ip15-2-dm-post-quantum profile=post-quantum run=t62f-nothing2-ip15-2-dm-post-quantum duration=60`

```text
  ip15       pass       role=central
  nothing2   pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-nothing2-ip15-2-dm-post-quantum/ip15.jsonl`](raw/t62f-nothing2-ip15-2-dm-post-quantum/ip15.jsonl)
- [`raw/t62f-nothing2-ip15-2-dm-post-quantum/nothing2.jsonl`](raw/t62f-nothing2-ip15-2-dm-post-quantum/nothing2.jsonl)
- [`raw/t62f-nothing2-ip15-2-dm-post-quantum/run.json`](raw/t62f-nothing2-ip15-2-dm-post-quantum/run.json)

### `t62f-nothing2-ip15-2-dm-unsecured`

- **Date:** 2026-12-13T11:30:02+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices ip15,nothing2 --profile unsecured --roles central,peripheral --run-id t62f-nothing2-ip15-2-dm-unsecured --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `unsecured`, open mesh, 60 s per phone

Launch arguments:

- `ip15`: `scenario=direct-message role=central peer=nothing2 mesh=lab-t62f-nothing2-ip15-2-dm-unsecured profile=unsecured run=t62f-nothing2-ip15-2-dm-unsecured duration=60`
- `nothing2`: `scenario=direct-message role=peripheral peer=ip15 mesh=lab-t62f-nothing2-ip15-2-dm-unsecured profile=unsecured run=t62f-nothing2-ip15-2-dm-unsecured duration=60`

```text
  ip15       pass       role=central
  nothing2   pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-nothing2-ip15-2-dm-unsecured/ip15.jsonl`](raw/t62f-nothing2-ip15-2-dm-unsecured/ip15.jsonl)
- [`raw/t62f-nothing2-ip15-2-dm-unsecured/nothing2.jsonl`](raw/t62f-nothing2-ip15-2-dm-unsecured/nothing2.jsonl)
- [`raw/t62f-nothing2-ip15-2-dm-unsecured/run.json`](raw/t62f-nothing2-ip15-2-dm-unsecured/run.json)

### `t62f-nothing2-ip15-2-frag-coc`

- **Date:** 2026-12-13T11:38:02+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices ip15,nothing2 --profile classical --roles central,peripheral --bearer any --run-id t62f-nothing2-ip15-2-frag-coc --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `ip15`: bearer=L2capCoc busy=0 throughput_bps=11515
- `nothing2`: bearer=L2capCoc busy=0 throughput_bps=13026

Launch arguments:

- `ip15`: `scenario=link-fragments role=central peer=nothing2 mesh=lab-t62f-nothing2-ip15-2-frag-coc profile=classical run=t62f-nothing2-ip15-2-frag-coc duration=240`
- `nothing2`: `scenario=link-fragments role=peripheral peer=ip15 mesh=lab-t62f-nothing2-ip15-2-frag-coc profile=classical run=t62f-nothing2-ip15-2-frag-coc duration=240`

```text
  ip15       pass       role=central
  nothing2   pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-nothing2-ip15-2-frag-coc/ip15.jsonl`](raw/t62f-nothing2-ip15-2-frag-coc/ip15.jsonl)
- [`raw/t62f-nothing2-ip15-2-frag-coc/nothing2.jsonl`](raw/t62f-nothing2-ip15-2-frag-coc/nothing2.jsonl)
- [`raw/t62f-nothing2-ip15-2-frag-coc/run.json`](raw/t62f-nothing2-ip15-2-frag-coc/run.json)

### `t62f-nothing2-ip15-2-frag-gatt`

- **Date:** 2026-12-13T11:33:47+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices ip15,nothing2 --profile classical --roles central,peripheral --bearer gatt --run-id t62f-nothing2-ip15-2-frag-gatt --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `ip15`: bearer=Gatt busy=0 throughput_bps=6652
- `nothing2`: bearer=Gatt busy=0 throughput_bps=8611

Launch arguments:

- `ip15`: `scenario=link-fragments role=central peer=nothing2 mesh=lab-t62f-nothing2-ip15-2-frag-gatt profile=classical run=t62f-nothing2-ip15-2-frag-gatt duration=240 bearer=gatt`
- `nothing2`: `scenario=link-fragments role=peripheral peer=ip15 mesh=lab-t62f-nothing2-ip15-2-frag-gatt profile=classical run=t62f-nothing2-ip15-2-frag-gatt duration=240 bearer=gatt`

```text
  ip15       pass       role=central
  nothing2   pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-nothing2-ip15-2-frag-gatt/ip15.jsonl`](raw/t62f-nothing2-ip15-2-frag-gatt/ip15.jsonl)
- [`raw/t62f-nothing2-ip15-2-frag-gatt/nothing2.jsonl`](raw/t62f-nothing2-ip15-2-frag-gatt/nothing2.jsonl)
- [`raw/t62f-nothing2-ip15-2-frag-gatt/run.json`](raw/t62f-nothing2-ip15-2-frag-gatt/run.json)

### `t62f-p10lite-ip12mini-1-dm-classical`

- **Date:** 2026-12-13T10:20:00+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices p10lite,ip12mini --profile classical --roles central,peripheral --run-id t62f-p10lite-ip12mini-1-dm-classical --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 60 s per phone

Launch arguments:

- `p10lite`: `scenario=direct-message role=central peer=ip12mini mesh=lab-t62f-p10lite-ip12mini-1-dm-classical profile=classical run=t62f-p10lite-ip12mini-1-dm-classical duration=60`
- `ip12mini`: `scenario=direct-message role=peripheral peer=p10lite mesh=lab-t62f-p10lite-ip12mini-1-dm-classical profile=classical run=t62f-p10lite-ip12mini-1-dm-classical duration=60`

```text
  ip12mini   pass       role=peripheral
  p10lite    pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-p10lite-ip12mini-1-dm-classical/ip12mini.jsonl`](raw/t62f-p10lite-ip12mini-1-dm-classical/ip12mini.jsonl)
- [`raw/t62f-p10lite-ip12mini-1-dm-classical/p10lite.jsonl`](raw/t62f-p10lite-ip12mini-1-dm-classical/p10lite.jsonl)
- [`raw/t62f-p10lite-ip12mini-1-dm-classical/run.json`](raw/t62f-p10lite-ip12mini-1-dm-classical/run.json)

### `t62f-p10lite-ip12mini-1-dm-post-quantum`

- **Date:** 2026-12-13T10:21:17+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices p10lite,ip12mini --profile post-quantum --roles central,peripheral --run-id t62f-p10lite-ip12mini-1-dm-post-quantum --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `post-quantum`, open mesh, 60 s per phone

Launch arguments:

- `p10lite`: `scenario=direct-message role=central peer=ip12mini mesh=lab-t62f-p10lite-ip12mini-1-dm-post-quantum profile=post-quantum run=t62f-p10lite-ip12mini-1-dm-post-quantum duration=60`
- `ip12mini`: `scenario=direct-message role=peripheral peer=p10lite mesh=lab-t62f-p10lite-ip12mini-1-dm-post-quantum profile=post-quantum run=t62f-p10lite-ip12mini-1-dm-post-quantum duration=60`

```text
  ip12mini   pass       role=peripheral
  p10lite    pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-p10lite-ip12mini-1-dm-post-quantum/ip12mini.jsonl`](raw/t62f-p10lite-ip12mini-1-dm-post-quantum/ip12mini.jsonl)
- [`raw/t62f-p10lite-ip12mini-1-dm-post-quantum/p10lite.jsonl`](raw/t62f-p10lite-ip12mini-1-dm-post-quantum/p10lite.jsonl)
- [`raw/t62f-p10lite-ip12mini-1-dm-post-quantum/run.json`](raw/t62f-p10lite-ip12mini-1-dm-post-quantum/run.json)

### `t62f-p10lite-ip12mini-1-dm-unsecured`

- **Date:** 2026-12-13T10:18:44+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices p10lite,ip12mini --profile unsecured --roles central,peripheral --run-id t62f-p10lite-ip12mini-1-dm-unsecured`; iOS apps built with Xcode 27.2
- **Profile:** `unsecured`, open mesh, 60 s per phone

Launch arguments:

- `p10lite`: `scenario=direct-message role=central peer=ip12mini mesh=lab-t62f-p10lite-ip12mini-1-dm-unsecured profile=unsecured run=t62f-p10lite-ip12mini-1-dm-unsecured duration=60`
- `ip12mini`: `scenario=direct-message role=peripheral peer=p10lite mesh=lab-t62f-p10lite-ip12mini-1-dm-unsecured profile=unsecured run=t62f-p10lite-ip12mini-1-dm-unsecured duration=60`

```text
  ip12mini   pass       role=peripheral
  p10lite    pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-p10lite-ip12mini-1-dm-unsecured/ip12mini.jsonl`](raw/t62f-p10lite-ip12mini-1-dm-unsecured/ip12mini.jsonl)
- [`raw/t62f-p10lite-ip12mini-1-dm-unsecured/p10lite.jsonl`](raw/t62f-p10lite-ip12mini-1-dm-unsecured/p10lite.jsonl)
- [`raw/t62f-p10lite-ip12mini-1-dm-unsecured/run.json`](raw/t62f-p10lite-ip12mini-1-dm-unsecured/run.json)

### `t62f-p10lite-ip12mini-1-frag-gatt`

- **Date:** 2026-12-13T10:22:33+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices p10lite,ip12mini --profile classical --roles central,peripheral --bearer gatt --run-id t62f-p10lite-ip12mini-1-frag-gatt --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `ip12mini`: bearer=Gatt busy=0 throughput_bps=2152
- `p10lite`: bearer=Gatt busy=0 throughput_bps=2332

Launch arguments:

- `p10lite`: `scenario=link-fragments role=central peer=ip12mini mesh=lab-t62f-p10lite-ip12mini-1-frag-gatt profile=classical run=t62f-p10lite-ip12mini-1-frag-gatt duration=240 bearer=gatt`
- `ip12mini`: `scenario=link-fragments role=peripheral peer=p10lite mesh=lab-t62f-p10lite-ip12mini-1-frag-gatt profile=classical run=t62f-p10lite-ip12mini-1-frag-gatt duration=240 bearer=gatt`

```text
  ip12mini   pass       role=peripheral
  p10lite    pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-p10lite-ip12mini-1-frag-gatt/ip12mini.jsonl`](raw/t62f-p10lite-ip12mini-1-frag-gatt/ip12mini.jsonl)
- [`raw/t62f-p10lite-ip12mini-1-frag-gatt/p10lite.jsonl`](raw/t62f-p10lite-ip12mini-1-frag-gatt/p10lite.jsonl)
- [`raw/t62f-p10lite-ip12mini-1-frag-gatt/run.json`](raw/t62f-p10lite-ip12mini-1-frag-gatt/run.json)

### `t62f-p10lite-ip12mini-2-dm-classical`

- **Date:** 2026-12-13T10:28:14+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices p10lite,ip12mini --profile classical --roles central,peripheral --run-id t62f-p10lite-ip12mini-2-dm-classical --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 60 s per phone

Launch arguments:

- `p10lite`: `scenario=direct-message role=central peer=ip12mini mesh=lab-t62f-p10lite-ip12mini-2-dm-classical profile=classical run=t62f-p10lite-ip12mini-2-dm-classical duration=60`
- `ip12mini`: `scenario=direct-message role=peripheral peer=p10lite mesh=lab-t62f-p10lite-ip12mini-2-dm-classical profile=classical run=t62f-p10lite-ip12mini-2-dm-classical duration=60`

```text
  ip12mini   pass       role=peripheral
  p10lite    pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-p10lite-ip12mini-2-dm-classical/ip12mini.jsonl`](raw/t62f-p10lite-ip12mini-2-dm-classical/ip12mini.jsonl)
- [`raw/t62f-p10lite-ip12mini-2-dm-classical/p10lite.jsonl`](raw/t62f-p10lite-ip12mini-2-dm-classical/p10lite.jsonl)
- [`raw/t62f-p10lite-ip12mini-2-dm-classical/run.json`](raw/t62f-p10lite-ip12mini-2-dm-classical/run.json)

### `t62f-p10lite-ip12mini-2-dm-post-quantum`

- **Date:** 2026-12-13T10:29:31+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices p10lite,ip12mini --profile post-quantum --roles central,peripheral --run-id t62f-p10lite-ip12mini-2-dm-post-quantum --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `post-quantum`, open mesh, 60 s per phone

Launch arguments:

- `p10lite`: `scenario=direct-message role=central peer=ip12mini mesh=lab-t62f-p10lite-ip12mini-2-dm-post-quantum profile=post-quantum run=t62f-p10lite-ip12mini-2-dm-post-quantum duration=60`
- `ip12mini`: `scenario=direct-message role=peripheral peer=p10lite mesh=lab-t62f-p10lite-ip12mini-2-dm-post-quantum profile=post-quantum run=t62f-p10lite-ip12mini-2-dm-post-quantum duration=60`

```text
  ip12mini   pass       role=peripheral
  p10lite    pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-p10lite-ip12mini-2-dm-post-quantum/ip12mini.jsonl`](raw/t62f-p10lite-ip12mini-2-dm-post-quantum/ip12mini.jsonl)
- [`raw/t62f-p10lite-ip12mini-2-dm-post-quantum/p10lite.jsonl`](raw/t62f-p10lite-ip12mini-2-dm-post-quantum/p10lite.jsonl)
- [`raw/t62f-p10lite-ip12mini-2-dm-post-quantum/run.json`](raw/t62f-p10lite-ip12mini-2-dm-post-quantum/run.json)

### `t62f-p10lite-ip12mini-2-dm-unsecured-r2`

- **Date:** 2026-12-13T13:53:21+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices p10lite,ip12mini --profile unsecured --roles central,peripheral --run-id t62f-p10lite-ip12mini-2-dm-unsecured-r2 --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `unsecured`, open mesh, 60 s per phone

Launch arguments:

- `p10lite`: `scenario=direct-message role=central peer=ip12mini mesh=lab-t62f-p10lite-ip12mini-2-dm-unsecured-r2 profile=unsecured run=t62f-p10lite-ip12mini-2-dm-unsecured-r2 duration=60`
- `ip12mini`: `scenario=direct-message role=peripheral peer=p10lite mesh=lab-t62f-p10lite-ip12mini-2-dm-unsecured-r2 profile=unsecured run=t62f-p10lite-ip12mini-2-dm-unsecured-r2 duration=60`

```text
  ip12mini   pass       role=peripheral
  p10lite    pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-p10lite-ip12mini-2-dm-unsecured-r2/ip12mini.jsonl`](raw/t62f-p10lite-ip12mini-2-dm-unsecured-r2/ip12mini.jsonl)
- [`raw/t62f-p10lite-ip12mini-2-dm-unsecured-r2/p10lite.jsonl`](raw/t62f-p10lite-ip12mini-2-dm-unsecured-r2/p10lite.jsonl)
- [`raw/t62f-p10lite-ip12mini-2-dm-unsecured-r2/run.json`](raw/t62f-p10lite-ip12mini-2-dm-unsecured-r2/run.json)

### `t62f-p10lite-ip12mini-2-frag-gatt`

- **Date:** 2026-12-13T10:30:47+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices p10lite,ip12mini --profile classical --roles central,peripheral --bearer gatt --run-id t62f-p10lite-ip12mini-2-frag-gatt --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `ip12mini`: bearer=Gatt busy=0 throughput_bps=2237
- `p10lite`: bearer=Gatt busy=0 throughput_bps=2423

Launch arguments:

- `p10lite`: `scenario=link-fragments role=central peer=ip12mini mesh=lab-t62f-p10lite-ip12mini-2-frag-gatt profile=classical run=t62f-p10lite-ip12mini-2-frag-gatt duration=240 bearer=gatt`
- `ip12mini`: `scenario=link-fragments role=peripheral peer=p10lite mesh=lab-t62f-p10lite-ip12mini-2-frag-gatt profile=classical run=t62f-p10lite-ip12mini-2-frag-gatt duration=240 bearer=gatt`

```text
  ip12mini   pass       role=peripheral
  p10lite    pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-p10lite-ip12mini-2-frag-gatt/ip12mini.jsonl`](raw/t62f-p10lite-ip12mini-2-frag-gatt/ip12mini.jsonl)
- [`raw/t62f-p10lite-ip12mini-2-frag-gatt/p10lite.jsonl`](raw/t62f-p10lite-ip12mini-2-frag-gatt/p10lite.jsonl)
- [`raw/t62f-p10lite-ip12mini-2-frag-gatt/run.json`](raw/t62f-p10lite-ip12mini-2-frag-gatt/run.json)

### `t62f-p10lite-pixel6-1-dm-classical`

- **Date:** 2026-12-13T09:45:28+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices p10lite,pixel6 --profile classical --roles central,peripheral --run-id t62f-p10lite-pixel6-1-dm-classical --no-build`
- **Profile:** `classical`, open mesh, 60 s per phone

Launch arguments:

- `p10lite`: `scenario=direct-message role=central peer=pixel6 mesh=lab-t62f-p10lite-pixel6-1-dm-classical profile=classical run=t62f-p10lite-pixel6-1-dm-classical duration=60`
- `pixel6`: `scenario=direct-message role=peripheral peer=p10lite mesh=lab-t62f-p10lite-pixel6-1-dm-classical profile=classical run=t62f-p10lite-pixel6-1-dm-classical duration=60`

```text
  p10lite    pass       role=central
  pixel6     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-p10lite-pixel6-1-dm-classical/p10lite.jsonl`](raw/t62f-p10lite-pixel6-1-dm-classical/p10lite.jsonl)
- [`raw/t62f-p10lite-pixel6-1-dm-classical/pixel6.jsonl`](raw/t62f-p10lite-pixel6-1-dm-classical/pixel6.jsonl)
- [`raw/t62f-p10lite-pixel6-1-dm-classical/run.json`](raw/t62f-p10lite-pixel6-1-dm-classical/run.json)

### `t62f-p10lite-pixel6-1-dm-post-quantum`

- **Date:** 2026-12-13T09:46:46+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices p10lite,pixel6 --profile post-quantum --roles central,peripheral --run-id t62f-p10lite-pixel6-1-dm-post-quantum --no-build`
- **Profile:** `post-quantum`, open mesh, 60 s per phone

Launch arguments:

- `p10lite`: `scenario=direct-message role=central peer=pixel6 mesh=lab-t62f-p10lite-pixel6-1-dm-post-quantum profile=post-quantum run=t62f-p10lite-pixel6-1-dm-post-quantum duration=60`
- `pixel6`: `scenario=direct-message role=peripheral peer=p10lite mesh=lab-t62f-p10lite-pixel6-1-dm-post-quantum profile=post-quantum run=t62f-p10lite-pixel6-1-dm-post-quantum duration=60`

```text
  p10lite    pass       role=central
  pixel6     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-p10lite-pixel6-1-dm-post-quantum/p10lite.jsonl`](raw/t62f-p10lite-pixel6-1-dm-post-quantum/p10lite.jsonl)
- [`raw/t62f-p10lite-pixel6-1-dm-post-quantum/pixel6.jsonl`](raw/t62f-p10lite-pixel6-1-dm-post-quantum/pixel6.jsonl)
- [`raw/t62f-p10lite-pixel6-1-dm-post-quantum/run.json`](raw/t62f-p10lite-pixel6-1-dm-post-quantum/run.json)

### `t62f-p10lite-pixel6-1-dm-unsecured`

- **Date:** 2026-12-13T09:44:11+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices p10lite,pixel6 --profile unsecured --roles central,peripheral --run-id t62f-p10lite-pixel6-1-dm-unsecured --no-build`
- **Profile:** `unsecured`, open mesh, 60 s per phone

Launch arguments:

- `p10lite`: `scenario=direct-message role=central peer=pixel6 mesh=lab-t62f-p10lite-pixel6-1-dm-unsecured profile=unsecured run=t62f-p10lite-pixel6-1-dm-unsecured duration=60`
- `pixel6`: `scenario=direct-message role=peripheral peer=p10lite mesh=lab-t62f-p10lite-pixel6-1-dm-unsecured profile=unsecured run=t62f-p10lite-pixel6-1-dm-unsecured duration=60`

```text
  p10lite    pass       role=central
  pixel6     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-p10lite-pixel6-1-dm-unsecured/p10lite.jsonl`](raw/t62f-p10lite-pixel6-1-dm-unsecured/p10lite.jsonl)
- [`raw/t62f-p10lite-pixel6-1-dm-unsecured/pixel6.jsonl`](raw/t62f-p10lite-pixel6-1-dm-unsecured/pixel6.jsonl)
- [`raw/t62f-p10lite-pixel6-1-dm-unsecured/run.json`](raw/t62f-p10lite-pixel6-1-dm-unsecured/run.json)

### `t62f-p10lite-pixel6-1-frag-gatt`

- **Date:** 2026-12-13T09:48:04+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices p10lite,pixel6 --profile classical --roles central,peripheral --bearer gatt --run-id t62f-p10lite-pixel6-1-frag-gatt --no-build`
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `p10lite`: bearer=Gatt busy=0 throughput_bps=2575
- `pixel6`: bearer=Gatt busy=0 throughput_bps=2607

Launch arguments:

- `p10lite`: `scenario=link-fragments role=central peer=pixel6 mesh=lab-t62f-p10lite-pixel6-1-frag-gatt profile=classical run=t62f-p10lite-pixel6-1-frag-gatt duration=240 bearer=gatt`
- `pixel6`: `scenario=link-fragments role=peripheral peer=p10lite mesh=lab-t62f-p10lite-pixel6-1-frag-gatt profile=classical run=t62f-p10lite-pixel6-1-frag-gatt duration=240 bearer=gatt`

```text
  p10lite    pass       role=central
  pixel6     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-p10lite-pixel6-1-frag-gatt/p10lite.jsonl`](raw/t62f-p10lite-pixel6-1-frag-gatt/p10lite.jsonl)
- [`raw/t62f-p10lite-pixel6-1-frag-gatt/pixel6.jsonl`](raw/t62f-p10lite-pixel6-1-frag-gatt/pixel6.jsonl)
- [`raw/t62f-p10lite-pixel6-1-frag-gatt/run.json`](raw/t62f-p10lite-pixel6-1-frag-gatt/run.json)

### `t62f-p10lite-pixel6-2-dm-classical`

- **Date:** 2026-12-13T09:53:43+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices p10lite,pixel6 --profile classical --roles central,peripheral --run-id t62f-p10lite-pixel6-2-dm-classical --no-build`
- **Profile:** `classical`, open mesh, 60 s per phone

Launch arguments:

- `p10lite`: `scenario=direct-message role=central peer=pixel6 mesh=lab-t62f-p10lite-pixel6-2-dm-classical profile=classical run=t62f-p10lite-pixel6-2-dm-classical duration=60`
- `pixel6`: `scenario=direct-message role=peripheral peer=p10lite mesh=lab-t62f-p10lite-pixel6-2-dm-classical profile=classical run=t62f-p10lite-pixel6-2-dm-classical duration=60`

```text
  p10lite    pass       role=central
  pixel6     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-p10lite-pixel6-2-dm-classical/p10lite.jsonl`](raw/t62f-p10lite-pixel6-2-dm-classical/p10lite.jsonl)
- [`raw/t62f-p10lite-pixel6-2-dm-classical/pixel6.jsonl`](raw/t62f-p10lite-pixel6-2-dm-classical/pixel6.jsonl)
- [`raw/t62f-p10lite-pixel6-2-dm-classical/run.json`](raw/t62f-p10lite-pixel6-2-dm-classical/run.json)

### `t62f-p10lite-pixel6-2-dm-post-quantum`

- **Date:** 2026-12-13T09:55:01+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices p10lite,pixel6 --profile post-quantum --roles central,peripheral --run-id t62f-p10lite-pixel6-2-dm-post-quantum --no-build`
- **Profile:** `post-quantum`, open mesh, 60 s per phone

Launch arguments:

- `p10lite`: `scenario=direct-message role=central peer=pixel6 mesh=lab-t62f-p10lite-pixel6-2-dm-post-quantum profile=post-quantum run=t62f-p10lite-pixel6-2-dm-post-quantum duration=60`
- `pixel6`: `scenario=direct-message role=peripheral peer=p10lite mesh=lab-t62f-p10lite-pixel6-2-dm-post-quantum profile=post-quantum run=t62f-p10lite-pixel6-2-dm-post-quantum duration=60`

```text
  p10lite    pass       role=central
  pixel6     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-p10lite-pixel6-2-dm-post-quantum/p10lite.jsonl`](raw/t62f-p10lite-pixel6-2-dm-post-quantum/p10lite.jsonl)
- [`raw/t62f-p10lite-pixel6-2-dm-post-quantum/pixel6.jsonl`](raw/t62f-p10lite-pixel6-2-dm-post-quantum/pixel6.jsonl)
- [`raw/t62f-p10lite-pixel6-2-dm-post-quantum/run.json`](raw/t62f-p10lite-pixel6-2-dm-post-quantum/run.json)

### `t62f-p10lite-pixel6-2-dm-unsecured`

- **Date:** 2026-12-13T09:52:27+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices p10lite,pixel6 --profile unsecured --roles central,peripheral --run-id t62f-p10lite-pixel6-2-dm-unsecured --no-build`
- **Profile:** `unsecured`, open mesh, 60 s per phone

Launch arguments:

- `p10lite`: `scenario=direct-message role=central peer=pixel6 mesh=lab-t62f-p10lite-pixel6-2-dm-unsecured profile=unsecured run=t62f-p10lite-pixel6-2-dm-unsecured duration=60`
- `pixel6`: `scenario=direct-message role=peripheral peer=p10lite mesh=lab-t62f-p10lite-pixel6-2-dm-unsecured profile=unsecured run=t62f-p10lite-pixel6-2-dm-unsecured duration=60`

```text
  p10lite    pass       role=central
  pixel6     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-p10lite-pixel6-2-dm-unsecured/p10lite.jsonl`](raw/t62f-p10lite-pixel6-2-dm-unsecured/p10lite.jsonl)
- [`raw/t62f-p10lite-pixel6-2-dm-unsecured/pixel6.jsonl`](raw/t62f-p10lite-pixel6-2-dm-unsecured/pixel6.jsonl)
- [`raw/t62f-p10lite-pixel6-2-dm-unsecured/run.json`](raw/t62f-p10lite-pixel6-2-dm-unsecured/run.json)

### `t62f-p10lite-pixel6-2-frag-gatt`

- **Date:** 2026-12-13T09:56:18+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices p10lite,pixel6 --profile classical --roles central,peripheral --bearer gatt --run-id t62f-p10lite-pixel6-2-frag-gatt --no-build`
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `p10lite`: bearer=Gatt busy=0 throughput_bps=2024
- `pixel6`: bearer=Gatt busy=0 throughput_bps=2133

Launch arguments:

- `p10lite`: `scenario=link-fragments role=central peer=pixel6 mesh=lab-t62f-p10lite-pixel6-2-frag-gatt profile=classical run=t62f-p10lite-pixel6-2-frag-gatt duration=240 bearer=gatt`
- `pixel6`: `scenario=link-fragments role=peripheral peer=p10lite mesh=lab-t62f-p10lite-pixel6-2-frag-gatt profile=classical run=t62f-p10lite-pixel6-2-frag-gatt duration=240 bearer=gatt`

```text
  p10lite    pass       role=central
  pixel6     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-p10lite-pixel6-2-frag-gatt/p10lite.jsonl`](raw/t62f-p10lite-pixel6-2-frag-gatt/p10lite.jsonl)
- [`raw/t62f-p10lite-pixel6-2-frag-gatt/pixel6.jsonl`](raw/t62f-p10lite-pixel6-2-frag-gatt/pixel6.jsonl)
- [`raw/t62f-p10lite-pixel6-2-frag-gatt/run.json`](raw/t62f-p10lite-pixel6-2-frag-gatt/run.json)

### `t62f-pixel6-se2016-1-dm-classical`

- **Date:** 2026-12-13T10:36:28+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices pixel6,se2016 --profile classical --roles central,peripheral --run-id t62f-pixel6-se2016-1-dm-classical --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 60 s per phone

Launch arguments:

- `pixel6`: `scenario=direct-message role=central peer=se2016 mesh=lab-t62f-pixel6-se2016-1-dm-classical profile=classical run=t62f-pixel6-se2016-1-dm-classical duration=60`
- `se2016`: `scenario=direct-message role=peripheral peer=pixel6 mesh=lab-t62f-pixel6-se2016-1-dm-classical profile=classical run=t62f-pixel6-se2016-1-dm-classical duration=60`

```text
  pixel6     pass       role=central
  se2016     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-pixel6-se2016-1-dm-classical/pixel6.jsonl`](raw/t62f-pixel6-se2016-1-dm-classical/pixel6.jsonl)
- [`raw/t62f-pixel6-se2016-1-dm-classical/run.json`](raw/t62f-pixel6-se2016-1-dm-classical/run.json)
- [`raw/t62f-pixel6-se2016-1-dm-classical/se2016.jsonl`](raw/t62f-pixel6-se2016-1-dm-classical/se2016.jsonl)

### `t62f-pixel6-se2016-1-dm-post-quantum`

- **Date:** 2026-12-13T10:37:49+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices pixel6,se2016 --profile post-quantum --roles central,peripheral --run-id t62f-pixel6-se2016-1-dm-post-quantum --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `post-quantum`, open mesh, 60 s per phone

Launch arguments:

- `pixel6`: `scenario=direct-message role=central peer=se2016 mesh=lab-t62f-pixel6-se2016-1-dm-post-quantum profile=post-quantum run=t62f-pixel6-se2016-1-dm-post-quantum duration=60`
- `se2016`: `scenario=direct-message role=peripheral peer=pixel6 mesh=lab-t62f-pixel6-se2016-1-dm-post-quantum profile=post-quantum run=t62f-pixel6-se2016-1-dm-post-quantum duration=60`

```text
  pixel6     pass       role=central
  se2016     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-pixel6-se2016-1-dm-post-quantum/pixel6.jsonl`](raw/t62f-pixel6-se2016-1-dm-post-quantum/pixel6.jsonl)
- [`raw/t62f-pixel6-se2016-1-dm-post-quantum/run.json`](raw/t62f-pixel6-se2016-1-dm-post-quantum/run.json)
- [`raw/t62f-pixel6-se2016-1-dm-post-quantum/se2016.jsonl`](raw/t62f-pixel6-se2016-1-dm-post-quantum/se2016.jsonl)

### `t62f-pixel6-se2016-1-dm-unsecured`

- **Date:** 2026-12-13T10:35:08+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices pixel6,se2016 --profile unsecured --roles central,peripheral --run-id t62f-pixel6-se2016-1-dm-unsecured --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `unsecured`, open mesh, 60 s per phone

Launch arguments:

- `pixel6`: `scenario=direct-message role=central peer=se2016 mesh=lab-t62f-pixel6-se2016-1-dm-unsecured profile=unsecured run=t62f-pixel6-se2016-1-dm-unsecured duration=60`
- `se2016`: `scenario=direct-message role=peripheral peer=pixel6 mesh=lab-t62f-pixel6-se2016-1-dm-unsecured profile=unsecured run=t62f-pixel6-se2016-1-dm-unsecured duration=60`

```text
  pixel6     pass       role=central
  se2016     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-pixel6-se2016-1-dm-unsecured/pixel6.jsonl`](raw/t62f-pixel6-se2016-1-dm-unsecured/pixel6.jsonl)
- [`raw/t62f-pixel6-se2016-1-dm-unsecured/run.json`](raw/t62f-pixel6-se2016-1-dm-unsecured/run.json)
- [`raw/t62f-pixel6-se2016-1-dm-unsecured/se2016.jsonl`](raw/t62f-pixel6-se2016-1-dm-unsecured/se2016.jsonl)

### `t62f-pixel6-se2016-1-frag-coc`

- **Date:** 2026-12-13T10:43:23+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices pixel6,se2016 --profile classical --roles central,peripheral --bearer any --run-id t62f-pixel6-se2016-1-frag-coc --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `pixel6`: bearer=L2capCoc busy=0 throughput_bps=2231
- `se2016`: bearer=L2capCoc busy=0 throughput_bps=1903

Launch arguments:

- `pixel6`: `scenario=link-fragments role=central peer=se2016 mesh=lab-t62f-pixel6-se2016-1-frag-coc profile=classical run=t62f-pixel6-se2016-1-frag-coc duration=240`
- `se2016`: `scenario=link-fragments role=peripheral peer=pixel6 mesh=lab-t62f-pixel6-se2016-1-frag-coc profile=classical run=t62f-pixel6-se2016-1-frag-coc duration=240`

```text
  pixel6     pass       role=central
  se2016     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-pixel6-se2016-1-frag-coc/pixel6.jsonl`](raw/t62f-pixel6-se2016-1-frag-coc/pixel6.jsonl)
- [`raw/t62f-pixel6-se2016-1-frag-coc/run.json`](raw/t62f-pixel6-se2016-1-frag-coc/run.json)
- [`raw/t62f-pixel6-se2016-1-frag-coc/se2016.jsonl`](raw/t62f-pixel6-se2016-1-frag-coc/se2016.jsonl)

### `t62f-pixel6-se2016-1-frag-gatt`

- **Date:** 2026-12-13T10:39:10+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices pixel6,se2016 --profile classical --roles central,peripheral --bearer gatt --run-id t62f-pixel6-se2016-1-frag-gatt --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `pixel6`: bearer=Gatt busy=0 throughput_bps=3900
- `se2016`: bearer=Gatt busy=0 throughput_bps=3707

Launch arguments:

- `pixel6`: `scenario=link-fragments role=central peer=se2016 mesh=lab-t62f-pixel6-se2016-1-frag-gatt profile=classical run=t62f-pixel6-se2016-1-frag-gatt duration=240 bearer=gatt`
- `se2016`: `scenario=link-fragments role=peripheral peer=pixel6 mesh=lab-t62f-pixel6-se2016-1-frag-gatt profile=classical run=t62f-pixel6-se2016-1-frag-gatt duration=240 bearer=gatt`

```text
  pixel6     pass       role=central
  se2016     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-pixel6-se2016-1-frag-gatt/pixel6.jsonl`](raw/t62f-pixel6-se2016-1-frag-gatt/pixel6.jsonl)
- [`raw/t62f-pixel6-se2016-1-frag-gatt/run.json`](raw/t62f-pixel6-se2016-1-frag-gatt/run.json)
- [`raw/t62f-pixel6-se2016-1-frag-gatt/se2016.jsonl`](raw/t62f-pixel6-se2016-1-frag-gatt/se2016.jsonl)

### `t62f-pixel6-se2016-2-dm-classical`

- **Date:** 2026-12-13T10:48:57+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices se2016,pixel6 --profile classical --roles central,peripheral --run-id t62f-pixel6-se2016-2-dm-classical --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 60 s per phone

Launch arguments:

- `se2016`: `scenario=direct-message role=central peer=pixel6 mesh=lab-t62f-pixel6-se2016-2-dm-classical profile=classical run=t62f-pixel6-se2016-2-dm-classical duration=60`
- `pixel6`: `scenario=direct-message role=peripheral peer=se2016 mesh=lab-t62f-pixel6-se2016-2-dm-classical profile=classical run=t62f-pixel6-se2016-2-dm-classical duration=60`

```text
  pixel6     pass       role=peripheral
  se2016     pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-pixel6-se2016-2-dm-classical/pixel6.jsonl`](raw/t62f-pixel6-se2016-2-dm-classical/pixel6.jsonl)
- [`raw/t62f-pixel6-se2016-2-dm-classical/run.json`](raw/t62f-pixel6-se2016-2-dm-classical/run.json)
- [`raw/t62f-pixel6-se2016-2-dm-classical/se2016.jsonl`](raw/t62f-pixel6-se2016-2-dm-classical/se2016.jsonl)

### `t62f-pixel6-se2016-2-dm-post-quantum`

- **Date:** 2026-12-13T10:50:18+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices se2016,pixel6 --profile post-quantum --roles central,peripheral --run-id t62f-pixel6-se2016-2-dm-post-quantum --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `post-quantum`, open mesh, 60 s per phone

Launch arguments:

- `se2016`: `scenario=direct-message role=central peer=pixel6 mesh=lab-t62f-pixel6-se2016-2-dm-post-quantum profile=post-quantum run=t62f-pixel6-se2016-2-dm-post-quantum duration=60`
- `pixel6`: `scenario=direct-message role=peripheral peer=se2016 mesh=lab-t62f-pixel6-se2016-2-dm-post-quantum profile=post-quantum run=t62f-pixel6-se2016-2-dm-post-quantum duration=60`

```text
  pixel6     pass       role=peripheral
  se2016     pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-pixel6-se2016-2-dm-post-quantum/pixel6.jsonl`](raw/t62f-pixel6-se2016-2-dm-post-quantum/pixel6.jsonl)
- [`raw/t62f-pixel6-se2016-2-dm-post-quantum/run.json`](raw/t62f-pixel6-se2016-2-dm-post-quantum/run.json)
- [`raw/t62f-pixel6-se2016-2-dm-post-quantum/se2016.jsonl`](raw/t62f-pixel6-se2016-2-dm-post-quantum/se2016.jsonl)

### `t62f-pixel6-se2016-2-dm-unsecured`

- **Date:** 2026-12-13T10:47:36+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices se2016,pixel6 --profile unsecured --roles central,peripheral --run-id t62f-pixel6-se2016-2-dm-unsecured --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `unsecured`, open mesh, 60 s per phone

Launch arguments:

- `se2016`: `scenario=direct-message role=central peer=pixel6 mesh=lab-t62f-pixel6-se2016-2-dm-unsecured profile=unsecured run=t62f-pixel6-se2016-2-dm-unsecured duration=60`
- `pixel6`: `scenario=direct-message role=peripheral peer=se2016 mesh=lab-t62f-pixel6-se2016-2-dm-unsecured profile=unsecured run=t62f-pixel6-se2016-2-dm-unsecured duration=60`

```text
  pixel6     pass       role=peripheral
  se2016     pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-pixel6-se2016-2-dm-unsecured/pixel6.jsonl`](raw/t62f-pixel6-se2016-2-dm-unsecured/pixel6.jsonl)
- [`raw/t62f-pixel6-se2016-2-dm-unsecured/run.json`](raw/t62f-pixel6-se2016-2-dm-unsecured/run.json)
- [`raw/t62f-pixel6-se2016-2-dm-unsecured/se2016.jsonl`](raw/t62f-pixel6-se2016-2-dm-unsecured/se2016.jsonl)

### `t62f-pixel6-se2016-2-frag-coc`

- **Date:** 2026-12-13T10:55:53+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices se2016,pixel6 --profile classical --roles central,peripheral --bearer any --run-id t62f-pixel6-se2016-2-frag-coc --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `pixel6`: bearer=L2capCoc busy=0 throughput_bps=3963
- `se2016`: bearer=L2capCoc busy=0 throughput_bps=3963

Launch arguments:

- `se2016`: `scenario=link-fragments role=central peer=pixel6 mesh=lab-t62f-pixel6-se2016-2-frag-coc profile=classical run=t62f-pixel6-se2016-2-frag-coc duration=240`
- `pixel6`: `scenario=link-fragments role=peripheral peer=se2016 mesh=lab-t62f-pixel6-se2016-2-frag-coc profile=classical run=t62f-pixel6-se2016-2-frag-coc duration=240`

```text
  pixel6     pass       role=peripheral
  se2016     pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-pixel6-se2016-2-frag-coc/pixel6.jsonl`](raw/t62f-pixel6-se2016-2-frag-coc/pixel6.jsonl)
- [`raw/t62f-pixel6-se2016-2-frag-coc/run.json`](raw/t62f-pixel6-se2016-2-frag-coc/run.json)
- [`raw/t62f-pixel6-se2016-2-frag-coc/se2016.jsonl`](raw/t62f-pixel6-se2016-2-frag-coc/se2016.jsonl)

### `t62f-pixel6-se2016-2-frag-gatt`

- **Date:** 2026-12-13T10:51:40+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices se2016,pixel6 --profile classical --roles central,peripheral --bearer gatt --run-id t62f-pixel6-se2016-2-frag-gatt --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `pixel6`: bearer=Gatt busy=0 throughput_bps=4172
- `se2016`: bearer=Gatt busy=0 throughput_bps=3569

Launch arguments:

- `se2016`: `scenario=link-fragments role=central peer=pixel6 mesh=lab-t62f-pixel6-se2016-2-frag-gatt profile=classical run=t62f-pixel6-se2016-2-frag-gatt duration=240 bearer=gatt`
- `pixel6`: `scenario=link-fragments role=peripheral peer=se2016 mesh=lab-t62f-pixel6-se2016-2-frag-gatt profile=classical run=t62f-pixel6-se2016-2-frag-gatt duration=240 bearer=gatt`

```text
  pixel6     pass       role=peripheral
  se2016     pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-pixel6-se2016-2-frag-gatt/pixel6.jsonl`](raw/t62f-pixel6-se2016-2-frag-gatt/pixel6.jsonl)
- [`raw/t62f-pixel6-se2016-2-frag-gatt/run.json`](raw/t62f-pixel6-se2016-2-frag-gatt/run.json)
- [`raw/t62f-pixel6-se2016-2-frag-gatt/se2016.jsonl`](raw/t62f-pixel6-se2016-2-frag-gatt/se2016.jsonl)

### `t62f-se2016-ip12mini-1-dm-classical`

- **Date:** 2026-12-13T11:43:37+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices se2016,ip12mini --profile classical --roles central,peripheral --run-id t62f-se2016-ip12mini-1-dm-classical --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 60 s per phone

Launch arguments:

- `se2016`: `scenario=direct-message role=central peer=ip12mini mesh=lab-t62f-se2016-ip12mini-1-dm-classical profile=classical run=t62f-se2016-ip12mini-1-dm-classical duration=60`
- `ip12mini`: `scenario=direct-message role=peripheral peer=se2016 mesh=lab-t62f-se2016-ip12mini-1-dm-classical profile=classical run=t62f-se2016-ip12mini-1-dm-classical duration=60`

```text
  ip12mini   pass       role=peripheral
  se2016     pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-se2016-ip12mini-1-dm-classical/ip12mini.jsonl`](raw/t62f-se2016-ip12mini-1-dm-classical/ip12mini.jsonl)
- [`raw/t62f-se2016-ip12mini-1-dm-classical/run.json`](raw/t62f-se2016-ip12mini-1-dm-classical/run.json)
- [`raw/t62f-se2016-ip12mini-1-dm-classical/se2016.jsonl`](raw/t62f-se2016-ip12mini-1-dm-classical/se2016.jsonl)

### `t62f-se2016-ip12mini-1-dm-post-quantum`

- **Date:** 2026-12-13T11:44:58+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices se2016,ip12mini --profile post-quantum --roles central,peripheral --run-id t62f-se2016-ip12mini-1-dm-post-quantum --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `post-quantum`, open mesh, 60 s per phone

Launch arguments:

- `se2016`: `scenario=direct-message role=central peer=ip12mini mesh=lab-t62f-se2016-ip12mini-1-dm-post-quantum profile=post-quantum run=t62f-se2016-ip12mini-1-dm-post-quantum duration=60`
- `ip12mini`: `scenario=direct-message role=peripheral peer=se2016 mesh=lab-t62f-se2016-ip12mini-1-dm-post-quantum profile=post-quantum run=t62f-se2016-ip12mini-1-dm-post-quantum duration=60`

```text
  ip12mini   pass       role=peripheral
  se2016     pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-se2016-ip12mini-1-dm-post-quantum/ip12mini.jsonl`](raw/t62f-se2016-ip12mini-1-dm-post-quantum/ip12mini.jsonl)
- [`raw/t62f-se2016-ip12mini-1-dm-post-quantum/run.json`](raw/t62f-se2016-ip12mini-1-dm-post-quantum/run.json)
- [`raw/t62f-se2016-ip12mini-1-dm-post-quantum/se2016.jsonl`](raw/t62f-se2016-ip12mini-1-dm-post-quantum/se2016.jsonl)

### `t62f-se2016-ip12mini-1-dm-unsecured`

- **Date:** 2026-12-13T11:42:16+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices se2016,ip12mini --profile unsecured --roles central,peripheral --run-id t62f-se2016-ip12mini-1-dm-unsecured --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `unsecured`, open mesh, 60 s per phone

Launch arguments:

- `se2016`: `scenario=direct-message role=central peer=ip12mini mesh=lab-t62f-se2016-ip12mini-1-dm-unsecured profile=unsecured run=t62f-se2016-ip12mini-1-dm-unsecured duration=60`
- `ip12mini`: `scenario=direct-message role=peripheral peer=se2016 mesh=lab-t62f-se2016-ip12mini-1-dm-unsecured profile=unsecured run=t62f-se2016-ip12mini-1-dm-unsecured duration=60`

```text
  ip12mini   pass       role=peripheral
  se2016     pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-se2016-ip12mini-1-dm-unsecured/ip12mini.jsonl`](raw/t62f-se2016-ip12mini-1-dm-unsecured/ip12mini.jsonl)
- [`raw/t62f-se2016-ip12mini-1-dm-unsecured/run.json`](raw/t62f-se2016-ip12mini-1-dm-unsecured/run.json)
- [`raw/t62f-se2016-ip12mini-1-dm-unsecured/se2016.jsonl`](raw/t62f-se2016-ip12mini-1-dm-unsecured/se2016.jsonl)

### `t62f-se2016-ip12mini-1-frag-coc`

- **Date:** 2026-12-13T11:50:35+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices se2016,ip12mini --profile classical --roles central,peripheral --bearer any --run-id t62f-se2016-ip12mini-1-frag-coc --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `ip12mini`: bearer=L2capCoc busy=0 throughput_bps=3728
- `se2016`: bearer=L2capCoc busy=0 throughput_bps=4441

Launch arguments:

- `se2016`: `scenario=link-fragments role=central peer=ip12mini mesh=lab-t62f-se2016-ip12mini-1-frag-coc profile=classical run=t62f-se2016-ip12mini-1-frag-coc duration=240`
- `ip12mini`: `scenario=link-fragments role=peripheral peer=se2016 mesh=lab-t62f-se2016-ip12mini-1-frag-coc profile=classical run=t62f-se2016-ip12mini-1-frag-coc duration=240`

```text
  ip12mini   pass       role=peripheral
  se2016     pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-se2016-ip12mini-1-frag-coc/ip12mini.jsonl`](raw/t62f-se2016-ip12mini-1-frag-coc/ip12mini.jsonl)
- [`raw/t62f-se2016-ip12mini-1-frag-coc/run.json`](raw/t62f-se2016-ip12mini-1-frag-coc/run.json)
- [`raw/t62f-se2016-ip12mini-1-frag-coc/se2016.jsonl`](raw/t62f-se2016-ip12mini-1-frag-coc/se2016.jsonl)

### `t62f-se2016-ip12mini-1-frag-gatt`

- **Date:** 2026-12-13T11:46:19+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices se2016,ip12mini --profile classical --roles central,peripheral --bearer gatt --run-id t62f-se2016-ip12mini-1-frag-gatt --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `ip12mini`: bearer=Gatt busy=0 throughput_bps=3908
- `se2016`: bearer=Gatt busy=0 throughput_bps=4774

Launch arguments:

- `se2016`: `scenario=link-fragments role=central peer=ip12mini mesh=lab-t62f-se2016-ip12mini-1-frag-gatt profile=classical run=t62f-se2016-ip12mini-1-frag-gatt duration=240 bearer=gatt`
- `ip12mini`: `scenario=link-fragments role=peripheral peer=se2016 mesh=lab-t62f-se2016-ip12mini-1-frag-gatt profile=classical run=t62f-se2016-ip12mini-1-frag-gatt duration=240 bearer=gatt`

```text
  ip12mini   pass       role=peripheral
  se2016     pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-se2016-ip12mini-1-frag-gatt/ip12mini.jsonl`](raw/t62f-se2016-ip12mini-1-frag-gatt/ip12mini.jsonl)
- [`raw/t62f-se2016-ip12mini-1-frag-gatt/run.json`](raw/t62f-se2016-ip12mini-1-frag-gatt/run.json)
- [`raw/t62f-se2016-ip12mini-1-frag-gatt/se2016.jsonl`](raw/t62f-se2016-ip12mini-1-frag-gatt/se2016.jsonl)

### `t62f-se2016-ip12mini-2-dm-classical`

- **Date:** 2026-12-13T11:56:11+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices ip12mini,se2016 --profile classical --roles central,peripheral --run-id t62f-se2016-ip12mini-2-dm-classical --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 60 s per phone

Launch arguments:

- `ip12mini`: `scenario=direct-message role=central peer=se2016 mesh=lab-t62f-se2016-ip12mini-2-dm-classical profile=classical run=t62f-se2016-ip12mini-2-dm-classical duration=60`
- `se2016`: `scenario=direct-message role=peripheral peer=ip12mini mesh=lab-t62f-se2016-ip12mini-2-dm-classical profile=classical run=t62f-se2016-ip12mini-2-dm-classical duration=60`

```text
  ip12mini   pass       role=central
  se2016     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-se2016-ip12mini-2-dm-classical/ip12mini.jsonl`](raw/t62f-se2016-ip12mini-2-dm-classical/ip12mini.jsonl)
- [`raw/t62f-se2016-ip12mini-2-dm-classical/run.json`](raw/t62f-se2016-ip12mini-2-dm-classical/run.json)
- [`raw/t62f-se2016-ip12mini-2-dm-classical/se2016.jsonl`](raw/t62f-se2016-ip12mini-2-dm-classical/se2016.jsonl)

### `t62f-se2016-ip12mini-2-dm-post-quantum`

- **Date:** 2026-12-13T11:57:31+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices ip12mini,se2016 --profile post-quantum --roles central,peripheral --run-id t62f-se2016-ip12mini-2-dm-post-quantum --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `post-quantum`, open mesh, 60 s per phone

Launch arguments:

- `ip12mini`: `scenario=direct-message role=central peer=se2016 mesh=lab-t62f-se2016-ip12mini-2-dm-post-quantum profile=post-quantum run=t62f-se2016-ip12mini-2-dm-post-quantum duration=60`
- `se2016`: `scenario=direct-message role=peripheral peer=ip12mini mesh=lab-t62f-se2016-ip12mini-2-dm-post-quantum profile=post-quantum run=t62f-se2016-ip12mini-2-dm-post-quantum duration=60`

```text
  ip12mini   pass       role=central
  se2016     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-se2016-ip12mini-2-dm-post-quantum/ip12mini.jsonl`](raw/t62f-se2016-ip12mini-2-dm-post-quantum/ip12mini.jsonl)
- [`raw/t62f-se2016-ip12mini-2-dm-post-quantum/run.json`](raw/t62f-se2016-ip12mini-2-dm-post-quantum/run.json)
- [`raw/t62f-se2016-ip12mini-2-dm-post-quantum/se2016.jsonl`](raw/t62f-se2016-ip12mini-2-dm-post-quantum/se2016.jsonl)

### `t62f-se2016-ip12mini-2-dm-unsecured`

- **Date:** 2026-12-13T11:54:50+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices ip12mini,se2016 --profile unsecured --roles central,peripheral --run-id t62f-se2016-ip12mini-2-dm-unsecured --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `unsecured`, open mesh, 60 s per phone

Launch arguments:

- `ip12mini`: `scenario=direct-message role=central peer=se2016 mesh=lab-t62f-se2016-ip12mini-2-dm-unsecured profile=unsecured run=t62f-se2016-ip12mini-2-dm-unsecured duration=60`
- `se2016`: `scenario=direct-message role=peripheral peer=ip12mini mesh=lab-t62f-se2016-ip12mini-2-dm-unsecured profile=unsecured run=t62f-se2016-ip12mini-2-dm-unsecured duration=60`

```text
  ip12mini   pass       role=central
  se2016     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-se2016-ip12mini-2-dm-unsecured/ip12mini.jsonl`](raw/t62f-se2016-ip12mini-2-dm-unsecured/ip12mini.jsonl)
- [`raw/t62f-se2016-ip12mini-2-dm-unsecured/run.json`](raw/t62f-se2016-ip12mini-2-dm-unsecured/run.json)
- [`raw/t62f-se2016-ip12mini-2-dm-unsecured/se2016.jsonl`](raw/t62f-se2016-ip12mini-2-dm-unsecured/se2016.jsonl)

### `t62f-se2016-ip12mini-2-frag-coc`

- **Date:** 2026-12-13T12:03:07+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices ip12mini,se2016 --profile classical --roles central,peripheral --bearer any --run-id t62f-se2016-ip12mini-2-frag-coc --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `ip12mini`: bearer=L2capCoc busy=0 throughput_bps=3201
- `se2016`: bearer=L2capCoc busy=0 throughput_bps=3979

Launch arguments:

- `ip12mini`: `scenario=link-fragments role=central peer=se2016 mesh=lab-t62f-se2016-ip12mini-2-frag-coc profile=classical run=t62f-se2016-ip12mini-2-frag-coc duration=240`
- `se2016`: `scenario=link-fragments role=peripheral peer=ip12mini mesh=lab-t62f-se2016-ip12mini-2-frag-coc profile=classical run=t62f-se2016-ip12mini-2-frag-coc duration=240`

```text
  ip12mini   pass       role=central
  se2016     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-se2016-ip12mini-2-frag-coc/ip12mini.jsonl`](raw/t62f-se2016-ip12mini-2-frag-coc/ip12mini.jsonl)
- [`raw/t62f-se2016-ip12mini-2-frag-coc/run.json`](raw/t62f-se2016-ip12mini-2-frag-coc/run.json)
- [`raw/t62f-se2016-ip12mini-2-frag-coc/se2016.jsonl`](raw/t62f-se2016-ip12mini-2-frag-coc/se2016.jsonl)

### `t62f-se2016-ip12mini-2-frag-gatt`

- **Date:** 2026-12-13T11:58:52+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices ip12mini,se2016 --profile classical --roles central,peripheral --bearer gatt --run-id t62f-se2016-ip12mini-2-frag-gatt --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `ip12mini`: bearer=Gatt busy=0 throughput_bps=2930
- `se2016`: bearer=Gatt busy=0 throughput_bps=3686

Launch arguments:

- `ip12mini`: `scenario=link-fragments role=central peer=se2016 mesh=lab-t62f-se2016-ip12mini-2-frag-gatt profile=classical run=t62f-se2016-ip12mini-2-frag-gatt duration=240 bearer=gatt`
- `se2016`: `scenario=link-fragments role=peripheral peer=ip12mini mesh=lab-t62f-se2016-ip12mini-2-frag-gatt profile=classical run=t62f-se2016-ip12mini-2-frag-gatt duration=240 bearer=gatt`

```text
  ip12mini   pass       role=central
  se2016     pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-se2016-ip12mini-2-frag-gatt/ip12mini.jsonl`](raw/t62f-se2016-ip12mini-2-frag-gatt/ip12mini.jsonl)
- [`raw/t62f-se2016-ip12mini-2-frag-gatt/run.json`](raw/t62f-se2016-ip12mini-2-frag-gatt/run.json)
- [`raw/t62f-se2016-ip12mini-2-frag-gatt/se2016.jsonl`](raw/t62f-se2016-ip12mini-2-frag-gatt/se2016.jsonl)

### `t62f-xcover4-ipx-1-dm-classical`

- **Date:** 2026-12-13T11:01:33+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices xcover4,ipx --profile classical --roles central,peripheral --run-id t62f-xcover4-ipx-1-dm-classical --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 60 s per phone

Launch arguments:

- `xcover4`: `scenario=direct-message role=central peer=ipx mesh=lab-t62f-xcover4-ipx-1-dm-classical profile=classical run=t62f-xcover4-ipx-1-dm-classical duration=60`
- `ipx`: `scenario=direct-message role=peripheral peer=xcover4 mesh=lab-t62f-xcover4-ipx-1-dm-classical profile=classical run=t62f-xcover4-ipx-1-dm-classical duration=60`

```text
  ipx        pass       role=peripheral
  xcover4    pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-xcover4-ipx-1-dm-classical/ipx.jsonl`](raw/t62f-xcover4-ipx-1-dm-classical/ipx.jsonl)
- [`raw/t62f-xcover4-ipx-1-dm-classical/run.json`](raw/t62f-xcover4-ipx-1-dm-classical/run.json)
- [`raw/t62f-xcover4-ipx-1-dm-classical/xcover4.jsonl`](raw/t62f-xcover4-ipx-1-dm-classical/xcover4.jsonl)

### `t62f-xcover4-ipx-1-dm-post-quantum`

- **Date:** 2026-12-13T11:02:56+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices xcover4,ipx --profile post-quantum --roles central,peripheral --run-id t62f-xcover4-ipx-1-dm-post-quantum --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `post-quantum`, open mesh, 60 s per phone

Launch arguments:

- `xcover4`: `scenario=direct-message role=central peer=ipx mesh=lab-t62f-xcover4-ipx-1-dm-post-quantum profile=post-quantum run=t62f-xcover4-ipx-1-dm-post-quantum duration=60`
- `ipx`: `scenario=direct-message role=peripheral peer=xcover4 mesh=lab-t62f-xcover4-ipx-1-dm-post-quantum profile=post-quantum run=t62f-xcover4-ipx-1-dm-post-quantum duration=60`

```text
  ipx        pass       role=peripheral
  xcover4    pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-xcover4-ipx-1-dm-post-quantum/ipx.jsonl`](raw/t62f-xcover4-ipx-1-dm-post-quantum/ipx.jsonl)
- [`raw/t62f-xcover4-ipx-1-dm-post-quantum/run.json`](raw/t62f-xcover4-ipx-1-dm-post-quantum/run.json)
- [`raw/t62f-xcover4-ipx-1-dm-post-quantum/xcover4.jsonl`](raw/t62f-xcover4-ipx-1-dm-post-quantum/xcover4.jsonl)

### `t62f-xcover4-ipx-1-dm-unsecured`

- **Date:** 2026-12-13T11:00:09+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices xcover4,ipx --profile unsecured --roles central,peripheral --run-id t62f-xcover4-ipx-1-dm-unsecured --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `unsecured`, open mesh, 60 s per phone

Launch arguments:

- `xcover4`: `scenario=direct-message role=central peer=ipx mesh=lab-t62f-xcover4-ipx-1-dm-unsecured profile=unsecured run=t62f-xcover4-ipx-1-dm-unsecured duration=60`
- `ipx`: `scenario=direct-message role=peripheral peer=xcover4 mesh=lab-t62f-xcover4-ipx-1-dm-unsecured profile=unsecured run=t62f-xcover4-ipx-1-dm-unsecured duration=60`

```text
  ipx        pass       role=peripheral
  xcover4    pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-xcover4-ipx-1-dm-unsecured/ipx.jsonl`](raw/t62f-xcover4-ipx-1-dm-unsecured/ipx.jsonl)
- [`raw/t62f-xcover4-ipx-1-dm-unsecured/run.json`](raw/t62f-xcover4-ipx-1-dm-unsecured/run.json)
- [`raw/t62f-xcover4-ipx-1-dm-unsecured/xcover4.jsonl`](raw/t62f-xcover4-ipx-1-dm-unsecured/xcover4.jsonl)

### `t62f-xcover4-ipx-1-frag-gatt`

- **Date:** 2026-12-13T11:04:18+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices xcover4,ipx --profile classical --roles central,peripheral --bearer gatt --run-id t62f-xcover4-ipx-1-frag-gatt --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `ipx`: bearer=Gatt busy=0 throughput_bps=4970
- `xcover4`: bearer=Gatt busy=0 throughput_bps=4498

Launch arguments:

- `xcover4`: `scenario=link-fragments role=central peer=ipx mesh=lab-t62f-xcover4-ipx-1-frag-gatt profile=classical run=t62f-xcover4-ipx-1-frag-gatt duration=240 bearer=gatt`
- `ipx`: `scenario=link-fragments role=peripheral peer=xcover4 mesh=lab-t62f-xcover4-ipx-1-frag-gatt profile=classical run=t62f-xcover4-ipx-1-frag-gatt duration=240 bearer=gatt`

```text
  ipx        pass       role=peripheral
  xcover4    pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-xcover4-ipx-1-frag-gatt/ipx.jsonl`](raw/t62f-xcover4-ipx-1-frag-gatt/ipx.jsonl)
- [`raw/t62f-xcover4-ipx-1-frag-gatt/run.json`](raw/t62f-xcover4-ipx-1-frag-gatt/run.json)
- [`raw/t62f-xcover4-ipx-1-frag-gatt/xcover4.jsonl`](raw/t62f-xcover4-ipx-1-frag-gatt/xcover4.jsonl)

### `t62f-xcover4-ipx-2-dm-classical`

- **Date:** 2026-12-13T11:10:07+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices ipx,xcover4 --profile classical --roles central,peripheral --run-id t62f-xcover4-ipx-2-dm-classical --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 60 s per phone

Launch arguments:

- `ipx`: `scenario=direct-message role=central peer=xcover4 mesh=lab-t62f-xcover4-ipx-2-dm-classical profile=classical run=t62f-xcover4-ipx-2-dm-classical duration=60`
- `xcover4`: `scenario=direct-message role=peripheral peer=ipx mesh=lab-t62f-xcover4-ipx-2-dm-classical profile=classical run=t62f-xcover4-ipx-2-dm-classical duration=60`

```text
  ipx        pass       role=central
  xcover4    pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-xcover4-ipx-2-dm-classical/ipx.jsonl`](raw/t62f-xcover4-ipx-2-dm-classical/ipx.jsonl)
- [`raw/t62f-xcover4-ipx-2-dm-classical/run.json`](raw/t62f-xcover4-ipx-2-dm-classical/run.json)
- [`raw/t62f-xcover4-ipx-2-dm-classical/xcover4.jsonl`](raw/t62f-xcover4-ipx-2-dm-classical/xcover4.jsonl)

### `t62f-xcover4-ipx-2-dm-post-quantum`

- **Date:** 2026-12-13T11:11:30+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices ipx,xcover4 --profile post-quantum --roles central,peripheral --run-id t62f-xcover4-ipx-2-dm-post-quantum --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `post-quantum`, open mesh, 60 s per phone

Launch arguments:

- `ipx`: `scenario=direct-message role=central peer=xcover4 mesh=lab-t62f-xcover4-ipx-2-dm-post-quantum profile=post-quantum run=t62f-xcover4-ipx-2-dm-post-quantum duration=60`
- `xcover4`: `scenario=direct-message role=peripheral peer=ipx mesh=lab-t62f-xcover4-ipx-2-dm-post-quantum profile=post-quantum run=t62f-xcover4-ipx-2-dm-post-quantum duration=60`

```text
  ipx        pass       role=central
  xcover4    pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-xcover4-ipx-2-dm-post-quantum/ipx.jsonl`](raw/t62f-xcover4-ipx-2-dm-post-quantum/ipx.jsonl)
- [`raw/t62f-xcover4-ipx-2-dm-post-quantum/run.json`](raw/t62f-xcover4-ipx-2-dm-post-quantum/run.json)
- [`raw/t62f-xcover4-ipx-2-dm-post-quantum/xcover4.jsonl`](raw/t62f-xcover4-ipx-2-dm-post-quantum/xcover4.jsonl)

### `t62f-xcover4-ipx-2-dm-unsecured`

- **Date:** 2026-12-13T11:08:44+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices ipx,xcover4 --profile unsecured --roles central,peripheral --run-id t62f-xcover4-ipx-2-dm-unsecured --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `unsecured`, open mesh, 60 s per phone

Launch arguments:

- `ipx`: `scenario=direct-message role=central peer=xcover4 mesh=lab-t62f-xcover4-ipx-2-dm-unsecured profile=unsecured run=t62f-xcover4-ipx-2-dm-unsecured duration=60`
- `xcover4`: `scenario=direct-message role=peripheral peer=ipx mesh=lab-t62f-xcover4-ipx-2-dm-unsecured profile=unsecured run=t62f-xcover4-ipx-2-dm-unsecured duration=60`

```text
  ipx        pass       role=central
  xcover4    pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-xcover4-ipx-2-dm-unsecured/ipx.jsonl`](raw/t62f-xcover4-ipx-2-dm-unsecured/ipx.jsonl)
- [`raw/t62f-xcover4-ipx-2-dm-unsecured/run.json`](raw/t62f-xcover4-ipx-2-dm-unsecured/run.json)
- [`raw/t62f-xcover4-ipx-2-dm-unsecured/xcover4.jsonl`](raw/t62f-xcover4-ipx-2-dm-unsecured/xcover4.jsonl)

### `t62f-xcover4-ipx-2-frag-gatt`

- **Date:** 2026-12-13T11:12:53+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices ipx,xcover4 --profile classical --roles central,peripheral --bearer gatt --run-id t62f-xcover4-ipx-2-frag-gatt --no-build`; iOS apps built with Xcode 27.2
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `ipx`: bearer=Gatt busy=0 throughput_bps=5709
- `xcover4`: bearer=Gatt busy=0 throughput_bps=4538

Launch arguments:

- `ipx`: `scenario=link-fragments role=central peer=xcover4 mesh=lab-t62f-xcover4-ipx-2-frag-gatt profile=classical run=t62f-xcover4-ipx-2-frag-gatt duration=240 bearer=gatt`
- `xcover4`: `scenario=link-fragments role=peripheral peer=ipx mesh=lab-t62f-xcover4-ipx-2-frag-gatt profile=classical run=t62f-xcover4-ipx-2-frag-gatt duration=240 bearer=gatt`

```text
  ipx        pass       role=central
  xcover4    pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-xcover4-ipx-2-frag-gatt/ipx.jsonl`](raw/t62f-xcover4-ipx-2-frag-gatt/ipx.jsonl)
- [`raw/t62f-xcover4-ipx-2-frag-gatt/run.json`](raw/t62f-xcover4-ipx-2-frag-gatt/run.json)
- [`raw/t62f-xcover4-ipx-2-frag-gatt/xcover4.jsonl`](raw/t62f-xcover4-ipx-2-frag-gatt/xcover4.jsonl)

### `t62f-xcover4-nothing2-1-dm-classical`

- **Date:** 2026-12-13T10:02:10+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices xcover4,nothing2 --profile classical --roles central,peripheral --run-id t62f-xcover4-nothing2-1-dm-classical --no-build`
- **Profile:** `classical`, open mesh, 60 s per phone

Launch arguments:

- `xcover4`: `scenario=direct-message role=central peer=nothing2 mesh=lab-t62f-xcover4-nothing2-1-dm-classical profile=classical run=t62f-xcover4-nothing2-1-dm-classical duration=60`
- `nothing2`: `scenario=direct-message role=peripheral peer=xcover4 mesh=lab-t62f-xcover4-nothing2-1-dm-classical profile=classical run=t62f-xcover4-nothing2-1-dm-classical duration=60`

```text
  nothing2   pass       role=peripheral
  xcover4    pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-xcover4-nothing2-1-dm-classical/nothing2.jsonl`](raw/t62f-xcover4-nothing2-1-dm-classical/nothing2.jsonl)
- [`raw/t62f-xcover4-nothing2-1-dm-classical/run.json`](raw/t62f-xcover4-nothing2-1-dm-classical/run.json)
- [`raw/t62f-xcover4-nothing2-1-dm-classical/xcover4.jsonl`](raw/t62f-xcover4-nothing2-1-dm-classical/xcover4.jsonl)

### `t62f-xcover4-nothing2-1-dm-post-quantum`

- **Date:** 2026-12-13T10:03:38+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices xcover4,nothing2 --profile post-quantum --roles central,peripheral --run-id t62f-xcover4-nothing2-1-dm-post-quantum --no-build`
- **Profile:** `post-quantum`, open mesh, 60 s per phone

Launch arguments:

- `xcover4`: `scenario=direct-message role=central peer=nothing2 mesh=lab-t62f-xcover4-nothing2-1-dm-post-quantum profile=post-quantum run=t62f-xcover4-nothing2-1-dm-post-quantum duration=60`
- `nothing2`: `scenario=direct-message role=peripheral peer=xcover4 mesh=lab-t62f-xcover4-nothing2-1-dm-post-quantum profile=post-quantum run=t62f-xcover4-nothing2-1-dm-post-quantum duration=60`

```text
  nothing2   pass       role=peripheral
  xcover4    pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-xcover4-nothing2-1-dm-post-quantum/nothing2.jsonl`](raw/t62f-xcover4-nothing2-1-dm-post-quantum/nothing2.jsonl)
- [`raw/t62f-xcover4-nothing2-1-dm-post-quantum/run.json`](raw/t62f-xcover4-nothing2-1-dm-post-quantum/run.json)
- [`raw/t62f-xcover4-nothing2-1-dm-post-quantum/xcover4.jsonl`](raw/t62f-xcover4-nothing2-1-dm-post-quantum/xcover4.jsonl)

### `t62f-xcover4-nothing2-1-dm-unsecured-r2`

- **Date:** 2026-12-13T13:51:52+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices xcover4,nothing2 --profile unsecured --roles central,peripheral --run-id t62f-xcover4-nothing2-1-dm-unsecured-r2 --no-build`
- **Profile:** `unsecured`, open mesh, 60 s per phone

Launch arguments:

- `xcover4`: `scenario=direct-message role=central peer=nothing2 mesh=lab-t62f-xcover4-nothing2-1-dm-unsecured-r2 profile=unsecured run=t62f-xcover4-nothing2-1-dm-unsecured-r2 duration=60`
- `nothing2`: `scenario=direct-message role=peripheral peer=xcover4 mesh=lab-t62f-xcover4-nothing2-1-dm-unsecured-r2 profile=unsecured run=t62f-xcover4-nothing2-1-dm-unsecured-r2 duration=60`

```text
  nothing2   pass       role=peripheral
  xcover4    pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-xcover4-nothing2-1-dm-unsecured-r2/nothing2.jsonl`](raw/t62f-xcover4-nothing2-1-dm-unsecured-r2/nothing2.jsonl)
- [`raw/t62f-xcover4-nothing2-1-dm-unsecured-r2/run.json`](raw/t62f-xcover4-nothing2-1-dm-unsecured-r2/run.json)
- [`raw/t62f-xcover4-nothing2-1-dm-unsecured-r2/xcover4.jsonl`](raw/t62f-xcover4-nothing2-1-dm-unsecured-r2/xcover4.jsonl)

### `t62f-xcover4-nothing2-1-frag-gatt`

- **Date:** 2026-12-13T10:05:06+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices xcover4,nothing2 --profile classical --roles central,peripheral --bearer gatt --run-id t62f-xcover4-nothing2-1-frag-gatt --no-build`
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `nothing2`: bearer=Gatt busy=0 throughput_bps=8590
- `xcover4`: bearer=Gatt busy=0 throughput_bps=7677

Launch arguments:

- `xcover4`: `scenario=link-fragments role=central peer=nothing2 mesh=lab-t62f-xcover4-nothing2-1-frag-gatt profile=classical run=t62f-xcover4-nothing2-1-frag-gatt duration=240 bearer=gatt`
- `nothing2`: `scenario=link-fragments role=peripheral peer=xcover4 mesh=lab-t62f-xcover4-nothing2-1-frag-gatt profile=classical run=t62f-xcover4-nothing2-1-frag-gatt duration=240 bearer=gatt`

```text
  nothing2   pass       role=peripheral
  xcover4    pass       role=central
result: pass
```

Raw results:

- [`raw/t62f-xcover4-nothing2-1-frag-gatt/nothing2.jsonl`](raw/t62f-xcover4-nothing2-1-frag-gatt/nothing2.jsonl)
- [`raw/t62f-xcover4-nothing2-1-frag-gatt/run.json`](raw/t62f-xcover4-nothing2-1-frag-gatt/run.json)
- [`raw/t62f-xcover4-nothing2-1-frag-gatt/xcover4.jsonl`](raw/t62f-xcover4-nothing2-1-frag-gatt/xcover4.jsonl)

### `t62f-xcover4-nothing2-2-dm-classical`

- **Date:** 2026-12-13T10:11:04+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices nothing2,xcover4 --profile classical --roles central,peripheral --run-id t62f-xcover4-nothing2-2-dm-classical --no-build`
- **Profile:** `classical`, open mesh, 60 s per phone

Launch arguments:

- `nothing2`: `scenario=direct-message role=central peer=xcover4 mesh=lab-t62f-xcover4-nothing2-2-dm-classical profile=classical run=t62f-xcover4-nothing2-2-dm-classical duration=60`
- `xcover4`: `scenario=direct-message role=peripheral peer=nothing2 mesh=lab-t62f-xcover4-nothing2-2-dm-classical profile=classical run=t62f-xcover4-nothing2-2-dm-classical duration=60`

```text
  nothing2   pass       role=central
  xcover4    pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-xcover4-nothing2-2-dm-classical/nothing2.jsonl`](raw/t62f-xcover4-nothing2-2-dm-classical/nothing2.jsonl)
- [`raw/t62f-xcover4-nothing2-2-dm-classical/run.json`](raw/t62f-xcover4-nothing2-2-dm-classical/run.json)
- [`raw/t62f-xcover4-nothing2-2-dm-classical/xcover4.jsonl`](raw/t62f-xcover4-nothing2-2-dm-classical/xcover4.jsonl)

### `t62f-xcover4-nothing2-2-dm-post-quantum`

- **Date:** 2026-12-13T10:12:32+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices nothing2,xcover4 --profile post-quantum --roles central,peripheral --run-id t62f-xcover4-nothing2-2-dm-post-quantum --no-build`
- **Profile:** `post-quantum`, open mesh, 60 s per phone

Launch arguments:

- `nothing2`: `scenario=direct-message role=central peer=xcover4 mesh=lab-t62f-xcover4-nothing2-2-dm-post-quantum profile=post-quantum run=t62f-xcover4-nothing2-2-dm-post-quantum duration=60`
- `xcover4`: `scenario=direct-message role=peripheral peer=nothing2 mesh=lab-t62f-xcover4-nothing2-2-dm-post-quantum profile=post-quantum run=t62f-xcover4-nothing2-2-dm-post-quantum duration=60`

```text
  nothing2   pass       role=central
  xcover4    pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-xcover4-nothing2-2-dm-post-quantum/nothing2.jsonl`](raw/t62f-xcover4-nothing2-2-dm-post-quantum/nothing2.jsonl)
- [`raw/t62f-xcover4-nothing2-2-dm-post-quantum/run.json`](raw/t62f-xcover4-nothing2-2-dm-post-quantum/run.json)
- [`raw/t62f-xcover4-nothing2-2-dm-post-quantum/xcover4.jsonl`](raw/t62f-xcover4-nothing2-2-dm-post-quantum/xcover4.jsonl)

### `t62f-xcover4-nothing2-2-dm-unsecured`

- **Date:** 2026-12-13T10:09:34+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario direct-message --devices nothing2,xcover4 --profile unsecured --roles central,peripheral --run-id t62f-xcover4-nothing2-2-dm-unsecured --no-build`
- **Profile:** `unsecured`, open mesh, 60 s per phone

Launch arguments:

- `nothing2`: `scenario=direct-message role=central peer=xcover4 mesh=lab-t62f-xcover4-nothing2-2-dm-unsecured profile=unsecured run=t62f-xcover4-nothing2-2-dm-unsecured duration=60`
- `xcover4`: `scenario=direct-message role=peripheral peer=nothing2 mesh=lab-t62f-xcover4-nothing2-2-dm-unsecured profile=unsecured run=t62f-xcover4-nothing2-2-dm-unsecured duration=60`

```text
  nothing2   pass       role=central
  xcover4    pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-xcover4-nothing2-2-dm-unsecured/nothing2.jsonl`](raw/t62f-xcover4-nothing2-2-dm-unsecured/nothing2.jsonl)
- [`raw/t62f-xcover4-nothing2-2-dm-unsecured/run.json`](raw/t62f-xcover4-nothing2-2-dm-unsecured/run.json)
- [`raw/t62f-xcover4-nothing2-2-dm-unsecured/xcover4.jsonl`](raw/t62f-xcover4-nothing2-2-dm-unsecured/xcover4.jsonl)

### `t62f-xcover4-nothing2-2-frag-gatt`

- **Date:** 2026-12-13T10:14:01+01:00
- **Commit:** `4be04fe80b437d8f7e1eb61801c5a5d1450efaa2`
- **Method:** `python3 tools/lab/lab.py run --scenario link-fragments --devices nothing2,xcover4 --profile classical --roles central,peripheral --bearer gatt --run-id t62f-xcover4-nothing2-2-frag-gatt --no-build`
- **Profile:** `classical`, open mesh, 240 s per phone

Link details:

- `nothing2`: bearer=Gatt busy=0 throughput_bps=10309
- `xcover4`: bearer=Gatt busy=0 throughput_bps=10220

Launch arguments:

- `nothing2`: `scenario=link-fragments role=central peer=xcover4 mesh=lab-t62f-xcover4-nothing2-2-frag-gatt profile=classical run=t62f-xcover4-nothing2-2-frag-gatt duration=240 bearer=gatt`
- `xcover4`: `scenario=link-fragments role=peripheral peer=nothing2 mesh=lab-t62f-xcover4-nothing2-2-frag-gatt profile=classical run=t62f-xcover4-nothing2-2-frag-gatt duration=240 bearer=gatt`

```text
  nothing2   pass       role=central
  xcover4    pass       role=peripheral
result: pass
```

Raw results:

- [`raw/t62f-xcover4-nothing2-2-frag-gatt/nothing2.jsonl`](raw/t62f-xcover4-nothing2-2-frag-gatt/nothing2.jsonl)
- [`raw/t62f-xcover4-nothing2-2-frag-gatt/run.json`](raw/t62f-xcover4-nothing2-2-frag-gatt/run.json)
- [`raw/t62f-xcover4-nothing2-2-frag-gatt/xcover4.jsonl`](raw/t62f-xcover4-nothing2-2-frag-gatt/xcover4.jsonl)
