# Bluetooth turning off mid-call fails the call instead of throwing

Status: done
Type: AFK

## Behavior

Android's `startScan`, `stopScan` and `startAdvertisingSet` throw `IllegalStateException` once the adapter is off (`BluetoothLeUtils.checkAdapterStateOn`); the radio calls them unguarded (CODEBASE_AUDIT A4). Turning Bluetooth off between the adapter check and the call crashes the caller. Now a start that throws fails as `RADIO_ERROR` (a deferred scan start reports `ScanFailed`) and a stop that throws still forgets the scan.

Not affected (AOSP `main`, checked 2026-12-02): `stopAdvertisingSet` and `BluetoothManager.openGattServer` log and return instead of throwing, so the audit's claim for them is false and they stay unguarded.

## Spec and ADR references

- ADR 0010; library rule R13.

## Acceptance criteria

- [x] Starting a scan or advertising set that throws fails with `RADIO_ERROR`; stopping a scan that throws returns normally (`AndroidRadioDiscoveryTest`).
- [x] A deferred scan start that throws reports `ScanFailed` (`AndroidRadioDiscoveryTest`).

## Proof commands

- `./gradlew :meshlink:testAndroidHostTest --tests '*AndroidRadioDiscoveryTest*'`

## Docs to update

None.

## Devices needed

None.
