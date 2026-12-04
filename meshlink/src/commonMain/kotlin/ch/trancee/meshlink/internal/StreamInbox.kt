package ch.trancee.meshlink.internal

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * A [RadioStream]'s unread chunks, at most [RadioStream.INCOMING_CAPACITY] (Constitution Q15). A
 * chunk past the bound breaks the ordered stream: [incoming] fails with [StreamOverflowException]
 * after the held chunks, and later chunks are dropped, as are chunks after [close]. Thread-safe.
 */
internal class StreamInbox {
    private val channel = Channel<ByteArray>(RadioStream.INCOMING_CAPACITY)

    val incoming: Flow<ByteArray> = channel.receiveAsFlow()

    /** Holds [chunk] for [incoming], or breaks the stream if [RadioStream.INCOMING_CAPACITY] are unread. */
    fun offer(chunk: ByteArray) {
        // Closing a closed channel does nothing, so a chunk after close is just dropped.
        if (channel.trySend(chunk).isFailure) channel.close(StreamOverflowException())
    }

    /** Completes [incoming] after the held chunks. */
    fun close() {
        channel.close()
    }
}
