# Prototype for ticket 72: route-error frame

Throwaway branch. Never merge. The question: should a relay that cannot forward a large routed
message tell the origin at once (a route-error frame), instead of the origin waiting for its
D-58 timed retry and searching again?

## What the prototype does

- Frame type `0x44`, unicast back to the dropped frame's `source_tag`, `hop_limit` = hops the
  dropped frame traveled. Body: message_id (12) + attempt (1) + unreachable destination tag (8).
- Sent once per (message_id, attempt) per relay, only for large `MESSAGE` frames with no relay
  target. The origin acts once per registration: it resends with a new route search.
- Variant `replace` also makes timed retries reuse the active route (no per-retry search).
- Code: `internal/Proto72.kt`, hooks in `Router.kt` (`protoError`, `accept` 0x44), `Post.kt`
  (`protoRegister`), `RouteDiscovery.search()` counter.

## Diamond (`Proto72Test`, 131,072 B, route breaks one hop ahead, seeds 1-5)

| Air rate | D-58 latency | Route-error latency |
|---|---|---|
| none | 21.2-24.8 s | 1.3-10.6 s |
| 20 kB/s | ~34.0 s | ~19.5 s |
| 50 kB/s | 25.5-29.3 s | 6.7-10.7 s |

One search and about 400 kB in every case: the error moves the search earlier.

## n50-low (32,768 B messages, 50,000 B/s airtime, no broadcasts, seeds 1-5)

Command: `./gradlew -q :meshlink-testing:densityTest -Pdensity.cells=n50-low -Pdensity.seeds=N
-Pdensity.measureOnly -Pproto72=<base|error|replace>`, one seed per invocation.

| Variant | Delivered / reachable | Median p50 | Median p95 | Median max | Searches | Errors sent | Bytes |
|---|---|---|---|---|---|---|---|
| base (D-58) | 722/754 (0.958) | 9.2 s | 91.0 s | 170.8 s | 3,080 | 0 | 695 MB |
| error | 728/754 (0.966) | 7.1 s | 76.4 s | 139.3 s | 5,245 | 4,357 | 933 MB |
| replace | 739/760 (0.972) | 7.0 s | 80.7 s | 142.0 s | 4,984 | 4,269 | 888 MB |

Per-seed lines: `meshlink-testing/build/density/proto72-<variant>-seed<N>.txt` (copied in the next section).

## Per-seed

```text
variant=base seed=1 sent=192 reachable=169 delivered=162 p50=13269 p95=84823 max=229199 searches=766 errors_sent=0 error_resends=0 bytes=175173363
variant=base seed=2 sent=157 reachable=132 delivered=128 p50=10034 p95=132882 max=223216 searches=645 errors_sent=0 error_resends=0 bytes=152598589
variant=base seed=3 sent=161 reachable=142 delivered=138 p50=6059 p95=90980 max=129208 searches=557 errors_sent=0 error_resends=0 bytes=124955853
variant=base seed=4 sent=170 reachable=160 delivered=150 p50=9179 p95=104011 max=170844 searches=572 errors_sent=0 error_resends=0 bytes=129956080
variant=base seed=5 sent=168 reachable=151 delivered=144 p50=4718 p95=89923 max=161239 searches=540 errors_sent=0 error_resends=0 bytes=112410223
variant=error seed=1 sent=192 reachable=169 delivered=163 p50=9208 p95=85982 max=247089 searches=1288 errors_sent=1124 error_resends=812 bytes=226500553
variant=error seed=2 sent=155 reachable=132 delivered=130 p50=7113 p95=76360 max=139345 searches=926 errors_sent=743 error_resends=531 bytes=165537644
variant=error seed=3 sent=160 reachable=147 delivered=141 p50=8422 p95=68727 max=134251 searches=1111 errors_sent=951 error_resends=687 bytes=202499219
variant=error seed=4 sent=171 reachable=155 delivered=147 p50=5084 p95=82121 max=212603 searches=1009 errors_sent=840 error_resends=607 bytes=175330261
variant=error seed=5 sent=168 reachable=151 delivered=147 p50=5679 p95=45334 max=90943 searches=911 errors_sent=699 error_resends=532 bytes=162969042
variant=replace seed=1 sent=192 reachable=169 delivered=167 p50=7228 p95=80675 max=109941 searches=1131 errors_sent=987 error_resends=717 bytes=207783939
variant=replace seed=2 sent=154 reachable=146 delivered=142 p50=7033 p95=93351 max=159661 searches=1026 errors_sent=973 error_resends=705 bytes=187644499
variant=replace seed=3 sent=161 reachable=139 delivered=135 p50=8148 p95=71651 max=142015 searches=1024 errors_sent=867 error_resends=626 bytes=177362183
variant=replace seed=4 sent=171 reachable=155 delivered=150 p50=5189 p95=91426 max=166527 searches=875 errors_sent=720 error_resends=524 bytes=161504229
variant=replace seed=5 sent=168 reachable=151 delivered=145 p50=4598 p95=62125 max=118814 searches=928 errors_sent=722 error_resends=552 bytes=153781658
```

## Reading

- Latency: p50 -23 %, p95 -16 %, max -18 %. Delivery +0.8 to +1.4 points.
- Cost: searches +70 %, bytes +34 % (error) / +28 % (replace). Each error triggers a full
  resend of the large message plus a flooded route request; under churn many resends also die.
- Replace does not remove the cost: errors already trigger most searches.
