# PROTOTYPE ticket 81: low-class message flood on route loss (never merge)

Question: does a relay whose route to the destination went with a closed link spread a low-class message
network-wide, and which rule bounds that without losing delivery? Cell n200-low, seeds 1-5, base = main (D-64).

Run: `SEEDS=1 prototype-81/run.sh <rule...>` (default seeds 1-5). Rules: `ProtoRetry.kt`. Counters: `Router.kt`, `HopLimits.kt`, `Routes.kt`, `Links.kt`.

## Diagnosis (base, seeds 1-5)

- A low-class message leaves its origin as a flood with hop limit 255 by design (spec "Origin behavior"); only 19 of 2,774 seed-1 first sends went on a route.
- Relayed message writes 3.30 M: 1.85 M at relays that never had a route to the destination (the designed flood), 1.19 M at relays whose route went with a closed link (`flood.unlinked`), nearly all with more than 200 hops left.
- Origins rarely know how far the destination is: 19 of 1,065 seed-1 low-class floods had a traveled-hops value.

## Rules

| Rule | Change |
|---|---|
| `mhop2` | origin: low-class message hop limit = destination's traveled hops + 2 when known (mirror of D-64) |
| `lostK` | relay: a message whose route went with a closed link is relayed with at most K hops left |

`mhop2` seed 1: busiest 4,254 B/s against base 4,074, no change in counts (origin knows hops for about 2% of floods). Dropped.

## Seeds 1-5

| Rule | Busiest B/s per seed | Worst | Unicast low / medium | Message relays | Receipt relays | Origin resends | Route replies |
|---|---|---|---|---|---|---|---|
| base | 4,074 4,107 4,117 4,277 4,190 | 4,277 | 2,034/2,035, 980/980 | 3.30 M | 1.58 M | 16,796 | 40,141 |
| lost3 | 3,994 3,777 3,578 3,639 3,959 | 3,994 | 2,033/2,035, 997/997 | 2.15 M | 2.02 M | 48,906 | 82,005 |
| lost5 | 3,733 3,535 3,645 3,847 3,669 | 3,847 | 1,988/1,989, 1,039/1,039 | 2.48 M | 1.75 M | 38,702 | 71,032 |

## Reading

- lost5: worst busiest node -10% (lower on every seed), message relays -25%, delivery unchanged. Cost: origin resends x2.3, receipt relays +11%, route replies +77%. The capped first copy misses more often, so delivery leans on 60 s resends: latency rises, but the harness does not measure latency.
- lost3: smaller gain (-7%), larger cost (resends x2.9, receipts +28%).
- The cap is a relay rule: no wire change, but it contradicts spec "Unicast forwarding" (relay keeps hop_limit - 1), and needs an ADR 0008 amendment.
