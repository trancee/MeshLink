package ch.trancee.meshlink.internal

import ch.trancee.meshlink.NodeId

/**
 * The tombstones a node keeps (spec "Tombstones", D-42) and their effect on the frames in [holding]: a
 * tombstone whose `k` opens a held `MESSAGE`'s [commitment] deletes that copy; one that fails to open it
 * deletes nothing and is not kept. A receipt admitted for forwarding can also contribute unmatched
 * tombstones until the receipt's expiry. Verifying a held copy needs no forwarding; without it the
 * proof lasts until that copy expires. At most [STORE_MAX] are kept, oldest dropped first, and offered
 * in `CATCH_UP`. Times are wall-clock milliseconds. Runs on the node's serial dispatcher.
 */
internal class Tombstones(
    val holding: Holding,
    private val commitment: (k: ByteArray) -> ByteArray,
) {
    // Indexed by message id, so a held frame finds its tombstones without a scan of the store.
    private val kept = IndexedStore<Kept> { it.tombstone.messageId.toHexString() }

    // No kept tombstone expires before this Unix second.
    private var expiresFrom = Long.MAX_VALUE

    /** Checks a received receipt's tombstones and returns any still waiting for a forwarding admission. */
    fun received(
        receipt: DeliveryReceipt,
        forwarded: Boolean,
        nowMillis: Long,
    ): List<Tombstone> {
        if (!forwarded) return receipt.tombstones.filterNot { checksHeldCopy(it, nowMillis) }
        relayed(receipt.tombstones, receipt.header.expiry.toLong(), nowMillis)
        return emptyList()
    }

    /** On hand-over admission, a held receipt can now contribute its previously unmatched tombstones. */
    fun handOver(
        frame: HeldFrame,
        peer: NodeId,
        lanes: Lanes,
        nowMillis: Long,
    ) {
        if (frame.handOver(peer, lanes)) relayed(frame.takeUnmatchedTombstones(), frame.expiry, nowMillis)
    }

    /** A delivery receipt expiring at Unix second [expiry] was admitted for forwarding. */
    fun relayed(
        tombstones: List<Tombstone>,
        expiry: Long,
        nowMillis: Long,
    ) {
        tombstones.forEach { if (!checksHeldCopy(it, nowMillis, expiry)) keep(it, expiry, nowMillis) }
    }

    /** A linked peer's `CATCH_UP` offered [tombstones]: only those that open a held copy count. */
    fun caughtUp(
        tombstones: List<Tombstone>,
        nowMillis: Long,
    ) {
        tombstones.forEach { checksHeldCopy(it, nowMillis) }
    }

    /** The live tombstones, oldest first. */
    fun offered(nowMillis: Long): List<Tombstone> = kept.values.filter { it.liveAt(nowMillis) }.map { it.tombstone }

    /** Whether a live tombstone kept here opens [frame]'s commitment: its message was delivered. */
    fun buries(
        frame: HeldFrame,
        nowMillis: Long,
    ): Boolean = kept.indexed(frame.messageId.toHexString()).any { it.liveAt(nowMillis) && opens(it.tombstone, frame) }

    /** Drops every tombstone. */
    fun clear() {
        kept.clear()
        expiresFrom = Long.MAX_VALUE
    }

    // A held MESSAGE with this ID was checked, whether or not its commitment opened.
    private fun checksHeldCopy(
        tombstone: Tombstone,
        nowMillis: Long,
        receiptExpiry: Long? = null,
    ): Boolean {
        val copy = holding.copy(tombstone.messageId, nowMillis)?.takeIf { it.commitment != null } ?: return false
        if (opens(tombstone, copy)) bury(tombstone, copy, receiptExpiry ?: copy.expiry, nowMillis)
        return true
    }

    private fun opens(
        tombstone: Tombstone,
        frame: HeldFrame,
    ): Boolean = frame.commitment?.contentEquals(commitment(tombstone.k)) == true

    private fun bury(
        tombstone: Tombstone,
        copy: HeldFrame,
        expiry: Long,
        nowMillis: Long,
    ) {
        holding.drop(copy)
        keep(tombstone, expiry, nowMillis)
    }

    private fun keep(
        tombstone: Tombstone,
        expiry: Long,
        nowMillis: Long,
    ) {
        val key = tombstone.encode().toHexString()
        val existing = kept[key]
        if (existing != null && existing.liveAt(nowMillis)) return
        existing?.let { kept.remove(key) }
        // Expired tombstones are never offered nor bury anything, so they go only when they would take room.
        if (kept.size == STORE_MAX && nowMillis >= expiresFrom * Clock.MILLIS_PER_SECOND) purge(nowMillis)
        if (kept.size == STORE_MAX) kept.remove(kept.oldestKey)
        expiresFrom = minOf(expiresFrom, expiry)
        kept.put(key, Kept(tombstone, expiry))
    }

    private fun purge(nowMillis: Long) {
        kept.removeAll { !it.liveAt(nowMillis) }
        expiresFrom = kept.values.minOfOrNull { it.expiry } ?: Long.MAX_VALUE
    }

    private class Kept(
        val tombstone: Tombstone,
        val expiry: Long,
    ) {
        fun liveAt(nowMillis: Long): Boolean = nowMillis < expiry * Clock.MILLIS_PER_SECOND
    }

    companion object {
        /** `tombstone-store`: the most tombstones kept. */
        const val STORE_MAX: Int = 1_000
    }
}
