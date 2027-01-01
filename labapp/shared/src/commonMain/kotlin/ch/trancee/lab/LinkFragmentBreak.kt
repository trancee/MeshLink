package ch.trancee.lab

import ch.trancee.meshlink.DeliveryStatus
import ch.trancee.meshlink.LinkSnapshot
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.OutgoingMessage
import ch.trancee.meshlink.SendResult
import ch.trancee.meshlink.internal.LinkRole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The `link-fragment-break` scenario (ticket 140). The phone launched with `leaves=1` receives and
 * withholds its credit grants ([MeshLink.linkLab]), the other sends. On a CoC run both delay their
 * bearer switch [BreakRules.SWITCH_DELAY] and the receiver withholds from the start, so the sender's
 * [BreakRules.WAKE_MESSAGES] messages wait for credit until the switch wakes them. Then the sender
 * sends one [BreakRules.BREAK_SIZE] message, and the central, either phone, drops the link once
 * [BreakRules.BREAK_AT] bytes of it moved; the message must arrive once on the next link. After its
 * `Delivered` the receiver withholds again, the sender queues [BreakRules.FILLERS] messages behind
 * the credit window and broadcast B1 behind them, and the receiver releases only
 * [BreakRules.RELEASE_AFTER] later: B1 must expire unwritten, and B2, sent when B1 ended, arrive once.
 */
