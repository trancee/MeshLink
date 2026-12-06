package ch.trancee.meshlink.internal

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * A GATT link's ordered byte stream, either end: [write] cuts the bytes into chunks of at most
 * [RadioPort.chunkMax] and [send]s them in order; [receive] queues the peer's chunks on [incoming]. A chunk
 * that fails to send, or an MTU without room for one, breaks the stream, so the link disconnects.
 */
internal abstract class StreamLink(
    override val peer: PeerHandle,
) : RadioLink {
    private val inbox = StreamInbox()
    private val closing = MutableStateFlow(false)

    /** Whether the link has closed. */
    val isClosed: Boolean get() = closing.value

    override val incoming: Flow<ByteArray> = inbox.incoming

    final override var platformCode: Int? = null
        private set

    override suspend fun write(bytes: ByteArray): RadioResult<Unit> {
        val size = RadioPort.chunkMax(attMtu)
        val sent = !isClosed && size > 0 && chunks(bytes, size).all { send(it) }
        if (!sent) disconnect()
        return if (sent) RadioResult.Ok(Unit) else RadioResult.Failed(RadioFailure.LINK_CLOSED)
    }

    private fun chunks(
        bytes: ByteArray,
        size: Int,
    ): List<ByteArray> = (bytes.indices step size).map { bytes.copyOfRange(it, minOf(it + size, bytes.size)) }

    override fun disconnect() {
        if (!isClosed) release()
        close()
    }

    /**
     * Queues the peer's next [chunk] on [incoming]; dropped once the link has closed. A chunk past
     * [RadioStream.INCOMING_CAPACITY] unread ones fails [incoming] with [StreamOverflowException].
     */
    fun receive(chunk: ByteArray) {
        inbox.offer(chunk)
    }

    /**
     * Closes the link at this end, once: records [platformCode], the platform's status if the
     * platform ended the connection, then completes [incoming] and calls [closed].
     */
    fun close(platformCode: Int? = null) {
        if (closing.compareAndSet(false, true)) {
            this.platformCode = platformCode
            inbox.close()
            closed()
        }
    }

    /** Sends one [chunk] and waits until the stack took it; false if it did not. */
    protected abstract suspend fun send(chunk: ByteArray): Boolean

    /** Asks the stack to end the connection; [disconnect] calls it before [close]. */
    protected abstract fun release()

    /** Called once when the link closes, whichever side closed it. */
    protected abstract fun closed()
}
