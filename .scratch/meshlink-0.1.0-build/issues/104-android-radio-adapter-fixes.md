# Android radio adapter: PHY reads, service registration, Bluetooth-off thread, late channels

Status: done
Type: AFK

## Behavior

Code quality review 2026-12-03 (verified against source):

1. **R6:** `GattCentralLink.establish` calls `gatt.readPhy()` and `GattServerHost.subscribe` calls `server.readPhy(device)` even when the adapter lacks LE 2M. Library rule R6 says skip PHY calls then (the P10 lite stack crashed on them). Both calls go behind `supportsLe2MPhy`; without it a link reports no PHY until `onPhyUpdate` names one.
2. **C12:** `GattServerHost.open` ignores the Boolean from `server.addService(service)`. A `false` closes the server and fails `serve` like a null `openGattServer`.
3. **Q13:** `AndroidRequirements.onReceive` calls `AndroidRadio.bluetoothOff()` on the main thread, racing `GattServerHost.serve`/`retryOpen` (`served`, `opening`). A server opened between `close` reading and clearing `served` stays open after Bluetooth turns off. `serve`, `close` and the retries hold one lock.
4. **Q14:** `CocListener.accept` adds a channel accepted after `close()` to `accepted` and emits it; it closes such a channel instead.

## Acceptance criteria

- [x] Robolectric tests: no `readPhy` call without 2M support (central and peripheral); an `addService` refusal closes the server and retries; `bluetoothOff` racing two serving threads leaves no server open; a channel accepted while Bluetooth turns off is closed, not emitted. Each red before the fix (the race test failed 3 of 3 runs on the old code).
- [x] ADR 0009 decision "Send PHY commands (`setPreferredPhy`, `readPhy`) only when the phone reports 2M support" already covers both roles.

## Proof commands

- `./gradlew :meshlink:testAndroidHostTest`

## Devices needed

None (device lab confirms in ticket 62).
