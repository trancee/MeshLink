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
 * it drained, how many messages it took, and how long after the first refusal it drained, `null`
 * if none came.
 */
internal data class DrainCycle(
    val index: Int,
    val early: Boolean,
    val refusals: Int,
    val taken: Int,
    val waited: Duration?,
)

/**
 * The pass rules of `inbox-full` (ticket 138). Each of [CYCLES] cycles fills the receiver's
 * per-sender inbox bound with [FILLERS] messages of [SIZE] bytes and sends one more, which the
 * inbox refuses. An [early] cycle drains at the first refusal; a late one waits at least [WINDOW]
 * after it, for the coalesced repeat that a refused retry brings, so it drains between retries.
 * Either way a later retry delivers the refused message. The rules judge from the receiver, not by
 * the time since the probe: `Sent` means a copy was written, and on a slow link the probe's first
 * copy can reach the receiver after its first retries are due (ticket 138, decision 5).
 */
internal object InboxRules {
    const val CYCLES = 4
    const val SIZE = 4_096

    /** The fillers of a cycle: [SIZE] × 64 is the inbox's 256 KiB per-sender bound. */
    const val FILLERS = 64

    /** The fillers and the probe. */
    const val MESSAGES = FILLERS + 1

    /** The window in which the diagnostics coalesce repeated `ML7003 InboxFull` refusals. */
    val WINDOW: Duration = 10.seconds

    /** Whether cycle [index] drains early: every other one, starting with the first. */
    fun early(index: Int): Boolean = index % 2 == 0

    /** Why the sender's [cycles] failed, empty if they passed. */
    fun fillFailures(cycles: List<FillCycle>): List<String> =
        buildList {
            cycles.forEach { cycle ->
                val name = name(cycle.index, cycle.early)
                if (cycle.delivered < MESSAGES || cycle.slowest == null) {
                    add("$name: ${cycle.delivered} of $MESSAGES messages Delivered")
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
                    cycle.refusals == 0 -> {
                        add("$name: the inbox never refused a message")
                    }

                    !cycle.early && (cycle.waited ?: Duration.ZERO) < WINDOW -> {
                        add("$name: it drained ${cycle.waited} after the first refusal, before the $WINDOW coalescing window closed")
                    }

                    cycle.taken < MESSAGES -> {
                        add("$name: took ${cycle.taken} of $MESSAGES messages")
                    }
                }
            }
            if (cycles.size < CYCLES) add("only ${cycles.size} of $CYCLES drain cycles ran")
        }

    private fun name(
        index: Int,
        early: Boolean,
    ) = "cycle $index (${if (early) "early" else "late"} drain)"
}
