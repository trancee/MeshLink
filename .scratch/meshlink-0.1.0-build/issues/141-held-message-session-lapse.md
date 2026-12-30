# Keep a secured session alive while the recipient's inbox holds a message

Status: ready-for-agent
Type: AFK

## Behavior

In `Classical` and `PostQuantum`, the delivery receipt goes back only when the recipient's app takes the message (ADR 0013 decision 1; a full inbox stops acknowledging, ADR 0007). A message the inbox holds, untaken, past its second timed retry (about 20 s at low class) trips the spec's [Sessions](../../../docs/spec/end-to-end.md#sessions) **Failure** rule: the sender ends the session and seals the message again as a first message. The recipient already holds it, so that first message is not answered until the app takes it, and under **Opening** every later message to the peer waits behind it. A slow-collecting recipient therefore costs every later message, refusals included, until its app drains.

Fix (owner 2026-12-30, option A): the recipient answers a later copy of a message its inbox holds but its app has not taken with an authenticated "held" signal in the message's session. The signal proves the session alive, so the sender does not end it; `Delivered` keeps its meaning (taken by the app).

Found by ticket 138's `inbox-full` lab run on Pixel 6 ↔ iPhone 12 mini (CoC, about 11 kB/s): a 256 KiB fill takes about 24 s, longer than the 20 s to the second retry. Reproduced in `FullInboxTest` with `VirtualAir` airtime at 11,000 B/s; captured on the local throwaway branch `prototype/inbox-full-airtime` (commit `c0916603`, `[DEBUG-138]` probes in `SecuredEnd`: `lapsed … retries=2`, then `first-blocked` for every later message).

## Acceptance criteria

- [ ] A `VirtualAir` test with airtime at 11,000 B/s fails before the fix: under `Classical` and `PostQuantum`, a held message ends no session and does not block later messages to the peer; a message sent after the hold reaches the recipient (or its `ML7003 InboxFull` refusal reaches the sender) without waiting for the drain.
- [ ] The spec (`end-to-end.md` Sessions and receipts, wire format and vectors) and ADR 0013 (amendment, version bump) define the held signal: its frame, when it is sent, how often, and what the sender does on it (retry timers, session).
- [ ] A recipient that really lost its session state still triggers **Failure** (existing tests stay green).
- [ ] `Unsecured` is unchanged or its behavior is stated.
- [ ] CHANGELOG, GLOSSARY (if a term is added) and the decision log are updated.

## Blocked by

None.
