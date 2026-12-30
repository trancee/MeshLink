package ch.trancee.lab

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * One fill of an `inbox-full` run, on the sender: how many of its [InboxRules.MESSAGES] ended
 * `Delivered`, and how long after the probe the last of them did, `null` if one never did.
 */
internal data class FillCycle(
    val index: Int,
    val early: Boolean,
    val delivered: Int,
    val slowest: Duration?,
)

/**
 * One drain of an `inbox-full` run, on the receiver: the `ML7003 InboxFull` refusals it saw before
 * it drained, and how many messages it took.
 */
internal data class DrainCycle(
    val index: Int,
    val early: Boolean,
    val refusals: Int,
    val taken: Int,
)

/**
 * The pass rules of `inbox-full` (ticket 138). Each of [CYCLES] cycles fills the receiver's
 * per-sender inbox bound with [FILLERS] messages of [SIZE] bytes and sends one more, which the
 * inbox refuses. An [early] cycle drains at the first refusal, before the first retry, so the
 * re-sealed retry delivers it: every message `Delivered` within [SECOND_RETRY] of the probe. A late
 * cycle drains at the coalesced repeat refusal, after the refused first retry and before the second,
 * so the second retry delivers it.
 */
internal object InboxRules {
    const val CYCLES = 4
    const val SIZE = 4_096

    /** The fillers of a cycle: [SIZE] × 64 is the inbox's 256 KiB per-sender bound. */
    const val FILLERS = 64

    /** The fillers and the probe. */
    const val MESSAGES = FILLERS + 1

    /** When the low density class retries the second time: 5 s, then 10 s later. */
    val SECOND_RETRY: Duration = 15.seconds

    /** Whether cycle [index] drains early: every other one, starting with the first. */
    fun early(index: Int): Boolean = index % 2 == 0

    /** Why the sender's [cycles] failed, empty if they passed. */
    fun fillFailures(cycles: List<FillCycle>): List<String> =
        buildList {
            cycles.forEach { cycle ->
                val name = name(cycle.index, cycle.early)
                val slowest = cycle.slowest
                when {
                    cycle.delivered < MESSAGES || slowest == null -> {
                        add("$name: ${cycle.delivered} of $MESSAGES messages Delivered")
                    }

                    cycle.early && slowest > SECOND_RETRY -> {
                        add("$name: its last message was Delivered $slowest after the probe, not within $SECOND_RETRY")
                    }
                }
            }
            if (cycles.size < CYCLES) add("only ${cycles.size} of $CYCLES fill cycles ran")
        }

    /** Why the receiver's [cycles] failed, empty if they passed. */
    fun drainFailures(cycles: List<DrainCycle>): List<String> =
        buildList {
            cycles.forEach { cycle ->
                val name = name(cycle.index, cycle.early)
                when {
                    cycle.refusals == 0 -> add("$name: the inbox never refused a message")
                    !cycle.early && cycle.refusals < 2 -> add("$name: the first retry was not refused before the drain")
                    cycle.taken < MESSAGES -> add("$name: took ${cycle.taken} of $MESSAGES messages")
                }
            }
            if (cycles.size < CYCLES) add("only ${cycles.size} of $CYCLES drain cycles ran")
        }

    private fun name(
        index: Int,
        early: Boolean,
    ) = "cycle $index (${if (early) "early" else "late"} drain)"
}
