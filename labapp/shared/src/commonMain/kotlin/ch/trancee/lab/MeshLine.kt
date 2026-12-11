package ch.trancee.lab

import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.MeshState
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.Peer
import ch.trancee.meshlink.Reachability
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The `mesh-line-*` scenarios (ticket 43): this phone keeps links only to its neighbors in the
 * line ([MeshLink.linkLab]), waits until [LineRules.START], then sends as [LineRules] says. It
 * checks at [LinkRules.checkTime] and keeps relaying to the end of the run. Passes if every
 * unicast it sent was delivered, every message it expected arrived once and intact, it never
 * listed a phone outside its neighbors as direct, in `mesh-line-churn` every link it dropped
 * returned, and in `mesh-line-store` the stopped relay restarted and relinked to its neighbors.
 */
internal class MeshLine(
    private val node: MeshLink,
    private val args: LabArgs,
    private val recorder: Recorder,
) {
    private val failures = mutableListOf<String>()
    private val watch = LinkWatch(node, recorder, everyDiagnostic = true)
    private val line = args.line.map { node.linkLab.nodeIdOf(it) }
    private val position = args.position
    private val neighbors = LineRules.neighbors(line.size, position).map { line[it] }.toSet()
    private val traffic = LineTraffic(node, line, recorder)
    private val strays = mutableSetOf<Int>()

    /** Runs the scenario and returns why it failed; empty if it passed. */
    suspend fun run(): List<String> {
        coroutineScope {
            launch { watch.events() }
            launch { peers() }
            launch { traffic.inbox() }
            launch { samples() }
            node.linkLab.restrictLinks(neighbors)
            node.start()
            withTimeoutOrNull(LinkRules.checkTime(args.duration)) {
                val linked =
                    withTimeoutOrNull(LineRules.START) { node.peers.first { direct(it).containsAll(neighbors) } }
                recorder.record(
                    "line",
                    "position" to position,
                    "node_id" to args.line[position],
                    "linked" to (linked != null),
                )
                if (linked == null) failures += "not linked to every neighbor within ${LineRules.START}"
                delay(LineRules.START - recorder.elapsed)
                exercise()
                awaitCancellation()
            }
            check()
            delay(args.duration - recorder.elapsed)
            coroutineContext.cancelChildren()
        }
        return failures
    }

    private fun CoroutineScope.exercise() {
        val end = LineRules.end(line.size, position)
        when (args.scenario) {
            LabArgs.MESH_LINE_UNICAST -> {
                launch {
                    // Round by round, so each other phone gets its first message early.
                    val others = line.indices.filter { it != position }
                    repeat(LineRules.UNICASTS) { sequence ->
                        others.forEach { to ->
                            if (sequence > 0 || to != others.first()) delay(LineRules.UNICAST_GAP)
                            traffic.send(this, position, to, sequence, LineRules.SIZE)
                        }
                    }
                }
            }

            LabArgs.MESH_LINE_BROADCAST -> {
                if (end) {
                    launch {
                        repeat(LineRules.BROADCASTS) {
                            traffic.broadcast(it, LineRules.SIZE)
                            delay(LineRules.BROADCAST_GAP)
                        }
                    }
                }
            }

            LabArgs.MESH_LINE_STORE -> {
                if (end) launch { churnSends() }
                if (position == LineRules.STOPPER) launch { outage() }
            }

            else -> {
                if (end) launch { churnSends() }
                if (position == LineRules.dropper(line.size)) launch { drops() }
            }
        }
    }

    private suspend fun CoroutineScope.churnSends() {
        val to = line.size - 1 - position
        LineRules.churnSends(args.duration).forEachIndexed { sequence, at ->
            delay(at - recorder.elapsed)
            traffic.send(this, position, to, sequence, LineRules.SIZE)
        }
    }

    private suspend fun drops() {
        val next = line[position + 1]
        LineRules.drops(args.duration).forEach { at ->
            delay(at - recorder.elapsed)
            val dropped = node.linkLab.dropLink(next)
            val start = recorder.elapsed
            val left = withTimeoutOrNull(LineRules.DROP_LIMIT) { node.peers.first { next !in direct(it) } }
            val leftAfter = recorder.elapsed - start
            val back =
                left?.let { withTimeoutOrNull(LineRules.RELINK_LIMIT) { node.peers.first { next in direct(it) } } }
            recorder.record(
                "drop",
                "dropped" to dropped,
                "left_after_ms" to left?.let { leftAfter.inWholeMilliseconds },
                "relinked_after_ms" to back?.let { (recorder.elapsed - start).inWholeMilliseconds },
            )
            when {
                !dropped -> failures += "no link to position ${position + 1} to drop at $at"
                left == null -> failures += "the link dropped at $at stayed listed for ${LineRules.DROP_LIMIT}"
                back == null -> failures += "the link dropped at $at didn't return within ${LineRules.RELINK_LIMIT}"
            }
        }
    }

    private suspend fun outage() {
        delay(LineRules.STOP_AT - recorder.elapsed)
        node.stop()
        delay(LineRules.OUTAGE)
        node.start()
        val start = recorder.elapsed
        val restarted = node.state.value is MeshState.Running
        val back =
            withTimeoutOrNull(LineRules.RELINK_LIMIT) { node.peers.first { direct(it).containsAll(neighbors) } }
        recorder.record(
            "outage",
            "stopped_ms" to LineRules.OUTAGE.inWholeMilliseconds,
            "restarted" to restarted,
            "relinked" to (back != null),
            "relinked_after_ms" to back?.let { (recorder.elapsed - start).inWholeMilliseconds },
        )
        when {
            !restarted -> failures += "the node was ${node.state.value} after its restart, not Running"
            back == null -> failures += "the restarted node didn't relink within ${LineRules.RELINK_LIMIT}"
        }
    }

    // Every SAMPLE_GAP: each neighbor link's bytes and credits, and this node's queues and frames.
    private suspend fun samples(): Nothing {
        while (true) {
            delay(LineRules.SAMPLE_GAP)
            val counts = node.linkLab.counts()
            counts.bytesSent.keys.forEach { peer ->
                recorder.record(
                    "link_sample",
                    "position" to line.indexOf(peer),
                    "bytes_sent" to counts.bytesSent[peer],
                    "bytes_received" to counts.bytesReceived[peer],
                    "credits_granted" to counts.creditsGranted[peer],
                    "credited_records" to counts.creditedRecords[peer],
                )
            }
            val snapshot = node.diagnostics.snapshot()
            recorder.record(
                "node_sample",
                "outgoing" to snapshot.queues.outgoing,
                "held" to snapshot.queues.held,
                "frames_sent" to snapshot.counters.framesSent,
                "frames_relayed" to snapshot.counters.framesRelayed,
            )
        }
    }

    private suspend fun peers(): Nothing =
        node.peers.collect { peers ->
            val direct = direct(peers)
            (direct - neighbors).map { line.indexOf(it) }.forEach { strays += it }
            recorder.record(
                "peers",
                "direct" to direct.map { line.indexOf(it) }.sorted(),
                "routed" to peers.count { it.reachability is Reachability.Routed },
            )
        }

    private suspend fun check() {
        if (strays.isNotEmpty()) failures += "listed positions ${strays.sorted()} as direct, not only its neighbors"
        node.linkLab.counts().refusals.forEach { (peer, refused) ->
            val at = line.indexOf(peer)
            recorder.record(
                "refusal",
                "position" to at,
                "count" to refused.count,
                "slowest_ms" to refused.slowestMillis,
            )
            if (refused.slowestMillis > LineRules.REFUSAL_LIMIT.inWholeMilliseconds) {
                failures += "a refused link to position $at stayed up ${refused.slowestMillis} ms"
            }
        }
        failures += traffic.failures(LineRules.expected(args.scenario, line.size, position, args.duration))
    }

    private fun direct(peers: List<Peer>): Set<NodeId> {
        val directPeers = peers.filter { it.reachability == Reachability.Direct }
        return directPeers.map { it.nodeId }.toSet()
    }
}

/** The `whoami` step of the line runs: starts the node and records its full NodeId, which the lab passes on. */
internal suspend fun whoami(
    node: MeshLink,
    duration: Duration,
    recorder: Recorder,
): List<String> {
    node.start()
    val nodeId =
        withTimeoutOrNull(duration) {
            var known = node.linkLab.nodeId()
            while (known == null) {
                delay(WHOAMI_POLL)
                known = node.linkLab.nodeId()
            }
            known
        }
    recorder.record("whoami", "node_id" to nodeId?.toString())
    return if (nodeId == null) listOf("no NodeId within $duration") else emptyList()
}

private val WHOAMI_POLL = 1.seconds
