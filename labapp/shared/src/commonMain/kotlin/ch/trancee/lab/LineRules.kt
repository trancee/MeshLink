package ch.trancee.lab

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The schedule and expectations of the `mesh-line-*` scenarios (ticket 43). Phones are named by
 * their position in the line; the ends are the first and the last.
 */
internal object LineRules {
    /**
     * How long after its launch a phone may take to link to its neighbors, and when it starts
     * sending: the phones launch a few seconds apart. On 8 phones in one room each phone first dials
     * and refuses its 5 non-neighbors, about 5 s each, so lines took up to 159 s to link (ticket 62).
     */
    val START: Duration = 180.seconds

    /** The size of every line message. */
    const val SIZE: Int = 256

    /** The unicasts each phone sends each other phone in `mesh-line-unicast`. */
    const val UNICASTS: Int = 5

    /**
     * The time between two unicasts a phone sends in `mesh-line-unicast`, so the line measures
     * delivery rather than one burst's airtime: sent at once, the 8-phone line's 280 low-class floods
     * load its middle link with about 150 kB each way (ticket 62).
     */
    val UNICAST_GAP: Duration = 2.seconds

    /** The broadcasts each end sends in `mesh-line-broadcast`, [BROADCAST_GAP] apart. */
    const val BROADCASTS: Int = 10
    val BROADCAST_GAP: Duration = 2.seconds

    /**
     * How often each phone samples the bytes on its links and its queues: often enough to tell one
     * link's rate while the phones send from another's (ticket 62).
     */
    val SAMPLE_GAP: Duration = 5.seconds

    /** How often each end sends the other a unicast in `mesh-line-churn` and `mesh-line-store`. */
    val CHURN_GAP: Duration = 30.seconds

    /**
     * How long before its end a `mesh-line-churn` or `mesh-line-store` run stops sending, so the last
     * message is delivered.
     */
    val CHURN_QUIET: Duration = 180.seconds

    /** How long a dropped link may take to leave the peers, and then to return. */
    val DROP_LIMIT: Duration = 30.seconds
    val RELINK_LIMIT: Duration = 120.seconds

    /**
     * The relay of a `mesh-line-store` run that stops its node at [STOP_AT] for [OUTAGE]: the one next
     * to the first end, so that end's own outbox keeps its messages and the relay after the gap holds
     * the other end's (spec routing.md "Holding"). The run needs [STORE_PHONES] phones.
     */
    const val STOPPER: Int = 1
    val STOP_AT: Duration = 300.seconds
    val OUTAGE: Duration = 120.seconds
    val STORE_PHONES: IntRange = 4..8

    /** How long a link the line refuses may stay up: its hello and the close right after it. */
    val REFUSAL_LIMIT: Duration = 10.seconds

    /** The positions next to [position] in a line of [size] phones. */
    fun neighbors(
        size: Int,
        position: Int,
    ): List<Int> = listOf(position - 1, position + 1).filter { it in 0 until size }

    /** Whether [position] is an end of a line of [size] phones. */
    fun end(
        size: Int,
        position: Int,
    ): Boolean = position == 0 || position == size - 1

    /**
     * The phone of a `mesh-line-churn` run that drops its link to the last phone: the one before it,
     * which the lab places on Android, since an iOS peripheral can't end a central's connection.
     */
    fun dropper(size: Int): Int = size - 2

    /** When the [dropper] drops its link in a run of [duration]: after its first and second third. */
    fun drops(duration: Duration): List<Duration> = (1 until DROP_PARTS).map { duration * it / DROP_PARTS }

    private const val DROP_PARTS = 3

    /**
     * When each end sends in a `mesh-line-churn` or `mesh-line-store` run of [duration]: every
     * [CHURN_GAP] from [START] on.
     */
    fun churnSends(duration: Duration): List<Duration> =
        generateSequence(START) { it + CHURN_GAP }.takeWhile { it <= duration - CHURN_QUIET }.toList()

    /** The sequences the phone at [position] must receive in [scenario], by sender position. */
    fun expected(
        scenario: String,
        size: Int,
        position: Int,
        duration: Duration,
    ): Map<Int, IntRange> {
        val others = (0 until size).filter { it != position }
        return when (scenario) {
            LabArgs.MESH_LINE_UNICAST -> {
                others.associateWith { 0 until UNICASTS }
            }

            LabArgs.MESH_LINE_BROADCAST -> {
                others.filter { end(size, it) }.associateWith { 0 until BROADCASTS }
            }

            else -> {
                if (end(size, position)) {
                    others.filter { end(size, it) }.associateWith { churnSends(duration).indices }
                } else {
                    emptyMap()
                }
            }
        }
    }
}
