package ch.trancee.lab

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** One stop and restart of a `link-stop` run; a `null` time means it never happened. */
internal data class StopCycle(
    val index: Int,
    val cancelled: Boolean,
    val stoppedAfter: Duration?,
    val running: Boolean,
    val relinkedAfter: Duration?,
)

/**
 * The pass rules of `link-stop` (ticket 136): [CYCLES] stops under load, each [Stopped][ch.trancee.meshlink.MeshState.Stopped]
 * within [STOP_LIMIT] even when the caller cancels it, [Running][ch.trancee.meshlink.MeshState.Running]
 * again after `start()`, and the peer direct again within [RELINK_LIMIT].
 */
internal object StopRules {
    const val CYCLES = 20

    /** The `CLOSE` write grace of `stop()`, 5 s, plus the radio's teardown. */
    val STOP_LIMIT = 10.seconds
    val RELINK_LIMIT = 60.seconds

    /** Whether cycle [index] cancels its `stop()` call: every fourth, starting with the first. */
    fun cancelled(index: Int): Boolean = index % CANCEL_EVERY == 0

    /** Why the [cycles] failed, empty if they passed. */
    fun failures(cycles: List<StopCycle>): List<String> =
        buildList {
            cycles.forEach { cycle ->
                val name = if (cycle.cancelled) "cycle ${cycle.index} (cancelled stop)" else "cycle ${cycle.index}"
                val stopped = cycle.stoppedAfter
                when {
                    stopped == null -> {
                        add("$name: never reached Stopped")
                    }

                    stopped > STOP_LIMIT -> {
                        add("$name: Stopped after $stopped, not within $STOP_LIMIT")
                    }

                    !cycle.running -> {
                        add("$name: not Running after start()")
                    }

                    cycle.relinkedAfter.let { it == null || it > RELINK_LIMIT } -> {
                        add("$name: the peer did not relink within $RELINK_LIMIT")
                    }
                }
            }
            if (cycles.size < CYCLES) add("only ${cycles.size} of $CYCLES stop cycles ran")
        }

    private const val CANCEL_EVERY = 4
}
