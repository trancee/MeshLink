package ch.trancee.lab

import ch.trancee.meshlink.DiagnosticEvent
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.MeshState
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.Reachability
import ch.trancee.meshlink.internal.LinkChannels
import ch.trancee.meshlink.internal.LinkRole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The `link-coc-interrupt` scenario (ticket 137): the phone launched with `leaves=1` interrupts the
 * L2CAP CoC upgrade [CocInterruptRules.CYCLES] times. Each cycle waits until the link is on CoC
 * and no `LinkOpened` came for [CocInterruptRules.QUIET], arms a fresh link by dropping the link or
 * stopping and starting the node, and interrupts that link at its `LinkOpened`, before the
 * upgrade's channel is claimed, the same way. Each cycle is recorded as `interrupt_cycle` and must
 * pass [CocInterruptRules]. Both phones record their radio's channels every [SAMPLE] as
 * `channels`; after the cycles the owner turns Bluetooth off and on and backgrounds a phone at
 * `lab.py` cues, and both phones must end with their peer direct on one channel.
 */
internal class LinkCocInterrupt(
    node: MeshLink,
    args: LabArgs,
    recorder: Recorder,
) : LinkScenario(node, args, recorder) {
    private val cycles = mutableListOf<InterruptCycle>()
    private val samples = mutableListOf<Pair<Duration, LinkChannels>>()
    private val opened = Channel<Unit>(Channel.CONFLATED)
    private var lastOpened = Duration.ZERO

    override suspend fun CoroutineScope.exercise(peer: NodeId) {
        // The first link's LinkOpened came before this collector, so count the quiet from now.
        lastOpened = recorder.elapsed
        launch {
            node.diagnostics.events.collect { event ->
                if (event is DiagnosticEvent.LinkOpened) {
                    lastOpened = recorder.elapsed
                    opened.trySend(Unit)
                }
            }
        }
        launch { sample() }
        if (args.leaves) cycles(peer)
        awaitCancellation()
    }

    override suspend fun check(peer: NodeId) {
        if (args.leaves) {
            failures += CocInterruptRules.failures(cycles)
            failures += CocInterruptRules.powerOffFailures(samples)
        }
        val channels = node.linkLab.channels()
        record("channels_check", "open" to channels.open, "published" to channels.published)
        failures += CocInterruptRules.checkFailures(direct(peer), channels, args.role)
    }

    private suspend fun sample(): Nothing {
        while (true) {
            val channels = node.linkLab.channels()
            samples += recorder.elapsed to channels
            record("channels", "open" to channels.open, "published" to channels.published)
            delay(SAMPLE)
        }
    }

    private suspend fun cycles(peer: NodeId) {
        val central = role == LinkRole.CENTRAL
        var index = 0
        var going = true
        while (going && index < CocInterruptRules.CYCLES && recorder.elapsed < CocInterruptRules.CYCLES_END) {
            val cycle = cycle(index, CocInterruptRules.interruption(index, central), peer)
            cycles += cycle
            record(
                "interrupt_cycle",
                "cycle" to index,
                "interruption" to cycle.interruption.name.lowercase(),
                "settled" to cycle.settled,
                "open_at_interrupt" to cycle.openAtInterrupt,
                "cleared_ms" to cycle.clearedAfter?.inWholeMilliseconds,
                "left_open" to cycle.left?.open,
                "left_published" to cycle.left?.published,
                "relinked_after_ms" to cycle.relinkedAfter?.inWholeMilliseconds,
            )
            going = cycle.settled && cycle.openAtInterrupt != null
            index++
        }
    }

    private suspend fun cycle(
        index: Int,
        interruption: Interruption,
        peer: NodeId,
    ): InterruptCycle {
        val unsettled = InterruptCycle(index, interruption, false, null, null, null, null)
        if (onCoc(peer, CocInterruptRules.RELINK_LIMIT) == null) return unsettled
        val armed = arm(interruption, peer)
        return if (armed) interruptFresh(index, interruption, peer) else unsettled.copy(settled = true)
    }

    /**
     * Once no `LinkOpened` came for [CocInterruptRules.QUIET], interrupts the settled link so the
     * next one reports a fresh `LinkOpened`; returns whether it did within the relink limit.
     */
    private suspend fun arm(
        interruption: Interruption,
        peer: NodeId,
    ): Boolean {
        delay(lastOpened + CocInterruptRules.QUIET - recorder.elapsed)
        while (opened.tryReceive().isSuccess) continue
        val armed = interrupt(interruption, peer) != null
        if (interruption == Interruption.Stop) node.start()
        return armed && withTimeoutOrNull(CocInterruptRules.RELINK_LIMIT) { opened.receive() } != null
    }

    /** Interrupts the link that just reported `LinkOpened`, before its CoC upgrade settles. */
    private suspend fun interruptFresh(
        index: Int,
        interruption: Interruption,
        peer: NodeId,
    ): InterruptCycle {
        val open = node.linkLab.channels().open
        val cleared = interrupt(interruption, peer)
        val left = if (interruption == Interruption.Stop) released() else node.linkLab.channels()
        if (interruption == Interruption.Stop) node.start()
        val relinked = onCoc(peer, CocInterruptRules.RELINK_LIMIT)
        return InterruptCycle(index, interruption, true, open, cleared, left, relinked)
    }

    /**
     * Interrupts the link to [peer] by [interruption] and returns how long until no channel was open
     * after a drop, or until the node was Stopped; `null` if that didn't happen in time. The caller
     * starts a stopped node again, once it read what the radio held.
     */
    private suspend fun interrupt(
        interruption: Interruption,
        peer: NodeId,
    ): Duration? {
        val start = recorder.elapsed
        return when (interruption) {
            Interruption.Drop -> {
                node.linkLab.dropLink(peer)
                withTimeoutOrNull(CocInterruptRules.CLEAR_LIMIT) {
                    while (node.linkLab.channels().open != 0) delay(POLL)
                }?.let { recorder.elapsed - start }
            }

            Interruption.Stop -> {
                withTimeoutOrNull(StopRules.STOP_LIMIT) { node.stop() }
                withTimeoutOrNull(StopRules.STOP_LIMIT) { node.state.first { it == MeshState.Stopped } }
                    ?.let { recorder.elapsed - start }
            }
        }
    }

    /** What a stopped node's radio holds once it released all, or after [CocInterruptRules.CLEAR_LIMIT]. */
    private suspend fun released(): LinkChannels {
        withTimeoutOrNull(CocInterruptRules.CLEAR_LIMIT) {
            while (node.linkLab.channels() != CocInterruptRules.NO_CHANNELS) delay(POLL)
        }
        return node.linkLab.channels()
    }

    /** Waits up to [limit] until [peer] is direct and a channel is open; returns how long that took. */
    private suspend fun onCoc(
        peer: NodeId,
        limit: Duration,
    ): Duration? {
        val start = recorder.elapsed
        return withTimeoutOrNull(limit) {
            while (!direct(peer) || node.linkLab.channels().open == 0) delay(POLL)
        }?.let { recorder.elapsed - start }
    }

    private fun direct(peer: NodeId): Boolean {
        val found = node.peers.value.firstOrNull { it.nodeId == peer }
        return found?.reachability == Reachability.Direct
    }

    private companion object {
        val POLL = 100.milliseconds
        val SAMPLE = 2.seconds
    }
}
