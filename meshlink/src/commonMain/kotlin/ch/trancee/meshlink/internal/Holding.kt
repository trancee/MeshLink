package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DiagnosticEvent
import ch.trancee.meshlink.DiagnosticEvent.HeldMessageEvicted.Reason
import ch.trancee.meshlink.NodeId

/**
 * The frames a relay holds for others (spec "Holding"): small unicasts toward an absent destination
 * and broadcasts, at most [MESSAGES_MAX] and [BYTES_MAX] together, each incoming link at most a
 * [LINK_SHARE_DIVISOR]th of either. A frame is live until its expiry; times are wall-clock
 * milliseconds. A node with holding off ([enabled] `false`, ADR 0011 decision 8) holds nothing. Reports each
 * frame evicted for room (ML6001) to [diagnose]. Runs on the node's serial dispatcher.
 */
internal class Holding(
    private val enabled: Boolean,
    private val diagnose: (DiagnosticEvent) -> Unit = {},
) {
    // Indexed by destination tag, so a new route finds the unicasts held toward it without a scan.
    private val frames = IndexedStore<HeldFrame> { it.destinationTag?.toHexString() }

    /**
     * Holds [frame], which arrived with [hopLimit], if it can still go on, is small, has at least
     * [REMAINING_MIN_MILLIS] left, expires within a lifetime plus skew, is not held already and
     * finds room under the eviction order; returns whether it did.
     */
    fun hold(
        frame: HeldFrame,
        hopLimit: Int,
        nowMillis: Long,
    ): Boolean {
        frames.removeAll { !it.liveAt(nowMillis) }
        val key = frame.messageId.toHexString()
        val admitted = enabled && admits(frame, hopLimit, nowMillis) && key !in frames
        val victims = if (admitted) Eviction(frames.values).victims(frame) else null
        victims?.forEach { (victim, reason) ->
            frames.remove(victim.messageId.toHexString())
            diagnose(DiagnosticEvent.HeldMessageEvicted(reason))
        }
        victims?.let { frames.put(key, frame) }
        return victims != null
    }

    /** The live unicasts, oldest first. */
    fun unicasts(nowMillis: Long): List<HeldFrame> = live(nowMillis).filter { it.destinationTag != null }

    /** The live broadcasts, oldest first. */
    fun broadcasts(nowMillis: Long): List<HeldFrame> = live(nowMillis).filter { it.destinationTag == null }

    /** The live unicasts as a `CATCH_UP` lists them, oldest first. */
    fun listed(nowMillis: Long): List<LinkFrame.CatchUp.Held> =
        live(nowMillis).mapNotNull { frame ->
            frame.destinationTag?.let { LinkFrame.CatchUp.Held(frame.messageId, it) }
        }

    /** The live unicasts toward destination [tag], oldest first. */
    fun toward(
        tag: ByteArray,
        nowMillis: Long,
    ): List<HeldFrame> = frames.indexed(tag.toHexString()).filter { it.liveAt(nowMillis) }

    /** The live frame with message_id [id], if held. */
    fun copy(
        id: ByteArray,
        nowMillis: Long,
    ): HeldFrame? = frames[id.toHexString()]?.takeIf { it.liveAt(nowMillis) }

    /** Drops [frame]. */
    fun drop(frame: HeldFrame) {
        frames.remove(frame.messageId.toHexString())
    }

    /** The last link to [peer] closed; forget which held frames its lane took. */
    fun unlinked(peer: NodeId) {
        frames.values.forEach { it.unlinked(peer) }
    }

    /** Drops every held frame. */
    fun clear() {
        frames.clear()
    }

    private fun live(nowMillis: Long): List<HeldFrame> = frames.values.filter { it.liveAt(nowMillis) }

    private fun admits(
        frame: HeldFrame,
        hopLimit: Int,
        nowMillis: Long,
    ): Boolean =
        hopLimit >= HOP_LIMIT_MIN &&
            frame.bytes.size <= Reassembly.FRAME_SMALL_MAX &&
            frame.expiry * Clock.MILLIS_PER_SECOND - nowMillis >= REMAINING_MIN_MILLIS &&
            frame.expiry <= nowMillis / Clock.MILLIS_PER_SECOND + EXPIRY_AHEAD_MAX_SECONDS

    companion object {
        /** `held-messages-max`: the most frames held. */
        const val MESSAGES_MAX: Int = 100

        /** `held-bytes-max`: the most bytes held. */
        const val BYTES_MAX: Int = 524_288

        /** Each incoming link holds at most this fraction's reciprocal of [MESSAGES_MAX] and [BYTES_MAX]. */
        const val LINK_SHARE_DIVISOR: Int = 4

        /** A frame that arrived with less hop_limit could not go on. */
        private const val HOP_LIMIT_MIN = 2

        /** A frame with less time left is not worth holding. */
        private const val REMAINING_MIN_MILLIS = 10_000L

        private const val EXPIRY_AHEAD_MAX_SECONDS =
            UnsecuredMessaging.LIFETIME_MAX_SECONDS + Protocol.CLOCK_SKEW_SECONDS
    }
}

/**
 * The eviction order of spec "Holding" (ADR 0014 decision 5) over the frames [held]: a link over its
 * share gives up its own frames closest to expiry; a full hold then gives up a frame of the link furthest
 * over its fair share, else the frame closest to expiry. Only a frame from its own link or the frame
 * closest to expiry must not outlive the frame that evicts it.
 */
