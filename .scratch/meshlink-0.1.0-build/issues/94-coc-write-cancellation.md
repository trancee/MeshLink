# Cancelling a CoC write closes the channel

Status: done
Type: AFK

## Behavior

`CocChannel.write` runs the blocking socket write with `withContext(io)`, so cancelling the writer doesn't abort a stalled write; only another `disconnect` does (CODEBASE_AUDIT A3). The write now goes through `blocking {}`, like connect and read: cancelling the writer closes the channel, which aborts the write. A half-written frame can't be resumed, so closing is the only safe end. `getInputStream` needs no guard: AOSP `BluetoothSocket.getInputStream` returns a field and never throws (checked 2026-12-02).

## Spec and ADR references

- Spec "Bearer switch"; library rule R2; ADR 0009.

## Acceptance criteria

- [x] Cancelling a blocked write closes the channel and reports it closed (`AndroidRadioChannelTest`).

## Proof commands

- `./gradlew :meshlink:testAndroidHostTest --tests '*AndroidRadioChannelTest*'`

## Docs to update

KDoc of `CocChannel`.

## Devices needed

None.
