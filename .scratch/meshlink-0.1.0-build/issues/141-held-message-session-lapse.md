# Keep a secured session alive while the recipient's inbox holds a message

Status: done
Type: AFK

## Behavior

In `Classical` and `PostQuantum`, the delivery receipt goes back only when the recipient's app takes the message (ADR 0013 decision 1; a full inbox stops acknowledging, ADR 0007). A message the inbox holds, untaken, past its second timed retry (about 20 s at low class) trips the spec's [Sessions](../../../docs/spec/end-to-end.md#sessions) **Failure** rule: the sender ends the session and seals the message again as a first message. The recipient already holds it, so that first message is not answered until the app takes it, and under **Opening** every later message to the peer waits behind it. A slow-collecting recipient therefore costs every later message, refusals included, until its app drains.

Fix (owner 2026-12-30, option A): the recipient answers a later copy of a message its inbox holds but its app has not taken with an authenticated "held" signal in the message's session. The signal proves the session alive, so the sender does not end it; `Delivered` keeps its meaning (taken by the app).

Found by ticket 138's `inbox-full` lab run on Pixel 6 ↔ iPhone 12 mini (CoC, about 11 kB/s): a 256 KiB fill takes about 24 s, longer than the 20 s to the second retry. Reproduced in `FullInboxTest` with `VirtualAir` airtime at 11,000 B/s; captured on the local throwaway branch `prototype/inbox-full-airtime` (commit `c0916603`, `[DEBUG-138]` probes in `SecuredEnd`: `lapsed … retries=2`, then `first-blocked` for every later message).

## Acceptance criteria

- [x] A `VirtualAir` test with airtime at 11,000 B/s fails before the fix: under `Classical` and `PostQuantum`, a held message ends no session and does not block later messages to the peer; a message sent after the hold reaches the recipient (or its `ML7003 InboxFull` refusal reaches the sender) without waiting for the drain.
- [x] The spec (`end-to-end.md` Sessions and receipts, wire format and vectors) and ADR 0013 (amendment, version bump) define the held signal: its frame, when it is sent, how often, and what the sender does on it (retry timers, session).
- [x] A recipient that really lost its session state still triggers **Failure** (existing tests stay green).
- [x] `Unsecured` is unchanged or its behavior is stated.
- [x] CHANGELOG, GLOSSARY (if a term is added) and the decision log are updated.

## Decisions

1. Owner 2026-12-30: the signal is the **not-taken notice**, a new routed frame `NOT_TAKEN` (`0x45`): unicast header and a session container (kind `0x03` only; corrected during implementation, a notice always rides an open session) whose plaintext lists `MESSAGE_IDS`. It carries no tombstones, so it neither releases the sender's outbox nor deletes relay copies. "Held" is not used: it is already the status of a message its own node holds for lack of a route (ADR 0007).
2. It covers a message the inbox holds untaken and one the full inbox refused (`ML7003`): both are opened in the session but not taken.
3. The sender only keeps the session: a notice answers every send written before it. Retries and the status (`Sent`) are unchanged.
4. A held or refused first message stays out of scope: no session exists to keep. It still blocks later messages to that peer until the app takes it (ticket 138 decision 2's warm-up); recorded as a known limitation.
5. Owner 2026-12-30, after the 11 kB/s airtime loop still lapsed 64 sessions per run with decision 3 alone (24 fillers still queued at their second retry, 39 with one copy written, first notice at 26.5 s): A, count only sends whose copy left this node; then A2, a send counts only once its copy was written before the message's previous send began. A copy waits in its link's buffers too (4 s at 4,000 B/s), so a `retry-min` grace was not enough. A lost session now ends at the third timed retry at the earliest.

## Blocked by

None.
