# Radio and link queues have bounds

Status: done
Type: AFK

## Behavior

`AndroidRadio`, `AppleRadio`, `StreamLink`, `AppleChannel` and `Inbox` queue with `Channel.UNLIMITED` (CODEBASE_AUDIT A5). Credit flow control and reassembly limits bound them in practice, but nothing in the queue states it. Decide each queue's bound and what happens on overflow (drop oldest, close the link, or suspend), with evidence. Also (R1, Low): refused reassembly stream ids (at most 256, `stream_id` is `u8`) could expire when idle.

## Spec and ADR references

- Spec [link.md](../../../docs/spec/link.md) "Flow control"; Constitution P rules and Q15 (5.1.0); ADR 0009 amendment 2026-12-03.

## Evidence

Prototype `prototype/queue-depths` (6ee07eef, `prototype-100/README.md`) counted peak depths in VirtualAir. With honest peers, every `meshlink-testing` host test and the density cells n50-medium and n100-high (seed 1) peaked at 16 GATT chunks, 32 CoC chunks and 8 radio events. A fake peer sending 131,072 uncredited records (`SecuredLinkTest`) grew one GATT inbox to 10,200 chunks. VirtualAir runs on one virtual-time thread; devices may queue deeper, so the bounds keep wide headroom.

## Owner decisions (2026-12-04, all recommendations)

- **Inbox A:** capacity `Usage.MAX_COUNT` (1,024). Its existing bounds already refuse past that with ML7003; no behavior change.
- **RadioEvent A:** capacity 256 on `AndroidRadio` and `AppleRadio`. On overflow a `Sighted` is dropped; the radio closes the link or channel of a dropped `Connected` or `ChannelOpened`; any other dropped event is dropped. Every drop is counted in a new Debug diagnostic.
- **StreamLink A:** capacity 256 chunks (16 × the honest peak, about 128 KiB at MTU 512). Overflow closes the link with `ProtocolError` and emits `LinkClosed`.
- **AppleChannel A:** the same bound and close as StreamLink. Pull-based reading stays with ticket 97.
- **R1 A:** no change; document the bound of 256 refused stream ids.
- **P1 A:** split into ticket 114 with a kotlinx-benchmark baseline.
- **Gate A:** a Gradle text check, like `checkFileSizes`, fails on `Channel.UNLIMITED` in production source sets. VirtualAir stays unbounded as a test harness.

## Acceptance criteria

- [ ] Each queue has the bound above, and a test overflows it with the decided outcome.
- [ ] Constitution Q15 gate: `check` fails on `Channel.UNLIMITED` in a production source set.

## Proof commands

- `./gradlew check`

## Docs to update

Spec or ADR where a bound becomes a limit.

## Devices needed

None.
