# `stop()` hangs when the Bluetooth stack never answers a GATT request

Status: needs-triage
Type: AFK

## Behavior

Found in ticket 61 on `xcover4` (Android 9) with a wedged Bluetooth stack: `MeshLink.stop()` never returned, and the lab app stayed alive until `lab.py` force-stopped it. A JDWP thread dump showed every thread idle, so a coroutine was suspended, not blocked: `stop()` → `halt` → `watcher.cancelAndJoin()` waited forever. An instrumented build showed a GATT write waiting 44 s for its callback.

Cause in the source:

- `GattExchange.request` (`meshlink/src/androidMain/.../internal/GattExchange.kt`) awaits `request.reply` with no deadline. Only a callback, `close` or the owner abandoning the request completes it.
- `Links` closes each link with `withContext(NonCancellable) { connection.close(CloseReason.SHUTTING_DOWN) }` (`meshlink/src/commonMain/.../internal/Links.kt`). The close path writes through the exchange, so cancellation can't interrupt the wait.

A wedged stack (`dumpsys bluetooth_manager`: `appIf: 0` pending registrations, leaked scanner registrations, the GATT server re-registering every 10 s) never sends the callback. After a reboot the same run halted in 0.1 s.

## Questions for triage

1. Bound every GATT request wait (the Android supervision timeout is at most 32 s; a request deadline sits above it), or bound only the shutdown close?
2. Should a timed-out request close the link with `ConnectionLost` and a diagnostic code?

## Acceptance (draft)

- A Robolectric or fake-exchange test where the stack never answers: `stop()` returns within the bound, red before the fix.
- `docs/troubleshooting/` notes the wedged-stack symptom and the reboot fix.
