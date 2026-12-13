package ch.trancee.lab

import ch.trancee.meshlink.DeliveryStatus
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.SendResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The numbered messages of a `mesh-line-*` or `fleet-smoke` run ([Payload.numbered]) between the phones of [line]:
 * sends unicasts and records each one's latency to its receipt, sends broadcasts, and keeps every
 * message received by its sender's position and sequence. Collect [inbox] before the node starts.
 */
internal class LineTraffic(
    private val node: MeshLink,
    private val line: List<NodeId>,
    private val recorder: Recorder,
) {
    private val rejected = mutableListOf<String>()
    private val received = mutableMapOf<Pair<Int, Int>, Int>()
    private val undelivered = mutableSetOf<Pair<Int, Int>>()
    private var damaged = 0
    private var strangers = 0

    /**
     * Sends message [sequence] of [size] bytes to the phone at [position] and, in [scope], records
     * its final status with the milliseconds from the send, and the hops along the line from [from].
     */
    fun send(
        scope: CoroutineScope,
        from: Int,
        position: Int,
        sequence: Int,
        size: Int,
    ) {
        val payload = Payload.numbered(sequence, size)
        val hops = kotlin.math.abs(position - from)
        when (val result = node.send(line[position], payload)) {
            is SendResult.Accepted -> {
                val key = position to sequence
                undelivered += key
                val sent = recorder.elapsed
                recorder.record("send", "to_position" to position, "seq" to sequence, "bytes" to size, "hops" to hops)
                scope.launch {
                    val final = result.message.status.first { it.final() }
                    if (final == DeliveryStatus.Delivered || final == DeliveryStatus.Read) undelivered -= key
                    recorder.record(
                        "status",
                        "to_position" to position,
                        "seq" to sequence,
                        "status" to final.toString(),
                        "hops" to hops,
                        "latency_ms" to (recorder.elapsed - sent).inWholeMilliseconds,
                    )
                }
            }

            is SendResult.Rejected -> {
                rejected += "message $sequence to position $position rejected: ${result.reason}"
            }
        }
    }

    /** Broadcasts message [sequence] of [size] bytes; broadcasts have no receipts. */
    fun broadcast(
        sequence: Int,
        size: Int,
    ) {
        when (val result = node.broadcast(Payload.numbered(sequence, size))) {
            is SendResult.Accepted -> recorder.record("broadcast", "seq" to sequence, "bytes" to size)
            is SendResult.Rejected -> rejected += "broadcast $sequence rejected: ${result.reason}"
        }
    }

    suspend fun inbox() =
        node.messages.collect { message ->
            val position = line.indexOf(message.sender)
            val sequence = Payload.sequence(message.payload)
            val intact = Payload.intact(message.payload)
            if (sequence == null || !intact) damaged++
            if (position < 0) strangers++
            if (sequence != null && position >= 0) {
                received[position to sequence] = (received[position to sequence] ?: 0) + 1
            }
            recorder.record(
                "received",
                "from_position" to position,
                "seq" to sequence,
                "broadcast" to message.broadcast,
                "bytes" to message.payload.size,
                "intact" to intact,
            )
        }

    /**
     * Why the traffic failed, empty if it passed: every unicast this node sent was delivered, and the
     * [expected] sequences of each sender position arrived exactly once, intact, and no other.
     */
    fun failures(expected: Map<Int, Iterable<Int>>): List<String> =
        buildList {
            addAll(rejected)
            if (undelivered.isNotEmpty()) add("messages (position, seq) ${undelivered.sorted()} were not delivered")
            if (damaged > 0) add("$damaged received messages were damaged or unnumbered")
            if (strangers > 0) add("$strangers messages came from outside the line")
            val wanted = expected.flatMap { (position, sequences) -> sequences.map { position to it } }.toSet()
            val missing = wanted.filter { it !in received }
            if (missing.isNotEmpty()) add("messages (position, seq) ${missing.sorted()} never arrived")
            val duplicated = received.filterValues { it > 1 }.keys.sorted()
            if (duplicated.isNotEmpty()) add("messages (position, seq) $duplicated arrived more than once")
            val unexpected = (received.keys - wanted).sorted()
            if (unexpected.isNotEmpty()) add("unexpected messages (position, seq) $unexpected arrived")
        }

    private fun DeliveryStatus.final(): Boolean =
        this == DeliveryStatus.Delivered ||
            this == DeliveryStatus.Read ||
            this == DeliveryStatus.Expired ||
            this is DeliveryStatus.Failed

    private fun List<Pair<Int, Int>>.sorted() = sortedWith(compareBy({ it.first }, { it.second }))

    private fun Set<Pair<Int, Int>>.sorted() = toList().sorted()
}
