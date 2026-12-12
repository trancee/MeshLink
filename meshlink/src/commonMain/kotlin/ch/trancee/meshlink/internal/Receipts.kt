package ch.trancee.meshlink.internal

import ch.trancee.meshlink.NodeId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * This node's delivery receipts (spec "Delivery receipts"; ADR 0013 decisions 1 and 6). Batches one
 * receipt per key, which says whom and how it goes, for each message the app took, and again for
 * each later copy of a taken one, and [send]s a batch once it holds `receipt-batch-max` messages or
 * `receipt-batch-delay` after its first; a key that is [prompt] sends each receipt alone at once.
 * Hands the receipts that arrive for this node's messages to [delivered]. Its [reads] are this node's
 * read receipts, which run with it.
 *
 * Runs on [scope]'s serial dispatcher, except [taken].
 */
internal class Receipts<K : Any>(
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val send: (key: K, tombstones: List<Tombstone>, expiry: UInt) -> Unit,
    private val delivered: (from: NodeId, messageIds: List<ByteArray>) -> Unit,
    val reads: Reads,
    private val prompt: (key: K) -> Boolean = { false },
) {
    private val run = RunScope(scope)
    private val batches =
        Batches<K, Pair<Tombstone, UInt>>(run, BATCH_DELAY_MILLIS, DeliveryReceipt.TOMBSTONES_MAX) { sender, batch ->
            val latest = batch.fold(0u) { expiry, (_, next) -> maxOf(expiry, next) }
            send(sender, batch.map { it.first }, latest)
        }
    private var takenIds = MessageIds()

    /** Starts a run of the node: nothing is taken yet. */
    fun begin() {
        batches.clear()
        takenIds = MessageIds()
        run.begin()
        reads.begin()
    }

    /** Ends the run: batches not yet sent are dropped. */
    suspend fun end() {
        run.end()
        reads.end()
    }

    /**
     * The app took the message of [tombstone], expiring at Unix second [expiry], whose receipt goes by
     * [sender]. Thread-safe.
     */
    fun taken(
        sender: K,
        tombstone: Tombstone,
        expiry: UInt,
    ) {
        scope.launch { take(sender, tombstone, expiry) }
    }

    /**
     * A later copy from [origin] of the message of [tombstone] arrived, whose receipt goes by [sender]:
     * acknowledged again if it was taken, and listed in a read receipt again if it was read.
     */
    fun again(
        origin: NodeId,
        sender: K,
        tombstone: Tombstone,
        expiry: UInt,
    ) {
        val nowMillis = clock.wallClockMillis()
        if (!takenIds.has(tombstone.messageId, nowMillis)) return
        add(sender, tombstone, expiry)
        reads.again(origin, tombstone.messageId, nowMillis)
    }

    /** [from]'s receipt for [messageIds] arrived. */
    fun arrived(
        from: NodeId,
        messageIds: List<ByteArray>,
    ) {
        delivered(from, messageIds)
    }

    private fun take(
        sender: K,
        tombstone: Tombstone,
        expiry: UInt,
    ) {
        if (!run.isActive) return
        takenIds.put(tombstone.messageId, remembered(expiry.toLong()))
        add(sender, tombstone, expiry)
    }

    private fun add(
        sender: K,
        tombstone: Tombstone,
        expiry: UInt,
    ) {
        if (prompt(sender)) return send(sender, listOf(tombstone), expiry)
        batches.add(sender, tombstone to expiry)
    }

    private companion object {
        // receipt-batch-delay.
        const val BATCH_DELAY_MILLIS = 500L
    }
}
