package ch.trancee.lab

import ch.trancee.meshlink.DiagnosticEvent
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.NodeId
import kotlin.time.Duration

/**
 * What a link scenario counts of its node's links: the link diagnostics, each recorded as it comes,
 * the most peers the node listed at once, and when [peer] last left [MeshLink.peers]. Collect
 * [events] and [peers] before the node starts; diagnostics have no replay. With [everyDiagnostic] it
 * records every diagnostic, not only the link ones.
 */
internal class LinkWatch(
    private val node: MeshLink,
    private val recorder: Recorder,
    private val everyDiagnostic: Boolean = false,
) {
    private val tally = LinkTally()

    /** The links kept, see [LinkTally]. */
    val opened: Int get() = tally.opened

    /** The kept links that closed, see [LinkTally]. */
    val closed: Int get() = tally.closed
    var switched = 0
        private set
    var busy = 0
        private set
    var fallbacks = 0
        private set
    var mostPeers = 0
        private set

    /** When [peer] last left the peers, by [Recorder.elapsed], or `null` while it is listed. */
    var peerLeft: Duration? = null
        private set

    /** The peer whose leaving [peerLeft] records. */
    var peer: NodeId? = null

    suspend fun events() =
        node.diagnostics.events.collect { event ->
            when (event) {
                is DiagnosticEvent.LinkOpened -> tally.opened(event.count)
                is DiagnosticEvent.LinkClosed -> tally.closed(event.reason, event.count)
                is DiagnosticEvent.BearerSwitched -> switched += event.count
                is DiagnosticEvent.BusyReply -> busy += event.count
                is DiagnosticEvent.BearerFallback -> fallbacks += event.count
                else -> if (!everyDiagnostic) return@collect
            }
            recorder.record("diagnostic", "code" to event.code, "detail" to event.toString())
        }

    suspend fun peers(): Nothing =
        node.peers.collect { peers ->
            mostPeers = maxOf(mostPeers, peers.size)
            val watched = peer
            if (watched != null) {
                val listed = peers.any { it.nodeId == watched }
                if (listed) {
                    peerLeft = null
                } else if (peerLeft == null) {
                    peerLeft = recorder.elapsed
                }
            }
            recorder.record("peers", "count" to peers.size)
        }
}
