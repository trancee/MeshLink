package ch.trancee.lab

import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.MeshState
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.Peer
import ch.trancee.meshlink.Reachability
import ch.trancee.meshlink.RejectionReason
import ch.trancee.meshlink.SendResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The `link-stop` scenario (ticket 136): both phones keep the link loaded with 4,096-byte messages.
 * The phone launched with `leaves=1` writes a burst, then stops and restarts its node
 * [StopRules.CYCLES] times; every fourth `stop()` call it cancels after [CANCEL_AFTER]. Each cycle is
 * recorded as `stop_cycle` and must pass [StopRules]. After its cycles it keeps sending like the
 * other phone, which passes if the peer is direct again at the check. Messages caught by a stop may
 * be lost, so delivery is not checked.
 */
internal class LinkStop(
    node: MeshLink,
    args: LabArgs,
    recorder: Recorder,
) : LinkScenario(node, args, recorder) {
    private val cycles = mutableListOf<StopCycle>()
    private var sequence = 0

    override suspend fun CoroutineScope.exercise(peer: NodeId) {
        if (args.leaves) cycles(peer)
        // The stopper keeps its node running and loaded too, so the peer's check sees it.
        while (true) {
            if (direct(peer)) load(peer, 1)
            delay(LOAD_GAP)
        }
    }

    private suspend fun CoroutineScope.cycles(peer: NodeId) {
        repeat(StopRules.CYCLES) { index ->
            load(peer, BURST)
            delay(SETTLE)
            val cycle = cycle(index, peer)
            cycles += cycle
            record(
                "stop_cycle",
                "cycle" to index,
                "cancelled" to cycle.cancelled,
                "stop_ms" to cycle.stoppedAfter?.inWholeMilliseconds,
                "running" to cycle.running,
                "relinked_after_ms" to cycle.relinkedAfter?.inWholeMilliseconds,
            )
            if (cycle.stoppedAfter == null) node.stop()
        }
    }

    override suspend fun check(peer: NodeId) {
        if (args.leaves) {
            failures += StopRules.failures(cycles)
        } else if (!direct(peer)) {
            failures += "the peer was not direct at the check"
        }
    }

    private suspend fun CoroutineScope.cycle(
        index: Int,
        peer: NodeId,
    ): StopCycle {
        val cancelled = StopRules.cancelled(index)
        val stopping = recorder.elapsed
        if (cancelled) {
            val call = launch { node.stop() }
            delay(CANCEL_AFTER)
            call.cancel()
        } else {
            withTimeoutOrNull(StopRules.STOP_LIMIT) { node.stop() }
        }
        val stopped =
            withTimeoutOrNull(StopRules.STOP_LIMIT) { node.state.first { it == MeshState.Stopped } }
                ?.let { recorder.elapsed - stopping }
        if (stopped == null) return StopCycle(index, cancelled, null, running = false, relinkedAfter = null)
        node.start()
        val running = node.state.value is MeshState.Running
        val starting = recorder.elapsed
        val relinked =
            withTimeoutOrNull(StopRules.RELINK_LIMIT) { node.peers.first { direct(peer, it) } }
                ?.let { recorder.elapsed - starting }
        return StopCycle(index, cancelled, stopped, running, relinked)
    }

    /** Sends [count] numbered messages of [SIZE] bytes to [peer], awaiting room when the queue is full. */
    private suspend fun load(
        peer: NodeId,
        count: Int,
    ) {
        var accepted = 0
        repeat(count) {
            val result = node.send(peer, Payload.numbered(sequence++, SIZE))
            if (result is SendResult.Accepted) accepted++
            if (result is SendResult.Rejected && result.reason == RejectionReason.QueueFull) {
                withTimeoutOrNull(CAPACITY_WAIT) { node.awaitSendCapacity() }
            }
        }
        record("load", "sent" to count, "accepted" to accepted)
    }

    private fun direct(
        peer: NodeId,
        peers: List<Peer> = node.peers.value,
    ): Boolean = peers.any { it.nodeId == peer && it.reachability == Reachability.Direct }

    private companion object {
        const val SIZE = 4_096
        const val BURST = 8
        val SETTLE = 500.milliseconds
        val CANCEL_AFTER = 50.milliseconds
        val LOAD_GAP = 1.seconds
        val CAPACITY_WAIT: Duration = 5.seconds
    }
}
