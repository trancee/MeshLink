package ch.trancee.meshlink.internal

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The L2CAP CoC channels an [AppleCentralLink] opens to its [peripheral] (library rules R1 and
 * R2), one open at a time. CoreBluetooth never times out `openL2CAPChannel`, so [open] gives up
 * after [CONNECT_TIMEOUT_MILLIS]. A channel that opens late, as the link closes, or without a
 * waiter to claim it is closed. [close] closes them all with the link. Each closed channel goes to [retired].
 */
internal class AppleChannelOpener(
    private val bluetooth: CoreBluetooth,
    private val peripheral: CoreBluetoothPeripheral,
    private val retired: RetiredChannels,
) {
    private val opening = Mutex()
    private var pending: AppleChannelRequest<CoreBluetoothChannel>? = null
    private val open = mutableSetOf<AppleChannel>()
    private var closed = false

    /** Opens a channel to [psm]: [RadioFailure.LINK_CLOSED] once the link closed, else [RadioFailure.RADIO_ERROR]. */
    suspend fun open(psm: Int): RadioResult<RadioStream> =
        opening.withLock {
            val channel = if (closed) null else request(psm)
            when {
                closed -> {
                    closeUnclaimed(channel)
                    RadioResult.Failed(RadioFailure.LINK_CLOSED)
                }

                channel == null -> {
                    RadioResult.Failed(RadioFailure.RADIO_ERROR)
                }

                else -> {
                    val stream =
                        AppleChannel(ApplePeer(peripheral), channel) {
                            open -= it
                            retired.retire(channel)
                        }
                    open += stream
                    RadioResult.Ok(stream)
                }
            }
        }

    /** `didOpen` an L2CAP channel, or null on an error; a channel nobody waits for is closed. */
    fun opened(channel: CoreBluetoothChannel?) {
        if (channel != null) retired.received()
        val waiting = pending
        if (waiting == null || !waiting.complete(channel)) closeUnclaimed(channel)
    }

    /** The link closed: fails a pending [open] and closes every channel. */
    fun close() {
        closed = true
        pending?.complete(null)
        open.toList().forEach { it.disconnect() }
    }

    private suspend fun request(psm: Int): CoreBluetoothChannel? {
        val answer = AppleChannelRequest<CoreBluetoothChannel>()
        pending = answer
        try {
            bluetooth.openChannel(peripheral, psm)
            withTimeoutOrNull(CONNECT_TIMEOUT_MILLIS) { answer.await() } ?: return null
            currentCoroutineContext().ensureActive()
            return answer.take()
        } finally {
            pending = null
            closeUnclaimed(answer.take())
        }
    }

    private fun closeUnclaimed(channel: CoreBluetoothChannel?) {
        channel?.let(retired::close)
    }
}
