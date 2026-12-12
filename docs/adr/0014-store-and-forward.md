# 0014: Store-and-forward

Status: accepted (2026-11-03; ticket "How does store-and-forward work?"). Version: 12 (amended 2026-11-03, ADR 0015; 2026-11-08, ADRs 0016 and 0018, and the stage F simulation; 2026-11-08, protocol spec; 2026-11-13, errata; 2026-11-24, store-and-forward built; 2026-11-25, tombstones built; 2026-11-25, static-key rotation built; 2026-12-03, bounded node state; 2026-12-11, forwarding admission).

## Context

- **ADR 0008:** a node with no route holds a message; it holds up to 100 messages and takes one only with at least 10 s of lifetime left. The minimum lifetime is 120 s with ±30 s clock skew. On every new link, catch-up exchanges the message IDs of the last 60 s. Routing tags rotate every 5 min (ADR 0008 and ADR 0010 amendments) and are accepted for ±1 epoch. The routing simulation held one copy per node with no route.
- **ADR 0013:** the delivery receipt is always sent and is end-to-end in the secured profiles; status lives in memory; `Expired` at expiry plus 30 s.
- **ADR 0001 and ADR 0002:** held and first messages are sealed to the recipient's static key (`IK` message 1, plus HPKE X-Wing in `post-quantum`) and have no forward secrecy. ADR 0003 leaves the static-key rotation period to this decision.
- **ADR 0011:** holding for others is a preset toggle that never affects relaying.
- **Prior art** ([routing research §3.4](../research/2026-10-31-routing-topology-strategies.md)): bitchat keeps a sender-only outbox (100 messages, 24 h). bitchat and cairn also use spray-and-wait copies at relays (cairn: 6 copies, 24 h, quotas, tombstones). BPv7 moved custody transfer out of its base protocol (RFC 9171 Appendix A).
- **User direction:** a BLE mesh is for short-term, near-instant messaging, not long-term mail.

## Decision

1. **Custody:** the origin keeps its own copy until `Delivered` or `Expired`. Relays with holding on keep extra best-effort copies. There is no custody transfer and no copy budget.
2. **Lifetime:** at most 1 h, enforced by config validation and by every relay; at least 120 s (ADR 0008). Preset defaults: `OfflineChat` 30 min; `FieldTeams` and `EmergencyBroadcast` 1 h; `ProximityDiscovery` and `LocalMultiplayer` 120 s.
3. **Memory only:** held messages live in memory in v1 and are lost on `stop()` or when the process dies.
4. **Quota:** holding for others is limited to 100 messages and a byte cap that the message-size decision sets. One incoming link may fill at most ¼ of it. The node's own outbox is separate and bounded by the send queue.
5. **Eviction:** expired messages go first. When full, evict from the link furthest over its share; otherwise a new message replaces the held message closest to expiry, but only if the new one has more lifetime left.
6. **Mesh broadcasts** are held too, under the same quota and toggle, until they expire. They get no receipts and no tombstones.
7. **Encounter hand-off:** on every new link, catch-up also lists:
   - held broadcasts by message ID;
   - held unicasts as {message ID, destination tag};
   - tombstones (decision 8).

   The peer claims destination tags that are its own from any epoch within the maximum lifetime (at most 4 epochs at 1 h) and pulls those messages. Held unicasts also keep the routing retries of ADR 0008. The origin re-tags its own copies each epoch; relays cannot, because they don't know the destination's key.
8. **Tombstones:** the origin draws a random 16 B secret k per unicast, puts k inside the end-to-end payload and a 16 B commitment H(k) in clear in the routing header.
   - The delivery receipt also carries the tombstone {message ID, k} in clear. Any node checks H(k) against the header it holds and drops its copy.
   - Tombstones follow the receipt's path and are offered on catch-up until the message expires.
   - The tombstone store holds at most 1,000 entries; the oldest drop first.
   - Only the destination learns k, so nobody else can delete a message. In `unsecured`, k is plaintext and tombstones are forgeable.
9. **Static-key rotation:** a certificate is valid for 24 h, and a new one is issued every 12 h. The static private keys of a certificate are deleted at its not-after plus the 1 h maximum lifetime plus 30 s of skew.
10. **Expired certificates:** a sender never seals to an expired certificate; `send` returns `Rejected(PeerKeyExpired)` until a fresh one arrives. A node attaches its current certificate to `IK` replies and receipts whenever the sender's copy is past half of its validity.
11. **Residual tracking risk (documented, accepted):** anyone who recorded a message addressed to a node can recognize that node when it claims or acknowledges the message, until the message expires (at most 1 h).

