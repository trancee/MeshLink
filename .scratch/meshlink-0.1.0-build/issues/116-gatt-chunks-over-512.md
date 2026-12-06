# GATT chunks never exceed the largest attribute value

Status: done
Type: AFK

## Behavior

Ticket 26's open-mesh run on pixel6 + nothing2 with the `pq` profile: nothing2 ended with `IllegalArgumentException: value should not be longer than max length of an attribute value` from `BluetoothGatt.writeCharacteristic`, during the link handshake. `StreamLink.write` and `Credits.write` cut the stream into chunks of ATT MTU − 3 bytes: 514 at the requested MTU of 517. The Bluetooth Core Specification caps an attribute value at 512 B (Vol 3, Part F, 3.2.9), and Android 13+ throws above it. Classical handshake messages fit in one chunk; post-quantum ones don't.

Fix: a chunk is at most `min(ATT MTU − 3, 512)` bytes (`RadioPort.chunkMax`), for GATT link writes, credited notifications and VirtualAir.

## Spec and ADR references

- `docs/spec/link.md` "Links" and "Flow control"; new limit `attribute-value-max`.
- ADR 0009 amendment of 2026-12-06.

## Acceptance criteria

- [x] `StreamLinkTest`: at MTU 517 a 1,100-byte write leaves as 512, 512 and 76 bytes; red before the fix with 514, 514, 72.
- [x] Credited notifications take one credit per chunk of at most 512 bytes.
- [x] VirtualAir carries a 2 KiB stream in order at MTU 517 in chunks of at most 512 bytes.

## Proof commands

- `./gradlew :meshlink:testAndroidHostTest --tests '*StreamLinkTest*'`
- `./gradlew check`

## Docs to update

`docs/spec/link.md`, `docs/spec/data/limits.json`, ADR 0009, `CHANGELOG.md`.

## Devices needed

None for this fix; ticket 26 re-runs its `pq` pairs as the device proof.
