package ch.trancee.lab

import ch.trancee.meshlink.internal.LinkChannels
import ch.trancee.meshlink.internal.LinkRole
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** How a `link-coc-interrupt` cycle interrupts the L2CAP CoC upgrade. */
internal enum class Interruption {
    /** The interrupter drops the link, as if the radio lost it. */
    Drop,

    /** The interrupter stops its node, then starts it again. */
    Stop,
}

/**
 * One interrupted upgrade of a `link-coc-interrupt` run: whether the link was [settled] on CoC
 * before it, how many channels were open when the fresh `LinkOpened` came ([openAtInterrupt],
 * `null` if none came), how long until no channel was open, or the node [Stopped][ch.trancee.meshlink.MeshState.Stopped]
 * ([clearedAfter]), what the radio held then ([left]), and how long until the peer was direct on
 * CoC again ([relinkedAfter]). A `null` time means it never happened.
 */
internal data class InterruptCycle(
    val index: Int,
    val interruption: Interruption,
    val settled: Boolean,
    val openAtInterrupt: Int?,
    val clearedAfter: Duration?,
    val left: LinkChannels?,
    val relinkedAfter: Duration?,
)

/**
 * The pass rules of `link-coc-interrupt` (ticket 137). The interrupter runs [CYCLES] cycles, each
 * interrupting the CoC upgrade at a fresh `LinkOpened`: a drop leaves no channel open within
 * [CLEAR_LIMIT], a stop leaves no channel and no PSM within [CLEAR_LIMIT] once Stopped (Android
 * closes its sockets on another thread), and the peer is direct on CoC
 * again within [RELINK_LIMIT]. Then the owner turns Bluetooth off at [BLUETOOTH_OFF] and on at
 * [BLUETOOTH_ON] on the interrupter, which holds nothing meanwhile, and sends the other phone to
 * the background at [BACKGROUND] and back at [FOREGROUND]. At the check each phone has its peer
 * direct on exactly one channel.
 */
internal object CocInterruptRules {
    const val CYCLES = 6

    /** How long a dropped link, or a stopped node, may keep a channel open: the radio closes it on its own thread. */
    val CLEAR_LIMIT = 2.seconds
    val RELINK_LIMIT = 60.seconds

    /** What a radio holds once it released every channel and withdrew every PSM. */
    val NO_CHANNELS = LinkChannels(open = 0, published = 0)

    /** Longer than the diagnostics coalescing window, so the next `LinkOpened` comes at once. */
    val QUIET = 11.seconds

    /** No cycle starts after this, so the cycles end before the owner's cues. */
    val CYCLES_END = 600.seconds
    val BLUETOOTH_OFF = 660.seconds
    val BLUETOOTH_ON = 690.seconds
    val BACKGROUND = 720.seconds
    val FOREGROUND = 780.seconds

    /** How late the owner may act on a cue before the samples count. */
    val OWNER_GRACE = 10.seconds

    /** How cycle [index] interrupts: a [central] alternates drops and stops; a peripheral can't drop. */
    fun interruption(
        index: Int,
        central: Boolean,
    ): Interruption = if (central && index % 2 == 0) Interruption.Drop else Interruption.Stop

    /** Why the [cycles] failed, empty if they passed. */
    fun failures(cycles: List<InterruptCycle>): List<String> =
        buildList {
            cycles.forEach { cycle -> failure(cycle)?.let { add(it) } }
            if (cycles.size < CYCLES) add("only ${cycles.size} of $CYCLES interrupt cycles ran")
        }

    /** Why the check failed: the peer must be [direct] on one channel, with a PSM unless the node is central only. */
    fun checkFailures(
        direct: Boolean,
        channels: LinkChannels,
        role: LinkRole?,
    ): List<String> =
        buildList {
            if (!direct) add("the peer was not direct at the check")
            val expected = LinkChannels(open = 1, published = if (role == LinkRole.CENTRAL) 0 else 1)
            if (channels != expected) add("held $channels at the check, not $expected")
        }

    /** Why the channel [samples], by time since the run started, show something held with Bluetooth off. */
    fun powerOffFailures(samples: List<Pair<Duration, LinkChannels>>): List<String> {
        val off = samples.filter { (at, _) -> at >= BLUETOOTH_OFF + OWNER_GRACE && at < BLUETOOTH_ON }
        if (off.isEmpty()) return listOf("no channel sample while Bluetooth was off")
        return off
            .filter { (_, channels) -> channels != NO_CHANNELS }
            .map { (at, channels) -> "held $channels at ${at.inWholeSeconds} s with Bluetooth off" }
    }

    private fun failure(cycle: InterruptCycle): String? {
        val name = "cycle ${cycle.index} (${cycle.interruption.name.lowercase()})"
        val cleared = cycle.clearedAfter
        val stop = cycle.interruption == Interruption.Stop
        return when {
            !cycle.settled -> {
                "$name: the link was not on L2CAP CoC before the cycle"
            }

            cycle.openAtInterrupt == null -> {
                "$name: no LinkOpened within $RELINK_LIMIT after arming"
            }

            stop && cleared == null -> {
                "$name: never reached Stopped within ${StopRules.STOP_LIMIT}"
            }

            !stop && (cleared == null || cleared > CLEAR_LIMIT) -> {
                "$name: a channel still open $CLEAR_LIMIT after the drop"
            }

            stop && cycle.left != NO_CHANNELS -> {
                "$name: the stopped node still held ${cycle.left}"
            }

            cycle.relinkedAfter.let {
                it == null || it > RELINK_LIMIT
            } -> {
                "$name: the peer did not relink on L2CAP CoC within $RELINK_LIMIT"
            }

            else -> {
                null
            }
        }
    }
}