## Alternatives

- **Sender-only outbox (bitchat S0):** least exposure, but nothing moves while the origin is out of range.
- **Spray-and-wait copy budgets:** relays can lie about the counter, and flooding at low density already makes copies.
- **Custody transfer:** extra ack traffic; BPv7 dropped it from the base protocol.
- **24 h lifetime (bitchat, cairn):** longer tracking and key-exposure windows for a use case the user ruled out.
- **Persisting held messages:** needs encryption at rest, secure deletion and an iOS file-protection class.
- **A per-origin quota share:** relays see only rotating origin tags, and Sybils dodge it.
- **Unauthenticated purge frames:** any node could delete other people's messages.
- **Purge only after expiry:** wastes relay storage and airtime on messages already delivered, against the user's direction.
- **Certificate validity 1 h or 7 days:** 1 h makes certificates stale for most contacts; 7 days exposes a week of recorded first and held messages to a stolen phone.

## Risks

- **Catch-up cost:** offering held messages and tombstones on every new link changes ADR 0008. Simulated in stage F and within budget; see Amendments.
- **Key exposure:** a phone stolen with its keys exposes the first and held messages sealed to it that an attacker recorded during roughly the last 25 h.
- **Certificate acquisition:** how a sender gets the certificate of a node it has never linked with is still open; short validity makes the answer matter more.
- **Process death on iOS:** a backgrounded app that iOS terminates loses its held messages.

## Consequences

- The routing header of a unicast grows by the 16 B commitment (ADR 0012).
- The threat model and the guarantees table gain the residual tracking risk and the key-exposure bound.
- The protocol spec defines the catch-up summary, the tombstone layout and `PeerKeyExpired`.

## Amendments

2026-11-03, message size ([ADR 0015](0015-message-size-and-compression.md)):

- **Quota (decision 4):** the byte cap is 512 KiB. Only small messages (at most 4 KiB) are held for others; large messages are held only by their origin.

2026-11-08, routing metadata exposure ([ADR 0016](0016-routing-metadata-exposure.md)):

- **Claims (decision 7):** a node claims held messages addressed to its public tags (every static key with a valid certificate, plus an expired one for 1 h and 30 s) and to the conversation tags of its active sessions.

2026-11-08, certificate acquisition ([ADR 0018](0018-certificate-acquisition.md)):

- **Expired certificates (decision 10):** `send` no longer returns `Rejected(PeerKeyExpired)`. The message stays `Queued` while MeshLink looks up a fresh certificate (ADR 0018); piggybacked refresh is unchanged.
- **Certificate acquisition (open in Risks):** decided by ADR 0018. A node caching D's valid certificate answers lookups, so first messages can be sealed and held for an offline D.

