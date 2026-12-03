# A GATT answer completes only the request it belongs to

Status: done
Type: AFK

## Behavior

`GattExchange` (Android) and `AppleRequests` (iOS) complete whatever request is pending, whichever callback answers (CODEBASE_AUDIT A1, I4). A late callback for a cancelled or abandoned request, an unsolicited `onMtuChanged` (Android 14 negotiates the MTU itself), or the server's `onNotificationSent` for another central can therefore complete the wrong request. Each request now names its operation and owner; an answer for another operation or owner is ignored. The pending request is cleared in `finally`, so cancellation leaves none behind.

## Spec and ADR references

- ADR 0010; library rules R12 and R14.

## Acceptance criteria

- [x] An answer for another operation leaves the pending request waiting (`GattExchangeTest`, `AppleRadioCentralTest`).
- [x] A cancelled request leaves nothing pending; its late answer completes no later request.
- [x] The server's `onNotificationSent` from another central leaves a notification waiting (`AndroidRadioServerTest`).
- [x] An unsolicited `onMtuChanged` during service discovery doesn't complete discovery; a successful one still updates the link's MTU.

## Proof commands

- `./gradlew :meshlink:testAndroidHostTest :meshlink:iosSimulatorArm64Test`

## Docs to update

KDoc of `GattExchange` and `AppleRequests`.

## Devices needed

None; ticket 33 exercises it on phones.
