package ch.trancee.lab

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * What the sender of a `link-fragment-break` run saw: on a CoC run ([coc]) the credit waits its
 * bearer switch ended ([switchWakes]); whether its link [broke] while the large message was on its
 * way; the record bytes the new link carried by the message's `Delivered` ([resentBytes], `null` if
 * never read); and the statuses broadcast B1 took, in order, empty if it was never accepted.
 */
internal data class BreakSender(
    val coc: Boolean,
    val switchWakes: Int,
    val broke: Boolean,
    val resentBytes: Long?,
    val firstBroadcast: List<String>,
)

/**
 * What the receiver of a `link-fragment-break` run saw: on a CoC run ([coc]) the wake messages it
 * took ([wakeTaken]) and the credited records it counted ([wakeRecords]) while withholding its
 * credits; whether a link closed before the large message arrived ([brokeFirst]); and how often
 * broadcasts B1 and B2 arrived.
 */
internal data class BreakReceiver(
    val coc: Boolean,
    val wakeTaken: Int,
    val wakeRecords: Int,
    val brokeFirst: Boolean,
    val firstBroadcasts: Int,
    val secondBroadcasts: Int,
)

/**
 * The pass rules of `link-fragment-break` (ticket 140). The receiver withholds its credit grants
 * twice, so the sender runs out: on a CoC run from its start, for [WAKE_MESSAGES] one-record
 * messages that the bearer switch, delayed [SWITCH_DELAY], must wake; and, on every run, after the
 * [BREAK_SIZE] message that the central breaks once [BREAK_AT] bytes moved, for [FILLERS] messages
 * and broadcast B1, releasing only [RELEASE_AFTER] later, once B1 was dropped unwritten.
 */
internal object BreakRules {
    /** The records a link's peer may send before its first grant (spec `gatt-credit-window`). */
    const val CREDIT_WINDOW = 8

    /**
     * More than the [CREDIT_WINDOW], so the sender waits on GATT. A post-quantum session's first
     * message takes about as many records as the window, so under `PostQuantum` the writer also
     * spends the channel's fresh window and waits again until the receiver releases.
     */
    const val WAKE_MESSAGES = 10
    const val WAKE_SIZE = 100
    const val BREAK_SIZE = 32_768
    const val BREAK_AT = 8_192

    /** The most record bytes a message put back after a break may take on the new link: 1.5 × its size. */
    const val RESEND_LIMIT: Long = BREAK_SIZE * 3L / 2
    const val FILLERS = 12
    const val FILLER_SIZE = 100
    const val BROADCAST_SIZE = 100

    /** The node's message lifetime, the shortest a preset allows. */
    const val LIFETIME_SECONDS = 120
    val LIFETIME: Duration = LIFETIME_SECONDS.seconds

    /** The spec's `clock-skew`: a broadcast is dropped this long after it expires. */
    val CLOCK_SKEW: Duration = 30.seconds
    val SWITCH_DELAY: Duration = 5.seconds

    /** How long the receiver withholds for the wake messages before it gives up. */
    val WAKE_LIMIT: Duration = 30.seconds

    /** How long the sender waits after the large message's `Delivered` before the fillers. */
    val FILLER_PAUSE: Duration = 2.seconds

    /** How long after the large message arrived the receiver releases its grants. */
    val RELEASE_AFTER: Duration = 175.seconds

    /** How long the receiver waits for broadcast B2 after it released. */
    val SECOND_BROADCAST_LIMIT: Duration = 60.seconds

    /** The sequence numbers: wake messages from 0, the large message, the fillers, then B1 and B2. */
    const val BREAK_SEQUENCE = WAKE_MESSAGES
    const val FIRST_FILLER = 100
    const val FIRST_BROADCAST = 200
    const val SECOND_BROADCAST = 201

    /** Why the sender's run failed, empty if it passed. */
    fun senderFailures(sender: BreakSender): List<String> =
        buildList {
            if (sender.coc && sender.switchWakes < 1) add("no credit wait ended at the bearer switch")
            if (!sender.broke) add("the link never broke while the $BREAK_SIZE B message was on its way")
            val resent = sender.resentBytes
            when {
                resent == null -> add("the new link's bytes were never read")
                resent > RESEND_LIMIT -> add("the new link carried $resent B by the message's Delivered, more than $RESEND_LIMIT B")
            }
            val statuses = sender.firstBroadcast
            when {
                statuses.isEmpty() -> add("broadcast B1 was never accepted")
                SENT in statuses -> add("broadcast B1 reached $SENT, though it should expire unwritten")
                statuses.last() != EXPIRED -> add("broadcast B1 ended ${statuses.last()}, not $EXPIRED")
            }
        }

    /** Why the receiver's run failed, empty if it passed. */
    fun receiverFailures(receiver: BreakReceiver): List<String> =
        buildList {
            // Granting nothing, the receiver counts records beyond the window only on the switch's fresh one.
            if (receiver.coc && receiver.wakeRecords <= CREDIT_WINDOW) {
                add(
                    "counted ${receiver.wakeRecords} credited records while withholding, none beyond the $CREDIT_WINDOW-record window",
                )
            }
            if (!receiver.brokeFirst) add("the $BREAK_SIZE B message arrived before the link broke")
            if (receiver.firstBroadcasts > 0) {
                add("broadcast B1 arrived ${receiver.firstBroadcasts} times, though it expired unwritten")
            }
            if (receiver.secondBroadcasts != 1) add("broadcast B2 arrived ${receiver.secondBroadcasts} times, not once")
        }

    private const val SENT = "Sent"
    private const val EXPIRED = "Expired"
}
