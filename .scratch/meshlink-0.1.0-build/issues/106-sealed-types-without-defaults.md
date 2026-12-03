# Sealed results and frames: no default branches, no unchecked casts

Status: done
Type: AFK

## Behavior

Q10 and S2 (verified 2026-12-03):

- Default branches over sealed types: `Floods.kt:101` (`else` treated as PRUNE), `Scanner.kt:431` (`else` with `as RadioEvent.AdvertisingFailed`), `Links.kt` `accept` (`else -> {}`), `Content.kt:283-288`.
- Unchecked casts on `NoiseResult.Ok`: `LinkCipher.kt:62` (throws after `destroy`), `Conversation.kt:47`, `FirstMessages.kt:214`, `LinkHandshake.kt:36,108,120,131`; `as Opening` in `FirstMessages.kt:78` and `SecuredEnd.kt:195`.

Every `when` over a sealed type lists its variants; every `NoiseResult` failure becomes the caller's typed failure (link close reason, handshake failure, dropped message), never `ClassCastException`.

## Acceptance criteria

- [x] Tests: sealing on a destroyed `LinkCipher` returns a failure (`LinkCipherTest.aCipherWhoseTransportClosedUnderItSealsNothing`, red with `ClassCastException`). Correction: `seal` already checked `destroyed`; the bug is a race, `Links.release()` destroys the cipher outside the `writing` lock, so a writer past the check reached `encrypt` -> `Failed` -> cast. The test closes the transport directly.
- [x] Owner decision A (2026-12-03): a failure that can happen stays typed; a step that cannot fail on valid inputs names its invariant. `NoiseResult.expect(invariant)` throws `IllegalStateException` naming the broken invariant (message 1 and 3 writes, `split`, the IK `session()`); `Draft.sealedBy()` and `Draft.opening()` replace the `Opening` casts. Typed: read failures, a closed transport, a bad certificate, the responder's message 2 write (`ee`/`ekem1`) and the post-quantum IK answer write (`ekem1`, `aPostQuantumFirstMessageWhoseKemKeyCannotBeEncapsulatedToGetsNoAnswerAndIsDropped`). Tests: `InvariantTest` (core), `LinkCipherTest.aCipherWhoseTransportClosedUnderItSealsNothingWhenItsKeyIsDueARekey`, `PlaintextTest.aDeliveryReceiptHasNoPlacementForAContainerKindItCannotDecodeWith`.
- [x] Sealed sub-interfaces `RadioEvent.Failure`, `RadioEvent.LinkEvent` and `LinkFrame.Plumtree` replace the default branches (`Links.accept` takes a `LinkEvent`); `Placement.delivery` throws `IllegalArgumentException` on an unknown kind.
- [x] `GattServerHost.retryOpen` checks `ensureActive()` under the lock, so a Bluetooth-off cancel neither reopens the server nor emits `ServeFailed`.
- [x] No `as NoiseResult.Ok` / `as Opening` / `as RadioEvent.` left in main code (grep).

## Proof commands

- `./gradlew :meshlink-core:testAndroidHostTest :meshlink-crypto-sodium:testAndroidHostTest :meshlink:testAndroidHostTest` (there is no `jvmTest`)

## Devices needed

None.
