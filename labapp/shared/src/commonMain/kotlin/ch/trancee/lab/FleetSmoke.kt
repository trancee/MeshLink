package ch.trancee.lab

import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.Reachability
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The `fleet-smoke` scenario (ticket 135): every lab phone in one open mesh, no link restriction.
 * This phone waits until [FleetRules.START], then sends unicasts round-robin to the other phones and
 * broadcasts as [FleetRules] says, samples its peers, links and queues every [FleetRules.SAMPLE_GAP],
 * checks at [LinkRules.checkTime] and keeps relaying to the end of the run. Passes if every unicast it
 * sent was delivered and every message it expected arrived once and intact.
 */
internal class FleetSmoke(
    private val node: MeshLink,
    private val args: LabArgs,
    private val recorder: Recorder,
) {
    private val watch = LinkWatch(node, recorder, everyDiagnostic = true)
    private val fleet = args.line.map { node.linkLab.nodeIdOf(it) }
    private val position = args.position
    private val traffic = LineTraffic(node, fleet, recorder)
    private var mostLinks = 0

    /** Runs the scenario and returns why it failed; empty if it passed. */
    suspend fun run(): List<String> {
        var failures = emptyList<String>()
        coroutineScope {
            launch { watch.events() }
            launch { traffic.inbox() }
            launch { samples() }
            node.start()
            recorder.record("fleet", "position" to position, "node_id" to args.line[position], "phones" to fleet.size)
            withTimeoutOrNull(LinkRules.checkTime(args.duration)) {
                delay(FleetRules.START - recorder.elapsed)
                exercise()
                awaitCancellation()
            }
            recorder.record("fleet_links", "most_links" to mostLinks)
            failures = traffic.failures(FleetRules.expected(fleet.size, position, args.duration))
            delay(args.duration - recorder.elapsed)
            coroutineContext.cancelChildren()
        }
        return failures
    }

    private fun CoroutineScope.exercise() {
        launch {
            FleetRules.unicasts(fleet.size, position, args.duration).forEachIndexed { sequence, (at, to) ->
                delay(at - recorder.elapsed)
                traffic.send(this, position, to, sequence, FleetRules.SIZE)
            }
        }
        launch {
            FleetRules.broadcasts(args.duration).forEachIndexed { index, at ->
                delay(at - recorder.elapsed)
                traffic.broadcast(FleetRules.BROADCAST_SEQUENCES.first + index, FleetRules.SIZE)
            }
        }
    }

    // Every SAMPLE_GAP: this node's peers, links, queues and frames, and each link's bytes and credits.
    private suspend fun samples(): Nothing {
        while (true) {
            delay(FleetRules.SAMPLE_GAP)
            val counts = node.linkLab.counts()
            counts.bytesSent.keys.forEach { peer ->
                recorder.record(
                    "link_sample",
                    "position" to fleet.indexOf(peer),
                    "bytes_sent" to counts.bytesSent[peer],
                    "bytes_received" to counts.bytesReceived[peer],
                    "credits_granted" to counts.creditsGranted[peer],
                    "credited_records" to counts.creditedRecords[peer],
                )
            }
            mostLinks = maxOf(mostLinks, counts.bytesSent.size)
            val peers = node.peers.value
            val snapshot = node.diagnostics.snapshot()
            recorder.record(
                "node_sample",
                "direct" to peers.count { it.reachability == Reachability.Direct },
                "routed" to peers.count { it.reachability is Reachability.Routed },
                "links" to counts.bytesSent.size,
                "outgoing" to snapshot.queues.outgoing,
                "held" to snapshot.queues.held,
                "frames_sent" to snapshot.counters.framesSent,
                "frames_relayed" to snapshot.counters.framesRelayed,
            )
        }
    }
}