internal class LinkFragmentBreak(
    node: MeshLink,
    args: LabArgs,
    recorder: Recorder,
) : LinkScenario(node, args, recorder) {
    private val coc = !args.gattOnly
    private val receives = args.leaves
    private var sender: BreakSender? = null
    private var receiver: BreakReceiver? = null

    override suspend fun prepare() {
        if (!coc) return
        node.linkLab.delayBearerSwitch(BreakRules.SWITCH_DELAY.inWholeMilliseconds)
        if (receives) node.linkLab.withholdCredits(true)
    }

    override suspend fun CoroutineScope.exercise(peer: NodeId) {
        if (receives) receive(peer) else send(peer)
        awaitCancellation()
    }

    override suspend fun check(peer: NodeId) {
        val sent = sender
        val received = receiver
        if (receives) {
            val expected = if (coc) (0..BreakRules.BREAK_SEQUENCE).toSet() else setOf(BreakRules.BREAK_SEQUENCE)
            failures += traffic.failures(expected = expected, ignored = IGNORED)
            failures += received?.let(BreakRules::receiverFailures) ?: listOf("the receiver never finished")
        } else {
            failures += traffic.failures(expected = emptySet())
            failures += sent?.let(BreakRules::senderFailures) ?: listOf("the sender never finished")
        }
    }

    private suspend fun CoroutineScope.send(peer: NodeId) {
        val switchWakes = if (coc) wake(peer) else 0
        val closedBefore = watch.closed
        val start = node.linkLab.counts().bytesSent[peer] ?: 0
        val message = traffic.send(this, peer, BreakRules.BREAK_SEQUENCE, BreakRules.BREAK_SIZE)
        var done = false
        val dropper = breakLink(peer, { done }) { (node.linkLab.counts().bytesSent[peer] ?: 0) - start }
        val final = message?.let { traffic.settle(it) }
        done = true
        dropper?.join()
        val broke = watch.closed > closedBefore
        val resent = if (final == DeliveryStatus.Delivered) node.linkLab.counts().bytesSent[peer] else null
        record("break_sent", "status" to final?.toString())
        val statuses = broadcasts(peer)
        sender = BreakSender(coc, switchWakes, broke, resent, statuses)
        record(
            "fragment_break",
            "switch_wakes" to switchWakes,
            "broke" to broke,
            "resent_bytes" to resent,
            "first_broadcast" to statuses.joinToString("-"),
        )
    }

    /** Sends the wake messages, waits until they settle, and returns the credit waits the switch ended. */
    private suspend fun CoroutineScope.wake(peer: NodeId): Int {
        val messages =
            (0 until BreakRules.WAKE_MESSAGES).mapNotNull { sequence ->
                traffic.send(this, peer, sequence, BreakRules.WAKE_SIZE)
            }
        messages.forEach { traffic.settle(it) }
        val wakes = node.linkLab.counts().switchWakes[peer] ?: 0
        record("wake_sent", "switch_wakes" to wakes)
        return wakes
    }

    /**
     * Queues the fillers and broadcast B1 behind the withheld credit window, then B2 once B1 ended;
     * returns the statuses B1 took.
     */
    private suspend fun broadcasts(peer: NodeId): List<String> {
        delay(BreakRules.FILLER_PAUSE)
        if (coc) {
            withTimeoutOrNull(BEARER_LIMIT) { while (node.bearer() != LinkSnapshot.Bearer.L2capCoc) delay(POLL) }
        }
        record("fillers", "bearer" to node.bearer()?.name)
        repeat(BreakRules.FILLERS) { index ->
            val sequence = BreakRules.FIRST_FILLER + index
            val result = node.send(peer, Payload.numbered(sequence, BreakRules.FILLER_SIZE))
            if (result is SendResult.Rejected) {
                record("filler_rejected", "seq" to sequence, "reason" to result.reason.toString())
            }
        }
        val first = broadcast(BreakRules.FIRST_BROADCAST) ?: return emptyList()
        val statuses =
            first.status
                .transformWhile { status ->
                    emit(status)
                    !status.final()
                }.toNames()
        broadcast(BreakRules.SECOND_BROADCAST)
        return statuses
    }

    private fun broadcast(sequence: Int): OutgoingMessage? {
        val result = node.broadcast(Payload.numbered(sequence, BreakRules.BROADCAST_SIZE))
        record("broadcast", "seq" to sequence, "result" to result::class.simpleName)
        return (result as? SendResult.Accepted)?.message
    }

    private suspend fun CoroutineScope.receive(peer: NodeId) {
        val (wakeTaken, wakeRecords) = if (coc) awaitWake(peer) else 0 to 0
        val closedBefore = watch.closed
        val start = node.linkLab.counts().bytesReceived[peer] ?: 0
        val dropper = breakLink(peer, { traffic.arrived() }) { (node.linkLab.counts().bytesReceived[peer] ?: 0) - start }
        var brokeFirst = false
        while (!traffic.arrived()) {
            brokeFirst = watch.closed > closedBefore
            delay(POLL)
        }
        dropper?.join()
        node.linkLab.withholdCredits(true)
        record("break_received", "broke_first" to brokeFirst)
        delay(BreakRules.RELEASE_AFTER)
        node.linkLab.withholdCredits(false)
        record("released")
        withTimeoutOrNull(BreakRules.SECOND_BROADCAST_LIMIT) {
            while (traffic.received(BreakRules.SECOND_BROADCAST) == 0) delay(POLL)
        }
        val result =
            BreakReceiver(
                coc = coc,
                wakeTaken = wakeTaken,
                wakeRecords = wakeRecords,
                brokeFirst = brokeFirst,
                firstBroadcasts = traffic.received(BreakRules.FIRST_BROADCAST),
                secondBroadcasts = traffic.received(BreakRules.SECOND_BROADCAST),
            )
        receiver = result
        record(
            "fragment_break",
            "wake_taken" to result.wakeTaken,
            "wake_records" to result.wakeRecords,
            "broke_first" to result.brokeFirst,
            "first_broadcasts" to result.firstBroadcasts,
            "second_broadcasts" to result.secondBroadcasts,
        )
    }

    /**
     * Waits until the wake messages arrived or [BreakRules.WAKE_LIMIT], releases, and returns how many
     * came and the credited records from [peer] counted before the release.
     */
    private suspend fun awaitWake(peer: NodeId): Pair<Int, Int> {
        withTimeoutOrNull(BreakRules.WAKE_LIMIT) { while (traffic.wakeTaken() < BreakRules.WAKE_MESSAGES) delay(POLL) }
        val taken = traffic.wakeTaken()
        val records = node.linkLab.counts().creditedRecords[peer] ?: 0
        node.linkLab.withholdCredits(false)
        record("wake_received", "taken" to taken, "records" to records)
        return taken to records
    }

    /**
     * On the central, drops the link to [peer] once [moved] reaches [BreakRules.BREAK_AT], unless
     * [done] first; `null` on the peripheral, which can't drop a link on iOS.
     */
    private fun CoroutineScope.breakLink(
        peer: NodeId,
        done: () -> Boolean,
        moved: suspend () -> Long,
    ): Job? {
        if (role != LinkRole.CENTRAL) return null
        return launch {
            while (!done()) {
                val bytes = moved()
                if (bytes >= BreakRules.BREAK_AT) {
                    val dropped = node.linkLab.dropLink(peer)
                    record("break", "moved" to bytes, "dropped" to dropped)
                    return@launch
                }
                delay(BREAK_POLL)
            }
        }
    }

    private companion object {
        val POLL = 200.milliseconds
        val BREAK_POLL = 50.milliseconds
        val BEARER_LIMIT = 30.seconds
        val IGNORED =
            (BreakRules.FIRST_FILLER until BreakRules.FIRST_FILLER + BreakRules.FILLERS).toSet() +
                setOf(BreakRules.FIRST_BROADCAST, BreakRules.SECOND_BROADCAST)
    }
}

private fun Traffic.wakeTaken(): Int = (0 until BreakRules.WAKE_MESSAGES).count { received(it) > 0 }

private fun Traffic.arrived(): Boolean = received(BreakRules.BREAK_SEQUENCE) > 0

private suspend fun MeshLink.bearer(): LinkSnapshot.Bearer? =
    diagnostics
        .snapshot()
        .links
        .firstOrNull()
        ?.bearer

private suspend fun Flow<DeliveryStatus>.toNames(): List<String> {
    val names = mutableListOf<String>()
    collect { status -> if (names.lastOrNull() != status.toString()) names += status.toString() }
    return names
}

private fun DeliveryStatus.final(): Boolean =
    this == DeliveryStatus.Delivered ||
        this == DeliveryStatus.Read ||
        this == DeliveryStatus.Expired ||
        this is DeliveryStatus.Failed
