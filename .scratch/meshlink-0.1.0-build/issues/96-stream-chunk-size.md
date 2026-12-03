# A link without room for a chunk fails its write

Status: done
Type: AFK

## Behavior

`StreamLink.write` cuts bytes with `step (attMtu - 3)`; an MTU of 3 or less throws `IllegalArgumentException` (CODEBASE_AUDIT I2). On iOS `attMtu` comes from `maximumWriteValueLength` and `maximumUpdateValueLength`, which Apple doesn't promise are positive. Such a link now fails the write as closed and disconnects, as a failed chunk does. The audit's extra mutex isn't needed: `Links` already serializes writes per link (`Links.kt` `writing`).

## Spec and ADR references

- ADR 0010.

## Acceptance criteria

- [x] A link whose write length is 0 fails the write with `LINK_CLOSED` and disconnects (`AppleRadioCentralTest`).

## Proof commands

- `./gradlew :meshlink:testAndroidHostTest --tests '*AppleRadioCentralTest*'`

## Docs to update

KDoc of `StreamLink`.

## Devices needed

None.
