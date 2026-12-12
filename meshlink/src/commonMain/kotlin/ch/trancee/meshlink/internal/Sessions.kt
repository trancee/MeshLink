package ch.trancee.meshlink.internal

import ch.trancee.meshlink.NodeId

/**
 * A node's end-to-end sessions (spec "Sessions"; D-33, D-34), at most [capacity] of them: the least
 * recently used one is evicted beyond that. A peer's current session is the one this node seals new
 * frames with. A session ends after `e2e-session-max-age`, after `e2e-session-max-messages` frames
 * sealed or opened, when a message sealed with it lapses, or when it loses a crossing: of two sessions
 * with one peer, the one whose initiator has the lower NodeId stays, or the later one if both have the
 * same initiator. An ended session seals nothing more but opens the peer's frames until each message
 * it sealed is answered or expires; a session that lost a crossing to another initiator's also until
 * `message-lifetime-max` past the clock skew after it lost, since the peer may still send in it (D-74).
 * Each session it drops goes to [removed], which wipes its keys once nothing else holds it (ADR 0023).
 *
 * Runs on the node's serial dispatcher.
 */
internal class Sessions(
    private val capacity: Int = CAPACITY,
    private val removed: (Conversation) -> Unit = {},
) {
    // Least recently used first.
    private val records = mutableListOf<Record>()

    /** [conversation] opened at Unix second [nowSeconds]; settles a crossing with the peer's current session. */
    fun open(
        conversation: Conversation,
        nowSeconds: Long,
    ) {
        if (holds(conversation)) return
        val opened = Record(conversation, nowSeconds)
        records.firstOrNull { !it.ended && it.peer == opened.peer }?.let { current ->
            val order = LinkPolicy.compareNodeIds(current.initiator, conversation.initiatorNodeId)
            val loser = if (order < 0) opened else current
            loser.ended = true
            if (order != 0) loser.keptUntilSeconds = nowSeconds + KEPT_SECONDS
        }
        records += opened
        if (records.size > capacity) removed(records.removeAt(0).conversation)
    }

    /** The session this node seals new frames to [peer] with at Unix second [nowSeconds], if any. */
    fun current(
        peer: NodeId,
        nowSeconds: Long,
    ): Conversation? {
        prune(nowSeconds)
        return records.firstOrNull { !it.ended && it.peer == peer }?.let(::use)
    }

    /** The session whose peer's frames come to [tag] at Unix second [nowSeconds], if any. */
    fun owner(
        tag: ByteArray,
        nowSeconds: Long,
    ): Conversation? {
        prune(nowSeconds)
        return records.firstOrNull { it.conversation.owns(tag, nowSeconds) }?.let(::use)
    }

    /** [conversation] sealed the message [draft], which waits for its receipt. */
    fun sealed(
        conversation: Conversation,
        draft: Draft,
    ) {
        records.firstOrNull { it.conversation === conversation }?.let { it.outstanding.add(draft) }
    }

    /** A receipt answered the messages of [messageIds], in whichever session each was sealed. */
    fun answered(messageIds: List<ByteArray>) {
        records.forEach { record ->
            record.outstanding.removeAll { draft -> messageIds.any { it.contentEquals(draft.messageId) } }
        }
        drop { it.ended && it.outstanding.isEmpty() && it.keptUntilSeconds == null }
    }

    /**
     * A message sealed with [conversation] got no receipt in time: the session ends, but still opens the
     * peer's late receipt for it until it is [answered] or expires.
     */
    fun lapsed(conversation: Conversation) {
        records.firstOrNull { it.conversation === conversation }?.ended = true
    }

    /** Whether [conversation] is one of the sessions held. */
    fun holds(conversation: Conversation): Boolean = records.any { it.conversation === conversation }

    /** Forgets every session. */
    fun clear() {
        drop { true }
    }

    private fun use(record: Record): Conversation {
        records -= record
        records += record
        return record.conversation
    }

    private fun prune(nowSeconds: Long) {
        records.forEach { record ->
            record.outstanding.removeAll { it.expiry.toLong() + Protocol.CLOCK_SKEW_SECONDS < nowSeconds }
            val conversation = record.conversation
            val worn = maxOf(conversation.sent, conversation.received) >= MAX_FRAMES
            if (worn || nowSeconds - record.openedSeconds >= MAX_AGE_SECONDS) record.ended = true
        }
        drop { it.ended && it.outstanding.isEmpty() && (it.keptUntilSeconds ?: 0L) < nowSeconds }
    }

    private fun drop(match: (Record) -> Boolean) {
        val dropped = records.filter(match)
        records -= dropped
        dropped.forEach { removed(it.conversation) }
    }

    private class Record(
        val conversation: Conversation,
        val openedSeconds: Long,
    ) {
        val peer = NodeId(conversation.peer)
        val initiator = conversation.initiatorNodeId
        val outstanding = mutableListOf<Draft>()
        var ended = false

        // The last Unix second a session that lost a crossing opens the peer's frames; null for others.
        var keptUntilSeconds: Long? = null
    }

    companion object {
        /** Spec `e2e-session-cache`: the sessions a node holds. */
        const val CAPACITY: Int = 64

        // e2e-session-max-age.
        private const val MAX_AGE_SECONDS = 21_600L

        // e2e-session-max-messages.
        private const val MAX_FRAMES = 4_096

        // D-74: the peer may still send in a crossed-out session for as long as a message lives.
        private const val KEPT_SECONDS =
            UnsecuredMessaging.LIFETIME_MAX_SECONDS.toLong() + Protocol.CLOCK_SKEW_SECONDS
    }
}

/**
 * Reseals [draft] at a fresh nonce in its still-current session, or returns `null` to reuse it.
 * The seal keeps the tombstone: the session already tracks that message ID.
 */
internal fun Sessions.reseal(
    entry: Outbox.Entry,
    draft: Draft,
    clock: Clock,
): Draft? {
    val session = draft.sealer
    if (session !is Conversation || session !== current(entry.to, clock.wallClockSeconds())) return null
    return session.draft(
        entry.payload,
        draft.expiry,
        entry.readReceipt,
        draft.tombstone,
    )
}
