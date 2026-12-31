# 0013: Message lifecycle and receipts

Status: accepted (2026-11-02; ticket "What are the message lifecycle and receipt semantics?"). Version: 11 (amended 2026-11-03, ADR 0014; 2026-11-08, ADRs 0016 and 0018; 2026-11-13, errata; 2026-11-23, delivery receipts built and read receipts built; 2026-11-24, store-and-forward built; 2026-12-12, read receipts again on later copies; 2026-12-13, unwritten read receipts kept; 2026-12-30, not-taken notices).

## Context

- **ADR 0007:** fixes the outgoing statuses `Queued`, `Sent`, `Held`, `Delivered`, `Read`, `Failed(reason)` and `Expired`. `Delivered` means the destination's app took the message from its bounded inbox; a full inbox stops acknowledging. `markRead()` is idempotent and does nothing unless a read receipt was requested and allowed.
- **ADR 0008:** the destination acknowledges every unicast. The ack stops the origin's retries and refreshes the route. Messages carry a 12 B message ID and an absolute expiry, at least 120 s ahead, with ±30 s clock skew tolerated. Relays may hold messages.
- **ADR 0001 and the guarantees table:** receipts are end-to-end authenticated and encrypted in the secured profiles and forgeable in `unsecured`.
- **ADR 0002:** a first end-to-end message rides in `IKhfs` message 1; the destination's reply completes the session.
- **ADR 0011:** receipts were a preset default, with their semantics left to this decision.
- **User requirement:** read receipts are optional.

## Decision

1. **The delivery receipt is the routing ack.** For every unicast, the destination returns one end-to-end delivery receipt once its app takes the message. `Delivered` is always reported and is not opt-in. Mesh broadcasts never get a receipt.
2. **Delivery receipt frame:** a routed frame carrying one or more 12 B message IDs (batched), sent back along the reverse path.
   - It is end-to-end authenticated and encrypted in the secured profiles, and rides in the `IK` reply when one is due. In `unsecured` it is plaintext and forgeable.
   - A duplicate of a message already taken by the app is acknowledged again but never delivered twice.
3. **Read receipts need both sides to agree.**
   - The sender requests one per message; the default comes from config, and per-send options override it.
   - The recipient sends it only if its own config allows, and only when the app calls `markRead()`.
   - The sender cannot tell a refusal from a message not yet read. `ReceivedMessage.readReceiptRequested` tells the receiving app what was asked.
4. **Read receipt frame:** a routed end-to-end frame carrying one or more message IDs (batched). Its lifetime is the configured default message lifetime; it carries no timestamp and has no artificial delay.
   - Delivery is best effort: holders may hold it, but nothing acknowledges it. If it is lost, the sender stays at `Delivered`.
   - `markRead()` still sends it after the original message's lifetime has passed.
5. **Unicast statuses:**
   - **`Queued`:** accepted, nothing on air yet.
   - **`Sent`:** the first frame went to a neighbor. It does not mean `Delivered`.
   - **`Held`:** this node has no route and is waiting for one. It may alternate with `Sent`.
   - **`Delivered`:** the delivery receipt arrived.
   - **`Read`:** the read receipt arrived. A read receipt without its delivery receipt implies delivery and goes straight to `Read`.
   - **`Expired`:** no delivery receipt by the expiry plus 30 s of clock skew.
   - **`Failed(reason)`:** only for local causes. This ADR defines the reasons; the only one is `Stopped` (decision 9).
6. **Ordering and terminal states:** status only moves forward, except that `Sent` and `Held` may alternate.
   - Terminal: `Read`, `Expired`, `Failed`, and `Delivered` when no read receipt was requested.
   - The origin's retries are bounded (ADR 0008), but running out of them is not a failure: a holder may still deliver, so a late receipt can still turn the message into `Delivered` until it expires.
   - Waiting for `Read` has no time limit, but at most 1,000 messages are tracked; the oldest drops out with a diagnostic.
