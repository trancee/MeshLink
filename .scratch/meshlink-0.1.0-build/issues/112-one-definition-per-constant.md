# One definition per wire constant and shared helper

Status: ready-for-agent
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

- [ ] Each constant defined once (TLVs from `tlv-types.json` placements); grep shows one definition.
- [ ] Refactor only; tests green.

## Proof commands

- `./gradlew check`

## Devices needed

None.
