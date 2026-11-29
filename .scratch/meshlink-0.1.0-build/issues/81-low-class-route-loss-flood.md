# Bound the flood a low-class message starts when its route is lost

Status: done
Type: HITL
Blocked by: 77

## Behavior

Found in ticket 77. A low-class origin sends with `hop_limit` 255 (spec "Origin behavior"). When such a frame reaches a relay whose route to the destination vanished with a closed link, the relay floods it with the hops it has left, about 250, to the whole mesh. In the density cells links drop all the time (n200-low seed 1: 46,706 `ConnectionLost` closes), so this happens often. D-64 bounds it for delivery receipts by the hops the message traveled plus 2; messages have no such bound, and after D-64 relays wrote 3.30 M messages against 1.58 M receipts at n200-low over seeds 1–5.

Questions for the owner:

- Should a low-class origin with an active route of known hop count send with that count plus a slack, as receipts do?
- Should a relay that loses a route flood a unicast frame only within the flood radius, and what does that cost delivery (D-61 lost a message when receipts were clamped at relays)?
- Is the margin under the 4,700 B/s band (worst seed 4,277 B/s after D-64) enough to leave this for now?

## Spec and ADR references

- [routing.md, Unicast forwarding and Origin behavior](../../../docs/spec/routing.md#unicast-forwarding); [D-61](../../../docs/spec/decisions.md#d-61-unicast-retry-attempt), [D-64](../../../docs/spec/decisions.md#d-64-low-class-receipt-hop-limit).
- ADR 0008 amendments of 2026-11-25 and 2026-11-28.

## Acceptance criteria

- [x] A seeded `VirtualAir` comparison at n200-low, seeds 1–5, of at least one rule against D-64: busiest-node bytes, delivery and relay writes by frame type.
- [x] The owner decides; the decision is recorded as a D-nn entry with an ADR amendment.

## Proof commands

```sh
./gradlew :meshlink-testing:densityTest -Pdensity.cells=n200-low
```

## Devices needed

None.

## Outcome

Owner decision 2026-11-29: keep the flood ([D-67](../../../docs/spec/decisions.md#d-67-low-class-message-flood-kept), ADR 0008 amendment). Prototype: branch `prototype/low-message-cost`, commit `db65a656`, `prototype-81/README.md`.
