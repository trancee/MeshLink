# One definition per wire constant and shared helper

Status: done
Type: AFK

## Behavior

D3 and O9 findings 2026-12-03:

- TLV type constants duplicated in `Content.kt`, `UnsecuredMessaging.kt:207-212`, `FirstMessages.kt:228-229`; `PROTOCOL_VERSION` in `FirstMessages.kt` and `LinkPolicy.kt`; `MESSAGE_ID = 12` in 8 files; validity max twice in `IdentityCertificate.kt`.
- Epoch-window tag cache duplicated in `Discovery`, `Conversation`, `UnsecuredMessaging`, `FirstMessages`.
- Run-scope lifecycle duplicated in `Outbox`, `Broadcasts`, `Lookups`, `Receipts`, `Reads`; batch-with-flush duplicated in `Receipts`/`Reads`.
- `Router` uses an identity-compared empty list `LIMITED` as a sentinel; return a sealed result.
- Stale comments citing done tickets as future work: `Scanner.kt:81, 369`, `Proximities.kt:141`, `AppleRadio.kt:67`.
- `VirtualAir` link `write` loops forever when `attMtu <= ATT_HEADER`; reject such MTUs at construction.

## Acceptance criteria

- [x] Each constant defined once (TLVs from `tlv-types.json` placements); grep shows one definition.
- [x] Refactor only; tests green.

## Proof commands

- `./gradlew check`

## Devices needed

None.

## Outcome

- One definition per shared meaning: `Protocol` (version, clock skew, `message_id` and `k` lengths), `CryptoProvider` companion (Ed25519, SHA-256, AEAD, ML-KEM-768, X-Wing sizes; libsodium bindings import them), `Content` (all end-to-end TLV types, `READ_RECEIPT_REQUESTED` included), `Derivations.ROUTING_TAG_LENGTH`, `Advertisement.MESH_TAG_LENGTH`, `RadioStream.READ_BUFFER_BYTES`, `LinkFrame.Shuffle.ENTRIES_MAX`, `BYTE_MASK`/`U16_MAX` in `Decoded.kt`, `Byte.SIZE_BITS` from the standard library, `Clock.MILLIS_PER_SECOND`, and the conversation direction bytes in `Conversation.kt` (a first message's reply tag is `RESPONDER_TO_INITIATOR`). `IdentityCertificate.VALIDITY_MAX` derives from `VALIDITY_MAX_SECONDS`.
- Kept apart on purpose: values that only coincide (byte offsets such as `EXPIRY_AT`/`HOP_LIMIT`, `e2e-opened-messages` vs `read-tracking` 1,000, the various `CAPACITY` spec limits, BLAKE2b output length in `Derivations`), and test constants, which stay independent oracles.
- Shared helpers: `EpochWindowTags` (Discovery, Conversation, UnsecuredMessaging, FirstMessages), `RunScope` (Outbox, Broadcasts, Lookups, Receipts, Reads), `Batches` (Receipts, Reads).
- `Router` relays through a private sealed `Relay` (`Dropped`, `Limited`, `To`). `VirtualAir.radio` requires `maxAttMtu > 3` (new `VirtualAirRadioTest`, red first; `VirtualAirTest` is over the D9 limit and may not grow).
- Stale comments: `Scanner.kt` (ADR 0020 decision 7; ADR 0010 amendment to decision 5), `Proximities.kt` (ADR 0007), `AppleRadio.kt` (ADR 0009 decision 3).
