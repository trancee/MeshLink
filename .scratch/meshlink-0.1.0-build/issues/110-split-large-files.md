# Split the largest main files

Status: done
Type: AFK

Blocked by: 109

## Behavior

Shrink the ticket 109 exceptions list, main code first: `Links.kt` (1086), `DiagnosticEvent.kt`, `LinkFrame.kt`, `Noise.kt`, `SecuredEnd.kt`, `Post.kt`, `IosCoreBluetooth.kt`. Proposed `Links.kt` split: `LinkConnection.kt` (Link, Outgoing), `LinkInbound.kt` (Inbound), `BearerSwitch.kt` (Channels, ChannelOffer), `LinkAdmission.kt` (LinkAdmission, select, phy). Refactor only: behavior unchanged, tests green before and after.

## Acceptance criteria

- [x] Listed main files under 500 lines and removed from the exceptions list.

## Proof commands

- `./gradlew check`

## Devices needed

None.

## Outcome

- Owner decision 2026-12-04: `DiagnosticEvent.kt` and `LinkFrame.kt` keep their nested sealed hierarchies (`DiagnosticEvent.X`, `LinkFrame.X`) and stay listed for good, with the reason commented above each entry. `PeerReference` and `LinkReference` moved to `DiagnosticReferences.kt`.
- `Links.kt` (1,084 lines) split into `Links.kt`, `LinkConnection.kt` (`LinkConnection`, was `Link`; `OutgoingStream`, was `Outgoing`, renamed beside `SecuredEnd.kt`'s `Outgoing`), `LinkInbound.kt` (`LinkInbound` with the `LinkHost` interface `Links` implements privately), `BearerChannels.kt` (`BearerChannels`, `ChannelOffer`) and `LinkAdmission.kt` (`LinkAdmission`, `select`); `phy` went to `LinkConnection.kt`.
- `Noise.kt` keeps the public types and an internal `Noise` object for the shared values; `NoiseHandshake.kt` and `NoiseTransport.kt` hold the state machines. `KeyRing.kt`, `Mail.kt` and `IosCoreBluetoothDelegates.kt` (listed in `config/thin-adapters.txt`) came out of `SecuredEnd.kt`, `Post.kt` and `IosCoreBluetooth.kt`.
- Not in scope: `VirtualAir.kt` (testing main) and `meshlink_sodium_jni.c` stay listed. `SecuredEnd.kt` and `KeyRing.kt` each define `MILLIS_PER_SECOND`, as 18 other files do; ticket 112 consolidates them.
