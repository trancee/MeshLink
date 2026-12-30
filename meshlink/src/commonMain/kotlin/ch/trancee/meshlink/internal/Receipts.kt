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
 * How a node's receipts go out: each delivery [receipt] by its key, which says whom and how it goes;
 * whether a key is [prompt]; and each not-taken notice ([notTaken], spec "Not-taken notices"), which
 * only a secured node sends.
 */
internal interface ReceiptSender<K : Any> {
    /** Sends the delivery receipt for [tombstones], oldest first, with the latest [expiry], by [key]. */
    fun receipt(
        key: K,
        tombstones: List<Tombstone>,
        expiry: UInt,
    )

    /** Whether [key] sends each receipt alone at once rather than batched. */
    fun prompt(key: K): Boolean

    /** Sends the not-taken notice for [messageIds], oldest first, with the latest [expiry], by [key]. */
    fun notTaken(
        key: K,
        messageIds: List<ByteArray>,
        expiry: UInt,
    )
}

/**
 * This node's delivery receipts (spec "Delivery receipts"; ADR 0013 decisions 1 and 6). Batches one
 * receipt per key, which says whom and how it goes, for each message the app took, and again for
 * each later copy of a taken one, and has [sender] send a batch once it holds `receipt-batch-max`
 * messages or `receipt-batch-delay` after its first; a key that is prompt sends each receipt alone at
 * once. A message opened but not taken, because the inbox holds or refused it, goes in a not-taken
 * notice, batched the same way. Hands the receipts that arrive for this node's messages to
 * [delivered]. Its [reads] are this node's read receipts, which run with it.
 *
 * Runs on [scope]'s serial dispatcher, except [taken].
 */
internal class Receipts<K : Any>(
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val sender: ReceiptSender<K>,
    private val delivered: (from: NodeId, messageIds: List<ByteArray>) -> Unit,
    val reads: Reads,
) {
    private val run = RunScope(scope)
    private val batches =
        Batches<K, Pair<Tombstone, UInt>>(run, BATCH_DELAY_MILLIS, DeliveryReceipt.TOMBSTONES_MAX) { key, batch ->
            sender.receipt(key, batch.map { it.first }, latest(batch))
        }
    private val notices =
        Batches<K, Pair<ByteArray, UInt>>(run, BATCH_DELAY_MILLIS, NotTaken.IDS_MAX) { key, batch ->
            sender.notTaken(key, batch.map { it.first }, latest(batch))
        }
    private var takenIds = MessageIds()

    /** Starts a run of the node: nothing is taken yet. */
    fun begin() {
        batches.clear()
        notices.clear()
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
     * [key]. Thread-safe.
     */
    fun taken(
        key: K,
        tombstone: Tombstone,
        expiry: UInt,
    ) {
        scope.launch { take(key, tombstone, expiry) }
    }

    /**
     * A later copy from [origin] of the message of [tombstone] arrived, whose receipt goes by [key]:
     * acknowledged again if it was taken, and listed in a read receipt again if it was read; else the
     * inbox still holds it, which a not-taken notice says.
     */
    fun again(
        origin: NodeId,
        key: K,
        tombstone: Tombstone,
        expiry: UInt,
    ) {
        val nowMillis = clock.wallClockMillis()
        if (!takenIds.has(tombstone.messageId, nowMillis)) return notTaken(key, tombstone.messageId, expiry)
        add(key, tombstone, expiry)
        reads.again(origin, tombstone.messageId, nowMillis)
    }

    /**
     * The message [messageId], expiring at Unix second [expiry], was opened but the app has not taken it:
     * the inbox holds or refused it. A not-taken notice by [key] lists it.
     */
    fun notTaken(
        key: K,
        messageId: ByteArray,
        expiry: UInt,
    ) {
        if (run.isActive && !sender.prompt(key)) notices.add(key, messageId to expiry)
    }

    /** [from]'s receipt for [messageIds] arrived. */
    fun arrived(
        from: NodeId,
        messageIds: List<ByteArray>,
    ) {
        delivered(from, messageIds)
    }

    private fun take(
        key: K,
        tombstone: Tombstone,
        expiry: UInt,
    ) {
        if (!run.isActive) return
        takenIds.put(tombstone.messageId, remembered(expiry.toLong()))
        add(key, tombstone, expiry)
    }

    private fun add(
        key: K,
        tombstone: Tombstone,
        expiry: UInt,
    ) {
        if (sender.prompt(key)) return sender.receipt(key, listOf(tombstone), expiry)
        batches.add(key, tombstone to expiry)
    }

    private fun latest(batch: List<Pair<*, UInt>>): UInt = batch.fold(0u) { expiry, (_, next) -> maxOf(expiry, next) }

    private companion object {
        // receipt-batch-delay.
        const val BATCH_DELAY_MILLIS = 500L
    }
}
