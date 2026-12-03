# The GATT server answers descriptor reads and ends a link on unsubscribe

Status: done
Type: AFK

## Behavior

`GattServerHost` has no `onDescriptorReadRequest`, so a central reading the CCCD waits for the ATT timeout; a CCCD disable is ignored, so the link keeps notifying a central that unsubscribed (CODEBASE_AUDIT A2). iOS already ends the link on `didUnsubscribeFrom`. Now a CCCD read answers the central's subscription state, another descriptor read is refused, and a CCCD disable closes that central's link. Write callbacks accept a null `value`.

## Spec and ADR references

- ADR 0010; spec [discovery.md](../../../docs/spec/discovery.md) "The central reads the capability record first, then enables notifications".

## Acceptance criteria

- [x] A CCCD read answers enabled or disabled; another descriptor read is refused (`AndroidRadioServerTest`).
- [x] Disabling notifications closes the central's link once.
- [x] A write request with a null value is answered and delivers nothing.

## Proof commands

- `./gradlew :meshlink:testAndroidHostTest --tests '*AndroidRadioServerTest*'`

## Docs to update

KDoc of `GattServerHost`.

## Devices needed

None.
