package ch.trancee.meshlink.internal

import ch.trancee.meshlink.NodeId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/**
 * One outbound lane per linked peer. Relays and generated receipts/control each have their own cap;
 * app sends have an independent reservation in [Capacity]. New copies replace queued copies in
 * place within their class. A claim reserves its slot until its write settles, including while a
 * duplicate link replaces its writer.
 *
 * With [broadcastPriority], a new `BROADCAST` goes ahead of the waiting `MESSAGE` frames, behind the
 * other frames waiting; each waiting `MESSAGE` lets at most [OVERTAKES_MAX] broadcasts ahead of it.
 *
 * Runs on the node's serial dispatcher.
 */
internal class Lanes(
    private val broadcastPriority: Boolean = false,
) {
    private val byPeer = mutableMapOf<NodeId, Lane>()
    private val changes = MutableStateFlow(0L)

    /** The peers with a lane: those linked now. */
    val peers: List<NodeId> get() = byPeer.keys.toList()

    /** Opens [peer]'s lane, keeping its frames if it is already open. */
    fun open(peer: NodeId) {
        byPeer.getOrPut(peer, ::Lane)
    }

    /** Closes [peer]'s lane and drops its frames. */
    fun close(peer: NodeId) {
        byPeer -= peer
    }

    /** Queues [parcel] for [peer]; returns whether its lane took it. */
    fun put(
        peer: NodeId,
        parcel: Parcel,
    ): Boolean {
        val lane = byPeer[peer] ?: return false
        val waiting = lane.waiting
        val at = waiting.indexOfFirst { it.parcel.matches(parcel) }
        val took =
            when {
                at >= 0 -> true.also { waiting[at] = Slot(parcel, waiting[at].overtaken) }
                lane.hasRoom(parcel) -> true.also { waiting.queue(parcel) }
                else -> false
            }
        if (took) changes.value++
        return took
    }

    private fun ArrayDeque<Slot>.queue(parcel: Parcel) {
        val ahead =
            if (broadcastPriority && parcel.kind == Parcel.Kind.BROADCAST) {
                val open = indexOfLast { it.waiting && it.overtaken >= OVERTAKES_MAX } + 1
                (open until size).firstOrNull { this[it].waiting }
            } else {
                null
            }
        if (ahead == null) {
            add(Slot(parcel))
        } else {
            add(ahead, Slot(parcel))
            for (index in ahead + 1 until size) this[index].overtaken++
        }
    }

    /** Retires a terminal app send from every lane before its reservation is released. */
    fun withdraw(messageId: ByteArray) {
        byPeer.values.forEach { lane ->
            lane.waiting.removeAll { it.parcel.reserves(messageId) }
            lane.claim?.withdraw(messageId)
        }
    }

    /** Takes a wanted frame and reserves one writer for [peer] until [settled]. */
    suspend fun next(peer: NodeId): Claim {
        while (true) {
            val seen = changes.value
            val lane = byPeer[peer]
            if (lane != null && lane.claim == null) {
                while (lane.waiting.isNotEmpty()) {
                    val slot = lane.waiting.removeFirst()
                    if (slot.parcel.lifetime.wanted()) {
                        return Claim(slot.parcel, slot.overtaken).also { lane.claim = it }
                    }
                }
            }
            changes.first { it != seen }
        }
    }

    /** Whether a frame of this node's app message [messageId] is being written on a link. */
    fun writing(messageId: ByteArray): Boolean =
        byPeer.values.any { lane ->
            val parcel = lane.claim?.parcel
            parcel?.reserves(messageId) == true
        }

    /** Returns a still-wanted failed claim to the front, unless a newer copy already waits. */
    fun settled(
        peer: NodeId,
        claim: Claim,
        result: Settled,
    ) {
        val lane = byPeer[peer] ?: return
        if (lane.claim !== claim) return
        lane.claim = null
        val parcel = claim.parcel?.takeIf { result == Settled.FAILED && it.lifetime.wanted() }
        if (parcel != null && lane.waiting.none { it.parcel.matches(parcel) }) {
            lane.waiting.addFirst(Slot(parcel, claim.overtaken))
        }
        if (lane.waiting.isNotEmpty()) changes.value++
    }

    companion object {
        /** The most relayed frames one lane holds. */
        const val CAPACITY: Int = 32

        /** `generated-queue-max`: enough GRAFTs for a full offer of broadcasts and held unicasts. */
        const val GENERATED_CAPACITY: Int = LinkFrame.CatchUp.OFFERED_MAX + LinkFrame.CatchUp.HELD_MAX

        /** The most broadcasts a waiting `MESSAGE` lets ahead of it under broadcast priority. */
        const val OVERTAKES_MAX: Int = 3
    }

    class Claim internal constructor(
        parcel: Parcel,
        internal val overtaken: Int,
    ) {
        var parcel: Parcel? = parcel
            private set

        fun withdraw(messageId: ByteArray) {
            if (parcel?.reserves(messageId) == true) parcel = null
        }
    }

    private class Lane {
        val waiting = ArrayDeque<Slot>()
        var claim: Claim? = null

        fun hasRoom(parcel: Parcel): Boolean {
            if (parcel.lifetime.reserved) return true
            val cap = if (parcel.relayed) CAPACITY else GENERATED_CAPACITY
            val writing = if (claim?.parcel?.sameClass(parcel) == true) 1 else 0
            return writing + waiting.count { it.parcel.sameClass(parcel) } < cap
        }
    }

    // A parcel in a lane, with the broadcasts let ahead of it there.
    private class Slot(
        val parcel: Parcel,
        var overtaken: Int = 0,
    ) {
        val waiting: Boolean get() = parcel.kind == Parcel.Kind.MESSAGE
    }
}

/**
 * A frame waiting in a lane: another node's frame if [relayed], otherwise locally generated unless
 * its [lifetime] is backed by an app send in [Capacity]. [render] makes its bytes at write time;
 * [settle] hears how the write ended.
 */
internal class Parcel(
    val messageId: ByteArray,
    val relayed: Boolean,
    val render: () -> ByteArray,
    val kind: Kind = Kind.OTHER,
    val lifetime: Lifetime = Lifetime.UNBOUNDED,
    val settle: (Settled) -> Unit,
) {
    fun sameClass(other: Parcel): Boolean = relayed == other.relayed && lifetime.reserved == other.lifetime.reserved

    fun matches(other: Parcel): Boolean = sameClass(other) && messageId.contentEquals(other.messageId)

    fun reserves(id: ByteArray): Boolean = lifetime.reserved && messageId.contentEquals(id)

    /** Whether an app reservation backs the parcel, and how long it may wait to start writing. */
    class Lifetime(
        val reserved: Boolean = false,
        private val validUntil: Long = Long.MAX_VALUE,
        val wanted: () -> Boolean = { true },
    ) {
        fun writable(clock: Clock): Boolean {
            if (!wanted()) return false
            return validUntil == Long.MAX_VALUE || clock.wallClockMillis() < validUntil
        }

        companion object {
            val UNBOUNDED: Lifetime = Lifetime()
        }
    }

    /** What a lane's broadcast priority sees of a frame. */
    enum class Kind {
        /** A `BROADCAST` frame. */
        BROADCAST,

        /** A `MESSAGE` frame. */
        MESSAGE,

        /** Any other frame. */
        OTHER,
    }
}
