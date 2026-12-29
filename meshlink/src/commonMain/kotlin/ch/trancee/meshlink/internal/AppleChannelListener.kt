package ch.trancee.meshlink.internal

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The L2CAP CoC listener of [AppleRadio]'s peripheral side (library rules R1 and R2): [listen]
 * publishes one unencrypted channel and waits for its PSM. Each channel a central opens arrives as
 * [RadioEvent.ChannelOpened] with the peer of that central's GATT link, an [AppleCentralPeer].
 * CoreBluetooth ignores a publish while the peripheral manager in [managerState] isn't powered on,
 * so [listen] fails at once then. Bluetooth turning off fails a pending [listen] and closes the
 * accepted channels, but the manager keeps its published PSMs (ticket 137): the next publish, or a
 * [stop] once powered on, unpublishes them, since a central dialing a kept PSM's successor is refused.
 * A published PSM that a cancelled waiter never claims is unpublished.
 * Each closed channel goes to [retired].
 */
internal class AppleChannelListener(
    private val bluetooth: CoreBluetooth,
    private val managerState: StateFlow<Long?>,
    private val retired: RetiredChannels,
    private val emit: (RadioEvent) -> Unit,
) : ChannelListenerEvents {
    private val publishing = Mutex()
    private var pending: AppleChannelRequest<Int>? = null
    private var psm: Int? = null
    private val accepted = mutableSetOf<AppleChannel>()
    private val publishedPsms = mutableSetOf<Int>()
    private val keptPsms = mutableSetOf<Int>()

    /** The PSMs CoreBluetooth published and this listener has not withdrawn, for the lab (ticket 137). */
    val published: Int get() = publishedPsms.size

    /** Publishes the channel unless it is published; its PSM, or [RadioFailure.RADIO_ERROR]. */
    suspend fun listen(): RadioResult<Int> =
        publishing.withLock {
            val published = psm ?: publish()
            psm = published
            published?.let { RadioResult.Ok(it) } ?: RadioResult.Failed(RadioFailure.RADIO_ERROR)
        }

    /** Unpublishes the channel, if it is published; accepted channels stay open. */
    fun stop() {
        unpublish(psm)
        psm = null
        unpublishKept()
    }

    /** The peripheral manager is off: its channel and connections are gone. */
    fun powerLost() {
        keptPsms += publishedPsms
        psm = null
        publishedPsms.clear()
        pending?.take()
        pending?.complete(null)
        accepted.toList().forEach { it.disconnect() }
    }

    override fun channelPublished(psm: Int?) {
        psm?.let { publishedPsms += it }
        val waiting = pending
        if (waiting != null) {
            waiting.complete(psm)
        } else {
            unpublish(psm)
        }
    }

    override fun channelOpened(channel: CoreBluetoothChannel?) {
        if (channel != null) {
            retired.received()
            val stream =
                AppleChannel(AppleCentralPeer(channel.peerId), channel) {
                    accepted -= it
                    retired.retire(channel)
                }
            accepted += stream
            emit(RadioEvent.ChannelOpened(stream))
        }
    }

    /** Publishes the channel and waits for its PSM; null if it failed. */
    private suspend fun publish(): Int? {
        if (managerState.value != CoreBluetoothState.POWERED_ON) return null
        unpublishKept()
        val answer = AppleChannelRequest<Int>()
        pending = answer
        try {
            bluetooth.publishChannel()
            answer.await()
            currentCoroutineContext().ensureActive()
            return answer.take()
        } finally {
            pending = null
            unpublish(answer.take())
        }
    }

    /** CoreBluetooth ignores an unpublish while the manager isn't powered on. */
    private fun unpublishKept() {
        if (managerState.value == CoreBluetoothState.POWERED_ON) {
            keptPsms.forEach { bluetooth.unpublishChannel(it) }
            keptPsms.clear()
        }
    }

    private fun unpublish(psm: Int?) {
        if (psm != null) {
            bluetooth.unpublishChannel(psm)
            publishedPsms -= psm
        }
    }
}
