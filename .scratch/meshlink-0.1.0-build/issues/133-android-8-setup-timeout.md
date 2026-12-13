# An Android 8 connect waits 30 s for a setup callback its stack dropped

Status: done
Type: AFK

## Behavior

Found in the ticket 62 diagnosis loop (`d62b-*`, 32 `direct-message` runs of 60 s). 3 of the 16 HUAWEI P10 lite (Android 8) to iPhone 12 mini runs failed: no link, or a link too late for the read receipt. Each failed run's P10 lite logcat shows `GattService` logging `configureMTU() - No connection for` a link it had just reported connected. Android 8 had dropped the new link from its connection map (D-82's symptom, at setup), so no MTU callback came and the attempt waited the full 30 s `negotiate-timeout` (D-80). In `d62b-7` the MTU answer came under another address instead (D-80's case).

Owner decision A (2026-12-13, D-87): on Android before 9, the MTU exchange and service discovery each wait at most `legacy-negotiate-answer-timeout` (5 s); then the attempt fails as transient and the central dials again.

The other connect faults in the same logs stay external and are not changed here:

- a `ConcurrentModificationException` in Huawei's `BluetoothFreeze.setBleConnectItemAddress` inside `GattService.clientConnect`: the connection never starts, the 8 s connect bound (D-78) ends it, and the retry covers it;
- an empty service discovery (`onSearchComplete` 4 ms after the MTU answer) ending as `CapabilityMissing`, seen once.

## Acceptance criteria

- [x] `AndroidRadioConnectTimeoutTest.anAndroid8LinkWhoseMtuExchangeIsNeverAnsweredFailsAsTransientAfterTheLegacyNegotiationTimeout` and `anAndroid8LinkWhoseServiceDiscoveryIsNeverAnsweredFailsAsTransientAfterTheLegacyNegotiationTimeout` (API 26): red before (still pending at 5 s), green after; the D-80 tests run on API 37 and still wait 30 s.
- [x] D-87, `link.md` limit, `limits.json`, ADR 0009 amendment (version 24), CHANGELOG.
- [x] Device check: the ticket 62 diagnosis loop for P10 lite and iPhone 12 mini, rerun after the merge (recorded in ticket 62). `d62c` at `ddd8821b`: 16 of 16 `p10lite`–`ip12mini` runs passed (3 of 16 failed in `d62b`).
