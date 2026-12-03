# Radio and link queues have bounds

Status: needs-triage
Type: HITL

## Behavior

`AndroidRadio`, `AppleRadio`, `StreamLink`, `AppleChannel` and `Inbox` queue with `Channel.UNLIMITED` (CODEBASE_AUDIT A5). Credit flow control and reassembly limits bound them in practice, but nothing in the queue states it. Decide each queue's bound and what happens on overflow (drop oldest, close the link, or suspend), with evidence. Also (R1, Low): refused reassembly stream ids (at most 256, `stream_id` is `u8`) could expire when idle. P1 (hex-string map keys, array concatenation) needs a kotlinx-benchmark baseline before any change.

## Spec and ADR references

- Spec [link.md](../../../docs/spec/link.md) "Flow control"; Constitution P rules and Q15 (5.1.0); ADR 0009 amendment 2026-12-03.

## Acceptance criteria

- [ ] Owner decision per queue; bound and overflow behavior tested.
- [ ] Constitution Q15 gate: detekt forbids `Channel.UNLIMITED` in production source sets (`ForbiddenMethodCall` or a custom rule), so a new unbounded queue fails `check`.

## Proof commands

- `./gradlew check`

## Docs to update

Spec or ADR where a bound becomes a limit.

## Devices needed

None.
