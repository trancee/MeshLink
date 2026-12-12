package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DiagnosticEvent
import ch.trancee.meshlink.DiagnosticEvent.RelayRateLimited.Frame
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.ReceivedMessage

/**
 * Flood forwarding of every flood type but route requests (spec "Flood forwarding" and
 * "BROADCAST"): a frame that decodes, is timely and is new is processed and forwarded on every
 * other link with one hop less, if one remains. A node remembers each flood `message_id` until its
 * frame's expiry plus clock skew.
 *
 * A `BROADCAST` is carried only if [codec] opens it: the `unsecured` profile takes kind `0x04`, and a
 * secured profile takes kind `0x05` with a valid signature, so a forged or tampered broadcast is
 * neither delivered nor relayed. Its message goes to [deliver]. A flood type this version does not
 * know is relayed by its header alone, if it is a small frame (spec "Size classes"). Any other frame
 * is dropped without a trace, and its `message_id` is not remembered, so a forgery cannot shadow the
 * genuine frame.
 *
 * A `BROADCAST` spreads through [tree] (spec "Plumtree"), which also takes the link-local `IHAVE`,
 * `GRAFT` and `PRUNE` frames; a duplicate `BROADCAST` goes to it too. Each kept link opens with the
 * one `CATCH_UP` from [linked] (spec "Catch-up") offering the broadcasts [holding] and [tree] hold,
 * and an offered ID not seen is grafted like one announced by `IHAVE`; the held messages it lists go
 * to the router, and its tombstones go to [tombstones]. A `GRAFT` is answered from [tree] or [holding].
 *
 * It also places this node's own broadcasts: through [tree], or on the first link that opens if
 * there is none, and [diagnose]s each relayed flood frame of a type it does not know.
 *
 * Runs on the node's serial dispatcher.
 */
