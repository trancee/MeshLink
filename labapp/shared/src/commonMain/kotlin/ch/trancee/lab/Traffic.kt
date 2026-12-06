package ch.trancee.lab

import ch.trancee.meshlink.DeliveryStatus
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.SendResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The numbered messages of a link scenario ([Payload.numbered]): sends them and records when each
 * is delivered, and checks the ones the peer sends arrive once each and intact. Collect [inbox]
 * before the node starts.
 */
internal class Traffic(
    private val node: MeshLink,
    private val recorder: Recorder,
) {
    private val delivered = mutableSetOf<Int>()
    private val received = mutableMapOf<Int, Int>()
    private val rejected = mutableListOf<String>()
    private var damaged = 0
    private var sent = 0

    /** Sends message [sequence] of [size] bytes to [peer] and, in [scope], waits for its receipt. */
    fun send(
        scope: CoroutineScope,
        peer: NodeId,
        sequence: Int,
        size: Int,
    ) {
        val payload = Payload.numbered(sequence, size)
        when (val result = node.send(peer, payload)) {
            is SendResult.Accepted -> {
                sent++
                recorder.record("send", "seq" to sequence, "bytes" to size)
                scope.launch {
                    val final = result.message.status.first { it.final() }
                    if (final == DeliveryStatus.Delivered || final == DeliveryStatus.Read) delivered += sequence
                    recorder.record("status", "seq" to sequence, "status" to final.toString(), "bytes" to size)
                }
            }

            is SendResult.Rejected -> {
                rejected += "message $sequence rejected: ${result.reason}"
            }
        }
    }

    suspend fun inbox() =
        node.messages.collect { message ->
            val sequence = Payload.sequence(message.payload)
            val intact = Payload.intact(message.payload)
            if (sequence == null || !intact) damaged++
            if (sequence != null) received[sequence] = (received[sequence] ?: 0) + 1
            recorder.record("received", "seq" to sequence, "bytes" to message.payload.size, "intact" to intact)
        }

    /**
     * Why the traffic failed, empty if it passed: every message this node sent was delivered, and
     * the peer's messages `0 until expected` arrived exactly once, intact, and no other.
     */
    fun failures(expected: Int): List<String> =
        buildList {
            addAll(rejected)
            val undelivered = sent - delivered.size
            if (undelivered > 0) add("$undelivered of $sent messages sent were not delivered")
            if (damaged > 0) add("$damaged received messages were damaged or unnumbered")
            val missing = (0 until expected).filter { it !in received }
            if (missing.isNotEmpty()) add("messages $missing of the peer never arrived")
            val duplicated = received.filterValues { it > 1 }.keys.sorted()
            if (duplicated.isNotEmpty()) add("messages $duplicated of the peer arrived more than once")
            val unexpected = received.keys.filter { it !in 0 until expected }.sorted()
            if (unexpected.isNotEmpty()) add("unexpected messages $unexpected arrived")
        }

    private fun DeliveryStatus.final(): Boolean =
        this == DeliveryStatus.Delivered ||
            this == DeliveryStatus.Read ||
            this == DeliveryStatus.Expired ||
            this is DeliveryStatus.Failed
}
