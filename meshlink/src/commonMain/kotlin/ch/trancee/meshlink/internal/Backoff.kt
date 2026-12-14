package ch.trancee.meshlink.internal

/**
 * Which link candidates a node keeps undialed, and until when (v1 parameters, "Dial backoff to one
 * peer"): one whose dial failed for [FIRST_BACKOFF_MILLIS], or [REPEATED_BACKOFF_MILLIS] after an
 * earlier failure until a kept link clears its failures; one whose dial failed only transiently
 * for [FIRST_BACKOFF_MILLIS] every time, without counting a failure [D-79]; and one whose peer
 * closed its kept link or whose link the node freed for [COOL_DOWN_MILLIS], except that a peer
 * that closed because it was shutting down is dialable again once heard at its address more than
 * [QUIET_MILLIS] after the close [D-89]. Not thread-safe: [Views] calls it on the node's serial dispatcher.
 */
internal class Backoff(
    private val clock: Clock,
) {
    // Consecutive failed dials to each candidate, and when each backed-off or cooled-down one may be dialed.
    private val failures = mutableMapOf<PeerHandle, Int>()
    private val until = mutableMapOf<PeerHandle, Long>()

    // When each cooled-down handle's peer closed its kept link because it was shutting down.
    private val shutDown = mutableMapOf<PeerHandle, Long>()

    /** Ends every backoff due at [now] and forgets the failures of handles not among [candidates]. */
    fun update(
        candidates: Set<PeerHandle>,
        now: Long,
    ) {
        failures.keys.retainAll(candidates)
        until.values.removeAll { it <= now }
        shutDown.keys.retainAll(until.keys)
    }

    /**
     * [handle] was last heard [at] on the monotonic clock: if its peer shut down more than
     * [QUIET_MILLIS] earlier, its address is alive again, so its cool-down ends.
     */
    fun heard(
        handle: PeerHandle,
        at: Long,
    ) {
        val closed = shutDown[handle] ?: return
        if (at > closed + QUIET_MILLIS) {
            shutDown.remove(handle)
            until.remove(handle)
        }
    }

    /** Whether [handle] is backed off or cooled down, as of the last [update]. */
    operator fun contains(handle: PeerHandle): Boolean = handle in until

    /**
     * A dial to [handle] ended with [outcome]: a kept link clears its failures, a failure backs it off,
     * and a transient failure backs it off briefly without counting.
     */
    fun dialed(
        handle: PeerHandle,
        outcome: DialOutcome,
    ) {
        when (outcome) {
            DialOutcome.KEPT -> {
                failures.remove(handle)
            }

            DialOutcome.TRANSIENT -> {
                until[handle] = clock.monotonicMillis() + FIRST_BACKOFF_MILLIS
            }

            DialOutcome.FAILED -> {
                val count = (failures[handle] ?: 0) + 1
                failures[handle] = count
                val backoff = if (count == 1) FIRST_BACKOFF_MILLIS else REPEATED_BACKOFF_MILLIS
                until[handle] = clock.monotonicMillis() + backoff
            }
        }
    }

    /** Keeps [handle] undialed for [COOL_DOWN_MILLIS]: its peer closed its kept link, or the node freed it. */
    fun coolDown(handle: PeerHandle) {
        until[handle] = clock.monotonicMillis() + COOL_DOWN_MILLIS
        shutDown.remove(handle)
    }

    /**
     * Keeps [handle] undialed: its peer closed its kept link because it was shutting down. Until
     * [heard] there more than [QUIET_MILLIS] after now, the address may be one the restarted peer no
     * longer uses: a stopping advertiser is still heard for a few seconds.
     */
    fun shutDown(handle: PeerHandle) {
        val now = clock.monotonicMillis()
        until[handle] = now + COOL_DOWN_MILLIS
        shutDown[handle] = now
    }

    companion object {
        /** How long a candidate stays undialed after its first failed dial. */
        const val FIRST_BACKOFF_MILLIS: Long = 3_000

        /** How long a candidate stays undialed after a repeated failed dial. */
        const val REPEATED_BACKOFF_MILLIS: Long = 60_000

        /** How long a candidate stays undialed after its peer closed its kept link or the node freed it. */
        const val COOL_DOWN_MILLIS: Long = 120_000

        /** How long after a shutdown close a sighting of the peer's address does not end its cool-down. */
        const val QUIET_MILLIS: Long = 10_000
    }
}

/** How a dial to a link candidate ended, as [Backoff] counts it. */
internal enum class DialOutcome {
    /** The dial opened a link the node kept. */
    KEPT,

    /** Every connect attempt failed transiently: lost in the air, not a sign the peer is gone. */
    TRANSIENT,

    /** The dial failed otherwise, or its link was not kept. */
    FAILED,
    ;

    companion object {
        /** How a dial ended whose connect gave the failed [result]: transient only for a transient failure. */
        fun failed(result: RadioResult<*>): DialOutcome =
            if ((result as? RadioResult.Failed)?.reason == RadioFailure.TRANSIENT) TRANSIENT else FAILED
    }
}
