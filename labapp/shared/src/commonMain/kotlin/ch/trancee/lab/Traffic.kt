package ch.trancee.lab

import ch.trancee.meshlink.DeliveryStatus
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.OutgoingMessage
import ch.trancee.meshlink.ReceivedMessage
import ch.trancee.meshlink.SendResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

/**
 * The numbered messages of a link scenario ([Payload.numbered]): sends them and records when each
 * is delivered, and checks the ones the peer sends arrive once each and intact. Collect [inbox]
 * before the node starts, or [drain] the inbox at chosen times.
 */
internal class Traffic(
    private val node: MeshLink,
    private val recorder: Recorder,
) {
    private val delivered = mutableSetOf<Int>()
    private val received = mutableMapOf<Int, Int>()
    private val rejected = mutableListOf<String>()
    private var damaged = 0

    /** The messages this node sent so far. */
    var sent = 0
        private set

    /**
     * Sends message [sequence] of [size] bytes to [peer] and, in [scope], waits for its receipt;
     * returns the message, `null` if the node rejected it.
     */
    fun send(
        scope: CoroutineScope,
        peer: NodeId,
        sequence: Int,
        size: Int,
    ): OutgoingMessage? {
        val payload = Payload.numbered(sequence, size)
        return when (val result = node.send(peer, payload)) {
            is SendResult.Accepted -> {
                sent++
                recorder.record("send", "seq" to sequence, "bytes" to size)
                scope.launch {
                    val final = settle(result.message)
                    if (final == DeliveryStatus.Delivered || final == DeliveryStatus.Read) delivered += sequence
                    recorder.record("status", "seq" to sequence, "status" to final.toString(), "bytes" to size)
                }
                result.message
            }

            is SendResult.Rejected -> {
                rejected += "message $sequence rejected: ${result.reason}"
                null
            }
        }
    }

    /** Waits until [message] reaches a final status and returns it. */
    suspend fun settle(message: OutgoingMessage): DeliveryStatus = message.status.first { it.final() }

    suspend fun inbox() = node.messages.collect(::receive)

    /**
     * Takes [count] messages from the inbox, waiting at most [limit], and returns how many it took. It
     * stops collecting at the last one, so the inbox fills again until the next drain.
     */
    suspend fun drain(
        count: Int,
        limit: Duration,
    ): Int {
        var taken = 0
        withTimeoutOrNull(limit) {
            node.messages.take(count).collect { message ->
                receive(message)
                taken++
            }
        }
        return taken
    }

    private fun receive(message: ReceivedMessage) {
        val sequence = Payload.sequence(message.payload)
        val intact = Payload.intact(message.payload)
        if (sequence == null || !intact) damaged++
        if (sequence != null) received[sequence] = (received[sequence] ?: 0) + 1
        recorder.record("received", "seq" to sequence, "bytes" to message.payload.size, "intact" to intact)
    }

    /** How many times the peer's message [sequence] arrived. */
    fun received(sequence: Int): Int = received[sequence] ?: 0

    /**
     * Why the traffic failed, empty if it passed: every message this node sent was delivered, and
     * the peer's messages `0 until expected` arrived exactly once, intact, and no other.
     */
    fun failures(expected: Int): List<String> = failures((0 until expected).toSet())

    /**
     * Why the traffic failed, empty if it passed: every message this node sent was delivered, the
     * peer's [expected] messages arrived exactly once and intact, and no other but the [ignored] ones,
     * which may arrive or not.
     */
    fun failures(
        expected: Set<Int>,
        ignored: Set<Int> = emptySet(),
    ): List<String> =
        buildList {
            addAll(rejected)
            val undelivered = sent - delivered.size
            if (undelivered > 0) add("$undelivered of $sent messages sent were not delivered")
            if (damaged > 0) add("$damaged received messages were damaged or unnumbered")
            val missing = expected.sorted().filter { it !in received }
            if (missing.isNotEmpty()) add("messages $missing of the peer never arrived")
            val duplicated = received.filter { (sequence, count) -> count > 1 && sequence !in ignored }.keys.sorted()
            if (duplicated.isNotEmpty()) add("messages $duplicated of the peer arrived more than once")
            val unexpected = received.keys.filter { it !in expected && it !in ignored }.sorted()
            if (unexpected.isNotEmpty()) add("unexpected messages $unexpected arrived")
        }

    private fun DeliveryStatus.final(): Boolean =
        this == DeliveryStatus.Delivered ||
            this == DeliveryStatus.Read ||
            this == DeliveryStatus.Expired ||
            this is DeliveryStatus.Failed
}
