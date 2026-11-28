# PROTOTYPE ticket 77: low-class receipt cost (never merge)

Question: what makes relayed DELIVERY_RECEIPT writes about 46% of relay writes in n200-low, and which receipt rule lowers that without losing delivery?

Run: `SEEDS=1 prototype-77/run.sh <rule...>` (default seeds 1-5). Rule switch: `ProtoRetry.kt`. Counters: `Router.kt`, `Links.kt`, `Routes.kt`.

## Diagnosis (seed 1, base = main under D-62)

- Links close 46,706 times as ConnectionLost (simulator drops, mean 45 s, plus mobility); 513 are freed by the active view. Churn is the model, not a bug.
- `Routes.unlinked` deletes 288 k routes. 75% of relayed receipt writes (461 k of 611 k) are wide floods at relays whose route to the origin went with a closed link.
- Most receipts leave on a route (1,568 of 1,867) with hop limit 255, so a relay that loses the route floods with about 250 hops left.

## Rules tried

| Rule | Change | Seed 1 result |
|---|---|---|
| `rev30` | reverse route 30 s instead of 6 s | worse: 5,314 B/s, fail |
| `rcapK` | cap only receipts that start as wide floods | no effect: about 60 per run |
| `rhopK` | every low-class receipt: hop limit = message's travelled hops (or route hops) + K | rhop1 4,528, rhop2 4,074, rhop4 4,368 |

## Seeds 1-5

| Rule | Busiest B/s per seed | Worst | Unicast delivered | Receipt relays | Message relays | Resends |
|---|---|---|---|---|---|---|
| base | 4,425 4,359 4,228 4,596 4,360 | 4,596 | 2,032/2,034 | 2.66 M | 3.13 M | 15,681 |
| rhop2 | 4,074 4,107 4,117 4,277 4,190 | 4,277 | 2,034/2,035 | 1.58 M | 3.30 M | 16,796 |
| rhop3 | 4,433 4,050 3,931 4,243 4,284 | 4,433 | 2,012/2,014 | 1.68 M | 3.20 M | 16,651 |

## Verdict

rhop2: receipt relays -41%, total relay writes -15%, worst busiest node -7% (lower on every seed), delivery unchanged. Cost: about 7% more resends, from capped receipts that miss. Travelled hops = 255 - arriving hop limit + 1 (low-class messages leave with 255).
