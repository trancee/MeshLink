package ch.trancee.meshlink.internal

import kotlinx.coroutines.delay

/**
 * Spec `handshake-neighbor-interval` on both ends of a link handshake (D-20, D-73): a responder
 * answers one new handshake per remote address per interval, and an initiator sends one message 1
 * per remote address per interval, so the responder never drops it. Not thread-safe; the node calls
 * it on its serial dispatcher.
 */
internal class NeighborInterval(
    private val clock: Clock,
) {
    // When each remote address last started a handshake this node answered, monotonic milliseconds.
    private val answered = mutableMapOf<PeerHandle, Long>()

    // When each remote address would next answer a handshake from this node, monotonic milliseconds.
    private val paced = mutableMapOf<PeerHandle, Long>()

    /** Whether this node answered a handshake from [handle] within the interval. */
    fun recent(handle: PeerHandle): Boolean {
        val now = clock.monotonicMillis()
        answered.entries.removeAll { now - it.value >= INTERVAL_MILLIS }
        return handle in answered
    }

    /** Notes that this node answers a new handshake from [handle] now. */
    fun answering(handle: PeerHandle) {
        answered[handle] = clock.monotonicMillis()
    }

    /** Waits until [handle] would answer a new handshake from this node. */
    suspend fun pace(handle: PeerHandle) {
        val wait = (paced[handle] ?: 0L) - clock.monotonicMillis()
        if (wait > 0) delay(wait)
    }

    /** Notes that this node sent [handle] a message 1 now, for [pace]. */
    fun initiated(handle: PeerHandle) {
        val now = clock.monotonicMillis()
        paced.entries.removeAll { it.value <= now }
        paced[handle] = now + INTERVAL_MILLIS
    }

    private companion object {
        /** Spec `handshake-neighbor-interval`. */
        const val INTERVAL_MILLIS = 2_000L
    }
}
