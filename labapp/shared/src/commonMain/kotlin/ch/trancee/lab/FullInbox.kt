package ch.trancee.lab

import ch.trancee.meshlink.DeliveryStatus
import ch.trancee.meshlink.DiagnosticEvent
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.OutgoingMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * The `inbox-full` scenario (ticket 138): the phone launched with `leaves=1` receives and collects
 * its inbox only in drains; the other phone fills it [InboxRules.CYCLES] times. First the sender
 * sends one warm-up message, which the receiver drains: in `Classical` and `PostQuantum` the reply
 * to a conversation's first message goes back only once the app takes it, and until then later
 * messages wait `Queued`, so an untaken first message would keep the inbox from filling. Each fill sends
 * [InboxRules.FILLERS] messages of [InboxRules.SIZE] bytes, waits until they left, and sends a
 * probe of the same size, so the message that arrives last is refused (`ML7003 InboxFull`). The
 * receiver drains an early cycle at the first refusal and a late one at the coalesced repeat that
 * a refused retry brings, or [REPEAT_WAIT] after the first refusal without one, and never before
 * [InboxRules.WINDOW] after it. Fills are recorded as `fill_cycle`, drains as `drain_cycle`; both
 * must pass [InboxRules], and every message must arrive once, intact.
 */
internal class FullInbox(
    node: MeshLink,
    args: LabArgs,
    recorder: Recorder,
) : LinkScenario(node, args, recorder) {
    private val fills = mutableListOf<FillCycle>()
    private val drains = mutableListOf<DrainCycle>()
    private val refusals = Channel<Int>(Channel.UNLIMITED)
    private var sequence = 0

    override val collectsInbox: Boolean get() = !args.leaves

    override suspend fun CoroutineScope.exercise(peer: NodeId) {
        if (args.leaves) {
            launch {
                node.diagnostics.events.collect { event ->
                    if (event is DiagnosticEvent.InboxFull) {
                        record("refusal", "bound" to event.bound.name, "count" to event.count)
                        refusals.send(event.count)
                    }
                }
            }
            traffic.drain(1, REFUSAL_WAIT)
            drains()
        } else {
            warmUp(peer)
            fills(peer)
        }
        // Both keep their nodes running to the check, so the last receipts still reach the sender.
        awaitCancellation()
    }

    override suspend fun check(peer: NodeId) {
        if (args.leaves) {
            failures += InboxRules.drainFailures(drains)
            failures += traffic.failures(InboxRules.CYCLES * InboxRules.MESSAGES + 1)
        } else {
            failures += InboxRules.fillFailures(fills)
            failures += traffic.failures(0)
        }
    }

    /** Sends the message that opens the conversation and waits until the receiver took it. */
    private suspend fun CoroutineScope.warmUp(peer: NodeId) {
        val message = send(peer)
        val final = message?.let { withTimeoutOrNull(REFUSAL_WAIT) { traffic.settle(it) } }
        record("warm_up", "status" to final?.toString())
    }

    private suspend fun CoroutineScope.fills(peer: NodeId) {
        repeat(InboxRules.CYCLES) { index ->
            val cycle = fill(index, peer)
            fills += cycle
            record(
                "fill_cycle",
                "cycle" to index,
                "early" to cycle.early,
                "delivered" to cycle.delivered,
                "slowest_ms" to cycle.slowest?.inWholeMilliseconds,
            )
            // The receiver's InboxFull coalescing window closes before the next fill.
            delay(QUIET)
        }
    }

    private suspend fun CoroutineScope.fill(
        index: Int,
        peer: NodeId,
    ): FillCycle {
        val fillers = List(InboxRules.FILLERS) { send(peer) }
        withTimeoutOrNull(FILL_LIMIT) { fillers.forEach { it?.status?.first(::left) } }
        val probing = recorder.elapsed
        val messages = fillers + send(peer)
        val outcomes =
            messages
                .map { message ->
                    async {
                        message?.let { withTimeoutOrNull(CYCLE_LIMIT) { traffic.settle(it) } }?.let { it to recorder.elapsed }
                    }
                }.awaitAll()
        val delivered = outcomes.count { it?.first == DeliveryStatus.Delivered }
        val slowest = if (delivered == messages.size) outcomes.maxOf { it?.second ?: Duration.INFINITE } - probing else null
        return FillCycle(index, InboxRules.early(index), delivered, slowest)
    }

    /** Whether a copy of the message left this node, or the message settled. */
    private fun left(status: DeliveryStatus): Boolean = status != DeliveryStatus.Queued && status != DeliveryStatus.Held

    private fun CoroutineScope.send(peer: NodeId): OutgoingMessage? = traffic.send(this, peer, sequence++, InboxRules.SIZE)

    private suspend fun drains() {
        repeat(InboxRules.CYCLES) { index ->
            val early = InboxRules.early(index)
            val first = withTimeoutOrNull(REFUSAL_WAIT) { refusals.receive() }
            val refusedAt = recorder.elapsed
            var refused = first ?: 0
            if (!early && first != null) {
                refused += withTimeoutOrNull(REPEAT_WAIT) { refusals.receive() } ?: 0
                delay(InboxRules.WINDOW - (recorder.elapsed - refusedAt))
            }
            val drainedAt = recorder.elapsed
            val taken = traffic.drain(InboxRules.MESSAGES, DRAIN_LIMIT)
            val cycle = DrainCycle(index, early, refused, taken, first?.let { drainedAt - refusedAt })
            drains += cycle
            record(
                "drain_cycle",
                "cycle" to index,
                "early" to early,
                "refusals" to refused,
                "taken" to taken,
                "waited_ms" to cycle.waited?.inWholeMilliseconds,
                "drain_ms" to (recorder.elapsed - drainedAt).inWholeMilliseconds,
            )
        }
    }

    private companion object {
        /** How long the fillers may take to leave; a GATT link can be as slow as 1.5 kB/s. */
        val FILL_LIMIT: Duration = 3.minutes

        /** How long a cycle's messages may take to settle after the probe: past the fourth retry, 75 s after it. */
        val CYCLE_LIMIT: Duration = 90.seconds

        /** Longer than the 10 s window that coalesces InboxFull. */
        val QUIET: Duration = 12.seconds

        /** How long the receiver waits for a fill's refusal. */
        val REFUSAL_WAIT: Duration = FILL_LIMIT + 1.minutes

        /** How long a late drain waits for the coalesced repeat, which comes [InboxRules.WINDOW] after the first refusal. */
        val REPEAT_WAIT: Duration = 20.seconds

        /** How long a drain may take, the refused message's retry included: the retry after 35 s comes 40 s later. */
        val DRAIN_LIMIT: Duration = 1.minutes
    }
}
