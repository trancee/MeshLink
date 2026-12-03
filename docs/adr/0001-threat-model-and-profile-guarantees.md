# 0001: Threat model and security-profile guarantees

Status: accepted (2026-10-31; ticket "What is the threat model, and what does each security profile guarantee?"). Version: 6 (amended 2026-11-02, ADRs 0010 and 0012; 2026-11-03, ADR 0014; 2026-11-08, ADR 0016; 2026-12-03, audit lessons).

Terminology note (2026-11-01, ADR 0007): the profile written `none` here is named `unsecured` everywhere else, because Swift's `.none` collides with `Optional.none`. Meaning unchanged.

## Context

MeshLink offers three security profiles (`none`, `classical`, `post-quantum`), one per mesh and never negotiated. Phone BLE meshes that shipped without an explicit model were broken through relay-readable content, forgeable broadcasts, cache poisoning and impersonation (Bridgefy, bitchat). The guarantees each profile makes must be fixed before suites, wire format, routing or discovery are designed. Rule O3 requires a versioned ADR for security and protocol decisions.

## Decision

- Adversaries A1–A7 (passive, active on-path, malicious member, resource exhaustion, tracker, harvest-now-decrypt-later, after-the-fact compromise) are in scope. Jamming (detect only), live OS/baseband compromise, hardware side channels, coercion, a malicious host app and global traffic analysis are out of scope. The host app is trusted.
- The secured profiles use two layers: authenticated, encrypted links, plus end-to-end encryption of unicast messages and receipts.
- Mesh admission is open or gated per mesh; a gated mesh requires a mesh key mixed into every link handshake.
- Mesh broadcasts carry an Ed25519 origin signature, verified before relay, in both secured profiles.
- Fragmentation is per hop: relays reassemble, verify and re-fragment; reassembly is bounded per neighbor.
- Relays see source and destination only as epoch-rotating tags derived from the identity key, subject to a routing-simulation cost check that, if failed, returns to the project owner.
- Every on-air identifier rotates in step with the BLE address where the platform allows it (amended 2026-11-02, see Amendments); node presence is not hidden.
- `post-quantum` means hybrid confidentiality with classical authentication.
- Store-and-forward and first messages to an offline recipient have no forward secrecy in v1.
- Replay is rejected within a bounded message lifetime under a stated clock-tolerance assumption.
- A key compromise is remedied by an identity-reset API; there is no revocation protocol. Keys at rest use the platform keystore.
- MeshLink never guarantees delivery but always guarantees bounded resources.
- `none` guarantees only bounded resources and corruption detection, and can never enter a secured mesh.

The full per-profile table is [Security profile guarantees](../reference/security-profile-guarantees.md); the reasoning is the [threat model](../explanation/threat-model.md).

## Alternatives

- Hop-by-hop only: rejected; relays read and forge content (Bridgefy).
- End-to-end only: rejected; routing headers exposed to passive listeners, and no authentication before relay.
- Open-only or gated-only admission: rejected; disaster broadcast needs open, field teams need gated.
- Post-quantum signatures now: rejected for v1. Harvest-now-decrypt-later does not threaten signatures; ML-DSA-44 adds 2,420 B per signature; SQIsign (200 B at level 1; verify 2.7–5.8 ms on lab phones per `../the-sqisign` benchmarks) is only a NIST round-3 candidate, and rule S6 requires an approved provider. SQIsign is the leading candidate for a later suite version.
- End-to-end fragmentation across relays: rejected; it prevents verify-before-relay and enables reassembly poisoning.
- Stable node IDs in routing headers: rejected as the target; relays would learn who talks to whom.
- Signed prekeys for store-and-forward forward secrecy: deferred; complex, and still falls back to static keys.

## Risks

- Epoch-rotating routing tags may cost too much route relearning at high density; mitigated by the routing-simulation gate and owner escalation.
- Classical authentication becomes forgeable once a cryptographically relevant quantum computer exists; mitigated by suite-bound, versioned signature algorithms.
- A leaked mesh key or installation key stays usable until the app re-keys or resets identity, with no revocation.
- The clock-tolerance assumption may fail offline; the bound must be chosen with lab evidence.
- Presence of MeshLink nodes, and the mesh of an open mesh, remain observable.