7. **Mesh broadcasts:** `BroadcastOptions` has no receipt field. Status goes `Queued` → `Sent`, then `Expired` at its lifetime.
8. **Direct-only sends:** same statuses and receipts. If the peer isn't linked, the message waits as `Held` until a link to that peer forms or the message expires. No other node relays or holds it.
9. **Persistence:** outgoing status lives in memory only in v1. `stop()` turns every unfinished message into `Failed(Stopped)`; receipts that arrive after a restart are dropped. Persisting held messages belongs to the store-and-forward decision.
10. **Config:** two values replace the single receipts setting of ADR 0011: `readReceipts.requestByDefault` (sender side) and `readReceipts.send` (recipient allows).

    | Preset | `requestByDefault` | `send` |
    |---|---|---|
    | `OfflineChat` | on | on |
    | `FieldTeams` | on | on |
    | `EmergencyBroadcast` | off | off |
    | `ProximityDiscovery` | off | off |
    | `LocalMultiplayer` | off | off |

## Alternatives

- **A routing ack plus a separate, optional delivery receipt:** two frames per message for no protection, since the ack already proves receipt to the origin.
- **Read receipts controlled only by the sender:** takes the read-time privacy decision away from the reader.
- **A random delay or batching window for read receipts:** worse experience, and coarse timing still leaks.
- **Receipts for mesh broadcasts:** an ack storm that also reveals who heard the broadcast.
- **`Failed(RetriesExhausted)`:** wrong while holders may still deliver; it would also have to be reversible.
- **Acknowledged read receipts:** a receipt for a receipt doubles traffic for a best-effort signal.

## Risks

- **Read-time leak:** a read receipt's arrival reveals roughly when the message was read. The how-to and the guarantees table say so.
- **Late inbox collection:** an app that collects late delays the delivery receipt, and the origin keeps retrying. De-duplication keeps the inbox clean, but the retries cost airtime.
- **Lost read receipts:** best effort, so a chat may show `Delivered` for a message that was read.

## Consequences

- The protocol spec defines the delivery receipt and read receipt frames, their batching limits and the `Failed` reasons.
- `unsecured` receipts stay forgeable (guarantees table, unchanged).
- The store-and-forward ticket is unblocked; it decides whether held messages and their status survive a restart.

## Amendments

2026-11-03, store-and-forward ([ADR 0014](0014-store-and-forward.md)):

- **Delivery receipt (decision 2):** also carries, in clear, one tombstone per acknowledged message so holders can drop their copies.
- **Persistence (decision 9):** held messages also live in memory only in v1.

2026-11-08, routing metadata exposure ([ADR 0016](0016-routing-metadata-exposure.md)):

- **Receipt addressing:** delivery acks and receipts use the conversation tag toward the sender. A read receipt sent after the end-to-end session ended is addressed to the sender's public tag (it opens no session; see the 2026-11-23 amendment).

2026-11-08, certificate acquisition ([ADR 0018](0018-certificate-acquisition.md)):

- **`Queued` (decision 5):** also covers a unicast waiting for the destination's certificate. It moves to `Sent` once a certificate arrives and the message is sealed, or to `Expired` at its lifetime.

2026-11-13, errata (0.1.0 backlog review):

- **`Failed` reasons (decision 5):** the protocol spec has no list of `Failed` reasons, because they are local API results. This ADR defines them, and decision 9's `Stopped` is the only one.

2026-11-23, delivery receipts built (0.1.0 backlog ticket "Report delivery with delivery receipts"):

