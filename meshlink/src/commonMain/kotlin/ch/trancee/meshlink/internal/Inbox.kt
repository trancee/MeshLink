package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DiagnosticEvent
import ch.trancee.meshlink.DiagnosticEvent.InboxFull.Bound
import ch.trancee.meshlink.MeshLinkException
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.ReceivedMessage
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update

/**
 * Received messages waiting for the app (ADR 0007 decision 9): at most [MAX_COUNT] messages and
 * [MAX_BYTES] payload bytes, of which one sender may hold [SENDER_BYTES]. A message beyond a bound
 * is dropped and reported (ML7003) to [diagnose]. Thread-safe.
 */
internal class Inbox(
    private val diagnose: (DiagnosticEvent) -> Unit = {},
) {
    // Suspending receives are only for wakeups, so cancellation cannot discard an accepted message.
    private val queue = Channel<Waiting>(MAX_COUNT)
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val usage = MutableStateFlow(Usage())
    private val collecting = MutableStateFlow(false)

    /**
     * The waiting messages, then each new one, until [close]. Throws [MeshLinkException.AlreadyCollected]
     * to a collector that starts while another is collecting.
     */
    val messages: Flow<ReceivedMessage> =
        flow {
            claim()
            try {
                while (true) emit(take() ?: break)
            } finally {
                release()
            }
        }

    /** Makes the caller the inbox's only collector; throws [MeshLinkException.AlreadyCollected] if one collects. */
    fun claim() {
        if (!collecting.compareAndSet(expect = false, update = true)) throw MeshLinkException.AlreadyCollected()
    }

    /** Ends the caller's [claim]. */
    fun release() {
        collecting.value = false
    }

    /**
     * Takes the next waiting message, waiting for one; null once [close] ran and none waits. It
     * suspends only before it takes a message, so a cancelled call takes nothing.
     */
    suspend fun take(): ReceivedMessage? {
        val context = currentCoroutineContext()
        while (true) {
            context.ensureActive()
            val next = queue.tryReceive()
            val waiting = next.getOrNull()
            if (waiting != null) {
                usage.update { it - waiting.message }
                waiting.taken()
                return waiting.message
            }
            if (next.isClosed) return null
            wake.receiveCatching()
        }
    }

    /** How many messages wait for the app. */
    val waiting: Int get() = usage.value.count

    /**
     * Adds [message] unless it would cross a bound; returns whether it was added. [taken] runs, on the
     * collector's thread, when the app takes the message.
     */
    fun offer(
        message: ReceivedMessage,
        taken: () -> Unit = {},
    ): Boolean {
        val crossed = usage.getAndUpdate { if (it.crossed(message) == null) it + message else it }.crossed(message)
        if (crossed != null) {
            diagnose(DiagnosticEvent.InboxFull(crossed))
            return false
        }
        val accepted = queue.trySend(Waiting(message, taken)).isSuccess
        if (accepted) wake.trySend(Unit) else usage.update { it - message }
        return accepted
    }

    /** Ends [messages] once the waiting messages are taken. */
    fun close() {
        queue.close()
        wake.close()
    }

    private class Waiting(
        val message: ReceivedMessage,
        val taken: () -> Unit,
    )

    private class Usage(
        val count: Int = 0,
        val bytes: Long = 0,
        val bySender: Map<NodeId, Long> = emptyMap(),
    ) {
        // The bound [message] would cross, or null if it fits.
        fun crossed(message: ReceivedMessage): Bound? {
            val size = message.payload.size
            return when {
                count >= MAX_COUNT -> Bound.Count
                bytes + size > MAX_BYTES -> Bound.Bytes
                (bySender[message.sender] ?: 0) + size > SENDER_BYTES -> Bound.Sender
                else -> null
            }
        }

        operator fun plus(message: ReceivedMessage): Usage = change(message, 1)

        operator fun minus(message: ReceivedMessage): Usage = change(message, -1)

        private fun change(
            message: ReceivedMessage,
            sign: Int,
        ): Usage {
            val size = sign * message.payload.size.toLong()
            val held = (bySender[message.sender] ?: 0) + size
            val senders = if (held == 0L) bySender - message.sender else bySender + (message.sender to held)
            return Usage(count + sign, bytes + size, senders)
        }
    }

    companion object {
        const val MAX_COUNT: Int = 1_024
        const val MAX_BYTES: Long = 1_048_576
        const val SENDER_BYTES: Long = MAX_BYTES / 4
    }
}