## Migration

None: greenfield, nothing released. Any change to a guarantee in the reference table needs a new version of this ADR.

## Amendments

2026-11-02, discovery measurements (ADR 0010; user decisions on ticket "How do nodes discover each other, and what goes in the advertisement?"):

- **Context:** on 0 of 93 restarts did iOS 15–18 change the address, and no API reports an iOS address change. Android changes the address with a new advertising set (264 of 264). After the app stops, iOS keeps its last scan response on air for at least 26 min.
- **Decision:** the A5 guarantee "every on-air identifier rotates in step with the BLE address" now reads:
  - **Android:** holds. MeshLink rotates every 5 min through a new advertising set, so address and identifier change in the same packet. Android 8 and 9 phones whose OS rotates faster than 5 min may change the address inside an epoch.
  - **iOS:** not guaranteed. A nearby observer who keeps watching can link each identifier change by the address and each address change by the identifier.
  - **Gated meshes:** peers you have linked with can recognize you across rotations until your resolving key rotates, at most a day after your last link with them. A leaked mesh key alone does not let anyone recognize individual members.
  - **New limitation:** a stopped iOS app stays visible as a MeshLink node, and linkable, for at least 26 min.
- **Status:** the threat model and the security-profile guarantees table are updated to match.

2026-11-02, wire format (ADR 0012):

- **Fragmentation:** fragments are link-local, with a 1 B stream ID and a 2 B index instead of the message ID, and carry no CRC; Noise AEAD (secured) or BLE's link-layer CRC24 (`unsecured`) covers them. Per-hop reassembly is unchanged.
- **Message sizes:** the secured profiles pad end-to-end plaintext to a multiple of 32 B, so relays see sizes only in 32 B steps.
- **Lifetime:** the expiry is absolute and set by the origin, so it can be authenticated end to end and relays cannot extend the replay window.
- **`unsecured` sender:** routed messages carry the sender's NodeId in clear.

2026-11-03, store-and-forward ([ADR 0014](0014-store-and-forward.md)):

- **Forward secrecy of held and first messages:** still none, but bounded. Static keys rotate daily and are deleted at most 1 h and 30 s after their certificate expires, so a stolen phone exposes the recorded first and held messages of about the last 25 h.
- **Tracking (A5):** anyone who recorded a message addressed to a node can recognize that node when it claims or acknowledges the message, until the message expires (at most 1 h).

2026-11-08, routing metadata exposure ([ADR 0016](0016-routing-metadata-exposure.md)):

- **Routing tags:** public tags derive from the certified static key, not the identity key, so a holder of a node's certificate recognizes its public tags for at most about 25 h. After the first message of a session, both directions use conversation tags only the two ends can compute; relays see only that the destination was contacted. `unsecured` keeps NodeId-based tags.
- **Neighbor lists** carry on-air advertisement identifiers and go only to direct neighbors.

2026-12-03, audit lessons (spec audit tickets 85 and 88, codebase audit ticket 98; Constitution 5.1.0 S10–S12):

- **Disclosure order (S10):** a node sends its certificate, and in a gated mesh its resolving key, only to a peer whose certificate and static key it has checked. In `XX` the initiator checks the responder after message 2 and before message 3 ([D-68](../spec/decisions.md#d-68-initiator-checks-the-responder-before-message-3)); a responder it would reject learns nothing about it (A2, A5).
- **Peer-chosen lifetimes (S11):** every lifetime, count or size a peer sends has a local upper bound before MeshLink stores or uses it. A received resolving key whose `not_after` lies beyond two `resolving-key-lifetime` plus 30 s is dropped ([D-70](../spec/decisions.md#d-70-a-resolving-key-expires-at-most-two-lifetimes-from-now)), so a peer can't make another node keep its key for good (A4, A5).
- **Secret lifetime (S12):** secrets are wiped when their owner ends, best effort on managed runtimes ([ADR 0023](0023-best-effort-key-wiping.md)). The A7 guarantees are unchanged: wiping narrows the window, it doesn't add forward secrecy.