- **Batching (decisions 1 and 2; D-38):** a destination batches the messages it took from one sender and sends their receipt 500 ms after the first, or at once when the batch holds 32. The receipt's header has a fresh `message_id` and the latest expiry of the messages it acknowledges.
- **Duplicates (decision 2):** a later copy is acknowledged again only once the app took the first; a copy that arrives before then gets no receipt of its own, and the retry after it does.
- **Who may deliver (decisions 5 and 6):** the origin takes a receipt only if it decodes, carries the origin's tag, lists in `MESSAGE_IDS` the IDs of its tombstones in the same order, and expires within the maximum message lifetime of now, with 30 s of clock skew either way. It then delivers only its messages to the receipt's sender. A receipt that arrives after the retries ran out still delivers until the expiry plus 30 s (decision 6).
- **Direct-only (decision 8):** a direct-only message goes only to a linked destination, with `hop_limit` 1, and waits `Held` otherwise; ordinary retries resend it while it lives.
- **Profiles:** receipts run end to end in `unsecured` only. Secured receipts ride in `IK` message 2 and transport frames, which come with secured sessions (ticket 46); until then a secured relay forwards receipts by header and a secured origin ignores them.

2026-11-23, read receipts built (0.1.0 backlog ticket "Report reading with read receipts"):

- **Config (decision 10):** the builder values are `readReceiptsRequestByDefault` and `readReceiptsSend`, both off by default. `SendOptions.readReceipt` (`Default`, `Request`, `DoNotRequest`) overrides the sender's default per message.
- **Batching (decision 4; D-39):** a recipient lists the messages of one sender that its app marked read and sends their read receipt 2 s after the first, or at once when it lists 64. Batches not yet sent when the node stops are dropped.
- **Tracking:** a sender watches at most 1,000 delivered messages for their read receipts. Watching one more forgets the oldest, which stays `Delivered`, and emits the link diagnostic `ML7002`.
- **Secured addressing (amends "Receipt addressing" of 2026-11-08):** a read receipt travels in the current session only if the recipient initiated it or has opened one of the sender's frames with it. Otherwise the sender may never have received message 2, and a read receipt that is never retried would be lost; so it is a first message to the sender's public tag. Nothing answers that first message, so it opens no session.

2026-11-24, store-and-forward built (0.1.0 backlog ticket "Hold messages for absent recipients"):

- **Duplicates after a lapsed session (decision 2; [D-51](../spec/decisions.md#d-51-message-id-after-a-session-lapses)):** a message sealed again after its session lapsed keeps its `message_id`, tombstone secret and commitment. A destination that took an earlier frame of it, perhaps from a relay that held it, acknowledges the new frame instead of delivering the message twice.
- **`Held` (decision 5; [D-53](../spec/decisions.md#d-53-when-an-origins-message-is-held)):** a unicast is `Held` when a send finds no link, and in the medium and high classes when a flooded send finds no route within 1.6 s. The next send that goes out moves it back to `Sent`.

2026-12-12, read receipts again on later copies (0.1.0 ticket 62):

- **Read receipts (decision 4; [D-84](../spec/decisions.md#d-84-a-later-copy-of-a-read-message-is-listed-in-a-read-receipt-again)):** a recipient lists a message it marked read in a read receipt again whenever a later copy of it arrives while the message is remembered, as it acknowledges the copy again. Read receipts stay unacknowledged.

2026-12-13, unwritten read receipts kept (0.1.0 ticket 134):

- **Read receipts (decision 4; [D-88](../spec/decisions.md#d-88-a-read-receipt-no-link-wrote-goes-again-once-a-link-opens)):** a recipient keeps the messages of a read receipt that no link wrote, at most 4,096, and lists those it still remembers as read in its next read receipt again once a link opens. A read receipt lost after its first hop still relies on a later copy (D-84). Read receipts stay unacknowledged.

2026-12-30, not-taken notices (0.1.0 ticket 141):

- **Sessions and the inbox (decision 2; [D-91](../spec/decisions.md#d-91-a-not-taken-notice-keeps-the-session-of-a-message-the-app-hasnt-taken)):** a message the destination's inbox holds untaken or refuses as full gets no receipt, so its sender ended a working session at the second retry. The recipient now sends a not-taken notice, routed frame `NOT_TAKEN` `0x45` in the same session, listing such messages; a notice answers every send written before it. A send counts toward ending the session only once its copy was written before the message's previous send began, so a copy still queued behind a backlog counts for nothing, and a lost session ends at the third timed retry at the earliest. It acknowledges nothing: the message stays `Sent` and its retries go on. First messages get none.
