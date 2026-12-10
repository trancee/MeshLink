package ch.trancee.meshlink.internal

import ch.trancee.meshlink.MeshLinkException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update

/**
 * The send-queue cap on unwritten payload bytes and unfinished message count (ADR 0007 amendment,
 * Constitution Q15). A reservation is refused while the reserved bytes reach [LIMIT] or the count
 * reaches [COUNT_LIMIT], so bytes may overshoot [LIMIT] by one message. Thread-safe.
 */
internal class Capacity {
    private val state = MutableStateFlow(State())

    /** Counts one message of [bytes] against the caps; refuses while either cap is reached. */
    fun reserve(bytes: Int): Boolean =
        state.getAndUpdate { if (it.hasRoom) it.copy(bytes = it.bytes + bytes, count = it.count + 1) else it }.hasRoom

    /** Returns once the queue has room, or throws [MeshLinkException.Closed] if [close] ran. */
    suspend fun await() {
        if (state.first { it.hasRoom || it.closed }.closed) throw MeshLinkException.Closed()
    }

    /** Frees one message of [bytes] reserved earlier. */
    fun release(bytes: Int) {
        state.update { it.copy(bytes = it.bytes - bytes, count = it.count - 1) }
    }

    /** Wakes any [await]ing caller with [MeshLinkException.Closed]. */
    fun close() {
        state.update { it.copy(closed = true) }
    }

    private data class State(
        val bytes: Long = 0L,
        val count: Int = 0,
        val closed: Boolean = false,
    ) {
        val hasRoom: Boolean get() = bytes < LIMIT && count < COUNT_LIMIT
    }

    companion object {
        /** The cap on unwritten payload bytes. */
        const val LIMIT: Long = 1_048_576

        /** The cap on unfinished messages in flight, bounding zero-byte sends (Q15). */
        const val COUNT_LIMIT: Int = 1_024
    }
}
