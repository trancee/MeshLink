# Decision log

Status: Draft. Part of [MeshLink protocol 1](README.md).

This log lists every protocol 1 choice that no ADR fixed when the specification was written, and every conflict or ambiguity found between ADRs. The owner accepted every entry on 2026-11-08 (ticket "Write the v1 protocol spec", round 2). The specification cites each decision as `[D-nn]` or in a data file's `decision` field.

Protocol 1 stays Draft until library 0.1.0. After that, Constitution rules C6 and C7 apply to every entry.

Each decision gives the question, the decision, the evidence or rationale, and the alternatives considered.

## Decisions

### D-01 Domain-string binding

- **Question:** how is a domain string bound into each derivation?
- **Decision:** `DS = u8(len) ‖ "MeshLink/1 <purpose>"`. Hashes: BLAKE2b with 32 B output over `DS ‖ inputs`, keyed when stated, then truncated. Keys: HKDF-SHA-256 with `info = DS ‖ context`; empty salt is 32 zero bytes. Signatures and prologues start with `DS`.
- **Evidence:** ADR 0012 decision 8 picks BLAKE2b for short identifiers; ADR 0002 picks HKDF-SHA-256 for keys; ADR 0018 decision 3 requires "a domain-separation string fixed in the spec". The length prefix makes every input unambiguous. A fixed 32 B output then truncation lets one libsodium call shape serve every tag.
- **Alternatives:** BLAKE2b `personal` parameter (16 B limit, not exposed by every binding); output length per use (changes the parameter block, so different values per length); NUL-terminated strings.

### D-02 Epoch number and acceptance

- **Question:** how are epochs numbered, and how do per-node phases fit a global number?
- **Decision:** epoch = `floor(unix / 300)`, `u32`. A node switches to the current global epoch number at its own random rotation instant. Receivers accept e − 1, e and e + 1.
- **Evidence:** ADR 0010 decision 3 and ADR 0008 amendment (5 min, own phase, ±1 epoch). A shared number lets receivers compute tags without knowing the sender's phase.
- **Alternatives:** per-node epoch offsets carried on air (linkable); aligned rotation (simulated "5 min aligned"; synchronized rotation is a tracking aid).

### D-03 Mesh identifier encoding and digest

- **Question:** how is the mesh identifier encoded and bound to the profile?
- **Decision:** UTF-8, 1 to 64 B, no normalization. `MeshIdDigest = H("mesh-id", u16(len) ‖ id ‖ u8(profile))`.
- **Evidence:** ADR 0010 decision 1 (the identifier names the mesh); ADR 0001 (one profile per mesh, never negotiated).
- **Alternatives:** Unicode NFC normalization (platform differences); longer identifiers.

### D-04 Profile codes

- **Question:** which byte values name the profiles?
- **Decision:** `0x00` unsecured, `0x01` classical, `0x02` post-quantum.
- **Evidence:** order of ADR 0001's profile list; 0 for "no security" is easy to spot in dumps.
- **Alternatives:** start at 1 and reserve 0.

### D-05 Mesh tag derivation

- **Question:** how is the 4 B mesh tag derived, and is it keyed?
- **Decision:** keyed BLAKE2b over `u32(epoch)`. Key: `MeshIdDigest` for open and unsecured meshes; `KDF(mesh_key, MeshIdDigest, "mesh-tag-key")` for gated meshes. Truncated to 4 B.
- **Evidence:** ADR 0010 decision 1 (tag rotates per epoch; gated meshes must not be recognizable without the key).
- **Alternatives:** unkeyed hash of identifier and epoch (gated mesh identifiers could be guessed offline).

### D-06 Mesh psk

- **Question:** how is the `XXpsk3` psk derived from the mesh key?
- **Decision:** `KDF(mesh_key, MeshIdDigest, "mesh-psk", "", 32)`.
- **Evidence:** ADR 0002 decision ("psk = HKDF-SHA-256 of the mesh key bound to the mesh identifier").
- **Alternatives:** mesh identifier as `info` context instead of salt.

### D-07 Resolvable tag input

- **Question:** what does the resolving key hash?
- **Decision:** `trunc_8(H("resolvable-tag", u32(epoch); key = resolving_key))`.
- **Evidence:** ADR 0010 decision 4 (precomputed per epoch).
- **Alternatives:** include the mesh tag (no gain: the key is already per node).

### D-08 Public and unsecured tags

- **Question:** what are the exact inputs of public and unsecured routing tags?
- **Decision:** public: `trunc_8(H("public-tag", x25519_key ‖ u32(epoch)))`. Unsecured: `trunc_8(H("unsecured-tag", NodeId ‖ u32(epoch)))`.
- **Evidence:** ADR 0016 decision 1 (public tags from the certified static key) and ADR 0018 decision 10 (unsecured tags from the NodeId).
- **Alternatives:** keyed BLAKE2b with the static key as key (equivalent; the unkeyed form is simpler to vector).

### D-09 Lookup tag input order

- **Question:** in what order are salt and NodeId hashed?
- **Decision:** `trunc_8(H("lookup-tag", salt ‖ NodeId))`.
- **Evidence:** ADR 0018 decision 3 ("over salt ‖ NodeId").
- **Alternatives:** none material.

### D-10 Tombstone commitment

- **Question:** how is `H(k)` computed and truncated?
- **Decision:** `trunc_16(H("tombstone", k))`.
- **Evidence:** ADR 0014 decision 8 (16 B commitment); 128-bit preimage resistance suffices for a 1 h lifetime.
- **Alternatives:** full 32 B (16 B more per message).

### D-11 Certificate version and signature input

- **Question:** what version byte does the certificate carry and what exactly is signed?
- **Decision:** version `0x01`. Ed25519 (pure) over `DS("certificate") ‖` every byte before the signature.
- **Evidence:** ADR 0012 decision 9 (fixed layout, 138 / 1,354 B including a version and profile byte).
- **Alternatives:** Ed25519ph; signing without a domain string (cross-protocol risk).

### D-12 Advertisement byte 0 and UUID byte order

- **Question:** how are layout version and flags packed, and how do payload bytes map to the UUID?
- **Decision:** bits 7–5 layout version `001`; bit 0 `COC_AVAILABLE`; bit 1 `PHY_2M`; bits 2–4 reserved. Payload byte 0 is the first byte of the UUID in canonical string order.
- **Evidence:** ADR 0012 decision 10 (16 B, only byte 0 bit-packed); ADR 0009 decisions 1 and 3 (CoC and 2M are peer-choice hints).
- **Alternatives:** little-endian Bluetooth byte order (platforms differ in what they expose; string order is what both platform APIs print).

### D-13 GATT service and characteristic UUIDs and properties

- **Question:** which UUIDs do the GATT service and its three characteristics use, and with which properties?
- **Decision:** service `4D455348-4D4C-4E4B-8000-000000000000`; characteristics `4D455348-4D4C-4E4B-8001-00000000000{1,2,3}`: capability (read), central to peripheral (write without response), peripheral to central (notify). None lies on the Bluetooth Base UUID, which only the advertised MESH UUID uses.
- **Evidence:** ADR 0009 decision 1 and ADR 0010 decision 5 (capability read before handshake). "MESH" "ML" "NK" in ASCII keeps them recognizable. The service moved off the Base UUID after the Xiaomi Mi Note 3 (Android 9) sent the Base-UUID service as a 32-bit UUID, which ATT forbids, so no central found it (ADR 0010 amendment 2026-11-15).
- **Alternatives:** one characteristic with write and notify (mixes directions); indications (slower, acknowledged at ATT); serving the advertised MESH UUID as the service (a vendor stack shortened it on the wire).

### D-14 Capability record

- **Question:** what is the capability record layout and its limits?
- **Decision:** `u8` count of 1 to 8 versions, strictly descending; then capability TLVs `L2CAP_PSM` (`0x01`, 2 B) and `ADVERTISEMENT` (`0x02`, 16 B). At most 512 B.
- **Evidence:** ADR 0012 decision 6 and ADR 0019 amendment (version list exchanged before the handshake), ADR 0009 decision 1 (PSM), ADR 0010 decision 5 (identifier of a backgrounded iPhone). 512 B is the ATT attribute maximum.
- **Alternatives:** a single version byte plus a bitmap; a separate characteristic for the PSM.

### D-15 Handshake roles, frame and prologue

