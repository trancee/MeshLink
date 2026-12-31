package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DeliveryStatus
import ch.trancee.meshlink.DensityClass
import ch.trancee.meshlink.FailureReason
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.ReadReceiptRequest
import ch.trancee.meshlink.SendOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * The messages this node accepted and has not finished (ADR 0013 decisions 5, 6, 8 and 9; spec
 * "Origin behavior"). Each one is sent by [transmission] at once, then again after doubling intervals
 * for the node's [density] class until it expires, each of those a `retry`, a large message's at
 * least twice its [Entry.transitMillis] apart (D-65); in the low and medium classes also on each new
 * link, at most once per [LINK_RETRY_GAP_MILLIS] per destination. A direct-only message is sent on
 * each new link to its destination, in every class. A message is `Delivered` when its receipt
 * arrives, until its deadline, and holds its bytes in [capacity] until it finishes. A message that
 * asked for a read receipt is `Read` when it arrives, before or after its delivery receipt; once
 * delivered, [reads] watches for it.
 *
 * Runs on [scope]'s serial dispatcher.
 */
internal class Outbox(
    private val clock: Clock,
    scope: CoroutineScope,
    private val capacity: Capacity,
    private val density: () -> DensityClass,
    private val reads: ReadTracking = ReadTracking {},
    private val transmission: Transmission,
) {
    private val entries = mutableListOf<Entry>()
    private val linkRetries = mutableMapOf<NodeId, Long>()
    private val run = RunScope(scope)

    /** How many messages are unfinished. */
    val size: Int get() = entries.size

    /** Starts a run of the node: messages added from now on live until it [end]s. */
    fun begin() {
        run.begin()
    }

    /** Ends the run: every unfinished message becomes `Failed(Stopped)`. */
    suspend fun end() {
        run.end()
    }

    /** Sends [entry], whose bytes are reserved, or fails it if the run has ended. */
    fun add(entry: Entry) {
        if (!run.isActive) return finish(entry, DeliveryStatus.Failed(FailureReason.Stopped))
        entries += entry
        // Started at once so it is inside live's try before a stop can cancel it.
        entry.life = run.launch(start = CoroutineStart.UNDISPATCHED) { live(entry) }
    }

    /**
     * A link to [peer] completed its hello: its direct-only messages are sent at once, and low and
     * medium classes send each destination's other messages again.
     */
    fun linked(peer: NodeId) {
        val sending = entries.filter { !it.quiet }
        sending.filter { it.directOnly && it.to == peer }.forEach { transmission.send(it, false) }
        if (density() == DensityClass.High) return
        val now = clock.monotonicMillis()
        linkRetries.keys.retainAll(sending.map { it.to }.toSet())
        sending.filter { !it.directOnly }.groupBy { it.to }.forEach { (to, waiting) ->
            val last = linkRetries[to]
            if (last == null || now - last >= LINK_RETRY_GAP_MILLIS) {
                linkRetries[to] = now
                waiting.forEach { transmission.send(it, false) }
            }
        }
    }

    /**
     * Sends again the unfinished messages that [match], each once [gapMillis] have passed since it was
     * last sent: next if they have, else when they have. A message waits for one such send at a time.
     */
    fun found(
        gapMillis: Long,
        match: (Entry) -> Boolean,
    ) {
        val now = clock.monotonicMillis()
        entries.filter { !it.flushing && match(it) }.forEach { entry ->
            entry.flushing = true
            after(entry, entry.sentMillis + gapMillis - now) {
                entry.flushing = false
                transmission.send(entry, false)
            }
        }
    }

    /** Runs [action] after [delayMillis] unless [entry] has finished by then. */
    fun after(
        entry: Entry,
        delayMillis: Long,
        action: () -> Unit,
    ) {
        run.launch {
            delay(delayMillis)
            if (!entry.quiet) action()
        }
    }

    /**
     * [from]'s [answer] arrived for [messageIds]. A delivery receipt makes those of its messages
     * `Delivered`, a read receipt those that asked for one `Read`; after a not-taken notice no copy of
     * them written so far is unanswered (spec "Not-taken notices"). A message matches by its kept
     * `message_id`, so an answer for a copy sent before its session lapsed still counts while its new
     * draft waits.
     */
    fun answered(
        from: NodeId,
        messageIds: List<ByteArray>,
        answer: Answer = Answer.DELIVERED,
    ) {
        val read = answer == Answer.READ
        val listed =
            entries.mapNotNull { entry ->
                val tombstone = entry.tombstone ?: return@mapNotNull null
                val id = tombstone.messageId.takeIf { id -> messageIds.any { it.contentEquals(id) } }
                id?.takeIf { entry.to == from && (entry.readReceipt || !read) }?.let { entry to it }
            }
        if (answer == Answer.NOT_TAKEN) {
            listed.forEach { (entry, _) -> entry.answered() }
            return
        }
        listed.forEach { (entry, id) ->
            finish(entry, if (read) DeliveryStatus.Read else DeliveryStatus.Delivered)
            if (entry.readReceipt && !read) reads.track(from, id, entry.status)
        }
        if (read) reads.read(from, messageIds)
    }

    /** The node has no link left: messages not yet sent are `Held`. */
    fun unreachable() {
        entries.forEach { it.hold() }
    }

    private suspend fun live(entry: Entry) {
        try {
            coroutineScope {
                val retries = launch(start = CoroutineStart.UNDISPATCHED) { retry(entry) }
                delay(entry.expiry * Clock.MILLIS_PER_SECOND - clock.wallClockMillis())
                retries.cancel()
            }
            // Past its expiry nothing sends it again, but a late receipt still delivers it.
            entry.retireCopies(transmission.withdraw)
            delay(entry.deadlineMillis - clock.wallClockMillis())
            finish(entry, DeliveryStatus.Expired)
        } finally {
            finish(entry, DeliveryStatus.Failed(FailureReason.Stopped))
        }
    }

    private suspend fun retry(entry: Entry) {
        var doublings = 0
        var retry = false
        while (true) {
            entry.retried(clock.monotonicMillis())
            transmission.send(entry, retry)
            retry = true
            val interval = retryMillis(density(), doublings)
            delay(interval)
            // A large message's transit time is known only once it goes on a route, perhaps after the
            // interval began; its retry waits at least twice that (D-65).
            delay(2 * entry.transitMillis - interval)
            doublings = minOf(doublings + 1, DOUBLINGS_MAX)
            entry.retries++
        }
    }

    private fun finish(
        entry: Entry,
        status: DeliveryStatus,
    ) {
        if (entry.done) return
        entry.done = true
        entry.retireCopies(transmission.withdraw)
        entry.status.value = entry.status.value.then(status)
        entries -= entry
        capacity.release(entry.size)
        entry.life?.cancel()
    }

    /** Places outgoing copies on the network and withdraws them when the send ends. */
    class Transmission(
        val withdraw: (messageId: ByteArray) -> Unit,
        val send: (entry: Entry, retry: Boolean) -> Unit,
    )

    /** What a peer's answer for its messages says. */
    enum class Answer {
        /** A delivery receipt: its app took them. */
        DELIVERED,

        /** A read receipt: its app read them. */
        READ,

        /** A not-taken notice: it opened them in their session, but its app hasn't taken them. */
        NOT_TAKEN,
    }

    /**
     * One message of [payload] to [to], whose bytes are reserved, expiring at Unix second [expiry] and
     * ending at [deadlineMillis] wall-clock time, sent as [options] say, whose read receipt request the
     * node resolved.
     */
    class Entry(
        val to: NodeId,
        val payload: ByteArray,
        val expiry: Long,
        val status: MutableStateFlow<DeliveryStatus>,
        val deadlineMillis: Long,
        options: SendOptions,
    ) {
        /** Whether only a link to [to] carries this message. */
        val directOnly: Boolean = options.directOnly

        /** Whether this is a large message (spec "Size classes"), which is never flooded. */
        val large: Boolean = payload.size > MessageContent.PAYLOAD_SMALL_MAX

        /** Whether this message asks for a read receipt. */
        val readReceipt: Boolean = options.readReceipt == ReadReceiptRequest.Request

        /** The reserved bytes. */
        val size: Int get() = payload.size

        /**
         * The message's current draft, which may be replaced by a timed retry; `null` before its first
         * send or while waiting to seal a new draft after a lapse. Each draft sets [tombstone].
         */
        var draft: Draft? = null
            set(value) {
                field = value
                value?.let { tombstone = it.tombstone }
            }

        /**
         * The `message_id` and tombstone secret of this message's first draft, which a draft sealed again
         * after its session lapsed keeps, so its destination takes it once; `null` before.
         */
        var tombstone: Tombstone? = null
            private set

        /** The timed retries so far: the sends after the first on the retry schedule. */
        var retries = 0

        /** [retries] when [draft] was first sealed in its session or as a first message. */
        var draftedAt = 0

        /**
         * When each send's first copy was written to a link, by the monotonic clock, keyed by its timed
         * retry, 0 for the first send; only sends since [draft] was drafted or the latest not-taken notice.
         */
        private val unanswered = mutableMapOf<Int, Long>()

        /** No copy written so far is unanswered: [draft] is new or a not-taken notice for it arrived. */
        fun answered() {
            unanswered.clear()
        }

        /** When the send before the latest one began, by the monotonic clock; none before the second send. */
        private var previousSendMillis = Long.MIN_VALUE

        /** When the latest send began, by the monotonic clock. */
        private var latestSendMillis = Long.MIN_VALUE

        /** A send, the first or a timed retry, begins at [nowMillis]. */
        fun retried(nowMillis: Long) {
            previousSendMillis = latestSendMillis
            latestSendMillis = nowMillis
        }

        /**
         * The sends with no answer since whose copy was written before the previous send began, so each had
         * a whole retry interval to be answered: a copy still queued, on this node or in its link, can't be
         * answered yet (spec "Sessions").
         */
        val unansweredSends: Int get() = unanswered.values.count { it < previousSendMillis }

        var done = false

        /** The message's retries and deadline; `null` if it never went live. */
        var life: Job? = null

        /** Whether nothing sends this message again: it expired or finished. */
        var quiet = false
            private set

        /** Stops this message from being sent again and withdraws its lane copies. */
        fun retireCopies(withdraw: (messageId: ByteArray) -> Unit) {
            if (quiet) return
            quiet = true
            tombstone?.let { withdraw(it.messageId) }
        }

        /** Whether this message was sent once more by a new search (spec "Origin behavior"). */
        var resent = false

        /** When this message was last sent, by the monotonic clock; 0 before its first send. */
        var sentMillis = 0L

        /** Whether this message waits to be sent on a route just found. */
        var flushing = false

        /** The hop count of the route this message last went on, 1 on a direct link; 0 before its first send. */
        var hops = 0

        /** This message's latest send went on a route or its destination's link, not by flood or search. */
        var placed = false

        /**
         * How long a large message is assumed to take to cross its [hops] (D-65): `large-transit-margin` ×
         * its size ÷ `large-transit-rate` per hop; 0 for a small message.
         */
        val transitMillis: Long
            get() =
                if (large) {
                    size.toLong() * hops * LARGE_TRANSIT_MARGIN_PERCENT * Clock.MILLIS_PER_SECOND /
                        (PERCENT * LARGE_TRANSIT_RATE)
                } else {
                    0
                }

        /** A write at [nowMillis] of this message's copy from timed retry [retry], 0 for the first send, succeeded. */
        fun sent(
            retry: Int,
            nowMillis: Long,
        ) {
            unanswered.getOrPut(retry) { nowMillis }
            status.value = status.value.then(DeliveryStatus.Sent)
        }

        /** The node lost its last link: this message, if not yet sent, is `Held`. */
        fun hold() {
            if (status.value == DeliveryStatus.Queued) status.value = status.value.then(DeliveryStatus.Held)
        }

        /** A send found no link or no route to take this message: it is `Held` unless it finished. */
        fun held() {
            status.value = status.value.then(DeliveryStatus.Held)
        }
    }

    companion object {
        /** `link-retry-gap`: the least time between two new-link retries to one destination. */
        const val LINK_RETRY_GAP_MILLIS: Long = 5_000

        // large-transit-rate, in B/s, and large-transit-margin, in percent (D-65).
        private const val LARGE_TRANSIT_RATE = 20_000L
        private const val LARGE_TRANSIT_MARGIN_PERCENT = 150L
        private const val PERCENT = 100L

        // retry-min-medium to retry-max-medium; the low and high classes share 5 s to 60 s (D-62).
        private val MEDIUM = 2_000L to 30_000L
        private val LOW_AND_HIGH = 5_000L to 60_000L

        /** Enough doublings to reach either maximum. */
        const val DOUBLINGS_MAX: Int = 5

        /** The wait after a send that followed [doublings] doublings, in [density]'s class (spec "Origin behavior"). */
        fun retryMillis(
            density: DensityClass,
            doublings: Int,
        ): Long {
            val (min, max) = if (density == DensityClass.Medium) MEDIUM else LOW_AND_HIGH
            return minOf(min shl doublings, max)
        }
    }
}
