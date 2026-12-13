package ch.trancee.meshlink.internal

import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.ReceivedMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * This node's read receipts (spec "Read receipts"; ADR 0013 decision 10; D-39). Gives each message it
 * opens a [ReceivedMessage.markRead] that, if the sender asked and this node is [allowed] to, lists the
 * message in its sender's next read receipt. Batches one receipt per sender and [send]s it once it lists
 * `read-receipt-batch-max` messages or `read-receipt-batch-delay` after its first. Lists a read message
 * [again] when a later copy of it arrives while it is remembered, since nothing acknowledges a read receipt
 * (D-84). Keeps the messages of each read receipt no link wrote, and lists those still remembered again
 * once a link opens (D-88). Hands the read receipts that arrive for this node's messages to [arrived].
 *
 * Runs on [scope]'s serial dispatcher, except the [ReceivedMessage.markRead] it hands out.
 */
internal class Reads(
    private val scope: CoroutineScope,
    private val allowed: Boolean,
    private val send: (to: NodeId, messageIds: List<ByteArray>, settled: (Settled) -> Unit) -> Unit,
    private val arrived: (from: NodeId, messageIds: List<ByteArray>) -> Unit,
) {
    private val run = RunScope(scope)
    private val batches = Batches(run, BATCH_DELAY_MILLIS, ReadReceipt.IDS_MAX, ::sendBatch)
    private var readIds = MessageIds()

    // Each read message of a read receipt no link wrote yet, by its hex message_id: oldest first.
    private val unsent = LinkedHashMap<String, Unsent>()

    /** Starts a run of the node: nothing is batched or read yet. */
    fun begin() {
        batches.clear()
        unsent.clear()
        readIds = MessageIds()
        run.begin()
    }

    /** Ends the run: batches not yet sent are dropped, and so are messages marked read until the next run. */
    suspend fun end() {
        run.end()
    }

    /** [delivery] from [sender] as the app receives it. */
    fun message(
        sender: NodeId,
        delivery: Delivery,
    ): ReceivedMessage {
        val messageId = delivery.tombstone.messageId
        val requested = delivery.readReceipt
        val reader: () -> Unit = { scope.launch { read(sender, messageId, delivery.expiry) } }
        return ReceivedMessage(sender, delivery.payload, false, requested, reader.takeIf { requested && allowed })
    }

    /** [from]'s read receipt for [messageIds] arrived. */
    fun arrived(
        from: NodeId,
        messageIds: List<ByteArray>,
    ) {
        arrived.invoke(from, messageIds)
    }

    /**
     * A later copy of the message of [messageId] arrived from [sender] at [nowMillis]: listed in [sender]'s
     * next read receipt again if it was marked read.
     */
    fun again(
        sender: NodeId,
        messageId: ByteArray,
        nowMillis: Long,
    ) {
        if (readIds.has(messageId, nowMillis)) batches.add(sender, messageId)
    }

    /**
     * A link opened at [nowMillis]: each message whose read receipt no link wrote is listed in its
     * sender's next read receipt again while it is remembered.
     */
    fun linked(nowMillis: Long) {
        val waiting = unsent.values.toList()
        unsent.clear()
        waiting
            .filter { readIds.has(it.messageId, nowMillis) }
            .forEach { batches.add(it.sender, it.messageId) }
    }

    private fun sendBatch(
        to: NodeId,
        messageIds: List<ByteArray>,
    ) {
        val keys = messageIds.map { it.toHexString() }
        keys.zip(messageIds).forEach { (key, messageId) ->
            unsent -= key
            unsent[key] = Unsent(to, messageId)
            if (unsent.size > MessageIds.CAPACITY) unsent -= unsent.keys.first()
        }
        send(to, messageIds) { if (it == Settled.SENT) keys.forEach { key -> unsent -= key } }
    }

    private class Unsent(
        val sender: NodeId,
        val messageId: ByteArray,
    )

    private fun read(
        sender: NodeId,
        messageId: ByteArray,
        expiry: UInt,
    ) {
        if (!run.isActive) return
        readIds.put(messageId, remembered(expiry.toLong()))
        batches.add(sender, messageId)
    }

    private companion object {
        // read-receipt-batch-delay.
        const val BATCH_DELAY_MILLIS = 2_000L
    }
}