private class Eviction(
    private val held: Collection<HeldFrame>,
) {
    /** The frames [frame] would evict, each with why, or null if it finds no room. */
    fun victims(frame: HeldFrame): List<Pair<HeldFrame, Reason>>? = ownVictims(frame)?.let { shared(frame, it) }

    // The frames of [frame]'s own link it evicts to stay within its link's share, or null.
    private fun ownVictims(frame: HeldFrame): List<HeldFrame>? {
        val own = held.filter { it.from == frame.from }.sortedBy { it.expiry }
        var replaced = 0
        while (own.size - replaced + 1 > LINK_MESSAGES_MAX ||
            own.drop(replaced).sumOf { it.bytes.size } + frame.bytes.size > LINK_BYTES_MAX
        ) {
            if (own[replaced].expiry >= frame.expiry) return null
            replaced++
        }
        return own.take(replaced)
    }

    // [victims] and the frames [frame] evicts besides them to fit within the hold, each with why, or null.
    private fun shared(
        frame: HeldFrame,
        victims: List<HeldFrame>,
    ): List<Pair<HeldFrame, Reason>>? {
        val remaining = held.toMutableList().apply { removeAll(victims) }
        val evicted = victims.mapTo(mutableListOf()) { it to Reason.LinkShare }
        while (remaining.size + 1 > Holding.MESSAGES_MAX ||
            remaining.sumOf { it.bytes.size } + frame.bytes.size > Holding.BYTES_MAX
        ) {
            val victim =
                when (val over = furthestOverShare(remaining, frame.from)) {
                    null -> {
                        val closest = remaining.minBy { it.expiry }
                        if (closest.expiry < frame.expiry) closest to Reason.ClosestToExpiry else return null
                    }

                    else -> {
                        over to Reason.LinkShare
                    }
                }
            remaining -= victim.first
            evicted += victim
        }
        return evicted
    }

    // The frame closest to expiry from the link furthest over its fair share of [remaining], if any.
    private fun furthestOverShare(
        remaining: List<HeldFrame>,
        from: NodeId,
    ): HeldFrame? {
        val links = remaining.groupBy { it.from }
        val fair = Holding.MESSAGES_MAX.toLong() * Holding.BYTES_MAX / (links.keys + from).size
        return links.values
            .filter { usage(it) > fair }
            .maxByOrNull { usage(it) }
            ?.minBy { it.expiry }
    }

    private fun usage(frames: List<HeldFrame>): Long =
        maxOf(frames.size.toLong() * Holding.BYTES_MAX, frames.sumOf { it.bytes.size }.toLong() * Holding.MESSAGES_MAX)
}

/**
 * A frame held for others: as relayed, from link [from], with [messageId], toward [destinationTag]
 * (`null` for a broadcast), live until [expiry] in Unix seconds. A `MESSAGE` carries its tombstone
 * [commitment]; other types `null`.
 */
internal class HeldFrame(
    val from: NodeId,
    val messageId: ByteArray,
    val destinationTag: ByteArray?,
    val expiry: Long,
    val bytes: ByteArray,
    val commitment: ByteArray? = null,
) {
    // At most one entry per live lane: admission requires an open lane and unlink removes its entry.
    private val sentTo = mutableSetOf<NodeId>()
    private var unmatchedTombstones: List<Tombstone> = emptyList()

    /** Whether the frame is live at wall-clock [nowMillis]. */
    fun liveAt(nowMillis: Long): Boolean = nowMillis < expiry * Clock.MILLIS_PER_SECOND

    /** The frame to write again, unchanged. */
    fun parcel(): Parcel {
        val lifetime =
            if (destinationTag == null) Parcel.Lifetime(validUntil = remembered(expiry)) else Parcel.Lifetime.UNBOUNDED
        return Parcel(messageId, relayed = true, { bytes }, kind = kind, lifetime = lifetime) {}
    }

    private val kind: Parcel.Kind
        get() =
            when {
                destinationTag == null -> Parcel.Kind.BROADCAST
                commitment != null -> Parcel.Kind.MESSAGE
                else -> Parcel.Kind.OTHER
            }

    /**
     * Queues the frame once per kept link, never back to its incoming peer. A refusal leaves the
     * link eligible on its next hand-over trigger.
     */
    fun handOver(
        peer: NodeId,
        lanes: Lanes,
    ): Boolean {
        if (peer == from || peer in sentTo || !lanes.put(peer, parcel())) return false
        sentTo.add(peer)
        return true
    }

    fun unlinked(peer: NodeId) {
        sentTo.remove(peer)
    }

    /** Defers unmatched receipt proofs, bounded by the receipt's batch limit, until hand-over. */
    fun deferTombstones(tombstones: List<Tombstone>) {
        unmatchedTombstones = tombstones
    }

    /** Takes unmatched proofs for processing after the first hand-over admission. */
    fun takeUnmatchedTombstones(): List<Tombstone> = unmatchedTombstones.also { unmatchedTombstones = emptyList() }
}

private const val LINK_MESSAGES_MAX = Holding.MESSAGES_MAX / Holding.LINK_SHARE_DIVISOR
private const val LINK_BYTES_MAX = Holding.BYTES_MAX / Holding.LINK_SHARE_DIVISOR