internal class Floods(
    private val lanes: Lanes,
    private val codec: BroadcastCodec,
    private val tree: Plumtree,
    /** The tombstones kept (spec "Tombstones"), which open [holding]'s `MESSAGE` commitments. */
    val tombstones: Tombstones,
    private val diagnose: (DiagnosticEvent) -> Unit = {},
    private val deliver: (ReceivedMessage) -> Unit,
) {
    /** The frames this node holds for others (spec "Holding"); none unless the node holds. */
    val holding: Holding = tombstones.holding
    private val seen = MessageIds()
    private val waiting = mutableListOf<Parcel>()

    /**
     * A flood frame other than a route request arrived from linked [peer] at Unix second [nowSeconds];
     * a `BROADCAST`, with the sender its container names, or a `LOOKUP_REQUEST` is relayed only if
     * [admits] it (spec "Relay rate limits").
     */
    fun received(
        peer: NodeId,
        bytes: ByteArray,
        nowSeconds: Long,
        admits: (frame: Frame, origin: NodeId?) -> Boolean = { _, _ -> true },
    ) {
        val frame = (FloodFrame.decode(bytes) as? Decoded.Valid ?: return).value
        val header = frame.header
        val expiry = header.expiry.toLong()
        // Freshness first, so a duplicate costs no signature check.
        when {
            !timely(expiry, nowSeconds) -> {}

            seen.has(header.messageId, nowSeconds * Clock.MILLIS_PER_SECOND) -> {
                duplicate(peer, frame.type)
            }

            else -> {
                val carried = carried(frame.type, bytes) ?: return
                remember(header.messageId, expiry)
                relay(peer, frame, nowSeconds) { limited -> admits(limited, carried.origin) }
            }
        }
    }

    /** A link-local `CATCH_UP`, `IHAVE`, `GRAFT` or `PRUNE` arrived from linked [peer] at wall-clock [nowMillis]. */
    fun plumtree(
        peer: NodeId,
        frame: LinkFrame.Plumtree,
        nowMillis: Long,
    ) {
        when (frame) {
            is LinkFrame.CatchUp -> {
                announced(peer, frame.offered, nowMillis)
                tombstones.caughtUp(frame.tombstones, nowMillis)
            }

            is LinkFrame.Ihave -> {
                announced(peer, frame.messageIds, nowMillis)
            }

            is LinkFrame.Graft -> {
                // A claim for a held unicast leaves the broadcast tree alone; a GRAFT the tree could
                // not answer gets the frame from the hold, if it is there.
                val held = holding.copy(frame.messageId, nowMillis)
                if (held?.destinationTag != null || !tree.grafted(peer, frame.messageId)) {
                    if (held != null) tombstones.handOver(held, peer, lanes, nowMillis)
                }
            }

            LinkFrame.Prune -> {
                tree.pruned(peer)
            }
        }
    }

    /** The last link to [peer] closed. */
    fun unlinked(peer: NodeId) {
        tree.unlinked(peer)
        holding.unlinked(peer)
    }

    /**
     * Places [parcel], this node's own flood frame expiring at Unix second [expiry], on every link, or
     * keeps it for the first link that opens. Its echoes are dropped.
     */
    fun originate(
        parcel: Parcel,
        expiry: Long,
    ) {
        remember(parcel.messageId, expiry)
        if (lanes.peers.isEmpty()) waiting += parcel else tree.spread(null, parcel, expiry)
    }

    /**
     * A link to [peer] completed its hello at wall-clock [nowMillis]: the frames waiting for a link go
     * to it. Returns the `CATCH_UP` the link opens with if it is kept: offering the held broadcasts,
     * then those [tree] holds, oldest first; listing the held unicasts and the kept tombstones.
     */
    fun linked(
        peer: NodeId,
        nowMillis: Long,
    ): LinkFrame.CatchUp {
        waiting.forEach { lanes.put(peer, it) }
        waiting.clear()
        val recent = tree.offered()
        val held = holding.broadcasts(nowMillis).map { it.messageId }.filterNot { id -> recent.any(id::contentEquals) }
        return LinkFrame.CatchUp.newest(held + recent, holding.listed(nowMillis), tombstones.offered(nowMillis))
    }

    /** [parcel] ended: removes its lane copies and forgets it from broadcast repair. */
    fun withdraw(parcel: Parcel) {
        waiting -= parcel
        lanes.withdraw(parcel.messageId)
        tree.withdraw(parcel)
    }

    private fun announced(
        peer: NodeId,
        ids: List<ByteArray>,
        nowMillis: Long,
    ) {
        ids.filterNot { seen.has(it, nowMillis) }.forEach { tree.announced(peer, it) }
    }

    private fun remember(
        id: ByteArray,
        expiry: Long,
    ) {
        seen.put(id, remembered(expiry))
        tree.arrived(id)
    }

    private fun duplicate(
        peer: NodeId,
        type: Int,
    ) {
        if (type == BroadcastFrame.TYPE) tree.duplicate(peer)
    }

    // A flood frame carried on, with the sender a BROADCAST's container names.
    private class Carried(
        val origin: NodeId?,
    )

    // A frame of [type] is carried if it is a BROADCAST the codec opens, delivered here, or a small frame of
    // another type.
    private fun carried(
        type: Int,
        bytes: ByteArray,
    ): Carried? =
        if (type == BroadcastFrame.TYPE) {
            codec.open(bytes)?.also(deliver)?.let { Carried(it.sender) }
        } else {
            Carried(null).takeIf { bytes.size <= Reassembly.FRAME_SMALL_MAX }
        }

    // A BROADCAST relayed is also held (spec "Holding"); a BROADCAST or LOOKUP_REQUEST [admits] refuses is not.
    private fun relay(
        peer: NodeId,
        frame: FloodFrame,
        nowSeconds: Long,
        admits: (Frame) -> Boolean,
    ) {
        val header = frame.header
        val hopLimit = header.hopLimit - 1
        if (hopLimit < 1) return
        val limited = LIMITED[frame.type]
        if (limited != null && !admits(limited)) return
        val bytes = FloodFrame(frame.type, FloodHeader(hopLimit, header.messageId, header.expiry), frame.body).encode()
        if (frame.type == BroadcastFrame.TYPE) {
            val expiry = header.expiry.toLong()
            val parcel =
                Parcel(
                    header.messageId,
                    relayed = true,
                    { bytes },
                    kind = Parcel.Kind.BROADCAST,
                    lifetime = Parcel.Lifetime(validUntil = remembered(expiry)),
                ) {}
            tree.spread(peer, parcel, expiry)
            val copy = HeldFrame(peer, header.messageId, null, expiry, bytes)
            holding.hold(copy, header.hopLimit, nowSeconds * Clock.MILLIS_PER_SECOND)
        } else {
            val parcel = Parcel(header.messageId, relayed = true, { bytes }) {}
            (lanes.peers - peer).forEach { lanes.put(it, parcel) }
            if (frame.type != LookupRequest.TYPE) diagnose(DiagnosticEvent.UnknownRoutedFrameRelayed(frame.type))
        }
    }
}

// The flood types the relay rate limits cover, by type byte.
private val LIMITED = mapOf(BroadcastFrame.TYPE to Frame.Broadcast, LookupRequest.TYPE to Frame.LookupRequest)