- **Question:** who initiates, how do handshake messages travel, and what does the prologue bind?
- **Decision:** the GATT central initiates. `HANDSHAKE` frame = version, step 1–3, Noise message, in cleartext records, fragmented if needed. Link prologue = `DS ‖ u8(n) ‖ peripheral versions ‖ selected ‖ profile ‖ MeshIdDigest`. End-to-end prologue = `DS ‖ version ‖ profile`.
- **Evidence:** ADR 0012 decision 6 (prologue binds the version), ADR 0009 decision 1 (central reads capability first).
- **Alternatives:** the lower NodeId initiates (unknown before the handshake); binding both version lists (the central's list never goes on air).

### D-16 Link handshake payload

- **Question:** what do the `XX` payloads carry?
- **Decision:** message 1 empty. Messages 2 and 3: TLVs `RESOLVING_KEY` (`0x02`, 36 B, gated meshes only) and `CERTIFICATE` (`0x81`, critical).
- **Evidence:** ADR 0003 (certificate binds identity to static key); ADR 0010 decision 4 (resolving key inside the authenticated handshake).
- **Alternatives:** certificate in message 3 only from the initiator and message 2 from the responder (same thing in `XX`); send the NodeId and fetch the certificate later.

### D-17 Unsecured link hello

- **Question:** how do `unsecured` peers exchange identity and mesh?
- **Decision:** `PLAIN_HELLO` (`0x03`): version, profile `0x00`, `MeshIdDigest`, NodeId. 67 B, both directions.
- **Evidence:** ADR 0012 decision 12 (claimed NodeId); ADR 0002 "one framework" (same record layer).
- **Alternatives:** run `NN` Noise for framing only (adds code for no guarantee).

### D-18 Frame type codes

- **Question:** which codes do the frames get within the ranges?
- **Decision:** link-local `0x01`–`0x0F`, unicast `0x40`–`0x44`, flood `0x80`–`0x82`, as in [data/frame-types.json](data/frame-types.json).
- **Evidence:** owner-approved ranges; sequential assignment.
- **Alternatives:** grouping by subsystem with gaps.

### D-19 Record and frame size thresholds

- **Question:** what are the minimum record body, fragment data limits and frame-size class thresholds?
- **Decision:** record body 1 to 1,024 B; small frame ≤ 8,192 B; frame ≤ 139,264 B (128 KiB + 8 KiB).
- **Evidence:** ADR 0015 decisions 1, 3 and 5; see [C-05](#c-05). 8 KiB covers a 4 KiB payload plus the `post-quantum` first-message overhead (about 2.5 KB) and headers.
- **Alternatives:** carry a size-class bit in the header (one more field relays must trust).

### D-20 Handshake denial-of-service bounds

- **Question:** what numbers bound handshake cost?
- **Decision:** Noise message ≤ 4,096 B; one handshake per bearer; 8 at once; 10 s timeout; one new handshake per remote address per 2 s.
- **Evidence:** ADR 0002 decision "Handshake denial-of-service bounds" (numbers left to the spec); largest legal message about 2.6 KB; v1 parameters dial-to-usable p50 2.8–3.5 s.
- **Alternatives:** 5 s timeout (too close to measured p95 under churn); no per-address limit.

### D-21 Rekey schedule

- **Question:** how often do links rekey, and how?
- **Decision:** `REKEY` frame, then Noise `Rekey()` per direction, every 3,600 s or 65,536 records. Receivers close a direction exceeding 131,072 records.
- **Evidence:** ADR 0002 decision "Sessions" (time and count schedule, numbers left to the spec). 65,536 records is 64 MiB, far below ChaCha20-Poly1305 limits; hourly limits key lifetime on long links.
- **Alternatives:** implicit rekey at fixed counts without a frame (fragile if counts drift).

### D-22 Duplicate links and close reasons

- **Question:** which link survives when two exist, and what close reasons exist?
- **Decision:** keep the link whose central has the lower NodeId; the losing link stops writing after its `CLOSE` and keeps reading until the peer's `CLOSE` or `duplicate-drain-timeout` (10,000 ms), so frames the peer already wrote on it are delivered. Reasons `0x00`–`0x07` as in [data/codes.json](data/codes.json); unknown means `NORMAL`.
- **Evidence:** ADR 0009 decision 4 (one link per neighbor); ADR 0020 (typed diagnostics).
- **Amended by:** [D-90](#d-90-two-links-from-the-same-central-keep-the-newer-one): two links from the same central keep the newer one.
- **Alternatives:** keep the older link (both sides may disagree on "older"); disconnect the losing link at once (drops frames the peer wrote before it saw the duplicate, while its sender already reported them sent).

### D-23 Busy reply

- **Question:** how does a receiver refuse a stream?
- **Decision:** `BUSY` (`0x06`): stream ID and reason (`0x01` slots, `0x02` large budget). The sender treats the frame as not sent on that hop.
- **Evidence:** ADR 0015 decision 5 ("busy reply").
- **Alternatives:** silent drop (sender wastes airtime until timeout).

### D-24 Neighbor list

- **Question:** what does a neighbor list carry, how large can it be, and how do linked peers learn a rotated identifier?
- **Decision:** own current 8 B identifier, own next 8 B identifier, `u8` count up to 32, 8 B neighbor identifiers. A node sends a neighbor list before each rotation, so linked peers learn its next identifier in advance; only already-linked peers learn it (owner addition, resolving [C-10](#c-10)).
- **Evidence:** ADR 0016 decision 3 and ADR 0008 amendment (8 B advertisement identifiers, direct neighbors only); v1 parameters "Identifier rotation inflation" (linked peers announce their next identifier). 32 exceeds any realistic link count (3 radios × 20 links is a stress case).
- **Alternatives:** `u16` count (unneeded).

### D-25 Catch-up summary

- **Question:** what are the catch-up layout and caps?
- **Decision:** three `u16`-counted lists: offered IDs (≤ 128), held `{ID, destination tag}` (≤ 100, the hold quota), tombstones `{ID, k}` (≤ 128). Newest kept on overflow. At most 7,127 B.
- **Evidence:** ADR 0014 decision 7 and amendment; ADR 0008 amendment (catch-up); stage F within budget.
- **Alternatives:** separate frames per list; Bloom filter summaries (false positives lose messages).

### D-26 Plumtree frames

- **Question:** what do `IHAVE`, `GRAFT` and `PRUNE` carry?
- **Decision:** `IHAVE`: `u8` count 1 to 32 of message IDs. `GRAFT`: one message ID. `PRUNE`: empty.
- **Evidence:** ADR 0008 decision 3 (Plumtree, graft after 500 ms); v1 parameters (graft per announcer).
- **Alternatives:** `GRAFT` with a list (rare need).

### D-27 Routing header and hop limit

- **Question:** what order do header fields take, and how does the hop limit count?
- **Decision:** type, hop limit, message ID, expiry, destination tag, source tag. Relays decrement and forward only if the result is ≥ 1; 0 on receipt is malformed. Direct-only sends use hop limit 1.
- **Evidence:** ADR 0012 decision 5 (header contents); ADR 0008 decision 5 (1 B, default 255); ADR 0013 decision 8 (direct-only sends).
- **Alternatives:** TTL counted up (relays could not bound scope).

### D-28 Route request and reply

- **Question:** what fields do route discovery frames carry, and which nodes may reply?
- **Decision:** request: target tag, origin tag, origin sequence, target sequence (0 = unknown), hop count; reply: target tag, target sequence, hop count. One `u32` sequence per node, RFC 1982 comparison. Intermediate replies allowed for fresh routes. No route error ([D-66](#d-66-no-route-error-frame)). Request expiry is `message-lifetime-min` ahead.
- **Evidence:** ADR 0008 decision 4 (AODV-style hop count and sequence numbers); v1 parameters (route lifetimes, radius 64).
- **Alternatives:** RERR messages (more traffic; simulation used expiry); destination-only replies (slower).

### D-29 Duplicate suppression

- **Question:** how do relays suppress duplicates?
- **Decision:** floods by message ID until expiry. Unicast: drop a copy if the same `(message_id, attempt)` pair was forwarded within `unicast-seen-window`. Retries reuse the ID and carry the next `attempt`. Changed by D-61 on 2026-11-25: the window was 1,000 ms and keyed by ID alone.
- **Evidence:** routing simulation SeenCache (suppresses by ID until expiry for floods); ADR 0013 amendment (duplicates acknowledged again). A short unicast window let retries pass; D-61 found that it also let late echoes of one send flood again.
- **Alternatives:** suppress unicast by ID until expiry (blocks retries); include a retry counter in the header (adopted by D-61).

### D-30 Container kinds

- **Question:** how are end-to-end containers framed and which frames allow which kinds?
- **Decision:** kinds `0x01` IK initiator, `0x02` IK responder, `0x03` transport (explicit `u64` nonce), `0x04` unsecured. `MESSAGE` and `READ_RECEIPT` allow 1, 3, 4; `DELIVERY_RECEIPT` allows 2, 3, 4.
- **Evidence:** ADR 0002 (IK message 1 carries the first message; replies complete the session); ADR 0013 (receipt always sent, so message 2 rides in it); ADR 0016 amendment to ADR 0013 (a late read receipt starts a session).
- **Alternatives:** message 2 in any frame (the initiator could not match it to its message 1).

### D-31 Plaintext and end-to-end extensions

- **Question:** what does the encrypted plaintext contain?
- **Decision:** `u32` length, content, zero padding to 32 B. Message content: ID, expiry, `k`, TLVs, payload. Receipt content: ID, expiry, TLVs. TLVs: `SENDER_CERTIFICATE` `0x01` (required in IK initiator), `READ_RECEIPT_REQUESTED` `0x04`, `CONVERSATION_SEED` `0x82`, `MESSAGE_IDS` `0x83`.
- **Evidence:** ADR 0012 decisions 7 and 11; ADR 0014 decisions 8 and 10; ADR 0018 decision 7 (cache filled from `IK` senders).
- **Alternatives:** padding length byte instead of content length; no ID and expiry binding (relays could alter them).

### D-32 Conversation seed and tags

- **Question:** how are conversation tags derived and assigned to directions?
- **Decision:** 32 B seed in the first message; `secret = KDF(seed, "", "conversation", NodeId_i ‖ NodeId_r)`; `tag(d) = trunc_8(H("conversation-tag", u8(d) ‖ u32(epoch); key = secret))`; `tag(d)` is the destination of frames in direction `d`. First message source tag is `tag(0x02)`.
- **Evidence:** ADR 0016 decision 2 ("derived from the end-to-end session, one tag per direction").
- **Alternatives:** derive from the Noise handshake hash (not available to the initiator for the first message's source tag).

### D-33 End-to-end session limits

- **Question:** how long do end-to-end sessions live and how are replays rejected?
- **Decision:** 6 h or 4,096 frames per direction; explicit `u64` nonce; 1,024-nonce replay window.
- **Evidence:** ADR 0002 decision "Sessions" (numbers left to the spec); 6 h is half the certificate renewal interval; flooding can reorder frames, so implicit nonces fail.
- **Alternatives:** 1 h (more first-message overhead, 1.1–2.4 KB each); 24 h (longer exposure).

### D-34 Session opening and failure

- **Question:** how are first messages, message 2 and lost session state handled?
- **Decision:** one outstanding first message per peer; responder answers each message 1 once, caches the message 2 container and resends it for duplicates; initiator matches by receipt message ID. Crossed sessions: keep the one whose initiator has the lower NodeId. No receipt by the second retry of a session frame: end the session and resend as a first message, with the same `message_id` (D-51).
- **Evidence:** ADR 0002 (IK, LRU cache may evict sessions); ADR 0013 (delivery receipt is always sent).
- **Alternatives:** every queued message as its own first message (several sessions, more airtime); explicit session-reset frame (unauthenticated or needs keys the peer lost).
- **Amendment:** [Sessions](end-to-end.md#sessions) defines first timed retry resealing for transport messages; see ADR 0002 amendment 2026-12-11. The second-retry lapse and first-message behavior stay unchanged.

### D-35 HPKE parameters

- **Question:** which HPKE mode, KDF, AEAD and info are used for the nested seal?
- **Decision:** base mode `0x00`, KEM `0x647A`, KDF `0x0001` HKDF-SHA256, AEAD `0x0003` ChaCha20Poly1305, empty AAD, `info = DS ‖ initiator x25519 static key ‖ responder NodeId`.
- **Evidence:** ADR 0002 and ADR 0004 (X-Wing codepoint); same AEAD family as Noise. The initiator's NodeId is not yet known when the responder opens the seal, so its Noise static key stands in.
- **Alternatives:** auth mode (X-Wing has no auth mode); SHA-512 KDF.

### D-36 Lookup reply

- **Question:** how is the lookup reply addressed, keyed and laid out?
- **Decision:** destination tag = request salt; source tag random; responder ephemeral key 32 B; `u16` sealed length; key `KDF(X25519, salt ‖ lookup tag, "lookup-reply", eph_req ‖ eph_resp)`; ChaCha20-Poly1305 with zero nonce and empty AAD.
- **Evidence:** ADR 0018 decisions 4 and 5. See [C-02](#c-02).
- **Alternatives:** HPKE base mode with DHKEM(X25519) (same security, more framing); sealing from the responder's static key (identifies the responder to the requester).

### D-37 Lookup retry and first reply

- **Question:** how do lookups retry and how do relays limit replies?
- **Decision:** each retry uses a new salt, ephemeral key and message ID on the unicast retry schedule; request expiry `message-lifetime-min` ahead; relays pass only the first reply per salt.
- **Evidence:** ADR 0018 decision 8 and amendment.
- **Alternatives:** reuse the salt (links retries).

### D-38 Delivery receipt batching

- **Question:** how many IDs and how much delay per delivery receipt?
- **Decision:** up to 32 IDs, at most 500 ms delay. Receipt expiry is the latest expiry acknowledged.
- **Evidence:** ADR 0013 decision 2 (batched); resend timer is 1 s + 200 ms per hop, so 500 ms keeps receipts in time.
- **Alternatives:** no delay (more frames under bursts).

### D-39 Read receipt batching

- **Question:** how many IDs and how much delay per read receipt?
- **Decision:** up to 64 IDs, at most 2,000 ms delay.
- **Evidence:** ADR 0013 decision 4 (batched, no artificial delay beyond batching); best effort.
- **Alternatives:** same as delivery receipts.

### D-40 Broadcast containers and signing

- **Question:** how are mesh broadcasts carried and authenticated?
- **Decision:** secured profiles: kind `0x05` with the origin's Ed25519 key, `u16` payload length, payload and signature over `DS("broadcast") ‖` the frame without hop limit and signature. `unsecured`: kind `0x04`.
- **Evidence:** ADR 0016 decision 1 ("which identity signed a mesh broadcast"); ADR 0015 decision 2 (1 KiB).
- **Alternatives:** carry the certificate (138 to 1,354 B per broadcast).

### D-41 Resolving key update

- **Question:** how and when is the next resolving key sent?
- **Decision:** `RESOLVING_KEY_UPDATE` (`0x0E`): key and `not_after`, sent at least 1 h before use.
- **Evidence:** ADR 0010 decision 4 and amendment (daily key, delivered over links).
- **Alternatives:** send only in handshakes (long links would miss the rotation).

### D-42 Tombstone storage

- **Question:** which tombstones does a node store and for how long?
- **Decision:** store tombstones that verified a held copy or came in a relayed delivery receipt; keep until that receipt's or copy's expiry; at most 1,000.
- **Evidence:** ADR 0014 decision 8 ("follow the receipt's path and are offered on catch-up until the message expires"). Tombstones carry no expiry themselves.
- **Alternatives:** store every tombstone heard (storage abuse); add an expiry to each tombstone (4 B each).

### D-43 Bearer switch

- **Question:** how does a link move from GATT to L2CAP CoC, and what happens if CoC fails?
- **Decision:** `BEARER_SWITCH` (`0x0F`) as the last record on GATT in each direction; cipher states carry over. CoC loss ends the link; a GATT reconnect runs a fresh handshake. See [C-07](#c-07).
- **Evidence:** ADR 0009 decisions 1 and 6.
- **Alternatives:** keep both bearers open and duplicate traffic (airtime); resume the session on GATT (needs resumption, rejected by ADR 0002).

### D-44 Unsecured hello rules

- **Question:** which `PLAIN_HELLO` answers end an `unsecured` link, and what bounds the exchange?
- **Decision:** the peripheral echoes the selected version; a mismatch, the receiver's own NodeId or a second hello closes with `PROTOCOL_ERROR`. `handshake-timeout` (10 s, [D-20](#d-20-handshake-denial-of-service-bounds)) also bounds the hello exchange.
- **Evidence:** ADR 0012 decisions 6 and 12; the secured handshake already fixes `version` across its messages and closes on a step out of order. Found while implementing 0.1.0 ticket 11.
- **Alternatives:** let the peripheral answer with its own highest version (the central's choice would no longer bind both sides); no timeout for `unsecured` (a silent peer would hold a link slot forever).

### D-45 Noise `hfs` protocol names

- **Question:** how do the `hfs` protocol names spell ML-KEM-768 and the gated pattern?
- **Decision:** `MLKEM768`, and `XXhfs+psk3` for the gated pattern: `Noise_XXhfs_25519+MLKEM768_ChaChaPoly_SHA256`, `Noise_XXhfs+psk3_25519+MLKEM768_ChaChaPoly_SHA256` and `Noise_IKhfs_25519+MLKEM768_ChaChaPoly_SHA256`. ADR prose keeps the shorthand `XXhfspsk3` for the pattern. The owner accepted `MLKEM768` on 2026-11-16; the `+` follows from the same rule of following the Noise naming.
- **Evidence:** Noise revision 34 §8.2: "Each algorithm name must consist solely of alphanumeric characters and the forward-slash character". The pinned snow commit `dc18c06` parses `MLKEM768` and rejects `ML-KEM-768` (snow commit `858dc27`, "Rename the KEM name to MLKEM768 for Noise 8.2"). libp2p [specs#727](https://github.com/libp2p/specs/pull/727) uses `Noise_XXhfs_25519+MLKEM768_ChaChaPoly_SHA256`. Noise revision 34 §8.1: "The first modifier added onto a base pattern is simply appended. [...] Additional modifiers are separated with a plus sign", as in `XXfallback+psk0`; modifiers whose order doesn't matter are sorted alphabetically. snow `dc18c06` splits modifiers on `+` and rejects `XXhfspsk3` (`UnsupportedModifier`). The protocol name is hashed into `h`, so the spelling changes every transcript byte. Found while implementing 0.1.0 ticket 20.
- **Alternatives:** keep `ML-KEM-768` or `XXhfspsk3` (each violates the Noise naming rules and needs a patched snow to generate reference vectors; `ML-KEM-768` also diverges from libp2p).

### D-46 Certificate validity edges

- **Question:** does the 30 s clock skew apply to both certificate edges, to every use or only to sealing, and is `not_after + 30 s` itself accepted?
- **Decision:** both edges and every use. A certificate is usable while `not_before − 30 s ≤ now < not_after + 30 s`. The owner decided the skew on both edges on 2026-11-13 and the half-open end on 2026-11-16.
- **Evidence:** `not_after` is an exclusive bound (rule 5 was `now < not_after`), and ADR 0008 tolerates ±30 s of skew. The static private keys are deleted at `not_after + 3,630 s` (ADR 0014 decision 9); a message sealed at the last accepted second, `not_after + 29 s`, expires at most 1 h later, before deletion. The [threat model](../explanation/threat-model.md#certificate-validity-edges) finds no profile guarantee changed. The tier 2 vectors in `certificate-signatures.json` test `not_before − 30`, `− 31`, `not_after + 29` and `+ 30`. Found while implementing 0.1.0 ticket 21.
- **Alternatives:** skew only for sealing (a peer with a slightly fast clock would drop a link to a certificate it may still seal to); an inclusive end at `not_after + 30 s` (a message sealed then expires at the instant its key is deleted, and the bound would no longer read as one half-open interval).

### D-47 GATT credit frame

- **Question:** how does a GATT peripheral pace its notifications so the platform's own requests still get through (ADR 0009 decision 7)?
- **Decision:** a link-local `CREDIT` frame (`0x10`, `u16` count). The central grants `gatt-credit-window` = 8 notifications when the link opens and tops up after receiving 4; one credit is one notification. `CLOSE` is exempt. A grant above the window or a `CREDIT` from the peripheral is `PROTOCOL_ERROR`. CoC is not credited. Owner decision 2026-11-16 (ticket 29); reverses [C-09](#c-09). Amended by [D-75](#d-75-record-credits-in-both-directions): a credit is one record, in both directions.
- **Evidence:** library rule R14: an Android peripheral's notify burst made it drop an iOS central's GAP name read response, and iOS closed the link 30 s later; `onNotificationSent` means queued, not sent, so the only working signal was an application-level credit from the central. A credit per record would not bound the queue: a 1,024 B record is 52 notifications at ATT MTU 23.
- **Alternatives:** local pacing only (C-09; failed on R14's evidence); a credit per record (unbounded notifications per credit); per-message acknowledgments (more airtime, and they pace messages, not notifications).

### D-48 `REKEY` on an `unsecured` link

- **Question:** what does an `unsecured` receiver do with a `REKEY` frame, which is defined only for encrypted links?
- **Decision:** it drops the frame as a link-local frame of unknown type: it records diagnostic ML3007 `UnknownLinkFrameDropped` and keeps the link open, still delivering later frames. Owner decision 2026-11-13; recorded while implementing 0.1.0 ticket 30.
- **Evidence:** the [Link-local frame summary](link.md#link-local-frame-summary) already requires a receiver to drop an unknown link-local frame without closing the link, and ADR 0020 lists ML3007 for it. An `unsecured` link has no cipher state to rekey, so the frame carries nothing the receiver can act on; closing would let one malformed or future peer frame tear down links that the unknown-type rule keeps open.
- **Alternatives:** close with `PROTOCOL_ERROR` (stricter, but treats a harmless frame more harshly than an unknown one); ignore it without a diagnostic (hides a misbehaving peer from troubleshooting).

### D-49 Bearer switch timing and credits

- **Question:** how do `BEARER_SWITCH` and `CREDIT` interact, how long does a peripheral wait for the central's channel, and what happens when the channel can't open or is lost?
- **Decision:** `BEARER_SWITCH` needs no credit. Once the central has written its `BEARER_SWITCH` it grants no more credits; the peripheral, from receiving it until its own `BEARER_SWITCH`, sends its GATT notifications uncredited, finishing any record in progress first. The peripheral waits `coc-accept-timeout` (5 s) for the central's channel, then closes with `PROTOCOL_ERROR`. `unsecured` links switch too. A channel that fails to open leaves the link on credited GATT and records ML3005 `BearerFallback`, except when the platform has no CoC. A lost channel ends the link; the central links again once, as after a transient loss. Owner decisions 2026-11-18 (ticket 31, grilling Q2, Q3, Q5, Q6, Q9 and Q10).
- **Evidence:** after its `BEARER_SWITCH` the central writes nothing more on GATT, so it can't send the grant a credited peripheral would wait for: crediting the peripheral's last GATT records, or its `BEARER_SWITCH`, could stall the switch forever. CoC setup took about 160–380 ms on top of GATT in the lab ([ADR 0009](../adr/0009-ble-bearers-and-phy-policy.md)); 5 s bounds a central that sent `BEARER_SWITCH` without a channel.
- **Alternatives:** credit `BEARER_SWITCH` (can deadlock with no credits left); keep granting on GATT after the switch (the central no longer writes on GATT); fall back to GATT after a lost channel with the old cipher state (ADR 0009 forbids moving cipher state after a failure, C-07).
- **Amended by [D-85](#d-85-an-l2cap-coc-link-keeps-record-credits):** the channel is credited again with a fresh account started at each end's own `BEARER_SWITCH`; the peripheral's GATT records between the two `BEARER_SWITCH` frames stay uncredited.

### D-50 Reverse routes from duplicate copies

- **Question:** may a relay learn a reverse route from a unicast copy it drops as a duplicate?
- **Decision:** no. A relay drops a copy whose `message_id` (since D-61, whose `(message_id, attempt)` pair) it forwarded within `unicast-seen-window` before it records a reverse route, so only the first copy, normally over the shortest path, teaches the route to `source_tag`. A copy that passes the window still teaches its route even if its hop limit stops it there. Owner decision 2026-11-20 (ticket 42a).
- **Evidence:** in seeded `VirtualAir` meshes of 50 static nodes at low density (mean 6 peers in range), learning from every copy let later, longer flood copies overwrite the first copy's reverse route. Two relays then pointed at each other for the destination, and the seen window dropped the frame between them on every retry: 115 of 123 messages arrived within their 30 min lifetime although sender and destination stayed linked over 6–12 hops. With this rule, 123 of 123 arrived, and every 100- and 200-node cell at low, medium and high density delivered every message. Never using routes at relays also delivered every message, but took 5× the wall time because every frame flooded.
- **Alternatives:** relays never use routes for unicast (floods every frame; loses the point of routes in the medium and high classes); keep the latest copy's route but compare hop counts (the unicast header carries no hop count); a longer seen window (blocks the origin's retries, as D-29 notes).

### D-51 Message ID after a session lapses

- **Question:** when a session frame gets no receipt by its second retry and the sender seals the message again (D-34), does the new frame get a new `message_id`?
- **Decision:** no. The new frame, in another session or as a first message, keeps the message's `message_id`, tombstone secret `k` and commitment. The destination takes the message once; a later frame with the same `message_id` is acknowledged again through the session that carries it. Owner decision 2026-11-24 (ticket 49).
- **Evidence:** in a seeded `VirtualAir` test, a relay held both a Classical first message and a later session frame for a destination that was away over an epoch change. The session frame lapsed, so the sender sealed it again as a first message with a new `message_id`; the relay held both copies, and the returning destination delivered the message twice, against ADR 0013 decision 2. With the same `message_id` it delivers the message once. A relay forwards only the first copy of a `message_id` within `unicast-seen-window` (1 s) and holds only one copy, so the cost is one dropped copy on a relay that sees both within that second. Since D-61 each send carries its own `attempt` and the window is 30 s per `(message_id, attempt)` pair, so the new frame, a later send, passes relays that forwarded the earlier one.
- **Alternatives:** keep a new `message_id` and accept rare duplicates (breaks ADR 0013 decision 2); deduplicate by payload at the destination (equal payloads may be different messages); purge the lapsed copy with a tombstone (only the destination knows `k`, and it never acknowledged that copy).

### D-52 Holder hand-over triggers

- **Question:** when does a relay forward a frame it holds, and what does `CATCH_UP` offer?
- **Decision:** a holder runs no timed retries. It forwards a held unicast on a `GRAFT` claim after `CATCH_UP`, or on a new route to its destination tag (from a `ROUTE_REPLY`, the destination's passing `ROUTE_REQUEST`, or a relayed frame whose `source_tag` is that tag); each held frame goes at most once per link and never back where it came from. `CATCH_UP` offers held broadcasts together with those received in the last `catch-up-window`, newest first up to `catch-up-offered-max`, and a `GRAFT` is answered from either. A receiver claims a held unicast at most once per `catch-up-window` and never one it already took. Owner decisions 2026-11-24 (ticket 49).
- **Evidence:** the origin keeps retrying until expiry (ADR 0014 decision 1), so holder retries would only repeat its airtime while the destination is reachable; a holder matters when the destination comes back and the origin is gone, which a new link or route signals. Seeded `VirtualAir` tests hand held unicasts over in `unsecured` and `classical` through a claim, with the sender gone, and through a passing route request; held broadcasts reach a node that returns after a minute.
- **Alternatives:** holders keep the origin's retry schedule (ADR 0014 decision 7 as first written: airtime from every holder for no gain while a route exists); offer only the last `catch-up-window` of broadcasts (a returning node misses older held broadcasts).

### D-53 When an origin's message is `Held`

- **Question:** when does an origin report `Held` (ADR 0013 decision 5)?
- **Decision:** when a send finds no link, and in the medium and high classes when a flooded send finds no route within `resend-base` + `resend-per-hop` × `u6-flood-radius` (1.6 s). The next send that goes out moves it back to `Sent`. In the low class a flood is the route, so a send that went out stays `Sent`. Owner decision 2026-11-24 (ticket 49).
- **Evidence:** a medium or high class origin waits that long after a flooded send before searching again (Origin behavior), so no route by then means the destination is out of reach for now; a low class origin never searches.
- **Alternatives:** `Held` only with no link (a medium or high class app never learns its message waits); `Held` after the first retry with no receipt (the retry interval reaches 60 s).

### D-54 Tombstones that fail to verify, and held copies of delivered messages

- **Question:** what does a node do with a tombstone whose `k` does not open its held copy's commitment, how does it tell tombstones with the same `message_id` apart, and may a relay hold a message whose tombstone it already stores?
- **Decision:** a tombstone that fails against a held copy deletes nothing and is not stored, even from a relayed `DELIVERY_RECEIPT`; with no held copy, a relayed receipt's tombstone is stored until the receipt's `expiry` (D-42). Stored tombstones are keyed by `{message_id, k}`, so a forged one with the genuine `message_id` cannot displace the genuine one. A relay does not hold a relayed `MESSAGE` that a stored tombstone verifies, but still forwards it. A tombstone does not stop a node claiming a held entry with `GRAFT`. Owner-delegated decisions 2026-11-25 (ticket 51).
- **Evidence:** only the destination learns `k` in the secured profiles, so a failing `k` is a forgery or a different message; storing it would spend `tombstone-store` and be offered on every `CATCH_UP`. Keying by `message_id` alone would let a forged tombstone shadow the genuine one. A claim check against unverified tombstones would let a forger suppress delivery. Seeded `VirtualAir` tests in `unsecured`, `classical` and `post-quantum`: a receipt through one relay deletes its copy, and its `CATCH_UP` deletes another relay's copy, which then offers the tombstone.
- **Alternatives:** store every tombstone from a relayed receipt (forged receipts fill the store); key by `message_id` (a forged tombstone shadows the genuine one); skip claims for tombstoned IDs (unverified tombstones suppress delivery).

### D-55 When a large message waiting for a route is `Held`

- **Question:** a large message is never flooded, so a send without a route sends only a `ROUTE_REQUEST`. When does it stop being `Queued`?
- **Decision:** in every density class, a large message stays `Queued` while its route request searches, and turns `Held` if no route found by route request is active `resend-base` + `resend-per-hop` × `u6-flood-radius` (1.6 s) after the send. A later send that goes out moves it to `Sent`, as in D-53. Owner decision 2026-11-25 (ticket 50).
- **Evidence:** the wait mirrors D-53's flooded send, so both classes of message report "no path now" after the same time. `Sent` would claim a frame left the node when none did.
- **Alternatives:** `Held` at once (most route requests answer within the wait); `Sent` on the route request (no frame of the message was sent).

### D-56 End-to-end Noise messages above 65,535 B

- **Question:** Noise revision 34 §3 limits every Noise message to 65,535 B. A large message carries up to 131,072 B of payload in one `IK` or `IKhfs` message 1 or one transport message. Is that allowed?
- **Decision:** yes, as a documented deviation, end to end only. An end-to-end Noise message is bounded by `frame-max` (139,264 B), not 65,535 B; the containers already carry `u32` lengths (D-30). Link handshake messages keep their 4,096 B bound. ADR 0002 amendment 2026-11-25. Owner decision 2026-11-25 (ticket 50).
- **Evidence:** the limit exists for transports with 16-bit length prefixes; MeshLink frames its own lengths. ChaCha20-Poly1305 (RFC 8439) is safe for messages up to about 256 GiB. MeshLink has no third-party Noise peers whose buffers assume the limit. The largest `post-quantum` first message with a 131,072 B payload is 135,000 B with the D-61 attempt byte (pinned by a test).
- **Alternatives:** split a large message into several Noise messages (a new chunked container with its own ordering and replay rules); cap the unicast payload below 64 KiB (fails ADR 0015's profile-picture requirement).

### D-57 One copy of a large message at a time

- **Question:** a large frame takes seconds per hop. Retries and found routes queue new copies while one is still being written, and every copy costs full airtime on every hop. How are copies limited?
- **Decision:** a link skips a frame of the node's own message that has finished or passed its `expiry` when the frame reaches the head of its queue. An origin makes no new copy of a message while one of its copies is being written; a copy still waiting in a link's queue is replaced in place. Relays still forward a retry's copy. Owner decision 2026-11-25 (ticket 50).
- **Evidence:** seeded `VirtualAir` 5-node line, 131,072 B: before the change each link carried several copies of the message; after, two (the delivered copy and one retry sent while relays still carried the first).
- **Alternatives:** scale the retry and resend timers by measured airtime (D-65 scales them by an assumed rate instead); cancel a copy mid-write (the receiver discards the partial frame anyway, but needs a new frame type to stop early).

### D-58 Fresh routes for large messages

- **Question:** relays forget a found route after `forward-route-timeout`, but the origin's copy stays active while used. A large frame on such a route is dropped at the first relay that lost it, and no frame reports that. Which routes may a large message use?
- **Decision:** a large message uses a route found by route request only if the route was found within the last `route-active-timeout`, however long use has kept it active since. Every timed retry of a large message searches anew: it sends a `ROUTE_REQUEST` and goes on the route that answers. Owner decision 2026-11-25 (ticket 50).
- **Evidence:** seeded `VirtualAir` diamond: after a 4,097 B message finds a route, the destination moves so that route breaks one hop ahead of the origin; a 131,072 B message sent on the old route is dropped by the relay, which neither forwards nor holds it, and the origin's next retry delivers it on the other path. With the retry search disabled, the test fails. The 5-node line delivers in all three profiles in the low and medium classes.
- **Alternatives:** a route-error frame telling the origin which route broke (a new frame type; left for a follow-up); refresh relays' routes on every use (the route-reply sequence would have to travel with every frame).

### D-59 Large-frame reassembly budget

- **Question:** ADR 0015 set 1 MiB of large-frame reassembly per node. Can that budget ever be reached?
- **Decision:** no; it is lowered to `large-reassembly-budget` 524,288 B (512 KiB). A node keeps at most 6 links (link budget d, ADR 0008 decision 1), each reassembles at most one large frame, and a link writes one frame at a time, so at most 6 × `frame-max` = 835,584 B can be reassembling. At 512 KiB the fourth concurrent large frame near `frame-max` gets `BUSY` with `LARGE_BUDGET`. ADR 0015 amendment 2026-11-25. Owner decision 2026-11-25 (ticket 50).
- **Evidence:** seeded `VirtualAir` hub with airtime limited to 50,000 B/s: 5 senders each send a 131,072 B message to the hub at once; it answers `BUSY` with `LARGE_BUDGET` only, and all 5 messages arrive and are delivered. At 1 MiB the hub never answers `BUSY`.
- **Alternatives:** keep 1 MiB (the busy reply for the budget could never be sent, so the rule would be untested); lower to 256 KiB (only one near-full large frame at a time, which serializes a hub).

### D-60 Certificate refresh in sessions

- **Question:** ADR 0014 decision 10 has a node attach its current certificate to `IK` replies and receipts when the peer's copy is past half its validity. The receiver checks that a `SENDER_CERTIFICATE`'s `x25519_key` equals the Noise remote static key, but a rotated certificate carries new static keys, so a refresh would never pass that check. Which check applies to a refresh, and when is it attached?
- **Decision:** the key check applies only to `IK_INITIATOR` plaintexts. A refresh, in an `IK` reply or a session's delivery receipt, is taken if it validates (identity.md "Validation") for the NodeId of the session's authenticated peer; the cache keeps it if its `not_after` is later than the one held. A node attaches its current certificate to every `IK` reply and delivery receipt it seals while the peer's copy (the certificate the peer sealed the first message to, or the one this node sent in it) is past half its validity and the current one is newer. Read receipts carry no refresh; a read receipt sent as a first message already carries the current certificate. Owner decision 2026-11-25 (ticket 52).
- **Evidence:** `StaticKeyRotationTest`: an `IK` reply carries the current certificate only once the sender's copy is past half its validity, and session receipts carry it both ways; the sender's cache then holds the newer certificate. Removing the refresh from receipt handling fails both session tests; caching an unvalidated refresh fails `LookupsTest`.
- **Alternatives:** attach the refresh once per session (a lost receipt would lose it until the next session); check the refresh's `x25519_key` against the session (impossible after rotation); refresh in read receipts too (they need not be confirmed, so the refresh would have no authenticated session behind it when sent as a first message).

### D-61 Unicast retry attempt

- **Question:** the busiest node of every low-density cell wrote more than the 4,700 B/s band (ticket 42b). A frame flooded or routed with `hop_limit` 255 kept echoing: a relay's copy that arrived more than 1,000 ms after the first, delayed in a queue, passed `unicast-seen-window` and was flooded again. How should relays suppress unicast duplicates without blocking the origin's retries?
- **Decision:** the unicast header carries a `u8` `attempt` after `hop_limit`, so it grows from 34 B to 35 B. The origin sets 0 on the first send of a `message_id` and adds 1 (modulo 256) on each later send: timed retry, retry on a new link, route resend or flush. Relays copy it unchanged; like `hop_limit` it is not authenticated. A relay drops a copy whose `(message_id, attempt)` pair it forwarded within `unicast-seen-window`, now 30,000 ms. The destination still deduplicates by `message_id`. `route-flush-gap` stays 1,200 ms, now justified as letting the flooded copy settle rather than as the seen window plus one hop. A low-class node's delivery receipt goes on an active route, else floods to every link with `hop_limit` 255; it never sends a `ROUTE_REQUEST`. Owner decision 2026-11-25 (ticket 42b).
- **Evidence:** seeded `VirtualAir` n50-low, seed 1, 1 s window keyed by ID: relays forwarded 17,002 first copies and 312,149 re-forwards of IDs whose window had lapsed. Prototypes, seed 1, busiest node in B/s (band 4,700), every message delivered unless noted:

  | Variant | n50-low | n200-low |
  |---|---|---|
  | 1 s window by ID (before) | 5,088 | — |
  | A: 5 s window by ID | not recorded | 11,851 (406/407) |
  | E: `attempt`, 30 s window by pair | 1,833 | 5,719 |
  | E + low-class receipts on route or wide flood (adopted) | 1,554 | 5,362 |
  | E + receipts clamped to the flood radius at relays | — | 4,751 (406/407) |
  | Implemented, seeds 1–5, worst seed | 1,605 | 5,187 |

  A also delayed every medium and high message on a found route by 5.2 s, because `route-flush-gap` followed the window, and its relays dropped the origin's routed retry. With E, each retry passes because it carries a new `attempt`. The rest of n200-low's load is low-class message retries, each flooding the whole mesh; ticket 73 tracks it.
- **Consequences:** the flush after `route-flush-gap` sends only messages the route reply found still searching; a message already sent on a route or a link isn't sent again when a later route reply arrives (found with [D-75](#d-75-record-credits-in-both-directions), whose slower large messages outlasted the gap). A holder's flush of a frame within 30 s of the origin's send of the same attempt is dropped by relays that forwarded it. 30 s × 4,096 remembered pairs bounds the window at about 136 sends per second per relay before eviction shortens it.
- **Alternatives:** A, a longer window keyed by ID (blocks retries and delays found-route flushes); B, relays clamp flooded unicast to the flood radius (breaks the low class's network-wide flood); F, a 5 s window for flooded copies only (failed n200-low at 12,818 B/s, 406/407); clamp receipts at relays (cut receipt writes but lost one message and raised message retries to 682,000 relay writes).

### D-62 Low-class retry schedule

- **Question:** after D-61, n200-low was the only cell above the 4,700 B/s busiest-node band while delivering its messages (ticket 73). Its load is low-class traffic that floods the whole mesh: message retries, timed and on new links, and delivery receipts. Which retry rule brings it under the band without losing delivery?
- **Decision:** a low-class origin retries with doubling intervals from `retry-min-low` 5 s to `retry-max-low` 60 s, the high-class schedule. The medium class keeps 2 s to 30 s, now named `retry-min-medium` and `retry-max-medium`. Route lookups follow the same per-class schedule (D-37). New-link retries and `link-retry-gap` are unchanged. Owner decision 2026-11-26 (ticket 73).
- **Evidence:** seeded `VirtualAir` n200-low, seeds 1–5, worst seed's busiest node in B/s (band 4,700); relay writes summed over the five seeds. The busiest node varies by about 600 B/s between seeds of one rule.

  | Rule | Busiest B/s | Delivered | Message retry relays | Receipt relays | All relays |
  |---|---|---|---|---|---|
  | D-61 (before) | 4,755 | 2,032/2,034 | 1.90 M | 2.85 M | 6.17 M |
  | Slow: 5 s to 60 s (adopted) | 4,596 | 2,032/2,034 | 1.73 M | 2.66 M | 5.83 M |
  | Route: resend on an active route, else flood | 4,971 | 2,033/2,034 | 1.94 M | 2.95 M | 6.32 M |
  | No new-link retries | 4,896 | 2,060/2,062 | 1.24 M | 3.35 M | 6.04 M |
  | At most 3 timed retries | 4,735 | 2,008/2,008 | 1.89 M | 2.58 M | 5.86 M |
  | Route and slow | 5,005 | 2,010/2,012 | 1.80 M | 2.86 M | 6.05 M |

  Delivery receipts are about 46 % of relay writes; ticket 77 tracks their cost.
- **Consequences:** a low-class message whose first copy is lost waits 5 s, not 2 s, for its next send, unless a new link retries it sooner.
- **Alternatives:** the route, no-new-link, three-retry and route-and-slow rules above; each left the worst seed above the band.

### D-63 Relay rate limits

- **Question:** the threat model promised per-neighbor rate limits that the relay path lacked (ticket 74). One neighbor can make a relay flood its broadcasts, route and lookup requests, and unicast frames it has no route for, as fast as the link carries them. What may each neighbor make a relay flood?
- **Decision:** a relay keeps a token bucket per link for each kind of flood frame and forwards a frame only with a token from every bucket that applies. Values, as gap per token and burst: `BROADCAST` 250 ms, 20; in a secured profile also 1,000 ms, 5 per verified origin, at most 32 origins per link, least recently used dropped first; unicast flooded without a route 200 ms, 20 in the low class and 100 ms, 40 in the medium and high classes; `ROUTE_REQUEST` and `LOOKUP_REQUEST` 200 ms, 20 each. A frame over budget is still processed and its `message_id` remembered, but it is not forwarded, held or announced. Unicast on an active route and unknown flood types are not limited. Each drop reports the Debug diagnostic `ML5005` `RelayRateLimited`. The values are fixed: there is no public setting. Owner decision 2026-11-27 (tickets 74 and 78).
- **Evidence:** seeded `VirtualAir`, 30 nodes at 10 kB/s, `EmergencyBroadcast`, one member sending at 20/s, worst of seeds 1–3 (prototype branch `prototype/neighbor-rate-limits`, commit `628fd7a`):

  | Cell | Attack | Limits | Unicast p95 | Honest broadcast coverage |
  |---|---|---|---|---|
  | low | broadcasts | none | 30.5 s | 1.000 |
  | low | broadcasts | per link 2/s, burst 10 | 2.1 s | 0.850 |
  | low | broadcasts | per origin 1/s, 5 within per link 4/s, 20 (adopted) | 15.1 s | 1.000 |
  | low | broadcasts, new key each | per origin only | 30.5 s | 1.000 |
  | low | broadcasts, new key each | adopted | 16.2 s | 0.955 |
  | low | flooded unicast | none | 134.7 s, 0.598 delivered | 0.695 |
  | low | flooded unicast | 10/s, 40 | 36.9 s | 1.000 |
  | low | flooded unicast | 5/s, 20 (adopted) | 15.1 s | 1.000 |
  | medium | broadcasts | adopted | 1.4 s | 1.000 |
  | medium | flooded unicast | none | 74.6 s, 0.978 delivered | 0.991 |
  | medium | flooded unicast | 10/s, 40 (adopted) | 1.4 s | 1.000 |

  Request limits and the 32-origin bound were not measured; the high class reuses the medium values, checked with one `density.yml` run of 8 cells and 5 seeds.
- **Consequences:** an honest node that sends more than 20 broadcasts at once, or more than 4 a second for long, loses the rest beyond its neighbors. In `unsecured` one flooding member shares a link's broadcast budget with every honest origin behind it. An attacker with many signed identities is still capped by the link total.
- **Alternatives:** per link 2/s, 10 (cut honest coverage); per origin only (no defense against new keys); per origin in `unsecured` (an origin field anyone can forge drains an honest origin's budget); dropping by priority instead of limiting (ticket 53: no measured benefit).

### D-64 Low-class receipt hop limit

- **Question:** after D-62 and D-63, low-class delivery receipts were still about 46 % of relay writes at n200-low (ticket 77). Most went on a route with `hop_limit` 255. When a relay's route vanished with a closed link, the relay flooded the receipt with about 250 hops left; these floods were 75 % of relayed receipt writes. How should a low-class receipt be bounded without losing delivery?
- **Decision:** a low-class node's delivery receipt carries `hop_limit` = the hops the latest message from its destination tag traveled, or the hop count of the route it goes on if more, plus `receipt-hop-slack` 2, at most 255; with neither known it carries 255. This holds on a route and in a flood. A secured destination now sends its delivery receipts as D-61 says, on an active route else a wide flood, instead of with the message reach; read receipts keep the message reach. Owner decision 2026-11-28 (ticket 77).
- **Evidence:** seeded `VirtualAir` n200-low, seeds 1–5, worst seed's busiest node in B/s (band 4,700); relay writes summed over the five seeds (prototype branch `prototype/low-receipt-cost`, commit `e0aa03dc`):

  | Rule | Busiest B/s | Delivered | Receipt relays | Message relays | Resends |
  |---|---|---|---|---|---|
  | D-63 (before) | 4,596 | 2,032/2,034 | 2.66 M | 3.13 M | 15,681 |
  | Traveled hops + 2 (adopted) | 4,277 | 2,034/2,035 | 1.58 M | 3.30 M | 16,796 |
  | Traveled hops + 3 | 4,433 | 2,012/2,014 | 1.68 M | 3.20 M | 16,651 |

  The adopted rule had the lower busiest node on every seed (4,074 to 4,277 B/s). On seed 1, + 1 and + 4 wrote 4,528 and 4,368 B/s.
- **Consequences:** a receipt whose message reached its destination by a long detour, while the way back is shorter, still carries the longer count; one whose path back is more than two hops longer than the message's is lost and the origin retries. The rule overestimates, never underestimates, when the origin used a smaller hop limit. The same route-loss flood on low-class messages stays ([D-67](#d-67-low-class-message-flood-kept)).
- **Alternatives:** a 30 s reverse route (more writes); capping only receipts that start as wide floods (about 60 per run, no effect); + 1, + 3 and + 4 hops (above); clamping receipts at relays (D-61, lost a message).

### D-65 Large-message transit timers

- **Question:** a large message takes seconds per hop on the air, but its resend and retry timers were fixed, so the origin sent a new copy before the last one arrived (ticket 71). Should the timers scale with the message's transit time, and from what rate?
- **Decision:** a large message's transit time is `large-transit-margin` (150 %) × its payload size × the hop count of the route it last went on (1 on a direct link) ÷ `large-transit-rate` (20,000 B/s). Its resend delay adds the transit time, and every retry interval is at least twice it. Small messages keep the fixed timers. Ticket 62's devices tune the rate. Owner decision 2026-11-29 (ticket 71).
- **Evidence:** seeded `VirtualAir` `Classical` 5-node line, A to E over 4 hops, seeds 1–5, 3 messages of 131,072 B each (prototype branch `prototype/large-message-timers`, commit `b72a500a`):

  | Timers | Air rate | Copies per hop | Session lapses | Recovery after a lost first copy |
  |---|---|---|---|---|
  | Fixed (before) | 20 kB/s | 1.38 | 1 per 1–3 messages | 41.6 s |
  | Fixed (before) | 50 kB/s | 1.51 | 1 per 1–3 messages | 28.2 s |
  | 1.5 × at 20,000 B/s (adopted) | 20 kB/s | 1.03 | 0 | 68.2 s |
  | 1.5 × at 20,000 B/s (adopted) | 50 kB/s | 1.03 | 0 | 33.0 s |

  Without loss, delivery latency was the same. A 1.0 margin at 50 kB/s sent 1.72 copies per hop.
- **Consequences:** a rate set too low only costs recovery latency after a loss; one set too high brings back the duplicate copies. The lapse rule is unchanged; the longer intervals keep it from firing.
- **Alternatives:** keep fixed timers (above); scale by the airtime measured from the origin's writes (`VirtualAir` writes return at once, so this could not be judged in simulation; left for ticket 62's devices).

### D-66 No route-error frame

- **Question:** a relay with no route for a large message drops it silently, so the origin learns of the break only when its timed retry gets no receipt (ticket 72). Should relays report broken routes with a route-error frame, as AODV's RERR does ([RFC 3561](https://www.rfc-editor.org/rfc/rfc3561) §6.11)?
- **Decision:** no. v1 keeps no route-error frame; D-58's per-retry search with D-65's timers stays. Owner decision 2026-11-29 (ticket 72).
- **Evidence:** the prototype sent a unicast error to the dropped frame's source tag, with `hop_limit` = the hops the frame traveled, once per message attempt per relay, for large messages only; the origin resent with a new search on the first error. Seeded `VirtualAir` (prototype branch `prototype/route-error`, commit `8b9338f1`):

  On the `LargeMessageTest` diamond, a 131,072 B message whose route broke one hop ahead arrived after 25.5–29.3 s with D-58 and 6.7–10.7 s with the error at 50 kB/s (34.0 s and 19.5 s at 20 kB/s), with one search either way.

  n50-low, 32,768 B messages, 50,000 B/s airtime, seeds 1–5 summed, latencies the median over seeds:

  | Rule | Delivered | p50 | p95 | Route searches | Bytes |
  |---|---|---|---|---|---|
  | D-58 (kept) | 722/754 | 9.2 s | 91.0 s | 3,080 | 695 MB |
  | Error, resend with a new search | 728/754 | 7.1 s | 76.4 s | 5,245 | 933 MB |
  | Error, and timed retries keep their route | 739/760 | 7.0 s | 80.7 s | 4,984 | 888 MB |

- **Consequences:** under link churn each error starts a full resend of the large message and a flooded route request, many of which break again; the gain of about one delivery point and 16–23 % latency costs 28–34 % more bytes and 70 % more searches at low density. Recovery after a break waits for the next timed retry.
- **Alternatives:** the two error variants above.

### D-67 Low-class message flood kept

- **Question:** a low-class message leaves its origin as a flood with `hop_limit` 255. A relay whose route to the destination went with a closed link floods it on with the hops it has left, about 250 (ticket 81). Should the origin or the relay bound that flood, as D-64 does for receipts?
- **Decision:** no. A low-class origin keeps `hop_limit` 255, and a relay without a route keeps `hop_limit` − 1, as [Unicast forwarding](routing.md#unicast-forwarding) says. Owner decision 2026-11-29 (ticket 81).
- **Evidence:** seeded `VirtualAir` n200-low, seeds 1–5, worst seed's busiest node in B/s (band 4,700); writes summed over the five seeds (prototype branch `prototype/low-message-cost`, commit `db65a656`). Of 3.30 M relayed message writes under D-64, 1.85 M were at relays that never had a route to the destination and 1.19 M at relays whose route went with a closed link.

  | Rule | Busiest B/s | Delivered low | Message relays | Receipt relays | Origin resends | Route replies |
  |---|---|---|---|---|---|---|
  | D-64 (kept) | 4,277 | 2,034/2,035 | 3.30 M | 1.58 M | 16,796 | 40,141 |
  | Relay without its route: at most 5 hops left | 3,847 | 1,988/1,989 | 2.48 M | 1.75 M | 38,702 | 71,032 |
  | Relay without its route: at most 3 hops left | 3,994 | 2,033/2,035 | 2.15 M | 2.02 M | 48,906 | 82,005 |

  An origin bound of the destination's traveled hops + 2, as D-64, changed nothing on seed 1 (4,254 against 4,074 B/s): an origin knew those hops for about 2 % of its low-class messages.
- **Consequences:** a route loss mid-path still turns a low-class message into a network-wide flood. The 5-hop cap saved 10 % at the busiest node but made the first copy miss more often: origin resends rose 2.3 times and route replies 77 %, so delivery leans on the 60 s resends and is likely slower (the harness measures no latency). The busiest node stays 9 % under the band.
- **Alternatives:** the two relay caps and the origin bound above.

### D-68 Initiator checks the responder before message 3

- **Question:** message 2 already carries the responder's certificate. Should the initiator check it before message 3, which sends the initiator's own certificate and resolving key (SPEC_AUDIT 1.2)?
- **Decision:** yes. The initiator checks the responder's certificate and static key after reading message 2. On failure it sends no message 3 and closes with `HANDSHAKE_FAILED` in clear; the responder still checks after message 3 ([Handshake payload](link.md#handshake-payload)). Owner decision 2026-12-02.
- **Evidence:** in `XX` the initiator learns the responder's static key in message 2 (`s`, `es`), so every input to the check is known then. Sending message 3 to a responder it will reject gives an active attacker who completes message 2 the initiator's identity certificate and, in a gated mesh, its resolving key, for nothing.
- **Consequences:** a rejected responder learns only that the initiator closed; it no longer receives the initiator's certificate. The responder's view of a valid initiator is unchanged.
- **Alternatives:** check both sides after message 3 (the earlier text): simpler symmetry, but it discloses the initiator's identity to a responder it rejects.

### D-69 End-to-end TLVs are known only in their placements

- **Question:** the end-to-end TLV registry was one table for every plaintext, so a message could carry `MESSAGE_IDS` or a session message a `CONVERSATION_SEED`, and both decoders accepted it (SPEC_AUDIT 1.3). Which TLV may appear where, and what happens to one that appears elsewhere?
- **Decision:** each end-to-end TLV lists its placements, the frame and container kind that may carry it ([Plaintext extensions](end-to-end.md#plaintext-extensions)). Outside them it counts as unknown: a critical one fails the plaintext (`unknown-critical-tlv`), another one is ignored whatever its length. Owner decision 2026-12-02.
- **Evidence:** the prose already said "only there" for `CONVERSATION_SEED` and `MESSAGE_IDS`, and "never to read receipts" for refreshes, but no decoder rule enforced it. Reusing the unknown-TLV rule needs no new error code, keeps forward compatibility (a later version may place a non-critical TLV somewhere new), and lets the vectors test it.
- **Consequences:** decoders take the placement, not only whether the plaintext is secured. `inner-plaintext.json` groups name their placement. An `unsecured` message with a `CONVERSATION_SEED`, valid before, is now dropped.
- **Alternatives:** a new error code for a misplaced TLV: more precise, but a second path for the same outcome. Ignore every misplaced TLV: keeps the bytes in a plaintext that a sender should never have built, and lets a seed or ID list be read where it means nothing.

### D-70 A resolving key expires at most two lifetimes from now

- **Question:** a receiver stored any `RESOLVING_KEY_UPDATE` whose `not_after` had not passed and kept a node's two keys with the latest `not_after` (SPEC_AUDIT 3.2). A key with a `not_after` years away would stay one of the two for good. How late may a received key expire?
- **Decision:** a receiver drops, without storing, a key whose `not_after` is later than now plus two `resolving-key-lifetime` plus 30 s of clock skew ([Resolving key update](link.md#resolving-key-update)). Owner decision 2026-12-02.
- **Evidence:** a node announces its next key `resolving-key-lead` and one epoch before its current one expires, with `not_after` one lifetime after the current one's, so an honest key expires less than two lifetimes after it is sent. 30 s is the skew already allowed for certificates ([D-46]).
- **Consequences:** a peer can no longer pin a key past the window; the worst a peer can do is hold a slot for two days. No wire change.
- **Alternatives:** one lifetime: rejects an honest next key sent up to a lead early. No cap: a peer pins its own keys, and a node with a clock days ahead pins its keys at every receiver.

### D-71 A node holds at most four static-key sets

- **Question:** every start certifies new static keys, and a node kept each set until its certificate's `not_after` plus `static-key-grace`, about 25 h. A node started and stopped over and over held a set per start and tried each on every first message (quality review, ticket 107). How many sets may a node hold?
- **Decision:** at most `static-key-sets-held` (4). When a new set pushes past it, the node deletes the oldest set first and overwrites its secret keys. Owner decision 2026-12-03.
- **Evidence:** with a 12 h renewal and 24 h validity, rotation alone holds at most three sets at once: the current one, the earlier one still valid, and one in its grace. One more covers a restart.
- **Consequences:** after more than one restart within a certificate's life, a first message sealed to a deleted set opens nowhere; its sender retries and refreshes the certificate by lookup. Rotation without restarts never deletes a set early. No wire change.
- **Alternatives:** reuse the unexpired set across starts: bounds the set without deleting keys early, but keeps credentials beyond one run. A cap of 8: more restarts covered, twice the work per first message.

### D-72 A responder remembers at most 1,000 opened messages

- **Question:** a responder kept every opened message until it expired, so it could acknowledge each later copy in the right conversation, with no count bound, and kept them across `stop()` (quality review, ticket 107). How many does it keep?
- **Decision:** at most `e2e-opened-messages` (1,000), the same as `tombstone-store` and `read-tracking`. Past it, it forgets the oldest; a later copy of a forgotten message gets no receipt. `stop()` forgets them all and wipes their conversations. Owner decision 2026-12-03.
- **Evidence:** a message lives at most `message-lifetime-max` (1 h), so 1,000 covers more than 16 messages a minute for the whole lifetime. The other per-message stores already use 1,000.
- **Consequences:** under a heavier load the sender of a forgotten message retries until its own expiry instead of getting a second receipt. No wire change.
- **Alternatives:** 256: less memory, forgotten sooner under bursts.

### D-73 An initiator paces its handshakes to one address

- **Question:** a responder answers one new handshake per remote address per `handshake-neighbor-interval` ([D-20](#d-20-handshake-denial-of-service-bounds)) and drops the rest without a reply. A central whose L2CAP CoC channel ends right after the bearer switch links again at once, about 1 s after its last message 1, and the peer dropped it. On Android the dropped link's connection stays up while the central's own GATT client holds it, so the central waited out `handshake-timeout` and then for a fresh sighting: 40 s on device, or never when the peer was barely in range (0.1.0 ticket 33, Pixel 6 central and Nothing Phone (2) peripheral). How does a central relink without being dropped?
- **Decision:** the initiator applies the same interval to itself: it sends message 1 to one remote address at most once per `handshake-neighbor-interval` and waits out the rest before it dials that address again. Owner decision 2026-12-08.
- **Evidence:** VirtualAir `aChannelLostWithinTheNeighborIntervalLinksAgainWithoutADroppedHandshake` drops the channel 1 s after start; without pacing both sides report `ML4002 NeighborInterval` and no link opens within 9 s, with pacing the link opens on CoC again. Device run `t33-coc-pn-dbg` logged the drop on the peripheral.
- **Consequences:** a relink after a quick loss takes up to 2 s longer; the responder's bound is unchanged. A peripheral that changed its address in that window is a new address to the central, so its first message 1 may still be dropped by a responder keyed on the central's unchanged address. No wire change.
- **Alternatives:** the responder exempts an address whose authenticated link just closed: no delay, but it weakens the bound and adds state. The responder replies `CLOSE` instead of dropping, and the initiator retries after the interval: a wire change, and a reply costs the responder work the bound exists to avoid.

### D-74 A crossed-out session keeps opening for a message lifetime

- **Question:** when two nodes send first messages to each other at once, two sessions open and both keep the one whose initiator has the lower NodeId. The node that answered the other's first message may already have sealed messages with the losing session. The other node dropped that session as soon as its own frames in it were answered, which for an initiator is at once, so the peer's frames could not be opened until their second retry resealed them in the kept session: about 15 s in VirtualAir, and in 0.1.0 ticket 62 large messages in the peripheral-to-central direction arrived late, out of order or not within the 240 s run. How long does the losing session open the peer's frames?
- **Decision:** a session that loses a crossing to another initiator's session seals nothing more but opens the peer's frames until `message-lifetime-max` plus `clock-skew` after the crossing (3,630 s), or longer while its own frames wait for their receipts, unless the session cache evicts it first. A later session of the same initiator still replaces the earlier one at once. Owner decision 2026-12-09.
- **Evidence:** `SessionsTest.aCrossedOutSessionKeepsOpeningThePeersFramesForTheLongestMessageLifetime`; scenario "Messages sealed in the session that loses a crossing still open" in `secured-sessions.feature` (10 messages each way, one every 200 ms) failed before the change with `To Alice 2` still `Sent` 5 s after the last send.
- **Consequences:** the losing session's keys live up to about an hour longer and take a slot in `e2e-session-cache`; they are wiped when it is dropped (ADR 0023). No wire change.
- **Alternatives:** a fixed grace shorter than a message lifetime: needs a measured value, and a frame later than the grace still waits for the second retry. No change: the second retry recovers, at the cost of 15 s or more per crossing.

### D-75 Record credits in both directions

- **Question:** in 0.1.0 ticket 62, `link-fragments` over GATT between a Pixel 6 central and an iPhone SE (2016) peripheral closed with `PROTOCOL_ERROR`. The central's writes were uncredited ([D-47]), and Android queues writes without response, so its `CREDIT` waited behind its own large messages: in run `d62pe-9` each grant took 2.0–2.7 s to go out, with about 250 KB written and 6 KB received. The peripheral ran out of credits mid-stream, the central's reassembly purged the stream after 21 s idle, and the next fragment of that stream was a protocol error. How do both directions stay paced without starving the other's grants?
- **Decision:** both ends of a GATT link grant each other `gatt-credit-window` = 8 credits when the link opens and 4 again per 4 credited records received; one credit is one whole record, however many writes or notifications it takes. An end takes its credit before a record's first chunk, so it never cuts a record short, and writes records in the order it sent them. `CREDIT`, `CLOSE`, `BEARER_SWITCH` and `REKEY` are exempt; a `CREDIT` never waits behind a record waiting for credit. A grant above the window is still `PROTOCOL_ERROR`; a `CREDIT` from the peripheral no longer is. The bearer switch ends crediting as in [D-49]. Amends [D-47]. Owner decision 2026-12-09 (0.1.0 ticket 62).
- **Evidence:** VirtualAir `LargeMessageTest.peersSendingLargestMessagesToEachOtherAtOnceBothDeliver` (two peers each sending the largest message at once) closed the link before the change and delivers both after it. Device runs `d62pe-5` to `d62pe-9`, instrumented, showed the grant delay above on every failure.
- **Consequences:** a 131,072 B message now takes about 0.8 s per hop in VirtualAir, paced by the receiver's grants. A window of 8 records allows up to 8 × 1,024 B in flight, about 48 notifications at ATT MTU 185 and more at smaller MTUs, against 8 under [D-47]; library rule R14 must be rechecked on devices with an iOS central and an Android peripheral. The `CREDIT` frame is unchanged.
- **Alternatives:** A, a write barrier that holds the central's next large message until its pending grants are out (fixes this case only; the central's own stream stays unpaced); C, a longer reassembly idle purge (hides the starvation and holds memory longer); notification credits for the central's writes too (a 1,024 B record at ATT MTU 23 is 52 writes, so the window would stall one record).
- **Amended by [D-85](#d-85-an-l2cap-coc-link-keeps-record-credits):** an L2CAP CoC link is credited too.

### D-76 A refusal is remembered by the advertisement identifier

- **Question:** a central refused with `RESOURCE_LIMIT` did not dial that address again while it stayed a link candidate. On the 8-phone `mesh-line-unicast` runs of 0.1.0 ticket 62, an XCover 4 (Android 9) appeared under a new address after nearly every connection, so each refusal was forgotten at once: in run `l62-unicast-dbg6` peers dialed it again under 12 to 15 addresses, and in `dbg2` to `dbg4` some peers were refused by it 13 to 26 times against 1 to 5 for other pairs. Every redial costs a connection, a capability read and the airtime of a dense room. How does a central recognize the same refusing peer?
- **Decision:** the central remembers a refusal by the candidate's advertisement identifier (its resolvable tag) and skips every address advertising it while the identifier stays among the link candidates; a candidate without an advertisement is remembered by its address as before. Owner decision 2026-12-11.
- **Evidence:** VirtualAir `LinkRefusalTest.aCentralRefusedForTheCapDoesNotDialThatPeerAgainUnderANewAddress` dialed the refusing peer again under its new address before the change and not after it. `aCentralRefusedByAPeerWithoutAnAdvertisementIdentifierDoesNotDialThatAddressAgain` keeps the address rule for a backgrounded iPhone. Both, and the earlier address test, fail when the central forgets refusals.
- **Consequences:** the identifier rotates every epoch (300 s), so a refusal is remembered for at most one epoch, then the central may dial once more. The lab allowlist's refusals follow the same rule. No wire change.
- **Alternatives:** remember by NodeId: the refusal comes before the handshake, so the central does not know it. A fixed hold-off per refusal: needs a measured value and still redials a peer that stays full.

### D-77 The newest address of an identifier is the only candidate

- **Question:** a candidate with an advertisement stayed dialable while its identifier was current, up to minutes, however long ago its address was heard. On the 8-phone `mesh-line-unicast` run `l62-unicast-snooz-1` of 0.1.0 ticket 62, one peer advertised the same payload under 7 addresses in 4 minutes, each heard for 8 to 30 s. The HUAWEI P10 lite's HCI trace shows it dialed one of those addresses 34, 65 and 96 s after a new address had replaced it. Each dial got no connection and held the phone's only connection attempt for the full 30 s connect timeout, while its line neighbor waited until 179 s. How does a central stop dialing an address its peer left?
- **Decision:** a sighting whose advertisement identifier (resolvable tag) another candidate address carries replaces that address's candidate. The new candidate keeps when the old one was first heard and its smoothed signal, as a sighting of the same address does. A candidate without an advertisement is unaffected. Owner decision 2026-12-11.
- **Evidence:** `ScannerCandidateTest.aNewAddressCarryingACandidatesIdentifierReplacesTheOldAddressAndKeepsWhenItWasFirstHeard` kept both addresses before the change and only the new one after it. Two-phone runs `l62-pair-se2016-pixel6` and `l62-pair-ip15-p10lite` linked in 4 to 5 s, so the slow pairs of the 8-phone runs are not pair faults.
- **Consequences:** a peer that advertises one payload from two addresses at once leaves one candidate, the last heard. Two peers with the same 8-byte identifier would hide each other; the chance is negligible. No wire change.
- **Alternatives:** B, forget a candidate unheard for a fixed time (needs a value above the longest scan rest, unmeasured); C, a shorter connect timeout than 30 s (cuts every dead dial's cost but fails slow genuine connects; ADR 0009 decision 4).

### D-78 A connection attempt is abandoned once its peer is heard again

- **Question:** on the 8-phone `mesh-line-unicast` run `l62-unicast-newaddr-2` of 0.1.0 ticket 62, the HUAWEI P10 lite (Android 8) held 13 connection attempts for 28 to 30 s each, ended only by the 30 s connect timeout. In 7 of them its HCI trace shows the target's connectable advertisements arriving more than 5 s after the attempt began: the controller heard the peer but no longer initiated. The other 6 were retries of an address no longer heard, which `connect-retries` dialed up to 4 times. The 156 attempts that connected took at most 2.6 s from request to connection. How does an Android central stop waiting on an attempt that will not connect?
- **Decision:** A, an Android central abandons a pending connection attempt when the scanner hears its peer `connect-heard-grace` (5,000 ms) or more after the attempt began; the attempt fails as transient and `connect-retries` dials again with backoff. R, an attempt that reaches the 30 s connect timeout fails as unreachable and is not retried: its peer went unheard since the grace, so a retry would wait on a silent address. A stack status (133, 147) stays transient. The `RadioPort` contract is unchanged; the iOS central already fails its timeout as unreachable. Owner decision 2026-12-11.
- **Evidence:** Robolectric `AndroidRadioConnectTimeoutTest.aConnectionStillPendingWhenItsPeerIsHeardAfterTheGraceIsAbandonedAsTransient` stayed pending before the change; `aConnectionTheStackNeverAnswersToASilentPeerFailsAsUnreachableAfterTheTimeoutAndClosesTheClient` failed as transient before it. `aConnectionStaysPendingWhenItsPeerIsHeardWithinTheGraceOrAnotherPeerAfterIt` keeps an attempt that hears its peer only early or hears another peer.
- **Consequences:** an attempt the controller would complete after more than 5 s while its peer keeps advertising is restarted, costing a backoff; none of 156 measured attempts took that long. An Android central that dials a silent address gives it up after one timeout instead of four, about 90 s sooner. A peer heard only while the scanner rests is not seen, so its attempt still runs to the timeout.
- **Alternatives:** a shorter connect timeout for every attempt (also fails genuine attempts to a briefly silent peer); keep retrying timeouts (6 of 13 stuck attempts were such retries).

### D-79 A dial that fails only transiently is not counted as a failure

- **Question:** on the 8-phone `mesh-line-unicast` reruns `l62-unicast-stuck-1` and `-2` of 0.1.0 ticket 62, after D-78, the line still took longer than 60 s to link: the HUAWEI P10 lite and the iPhone 15 linked after 86 s. Every Android central reported about 50 transient connect failures per run (status 133 or 147); the iPhones reported almost none. HCI traces of the P10 lite show about 70 % of its connections to iPhones and 81 % of the XCover 4's connections as central ending with `0x3E` (Connection Failed to be Established) about 0.31 s, 6 connection events, after the controller reported them created. Capturing both ends (P10 lite central, XCover 4 peripheral) showed the peripheral never saw the failed connections: the connection request is lost in the air. Scan duty (15 % or 100 %), density (two phones alone) and Wi-Fi made no difference. About half the failing dials used all 4 attempts of `connect-retries`, and the second such dial in a row backed the candidate off for 60 s. How long does a candidate wait after a dial whose attempts all failed transiently?
- **Decision:** A, a dial whose last attempt failed transiently backs its candidate off for the first backoff, 3 s, every time, and does not count as a failed dial. Any other failed dial, and a link not kept, count as before: 3 s after the first, 60 s after a repeated one, until a kept link clears them. Owner decision 2026-12-11.
- **Evidence:** `LinkLimitsTest.aDialWhoseConnectsAllFailTransientlyIsRepeatedAfterTheShortBackoffEveryTime` (three dials of 4 transient failures each, then a working radio) did not link within 30 s before the change and links after it. `BackoffTest` keeps a transient failure at 3 s however often it repeats and counts the next other failure as the first.
- **Consequences:** a candidate whose connection requests keep getting lost is dialed again every 3 s plus about 3 s of retries instead of every 60 s. Each dial costs a few connection events of airtime and blocks the node's single pending connect, so a node near such a peer dials others a little later. The cause of the lost connection requests is unknown; the rule only stops it from compounding.
- **Alternatives:** more attempts per dial (lengthens every failing series, and a dial still ends in the 60 s backoff); a shorter repeated backoff for every failure (also redials unreachable peers sooner).

### D-80 An Android central bounds the MTU exchange and service discovery

- **Question:** on the 8-phone `mesh-line-unicast` rerun `l62-unicast-d79-1` of 0.1.0 ticket 62, after D-79, the HUAWEI P10 lite (Android 8) never linked in 600 s. Its logcat shows two connections that reached `onClientConnectionState` status 0 and sent `configureMTU`, after which the stack reported `onConfigureMTU` under the peer's previous address. Android 8's `BluetoothGatt` drops a callback whose address is not its device's, so the MTU request waited forever: the second such link stayed open 8.5 min, holding the node's single pending connect. All 198 MTU callbacks under the connected address went on to service discovery; both under another address stalled. The connect is bounded (D-78) and the core's handshake timer starts once the link opens, but nothing bounded the requests in between. How long may an Android central's link take to open after it connects?
- **Decision:** A, an Android central that has not exchanged its MTU and discovered the MeshLink service within `negotiate-timeout` (30,000 ms, the ATT transaction timeout) after connecting closes the link; the attempt fails as transient, so `connect-retries` dials again. Later requests stay unbounded: the core's handshake timer ends a stalled open link. The iOS central is unchanged, since CoreBluetooth callbacks name the peripheral, not an address. Owner decision 2026-12-11; the owner chose 30 s over the first proposal of 10 s after the logcat showed 6 of 199 MTU exchanges taking 10 to 15 s and then completing.
- **Evidence:** Robolectric `AndroidRadioConnectTimeoutTest.aConnectedLinkWhoseMtuExchangeIsNeverAnsweredFailsAsTransientAfterTheNegotiationTimeout` and `aConnectedLinkWhoseServiceDiscoveryIsNeverAnsweredFailsAsTransientAfterTheNegotiationTimeout` (API 26 and 37) stayed pending past the limit before the change and fail as transient with the client closed after it. P10 lite MTU exchanges in `l62-unicast-d79-1`: median 1.44 s, p99 13.6 s, maximum 15.0 s (199); service discovery at most 0.33 s (196).
- **Consequences:** a link whose callbacks the stack misroutes frees the pending connect after 30 s instead of never. A retry may reach the same misrouting; the node keeps dialing other candidates meanwhile. A genuine negotiation slower than 30 s fails; the ATT protocol already treats such a transaction as failed.
- **Alternatives:** 10 s (fails about 3 % of the P10 lite's links); mark the address stale after a timeout (no evidence it avoids the misrouting); skip the MTU request on old Android versions (discovery callbacks are dropped the same way).

### D-81 An Android link bounds every GATT request once it is open

- **Question:** on the 8-phone `mesh-line-unicast` rerun `l62-unicast-242-2` of 0.1.0 ticket 62, after D-80 and the 3-minute line-up, the HUAWEI P10 lite (Android 8) linked to its neighbor, an iPhone 15, and the link stayed open from 107 s to the end of the 600 s run with no traffic either way: the P10 lite recorded no message and no status, and the iPhone none for messages to it. Connect, MTU, service discovery and the subscription had succeeded. D-80 bounds the requests until the link opens; after that a write, read, descriptor write, RSSI read or notification waited for its callback with no limit, and the core's handshake timer had already stopped. A callback lost the way D-80's was holds every later write on the link, and with them the central's credit grants, so both directions stop. How long may a request on an open Android link wait for its callback?
- **Decision:** A, every GATT request an Android link makes after it opens (central write, capability read, CCCD write and RSSI read; peripheral notification) waits at most `answer-timeout` (30,000 ms, the ATT transaction timeout) for its callback. A request still unanswered then closes the link. A central closes it as a transient `Disconnected`, so the core dials the peer again at once. The peripheral cancels that central's connection, which frees the notifications the server's other centrals queued behind it. The iOS radio is unchanged: CoreBluetooth callbacks name the peripheral, not an address. Owner decision 2026-12-11.
- **Evidence:** Robolectric `AndroidRadioAnswerTimeoutTest.aWriteTheStackNeverAnswersClosesTheLinkAsATransientLossAfterTheAnswerTimeout` stayed pending past the limit before the change, and `aNotificationTheStackNeverAnswersClosesItsLinkAfterTheAnswerTimeoutAndFreesTheOtherCentrals` hung (API 26 and 37); both pass after it. The run's P10 lite logcat shows the link's setup callbacks and nothing after them; Android logs no write callbacks, so the lost callback is inferred, not seen.
- **Consequences:** an open link whose callbacks stop closes after 30 s and reconnects instead of staying silent until the run or the app ends. The stack itself ends a link whose peer never answers an ATT request (status 22 after 30 s, R8); this bound covers a request the peer answered whose callback `BluetoothGatt` dropped. A notification waits for an earlier one's callback first, so with several centrals it may wait longer than 30 s in all.
- **Alternatives:** leave open links unbounded (the stall lasts until the app stops); a core-level silence timer on every link (an idle mesh link is legitimately silent); mark the address stale (no evidence it avoids the misrouting).

### D-82 An Android 8 link bounds a write by 5 s

- **Question:** D-81 turned the P10 lite's silent link into a close after 30 s, but on reruns of the 8-phone `mesh-line-unicast` at `a26569c8` two of three runs (`l62-unicast-243-1`, `-3`) still failed: the P10 lite's link to the iPhone 15 closed and reconnected repeatedly and carried little. In both, logcat shows `GattService` refusing a write with `writeCharacteristic() - No connection for` the live link's address exactly 30 s before the D-81 close (23:50:23.7 to 23:50:53.7; 00:20:20.4 to 00:20:50.4). Android 8's `GattService` had dropped the open connection from its connection map: `BluetoothGatt` gets no disconnect, every write is refused without a callback, and the link waits out the whole answer timeout while the peer's credits and messages wait behind it. `GattService.onDisconnected` removes a connection by its connection identifier alone (AOSP `ContextMap.removeConnection`, unchanged from Android 8 to 10), and the drops came after failed connections to other phones (HCI reason 0x3E) were reported for the link's client, but the logs do not prove which callback removed the entry. How long may an Android 8 write wait for its callback?
- **Decision:** A, on Android before 9 (API < 28) a central's write without response waits at most `legacy-write-answer-timeout` (5,000 ms) for its callback, then closes the link as a transient `Disconnected`, as D-81 does. Other requests and later Android versions keep `answer-timeout`. Owner decision 2026-12-12.
- **Evidence:** Robolectric `AndroidRadioAnswerTimeoutTest.aWriteAnAndroid8StackNeverAnswersClosesTheLinkAfterTheLegacyWriteTimeout` (API 26) was still pending at 5 s before the change and passes after it; the D-81 write test now runs on API 37 and still waits 30 s. Run `l62-unicast-243-2` at the same commit, with no such drop, passed on all 8 phones.
- **Consequences:** an Android 8 link whose writes the stack drops closes after 5 s, not 30 s. The stack calls back for a write without response once it has handed the write on, so a healthy link is not expected to reach 5 s; that margin is not yet measured on Android 8, and the next runs are the check. The reconnect churn after such a close stays.
- **Alternatives:** keep 30 s (each drop silences the link for 30 s); avoid connecting to other phones while an Android 8 link is up (unproven trigger, and it stops the phone from finding new neighbors); 5 s on every Android version (no evidence that later versions drop writes).

### D-83 An initiator opens its link at the responder's first record

- **Question:** on the 8-phone `mesh-line-unicast` run `l62-unicast-253-4` of 0.1.0 ticket 62, the Nothing Phone (2) lost both of its L2CAP CoC links at once and dialed each peer twice (fixed by the single redial in PR #254). Each iPhone saw two message 1s on one bearer and dropped the second without a reply, as D-20 requires, forgetting the link. One of the Nothing Phone's two clients still got the iPhone X's message 2, sent message 3 and opened its link: the iPhone never kept it, and the link stayed open and silent from 166 s to the end of the 600 s run, with 30 messages waiting and no GATT request to time out. An initiator opened its link once it had sent message 3, without knowing whether the responder processed it. When may an initiator open its link?
- **Decision:** A, an initiator opens its link only once the first encrypted record from the responder decrypts. The responder always sends one as its link opens: `CREDIT`, `CATCH_UP`, or a `CLOSE` with `DUPLICATE_LINK` or `RESOURCE_LIMIT`. An initiator with no such record within `handshake-timeout` after its bearer opened closes the bearer and reports `ML4001` with reason `Timeout`. An idle-link keepalive (B) that would also find a link the peer lost later is a separate ticket, pending evidence. Owner decision 2026-12-11.
- **Evidence:** `SecuredLinkTest.aHandshakeNotCompleteTenSecondsAfterTheBearerOpenedTimesOut` (classical and post-quantum) drives a fake responder that answers message 2 and never sends a record: before the change the central listed the peer and kept the link open; after it the peer is never listed and the link closes with `ML4001 Timeout`. Every other host and Gherkin test passes unchanged, except the 4,096-frame session scenario, whose relay order shifted by one receipt batch; that scenario now asserts the session bound at Alice's keys instead of a relay index.
- **Consequences:** an initiator's link opens about one round trip later, and its `LinkOpened` follows the responder's. A half-open link the responder never kept closes within `handshake-timeout` instead of staying silent until the app stops. A responder that keeps the link but loses its first record to a dropped connection leaves nothing to confirm; the bearer is gone then anyway.
- **Alternatives:** B alone, a `PING`/`PONG` keepalive on idle links (also catches later losses, but adds a frame type, airtime on every idle link, and a wait of one keepalive interval); a responder acknowledgement frame after message 3 (a new frame where an existing record suffices).

### D-84 A later copy of a read message is listed in a read receipt again

- **Question:** on the 0.1.0 ticket 62 runs `t62-p10lite-pixel6-2-dm-post-quantum` and its rerun `-r6`, one phone's message stayed `Delivered` for the rest of the run. Both times the link dropped (a supervision timeout, then a `ProtocolError` close) within the 2 s read-receipt batch after the recipient marked the message read, so the batched read receipt never went out. The sender's retry brought the message again and its delivery receipt was resent, as delivery receipts already are for every later copy, but its read receipt was not: the spec sent a read receipt once. Should a later copy also bring the read receipt again?
- **Decision:** A, yes. A recipient remembers the messages its app marked read for as long as it remembers them as taken (until their expiry plus the clock skew). When a later copy of one arrives, it lists the message in its next read receipt to that copy's sender again, beside the delivery receipt it sends again. Nothing acknowledges a read receipt still; the sender's retries are what bring it again. Owner decision 2026-12-12.
- **Evidence:** the Gherkin scenario "A read receipt lost on the way goes again when a later copy of the message arrives" (classical) loses Eve's first delivery and read receipts: without the change Alice's next copy made the message `Delivered` only; with it, `Delivered` then `Read` with one read receipt. Every other host and Gherkin test passes unchanged.
- **Consequences:** a lost read receipt is repaired by the sender's next retry, as a lost delivery receipt is, at the cost of one more message ID in a read receipt per later copy of a read message. The recipient keeps one more set of message IDs, bounded as the taken set is.
- **Alternatives:** acknowledged read receipts (ADR 0013 rejected them: a receipt for a receipt doubles traffic for a best-effort signal); keeping a read receipt queued across a link drop (does not help when the recipient stops or the frame is lost beyond the first hop).

### D-85 An L2CAP CoC link keeps record credits

- **Question:** in the 0.1.0 ticket 62 matrix, `t62-pixel6-se2016-1-frag-coc` left the iPhone SE (2016)'s 131,072 B message short of `Delivered`, and delivery receipts came 106–175 s late. [D-49](#d-49-bearer-switch-timing-and-credits) waived record credits on the channel, and a CoC write returns once its bytes are in the platform's socket buffer. HCI snoops on both ends showed the channel moving about 5 kB/s while timed retries added whole copies of the message to that buffer, which the library can no longer withdraw; receipts waited behind them. Should the channel be paced?
- **Decision:** A, yes, by the same record credits as GATT ([D-75](#d-75-record-credits-in-both-directions)). Each end starts a fresh channel account when it writes its own `BEARER_SWITCH`: `gatt-credit-window` = 8 credits, without a `CREDIT` frame. Its peer counts the records it reads on the channel after that `BEARER_SWITCH` and grants 4 again per 4, on the channel. A grant sent on GATT before the switch that arrives after this end's own `BEARER_SWITCH` is ignored, and one not yet written by then is dropped. The peripheral's GATT records between the central's `BEARER_SWITCH` and its own stay uncredited, as in [D-49](#d-49-bearer-switch-timing-and-credits). The wire is unchanged. Owner decision 2026-12-13 (0.1.0 ticket 132).
- **Evidence:** VirtualAir `LargeMessageTest.peersSendingLargestMessagesToEachOtherOnAChannelSeeThemDeliveredPromptly` at 5,000 B/s: `Delivered` came 53.7 s after the message arrived before, 68 ms after (with [D-86](#d-86-a-proved-certificate-sends-only-messages-waiting-for-it)). The prototype on branch `prototype/coc-credits` measured windows 4, 8, 16 and 32: the 131,072 B message arrived after 44–46 s with each; `Delivered` came after 64, 59, 62 and 62–89 s, against 58 s on GATT and 149 s on the uncredited channel.
- **Consequences:** a channel holds at most 8 records in flight per direction, so the platform's socket buffer stays short and a receipt waits behind at most those 8 records plus this end's own queue. A fresh account at each switch avoids a deadlock: a grant for the channel could otherwise sit on the channel while the peripheral still reads GATT. Throughput on the channel is unchanged within measurement.
- **Alternatives:** B, withdraw queued copies from the socket (the platform's buffer is out of reach); C, send receipts ahead of messages (changes the lane order on both bearers; not chosen); continue the GATT account across the switch (deadlocks as above); a larger window (no faster, longer waits).

### D-86 A proved certificate sends only messages waiting for it

- **Question:** while fixing [D-85](#d-85-an-l2cap-coc-link-keeps-record-credits), a large message on a slow link went out twice. A node sends the messages waiting for a peer's certificate at once when the certificate arrives, but it also proves the certificate again on every first message of a session, and it then sent every unfinished message to that peer, sealed and already sent ones included. Which messages should a certificate send?
- **Decision:** only those still waiting for it, which have not been sealed. A message already sealed and sent waits for its receipt or its retry as before. Owner decision 2026-12-13 (0.1.0 ticket 132).
- **Evidence:** VirtualAir `LargeMessageTest.aCertificateProvedAgainDoesNotSendAMessageAlreadySentAgain` (GATT, slow airtime): each direction wrote 271 kB, two copies of the 131,072 B message, before the change, and one copy after.
- **Consequences:** a sealed message is resent only by its retry schedule. On a slow link a large message no longer doubles its own backlog.
- **Alternatives:** none; sending a sealed message again on a certificate it already used was not intended.

### D-87 An Android 8 central bounds the MTU exchange and service discovery by 5 s

- **Question:** in the ticket 62 diagnosis loop (`d62b-*`, 32 direct-message runs of 60 s), 3 of the 16 HUAWEI P10 lite (Android 8) to iPhone 12 mini runs failed, and in all 3 the P10 lite's `GattService` logged `configureMTU() - No connection for` the link it had just reported connected (`onClientConnectionState` status 0). Android 8 had dropped the new link from its connection map, as D-82 found for writes on an open link, so no MTU callback came and the link waited out the 30 s `negotiate-timeout` (D-80) before it reconnected; in `d62b-7` the answer came under another address instead (D-80's case). 3 of the 9 P10 lite connects in those logs hit one of the two. How long may Android 8 wait for a setup request's callback?
- **Decision:** A, on Android before 9 (API < 28) a central waits at most `legacy-negotiate-answer-timeout` (5,000 ms) for the MTU exchange's callback and then for service discovery's; a request still unanswered fails the attempt as transient, so `connect-retries` dials again. `negotiate-timeout` still bounds the whole negotiation, and later Android versions keep only it. Owner decision 2026-12-13.
- **Evidence:** Robolectric `AndroidRadioConnectTimeoutTest.anAndroid8LinkWhoseMtuExchangeIsNeverAnsweredFailsAsTransientAfterTheLegacyNegotiationTimeout` and `...ServiceDiscovery...` (API 26) were still pending at 5 s before the change and fail as transient with the client closed after it; the D-80 tests run on API 37 and still wait 30 s. Answered P10 lite MTU exchanges in the loop and earlier ticket 62 logs: 33, median 1.2 s, maximum 8.75 s (one above 5 s); D-80 recorded 6 of 199 between 10 and 15 s. Service discovery took at most 0.33 s (D-80).
- **Consequences:** a link the stack lost right after connecting reconnects after 5 s, not 30 s. An answered MTU exchange slower than 5 s (about 3 % of the P10 lite's) now costs a reconnect, usually 1 to 2 s.
- **Alternatives:** keep 30 s (each lost link costs 25 s more; the 60 s direct-message runs failed on it); 16 s, above every measured answer (still 11 s lost per drop); skip the MTU exchange on Android 8 (service discovery is refused the same way).

### D-88 A read receipt no link wrote goes again once a link opens

- **Question:** the ticket 62 loop run `d62b-4` (Huawei P10 lite to iPhone 12 mini, unsecured) left the message `Delivered`: both ends reached `Delivered` and the recipient's only link dropped 1.1 s later, inside the 2 s read-receipt batch. The batch went out with no link, so no frame carried it. [D-84](#d-84-a-later-copy-of-a-read-message-is-listed-in-a-read-receipt-again) cannot repair this: the sender stops retrying at `Delivered`, so no later copy comes. Should a read receipt that never left survive the link drop?
- **Decision:** A, yes. The recipient keeps the messages of each read receipt until a link writes a frame carrying it. A read receipt that found no link, sat in a queue whose link closed, or could not be sealed (no confirmed session and no certificate) stays unwritten. Whenever a link opens, the recipient lists each unwritten message it still remembers as read (until its expiry plus the clock skew) in its sender's next read receipt again, batched as before. It keeps at most 4,096 such messages, the oldest dropped first, and none across a stop. Owner decision 2026-12-13 (0.1.0 ticket 134).
- **Evidence:** the Gherkin scenario "A read receipt that found no link goes once a link opens again" (classical) drops Eve's only link right after she marks the message read: without the change Alice's message stays `Delivered` 70 s later; with it, it is `Read` with one read receipt. `ReadsTest` covers a written receipt, a forgotten message and the bound. Every other host and Gherkin test passes unchanged.
- **Consequences:** a read receipt lost before its first hop is repaired by the next link, with no new frame and no wire change. A read receipt written to a neighbor and lost further on is still lost unless a later copy of the message arrives (D-84). A link that opens and closes before the batch goes resends it again on the link after.
- **Alternatives:** acknowledged read receipts (ADR 0013 rejected them); retrying the sender until `Read` (costs every message that is never read a retry per schedule); holding the batch while no link is open (misses frames queued on a link that then closes).

### D-89 A peer that shut down is dialed again once heard 10 s after the close

- **Question:** the 0.1.0 ticket 136 `link-stop` runs stop and restart one phone's node 20 times under load. When the restarting phone was Android (nothing2 or Pixel 6 as peripheral), 40 of 40 restarts relinked within 56 s, median about 8 s. When it was the iPhone 15 (peripheral, Pixel 6 central), only 7 of 22 relinked within 60 s; the rest waited about 120 s. A node does not dial a peer that closed its kept link for 120 s (ticket 35c), whatever the reason, keyed by the peer's address. Android advertises from a new address after a restart and escapes it; an iPhone keeps its address. Should a peer that closed with `SHUTTING_DOWN` be cooled down?
- **Decision:** B, no. A peer that closed its kept link with `SHUTTING_DOWN` is dialed again under the usual dial backoff (3 s, 60 s after repeated failures) once its address is heard advertising more than 10 s after the close; until then the address keeps the 120 s cool-down. Every other close reason, and a link the node freed, keeps the 120 s cool-down. Owner decisions 2026-12-13 and 2026-12-14 (0.1.0 ticket 136): B, then C for the address rule, then A for the quiet period below.
- **Address rule (C):** with no cool-down at all, the matrix run `t136m-pn-cp-classical-gatt` (Pixel 6 central, nothing2 restarting, GATT) failed: 3 of 20 restarts did not relink within 60 s, most took about 32 s. The central dialed nothing2's old address, heard less than 4 s before the close; a restarted Android node advertises from a new address, so that dial failed with status 147 and then `PeerUnreachable` after the 30 s connect timeout, and the one-dial-at-a-time rule held back the dial to the new address. Requiring a sighting after the close skips the dead address and keeps the fast relink of a peer that keeps its address. Alternatives: accept about 32 s relinks for Android restarts, or revert to the cool-down for every reason.
- **Quiet period (A):** with the address rule alone, `t136v-pn-cp-classical-gatt` still failed 3 of 20. Tagged debug logs (`t136v-pn-diag-2`) showed Pixel 6 hearing nothing2's old address 0.4 s and 5.7 s after the close, while nothing2 already advertised from its new address; each late sighting lifted the cool-down and cost a 30 s or 60 s dead dial. A sighting counts only when more than 10 s after the close. Unverified whether the stopping advertiser keeps transmitting or the scanner delivers late (no HCI capture). Alternatives: prefer an address first heard after the close with the same identifier (depends on the identifier surviving a restart, touches the D-76 move logic); revert; accept as a known limitation.
- **Evidence:** VirtualAir `DialCoolDownTest.aPeerThatClosedItsKeptLinkBecauseItIsShuttingDownIsDialedAgainWithoutTheCoolDown`: before the change the peer was not dialed one scan period after its `CLOSE` `SHUTTING_DOWN`; after it, it was. `DialCoolDownTest.aPeerThatShutDownIsNotDialedAtItsAddressWhenHeardThereOnlyWithinTenSecondsOfTheClose`: without the quiet period the central dialed the address heard 6 s after the close (2 dials, expected 1). `aPeerThatShutDownIsDialedAgainOnceHeardAtItsAddressTenSecondsAfterTheClose` keeps the relink of a peer that kept its address. `aPeerThatClosedItsKeptLinkIsNotDialedAgainFor120Seconds` (`NORMAL`) passes unchanged. Device runs `t136-pi-c-1`, `t136-pi-c-2`, `t136-pn-c-1`, `t136-ip-c-1`, the `t136m-*` matrix, `t136m-pn-diag-1`, `t136v-pn-cp-classical-gatt` and `t136v-pn-diag-2`.
- **Consequences:** an app that restarts its node, on either platform, is relinked by its neighbors within seconds rather than after up to 120 s: at its kept address once heard there 10 s after the close, or at its new address as a new candidate. A peer that shuts down repeatedly costs its neighbors one dial per restart; a dial that fails falls back on the dial backoff. A node keeps one close time per cooled-down address.
- **Alternatives:** A, keep the cool-down for every reason (an iOS app restart costs up to 2 min of link); C, record relink time in the lab without a rule (hides the cost).

### D-90 Two links from the same central keep the newer one

- **Question:** the 0.1.0 ticket 137 run `t137-ip6-cen-classical-4` (Pixel 6 central, iPhone 15 peripheral) had no link for 123 s after the Pixel 6 lost its link at 74.7 s. The iPhone still held the old link, dead at the Pixel 6's end, when the Pixel 6 dialed again at 76.8 s. D-22 keeps the link whose central has the lower NodeId; for two links from the same central, the code kept the first, so the iPhone closed the new, live link with `DUPLICATE_LINK` and the Pixel 6 cooled the iPhone's address down for 120 s. Which link survives when both come from the same central?
- **Decision:** A, the newer one. A central never dials a peer it holds a link to, so a second link from the same central means the central lost the first, which the peripheral may not have noticed yet. The peripheral closes the older link with `DUPLICATE_LINK`; the central, which already released it, keeps the new link. Links in opposite directions keep the D-22 rule. Amends D-22. Owner decision 2026-12-29 (0.1.0 ticket 137).
- **Evidence:** VirtualAir `HalfOpenLinkTest.aCentralWhoseLinkDroppedOnlyAtItsEndIsLinkedAgainWithinAMinute`: before the change the peripheral closed two new links as `DUPLICATE_LINK` and the pair had no link 60 s after the drop; after it, they relink. `UnsecuredLinkTest.secondLinkFromTheSameCentralNodeIdReplacesTheFirst`, `CatchUpLinkTest.aLinkReplacedByANewerOneFromTheSameCentralSendsNoCatchUp` and `NeighborListTest.aRotatedPeerIsRecognizedOnlyByTheNextIdItAnnouncedOnItsKeptLink` now expect the newer link kept. Device run `t137-ip6-cen-classical-4`.
- **Consequences:** a half-open link costs one connect instead of the 120 s cool-down. Both ends still agree: the central holds only the new link. Frames the central wrote on the old link before it dropped are lost with that link, as with any dropped link.
- **Alternatives:** B, an idle-link keepalive that finds the dead link (ticket 130; costs airtime on every idle link and still waits for its timeout); C, skip the cool-down after `DUPLICATE_LINK` (the central redials, but the peripheral still refuses each new link while it holds the dead one).

### D-91 A not-taken notice keeps the session of a message the app hasn't taken

- **Question:** the 0.1.0 ticket 138 device run (`inbox-full`) failed: the Failure rule of [Sessions](end-to-end.md#sessions) ends a session when a frame gets no receipt by its second retry, and a recipient sends no receipt for a message its inbox holds untaken or refuses as full. The sender ended a working session about 20 s in, and the resealed first message, unanswered until the app drained its inbox, held back every later message to that peer. How does a sender tell a held message from a lost session?
- **Decision:** A, the recipient tells it. New routed frame `NOT_TAKEN` `0x45`: unicast header and a session container (kind `0x03` only); the receipt plaintext lists in `MESSAGE_IDS` the session messages the app hasn't taken, no tombstones. Sent when a later copy of a held message arrives and each time a full inbox refuses a copy, batched as delivery receipts (`receipt-batch-max`, `receipt-batch-delay`). A notice answers every send of the message written before it arrived; retries and `Sent` are unchanged. First messages get no notice: a known limitation. Relays don't hold notices. Owner decision 2026-12-30 (0.1.0 ticket 141).
- **Decision, sends that count (A2):** a send counts toward the Failure rule only once its copy was written to a link before the message's previous send began, with no receipt or notice since. A notice can only answer a copy that arrived, and a backlog keeps copies queued on the sender and in its link for longer than one retry interval. So a session ends when a send finds two such sends unanswered: at the third timed retry at the earliest, one interval later than before (medium class 14 s instead of 6 s, low class 35 s instead of 15 s). Owner decision 2026-12-30 (0.1.0 ticket 141), after counting timed retries and then copies written at least `retry-min` earlier both still lapsed sessions under a backlog.
- **Evidence:** VirtualAir scenarios in `secured-sessions.feature`, "A message waiting for the app keeps its session past the second timed retry" (both outline rows) and "A message a full inbox refused keeps its session past the second timed retry": before the change the sender sent a first message at the second timed retry; after it, every copy goes as a session frame and the refused message is delivered on the third timed retry once the app collects again. "A backlog still leaving on a slow link keeps its session past the second timed retry" sends 8 messages of 2,048 B over a 4,000 B/s link to a paused app: with the earlier rules a sent copy's notice came back about 4 s after its write, after the next retry, and the session lapsed; with A2 every copy stays a session frame. The old lapse rule makes all four red. Prototype loop `PROTO_AIRTIME=11000 FullInboxTest` on the local branch `prototype/inbox-full-airtime` reproduced the device failure: before, 64 sessions lapsed per run (24 fillers still queued at their second retry, 39 with one copy sent, the first notice 11 s too late); with the fix, none lapsed and every cycle delivered 65 of 65.
- **Consequences:** a recipient whose app is slow or whose inbox is full no longer costs its senders their sessions; once the app collects, the next retry delivers. A notice costs one 96 B frame per batch per sender. A session the recipient really lost still lapses, one retry interval later than before: no notice can open in it. A message that waits behind its own backlog no longer costs a session. A held or refused first message still lets its sender end the session; its retries resend the first message.
- **Alternatives:** B, never lapse a session while retries continue (a lost session then waits for message expiry); C, only lapse later, at a fixed third or fourth retry, without notices (a held message still lapses once the app stays away longer); D, tombstones in a "held" receipt (relays would drop held copies as delivered). For which sends count: count timed retries (a queued copy can't be answered); count written copies with a `retry-min` grace (a copy waits in its link's buffers longer than that: 4 s at 4,000 B/s); also notice a held message's first copy (more frames, and still bound to the grace).

### D-92 A bearer switch never waits behind a record waiting for credit

- **Question:** the 0.1.0 ticket 140 scenario makes a receiver withhold its credit grants so the sender runs out, to prove that a switch to L2CAP CoC wakes a writer waiting for credits. With the central as sender, the switch never came: the central's `BEARER_SWITCH` needs no credit, but it queued behind the record waiting for one, so that record waited for a grant the withholding peer never sent. With a peer that grants normally, the central's switch waits for its next grant, one round trip. Should an end's own `BEARER_SWITCH` pass a record waiting for credit?
- **Decision:** A, yes. Each end writes its own `BEARER_SWITCH` as it writes a `CREDIT`: without waiting behind a record waiting for credit, though never inside another record. The switch starts its fresh channel account ([D-85](#d-85-an-l2cap-coc-link-keeps-record-credits)), which wakes the waiting record onto the channel. `REKEY` keeps its place in order. Owner decision 2027-01-01 (0.1.0 ticket 140). No wire change.
- **Evidence:** VirtualAir `LinkLabControlsTest.aBearerSwitchWakesTheWriterAWithholdingPeerLeftWaitingForCredits`: a central sends 12 one-record messages to a peripheral that withholds its grants, with the switch delayed 5 s. Before the change, 6 messages arrived and none after the switch, with no wait ended by the switch; after it, all 12 arrived and the central counted one.
- **Consequences:** a central waiting for credits moves to the channel as soon as the channel opens, rather than one grant later, and a peer that stops granting no longer holds the switch back. The peripheral's sender was already woken: reading the central's `BEARER_SWITCH` waives its GATT credits, so its own switch never found a record waiting. A central now also writes its switch while its writer starves, so its GATT link can end after its switch but before the peer's: that central closes the link, which disconnects the channel nothing would read (VirtualAir `ReleasedLinkTest`).
- **Alternatives:** B, let `REKEY` pass too (no failure found, and a key change out of order risks the record nonces); C, no change, with the lab scenario proving only the peripheral's wake.

## Conflicts resolved

Each entry names the ADR text and the problem found while writing the specification, and how the owner resolved it on 2026-11-08.

### C-01

**Fragment header size.** ADR 0012 decision 4 describes a 1 B stream ID and a 2 B index (3 B). Every frame also starts with its 1 B type, so a fragment costs 4 B. The specification uses 4 B and keeps the ADR's fields ([link.md](link.md#fragments)).

**Resolved:** ADR 0012 amended: the fragment header is 4 B including the type byte.

### C-02

**Lookup reply size.** ADR 0018 decision 5 says sealing adds "a 16 B tag". The responder also needs a fresh 32 B X25519 key on the wire for the requester to compute the shared secret, and the variable certificate needs a 2 B length. The reply is 222 B (classical) or 1,438 B (post-quantum) including the 34 B header; 223 B and 1,439 B since D-61 added `attempt` to the unicast header ([routing.md](routing.md#lookup_reply)).

**Resolved:** ADR 0018 amended: the reply carries the responder's ephemeral key, a length and the sealed certificate.

### C-03

**Mesh tag "the same for all members in an epoch".** ADR 0010 decision 1 says so, but ADR 0010 decision 3 and the ADR 0008 amendment make each node rotate at its own phase. At any instant members show tags of two adjacent epochs. The specification keeps own-phase rotation with a global epoch number, and scanners accept e − 1 to e + 1 ([D-02](#d-02-epoch-number-and-acceptance)).

**Resolved:** ADR 0010 amended: the mesh tag is the same for all members within an epoch number.

### C-04

**Rotation period.** v1-parameters.md (row "Tag and advertisement identifier rotation period"), the ADR 0014 context and ADR 0014 decision 7 ("at most 4 epochs at 1 h") still say 15 min. The ADR 0008 amendment of 2026-11-02 and ADR 0010 say 5 min. Amendments win: the specification uses 300 s, so a 1 h message spans up to 13 epochs.

**Resolved:** 5 min everywhere; ADR 0014 and v1-parameters.md amended.

### C-05

**Size classes and relays.** ADR 0015 defines small and large messages by app payload (4 KiB, 128 KiB). Relays cannot see the payload size inside an encrypted container, yet must refuse to flood or hold large messages. The specification adds frame-size thresholds relays can check: 8,192 B and 139,264 B ([D-19](#d-19-record-and-frame-size-thresholds)).

**Resolved:** ADR 0015 amended: relays apply the frame-size thresholds of [D-19](#d-19-record-and-frame-size-thresholds).

### C-06

**Post-quantum first-message overhead.** ADR 0002 says +1,120 B per first or held message. 1,120 B is the X-Wing encapsulation alone; the HPKE AEAD adds a 16 B tag, so the seal adds 1,136 B. `IKhfs` itself adds its ML-KEM fields on top of `IK`.

**Resolved:** ADR 0002 and ADR 0015 amended: the seal adds 1,136 B.

### C-07

**Bearer fallback "without losing the session".** ADR 0009 decision 6 says a failed CoC channel "falls back to GATT without losing the session". Noise transport state cannot be moved safely after bytes may have been lost mid-record, and ADR 0002 rejects resumption. The specification reads "session" as routing and end-to-end state: the link handshake runs again on GATT, routing state is kept by NodeId, end-to-end sessions are unaffected, and in-flight frames are recovered by retries ([D-43](#d-43-bearer-switch)).

**Resolved:** ADR 0009 amended: CoC loss ends the link; GATT reconnects with a fresh handshake.

### C-08

**"Major" version.** ADR 0012 decision 6 rejects "a different major version", but the version byte has no major and minor parts. The specification treats each version byte value as distinct: peers select the highest common value; compatible additions use new types or non-critical TLVs without changing the byte (ADR 0019 decision 3).

**Resolved:** ADR 0012 amended: each version byte value is a distinct version.

### C-09

**GATT flow-control credits.** ADR 0009 decision 7 says the peripheral paces notification bursts "with credits or acknowledgments". If credits were exchanged, both sides would have to agree on a frame. The specification treats pacing as local: the peripheral paces its own notifications and no credit frame exists. If a wire mechanism is wanted, it needs a link-local frame type.

**Resolved:** ADR 0009 amended: pacing is local; there is no credit frame.

**Reversed 2026-11-16 by [D-47](#d-47-gatt-credit-frame):** the bake-off evidence (library rule R14) showed local pacing does not keep platform requests flowing, so the central grants `CREDIT`s.

### C-10

**Next identifier announced over the link.** v1-parameters.md (row "Identifier rotation inflation") assumes linked peers announce their next advertisement identifier over the link. No ADR decided it, and the first version of this specification told peers the new identifier only after the rotation. `NEIGHBOR_LIST` now carries the next identifier and is sent before each rotation ([link.md](link.md#neighbor-list)).

**Resolved:** `NEIGHBOR_LIST` carries the sender's next identifier ([D-24](#d-24-neighbor-list)).
