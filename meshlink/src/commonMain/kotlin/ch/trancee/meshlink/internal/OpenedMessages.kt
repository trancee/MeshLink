package ch.trancee.meshlink.internal

/**
 * A secured node's admitted transport messages and opened first messages, by message_id, with how
 * their receipts go, until they expire past the clock skew: at most [MAX] (spec `e2e-opened-messages`),
 * the oldest forgotten first. A forgotten message's conversation is wiped once neither a session
 * ([held]) nor another opened message holds it. An unanswered first message's conversation is kept
 * until [clear]: its answer still opens the session if the app takes it late (ADR 0023).
 */
internal class OpenedMessages(
    private val held: (Conversation) -> Boolean,
) {
    private val entries = mutableMapOf<List<Byte>, Pair<Reply, Delivery>>()

    /** How the receipt for the message [messageId] goes, and its delivery, while it is remembered. */
    operator fun get(messageId: ByteArray): Pair<Reply, Delivery>? = entries[messageId.toList()]

    /** Remembers [delivery], whose receipt goes by [reply]; forgets the oldest past [MAX]. */
    fun remember(
        reply: Reply,
        delivery: Delivery,
    ) {
        entries[delivery.tombstone.messageId.toList()] = reply to delivery
        if (entries.size > MAX) {
            val oldest = entries.keys.first()
            val (oldestReply, _) = entries.getValue(oldest)
            entries.remove(oldest)
            release(listOf(oldestReply))
        }
    }

    /** Whether the receipt of a remembered message goes in [conversation]. */
    fun holds(conversation: Conversation): Boolean =
        entries.values.any { (reply, _) ->
            reply.conversation === conversation
        }

    /** Forgets the messages expired past the clock skew at Unix second [nowSeconds]. */
    fun forget(nowSeconds: Long) {
        val expired =
            entries.values.filter { (_, delivery) ->
                delivery.expiry.toLong() + Protocol.CLOCK_SKEW_SECONDS < nowSeconds
            }
        entries.values.removeAll(expired)
        release(expired.map { (reply, _) -> reply })
    }

    /** Forgets every message and wipes each of their conversations that no session holds, answered or not. */
    fun clear() {
        val conversations = entries.values.map { (reply, _) -> reply.conversation }.distinct()
        entries.clear()
        conversations.filterNot(held).forEach(Conversation::destroy)
    }

    private fun release(replies: List<Reply>) {
        replies
            .filter { it !is Reply.First || it.answered }
            .map { it.conversation }
            .distinct()
            .filterNot { held(it) || holds(it) }
            .forEach(Conversation::destroy)
    }

    private companion object {
        /** Spec `e2e-opened-messages`. */
        const val MAX = 1_000
    }
}
