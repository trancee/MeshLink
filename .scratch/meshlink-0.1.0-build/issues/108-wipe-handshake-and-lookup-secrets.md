# Wipe handshake, HPKE and lookup secrets (S12)

Status: ready-for-agent
Type: AFK

## Behavior

ADR 0023 best-effort wiping, gaps found 2026-12-03:

- `FirstMessages.read` never destroys the responder handshake (success or failure); the initiator's ephemeral X25519 and ML-KEM secrets (`FirstMessages.kt:139, 256-263`) are never zeroed; the probe handshake is not destroyed; `Opening` has no `destroy`.
- `HpkeContext` has no `destroy`; `Derivations.kdf` PRK and `LookupSeal` shared secret are not wiped.
- `Lookups.forget` drops `Attempt.key` unwiped; `Lookups.reply` never wipes its ephemeral key.
- `Post.end` leaves `Firsts.outstanding` keys.

## Acceptance criteria

- [ ] Tests observe the wiped buffers (pattern of ticket 98) on each path, red before the fix.
- [ ] ADR 0023 lists the covered owners.

## Proof commands

- `./gradlew :meshlink-core:jvmTest :meshlink:testAndroidHostTest`

## Devices needed

None.
