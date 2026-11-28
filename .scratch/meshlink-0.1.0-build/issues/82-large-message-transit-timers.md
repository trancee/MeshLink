# Scale large-message timers by an assumed transit time

Status: done
Type: AFK
Blocked by: 71

## Behavior

Decided in ticket 71 (D-65). A large message's transit time is `large-transit-margin` × its payload size × the hop count of the route it last went on ÷ `large-transit-rate`, 1 hop on a direct link and 0 before its first send. Its resend fires `resend-base` + `resend-per-hop` × hops + its transit time after its first send on a route, and each of its retry intervals is at least twice its transit time. Small messages keep the fixed timers. The session-lapse rule is unchanged: the longer intervals give the receipt time to arrive.

## Spec and ADR references

- [routing.md, Origin behavior](../../../docs/spec/routing.md#origin-behavior); [D-57](../../../docs/spec/decisions.md#d-57-one-copy-of-a-large-message-at-a-time), D-65.
- [end-to-end.md, Sessions](../../../docs/spec/end-to-end.md#sessions) ("Failure").
- ADR 0008 decision 3 and its 2026-11-29 amendment.

## Acceptance criteria

- [x] On the 2-hop line, each link carries one copy of the 131,072 B message instead of two.
- [x] On the `Classical` 5-node line at 20,000 B/s, a session message of 131,072 B is delivered without its session lapsing.
- [x] Spec, `limits.json`, D-65, ADR 0008 amendment and CHANGELOG updated.

## Proof commands

```sh
./gradlew :meshlink-testing:testAndroidHostTest --tests '*LargeMessage*'
```

## Docs to update

- `docs/spec/routing.md`, `docs/spec/end-to-end.md`, `docs/spec/decisions.md`, `docs/spec/data/limits.json`, ADR 0008, `CHANGELOG.md`.

## Devices needed

None. Ticket 62's 128 KiB device pairs tune `large-transit-rate` later.
