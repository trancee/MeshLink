package ch.trancee.meshlink.internal

import kotlinx.coroutines.channels.Channel

/**
 * One GATT link's record credits (spec "Flow control", D-75). Each end sends one credited record
 * per credit its peer granted, and grants [HALF] again each time it has received [HALF] credited
 * records. A sender waits for a credit before it starts a record, so it never waits in the middle
 * of one. Not thread-safe: the node's serial dispatcher owns it, with one writer at a time waiting
 * in [awaitReady] and spending its credit.
 */
internal class Credits(
    private val controls: LinkLabControls = LinkLabControls(),
) {
    private var available = 0
    private var stopped = false
    private var waived = false
    private val granted = Channel<Unit>(Channel.CONFLATED)
    private var unacknowledged = 0
    private var waiting = false

    // The grants this end owes its peer while [hold] withholds them.
    private var owed = 0

    /** This end's waits for a credit that its bearer switch ended instead of a grant (lab counts, ticket 140). */
    var switchWakes: Int = 0
        private set

    /** The credits this end granted its peer, the opening window included (lab counts, ticket 33). */
    var creditsGranted: Int = 0
        private set

    /** The credited records this end received from its peer (lab counts, ticket 33). */
    var recordsReceived: Int = 0
        private set

    /** Adds the peer's grant of [credits]; `false` if it would raise this end's credits above [WINDOW]. */
    fun grant(credits: Int): Boolean {
        val within = available + credits <= WINDOW
        if (within) {
            available += credits
            granted.trySend(Unit)
        }
        return within
    }

    /**
     * Ends the need for credits on GATT: a peripheral received its central's `BEARER_SWITCH`, which
     * grants no more there, so its records until its own switch go uncredited (D-49).
     */
    fun waive() {
        wakeBySwitch()
        waived = true
        granted.trySend(Unit)
    }

    /**
     * This end wrote `BEARER_SWITCH`: its records on the channel take credits from a fresh [WINDOW],
     * which its peer grants without a `CREDIT` (D-85).
     */
    fun sending() {
        wakeBySwitch()
        owed = 0
        waived = false
        available = WINDOW
        granted.trySend(Unit)
    }

    /** The peer's `BEARER_SWITCH` arrived: its records on the channel count toward fresh grants (D-85). */
    fun receiving() {
        unacknowledged = 0
        owed = 0
    }

    /** This end's first grant, the full [WINDOW], sent as the link opens. */
    fun opening(): Int {
        creditsGranted += WINDOW
        return WINDOW
    }

    /** Ends every wait for a credit: the link is closing. */
    fun stop() {
        stopped = true
        granted.trySend(Unit)
    }

    /**
     * Waits for a credit, or for credits to be waived; `false` if the link closes first.
     * The record may still be dropped before [spend], which leaves the credit available.
     */
    suspend fun awaitReady(): Boolean {
        waiting = available == 0 && !stopped && !waived
        while (available == 0 && !stopped && !waived) granted.receive()
        waiting = false
        return !stopped
    }

    /** Spends the credit after [awaitReady], unless credits are waived. */
    fun spend() {
        if (!waived) available--
    }

    /** Counts one credited record received from the peer; the credits to grant now, or `null`. */
    fun received(): Int? {
        recordsReceived++
        unacknowledged = (unacknowledged + 1) % HALF
        val grant = HALF.takeIf { unacknowledged == 0 }
        if (grant != null && controls.withholdingCredits) {
            owed += grant
            return null
        }
        creditsGranted += grant ?: 0
        return grant
    }

    /**
     * The grants this end owes its peer, to send now that [LinkLabControls] no longer withholds them; `null`
     * if it owes none or still withholds. A switch drops the grants owed for the old account, as a
     * `CREDIT` for it would no longer be sent.
     */
    fun release(): Int? {
        if (controls.withholdingCredits || owed == 0) return null
        val grant = owed
        owed = 0
        creditsGranted += grant
        return grant
    }

    private fun wakeBySwitch() {
        if (waiting) switchWakes++
        waiting = false
    }

    companion object {
        /** The most credited records a sender may have unacknowledged (spec `gatt-credit-window`). */
        const val WINDOW: Int = 8

        /** The grant a receiver sends per [HALF] credited records received. */
        const val HALF: Int = WINDOW / 2

        /**
         * Whether a record carrying [frame] takes a credit: every frame but `CREDIT`, `CLOSE`,
         * `BEARER_SWITCH` and `REKEY`.
         */
        fun credited(frame: ByteArray): Boolean = frame.isEmpty() || (frame[0].toInt() and BYTE_MASK) !in EXEMPT

        private val EXEMPT =
            setOf(
                LinkFrame.Credit(1).encode()[0].toInt(),
                LinkFrame.Close(CloseReason.NORMAL).encode()[0].toInt(),
                LinkFrame.BearerSwitch.encode()[0].toInt(),
                LinkFrame.Rekey.encode()[0].toInt(),
            )
    }
}
