# Split the largest main files

Status: ready-for-agent
Type: AFK

Blocked by: 109

## Behavior

Shrink the ticket 109 exceptions list, main code first: `Links.kt` (1086), `DiagnosticEvent.kt`, `LinkFrame.kt`, `Noise.kt`, `SecuredEnd.kt`, `Post.kt`, `IosCoreBluetooth.kt`. Proposed `Links.kt` split: `LinkConnection.kt` (Link, Outgoing), `LinkInbound.kt` (Inbound), `BearerSwitch.kt` (Channels, ChannelOffer), `LinkAdmission.kt` (LinkAdmission, select, phy). Refactor only: behavior unchanged, tests green before and after.

## Acceptance criteria

- [ ] Listed main files under 500 lines and removed from the exceptions list.

## Proof commands

- `./gradlew check`

## Devices needed

None.
