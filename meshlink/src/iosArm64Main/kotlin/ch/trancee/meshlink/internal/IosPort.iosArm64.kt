package ch.trancee.meshlink.internal

import platform.darwin.dispatch_queue_create
import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi

/**
 * CoreBluetooth on one serial queue, which the node's dispatcher runs on too. The radio frees its
 * closed L2CAP channels with a full garbage collection when its session ends.
 */
@OptIn(NativeRuntimeApi::class)
internal actual fun iosPort(): PlatformPort {
    val queue = dispatch_queue_create("ch.trancee.meshlink.bluetooth", null)
    val bluetooth = IosCoreBluetooth(queue)
    val dispatcher = QueueDispatcher(queue)
    return ApplePlatformPort(
        AppleRadio(bluetooth, GC::collect),
        IosKeychain(),
        dispatcher,
        iosVersion(),
        IosAppLifecycle(),
        IosOsLog(),
    )
}
