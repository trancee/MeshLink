# An Android central gives up a connection attempt the stack never answers

Status: done
Type: AFK

## Behavior

Found in ticket 62 (run `r62c-dm-cl-p10lite-ip12mini-2`; the same pair failed in every attempt that day). On the Huawei P10 lite (Android 8), `connectGatt` sometimes reaches the Bluetooth process and throws there: `ConcurrentModificationException` in Huawei's `BluetoothFreeze.setBleConnectItemAddress`, called from `GattService.clientConnect`. The binder swallows the exception (`Uncaught remote exception`), so the app gets neither an error nor a connection callback. The logcat showed it 5 times that day. `GattCentralLink` had no timeout of its own and relied on the stack ending a stuck attempt with status 147 after about 30 s. The connect waited for the whole 60 s run, and the node dialed no one else: "no peer linked".

Fix (owner decision A): a connection attempt that gets no callback within `CONNECT_TIMEOUT_MILLIS` (30 s, the same bound as the iOS central, ADR 0009 decision 4) fails as `RadioFailure.TRANSIENT` with no platform code. The link closes its client, and the core retries as for status 133 and 147. The constant moves from `AppleCentralLink` to one shared definition.

## Acceptance criteria

- [x] `AndroidRadioConnectTimeoutTest.aConnectionTheStackNeverAnswersFailsTransientlyAfterTheTimeoutAndClosesTheClient` (API 26 and 37): still waiting at 30 s − 1 ms, then `TRANSIENT` with no platform code, client closed, no radio event. Red before the fix (`Expected value to be true.`).
- [ ] Ticket 62 reruns the whole matrix at the fixed commit.

## Proof commands

- `./gradlew :meshlink:testAndroidHostTest --tests '*AndroidRadioConnectTimeoutTest*'`

## Docs to update

ADR 0009 (amendment), `CHANGELOG.md` (Fixed), `docs/agents/lessons.md` (Device lab).