2026-11-08, catch-up cost ([stage F evidence](../evidence/2026-11-routing-simulation/README.md#stage-f-store-and-forward-conversation-routes-lookups-and-power), simulated):

- **Catch-up cost (Risks):** confirmed within the ADR 0008 budgets. Catch-up summaries, claims and tombstones raise idle control traffic from at most 0.10% to at most 0.32% of link capacity in 30 min runs, and to at most 0.43% in 1 h runs. On the busiest phone, catch-up adds about 130–260 B/s.
  - Claims delivered held unicasts in every cell, and tombstones purged copies along the receipt's path and on catch-up.
  - Over 1 h, phones held 57–69 messages on average, against the cap of 100.
  - The model matched every public tag within the lifetime (about 7–8 epochs at 30 min), so its claim lists are larger than this ADR's 4-epoch rule.

2026-11-08, protocol spec ([ticket 29 decision log](../spec/decisions.md)):

- **Rotation period (decision 7, [C-04](../spec/decisions.md#c-04)):** tags rotate every 5 min (ADR 0008 and ADR 0010 amendments), not 15 min. A message with the maximum 1 h lifetime spans up to 13 epochs, so claims match destination tags from up to 13 epochs.
- **Tombstone storage (decision 8, [D-42](../spec/decisions.md#d-42-tombstone-storage)):** a node stores a tombstone only after verifying it against a held copy or a relayed delivery receipt, keeps it until that message expires, and stores at most 1,000.

2026-11-13, errata (0.1.0 backlog review):

- **Context:** the ADR 0008 summary gave the tag rotation period as 15 min. It is 5 min, as the 2026-11-08 protocol spec amendment above already states for decision 7.

2026-11-24, store-and-forward built (0.1.0 backlog ticket "Hold messages for absent recipients"):

- **Hand-over (decision 7; [D-52](../spec/decisions.md#d-52-holder-hand-over-triggers)):** held unicasts do not keep the routing retries of ADR 0008; the origin's retries cover a reachable destination. A holder forwards a held unicast only when a peer claims it with `GRAFT` after `CATCH_UP`, or on a new route to its destination tag. Each held frame goes at most once on each link and never back on the link it came from.
- **Route hand-over and epochs (decision 7):** a new route only hands a frame over within the epoch of the destination tag it carries, because relays cannot re-tag. After an epoch change, only a claim on `CATCH_UP` hands it over. The "at most 4 epochs" of decision 7 is superseded by the 13 epochs of the 2026-11-08 protocol spec amendment; MeshLink claims tags from the last `message-lifetime-max`.
- **Broadcasts on catch-up (decisions 6 and 7):** `CATCH_UP` offers held broadcasts together with the broadcasts received in the last 60 s, newest first, up to 128 entries. A `GRAFT` is answered from either.
- **Origin status (decision 1; [D-53](../spec/decisions.md#d-53-when-an-origins-message-is-held)):** while relays hold copies, the origin's message is `Held` if a send found no link or, in the medium and high classes, no route within 1.6 s of a flooded send.
- **Not built yet:** tombstones (decision 8) are not offered on catch-up yet; `CATCH_UP` sends an empty tombstone list.

2026-11-25, tombstones built (0.1.0 backlog ticket "Delete messages with tombstones"):

- **Tombstones (decision 8; [D-54](../spec/decisions.md#d-54-tombstones-that-fail-to-verify-and-held-copies-of-delivered-messages)):** relays verify and store the tombstones of the delivery receipts they relay, and `CATCH_UP` offers the stored ones. A tombstone that fails to open a held copy is not stored, and the store tells tombstones with the same message ID apart by `k`. A relay does not hold a message that a stored tombstone opens. The 2026-11-24 note that `CATCH_UP` sends an empty tombstone list no longer applies.

2026-11-25, static-key rotation built (0.1.0 backlog ticket "Rotate static keys and drop expired certificates"):

- **Refresh (decision 10; [D-60](../spec/decisions.md#d-60-certificate-refresh-in-sessions)):** a refresh is attached to every `IK` reply and delivery receipt while the peer's copy is past half its validity and a newer certificate exists, and to no read receipt. The receiver validates it for the session peer's NodeId without the static-key check that `IK` message 1 gets, since a rotated certificate binds new static keys.

2026-12-03, bounded node state (quality review, ticket 107):

- **Static keys held (decision 9; [D-71](../spec/decisions.md#d-71-a-node-holds-at-most-four-static-key-sets)):** a node holds at most 4 static-key sets. A restart past that deletes and wipes the oldest set before its grace ends.
- **Opened messages ([D-72](../spec/decisions.md#d-72-a-responder-remembers-at-most-1000-opened-messages)):** a secured responder remembers at most 1,000 opened messages to acknowledge their later copies, and forgets them on `stop()`.

2026-12-11, forwarding admission:

- **Context:** Refused hand-overs suppressed later attempts, while a peer ID could occupy hand-over history after its link was gone. A receipt that could not be forwarded could still add unmatched tombstones to catch-up.
- **Decision:** Count a hand-over or `GRAFT` request only after queue admission. Keep hand-over history only for live links, but never hand the held frame back to its original incoming peer. Separate verification against held copies from unmatched tombstone retention; only a receipt admitted to forward can contribute unmatched tombstones. See [Holding](../spec/routing.md#holding), [Catch-up](../spec/link.md#catch-up) and [Tombstones](../spec/end-to-end.md#tombstones).
- **Alternatives and risk:** Keeping history across disconnected peers saves repeat airtime after reconnects but prevents a new link from recovering an uncollected message. Waiting for write completion instead of admission would make both hand-over paths track in-flight writes and could admit duplicates while the first copy waits. A reconnect can repeat an admitted hand-over, but receiver deduplication and the original incoming-peer exclusion still apply.
- **Migration:** None; storage is in memory and neither the wire format nor the public API changes.
