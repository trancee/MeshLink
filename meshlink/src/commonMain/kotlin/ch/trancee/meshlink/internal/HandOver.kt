package ch.trancee.meshlink.internal

import ch.trancee.meshlink.NodeId

/**
 * A relay's hand-over of the unicasts it holds for others (spec "Holding" and "Catch-up", D-52): it
 * holds those it relays with no active route, claims by `GRAFT` the ones a peer's `CATCH_UP` lists
 * for this node, and sends its own to a destination tag on a new route. A holder runs no timed
 * retries. [delivered] are the message ids this node took. Runs on the node's serial dispatcher.
 */
internal class HandOver(
    private val clock: Clock,
    private val lanes: Lanes,
    private val routes: Routes,
    private val endpoint: Endpoint,
    private val tombstones: Tombstones,
    private val delivered: MessageIds,
) {
    private val holding = tombstones.holding
    private val claimed = MessageIds()

    /**
     * Holds [frame] as [relayed] from [peer] if it is a held type, has no active route on, and is no
     * `MESSAGE` a kept tombstone opens.
     */
    fun relayed(
        peer: NodeId,
        frame: UnicastFrame,
        relayed: ByteArray,
        unmatchedTombstones: List<Tombstone>,
    ) {
        val header = frame.header
        if (frame.type in HELD_TYPES && routes.active(header.destinationTag, clock.monotonicMillis()) == null) {
            val commitment = relayed.takeIf { frame.type == MessageFrame.TYPE }?.commitment()
            val copy =
                HeldFrame(
                    peer,
                    header.messageId,
                    header.destinationTag,
                    header.expiry.toLong(),
                    relayed,
                    commitment,
                )
            val now = clock.wallClockMillis()
            if (!tombstones.buries(copy, now) && holding.hold(copy, header.hopLimit, now)) {
                copy.deferTombstones(unmatchedTombstones)
            }
        }
    }

    /**
     * Linked [peer]'s `CATCH_UP` listed [held] unicasts (spec "Catch-up"): this node claims, by
     * `GRAFT`, each not delivered here, not claimed within the catch-up window, and toward one of its
     * own tags or a destination it has an active route to through another link.
     */
    fun caughtUp(
        peer: NodeId,
        held: List<LinkFrame.CatchUp.Held>,
    ) {
        val now = clock.monotonicMillis()
        val nowSeconds = clock.wallClockSeconds()
        for (entry in held) {
            if (!claims(peer, entry, now, nowSeconds)) continue
            val graft = LinkFrame.Graft(entry.messageId).encode()
            if (lanes.put(peer, Parcel(graft, relayed = false, { graft }) {})) {
                claimed.put(entry.messageId, now + CLAIM_WINDOW_MILLIS)
            }
        }
    }

    /** The frames held toward [tag] go on its new [route], each once and never back to the link it came from. */
    fun flush(
        tag: ByteArray,
        route: NodeId,
    ) {
        val now = clock.wallClockMillis()
        holding.toward(tag, now).forEach { tombstones.handOver(it, route, lanes, now) }
    }

    private fun claims(
        peer: NodeId,
        held: LinkFrame.CatchUp.Held,
        now: Long,
        nowSeconds: Long,
    ): Boolean {
        val id = held.messageId
        val wanted =
            endpoint.owns(held.destinationTag, nowSeconds) ||
                routes.active(held.destinationTag, now).let { it != null && it.peer != peer }
        return wanted && !delivered.has(id, nowSeconds * Clock.MILLIS_PER_SECOND) && !claimed.has(id, now)
    }

    // A MESSAGE frame's tombstone commitment, after its unicast header.
    private fun ByteArray.commitment(): ByteArray = copyOfRange(UnicastHeader.LENGTH, MessageFrame.OVERHEAD)

    companion object {
        /** `catch-up-window`: how long a claimed held message is not claimed again. */
        const val CLAIM_WINDOW_MILLIS: Long = 60_000

        // The unicast types a relay holds when it has no route on (spec "Holding").
        private val HELD_TYPES = setOf(MessageFrame.TYPE, DeliveryReceipt.TYPE, ReadReceipt.TYPE)
    }
}
