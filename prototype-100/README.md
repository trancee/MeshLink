# PROTOTYPE (ticket 100): peak queue depths in VirtualAir

Question: how deep do the radio event queue and the link inboxes get?
Instrumentation: `QueueDepths` in `VirtualAir.kt` (only radios whose events a node collects).

| Run | GATT inbox | CoC inbox | Radio events |
|---|---|---|---|
| Every `meshlink-testing` host test, honest peers | 16 | 32 | 8 |
| `densityTest` n50-medium + n100-high, seed 1 | 16 | - | 8 |
| `SecuredLinkTest` fake peer: 131,072 uncredited records | 10,200 | - | - |

Caveat: VirtualAir runs on one virtual-time thread. Device queues may be deeper (binder/CoreBluetooth threads).
