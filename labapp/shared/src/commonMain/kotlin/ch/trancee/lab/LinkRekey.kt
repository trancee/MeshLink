package ch.trancee.lab

import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.internal.LinkCounts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

/**
 * The `link-rekey` scenario: holds one link past the rekey interval, 3,600 s, with a message each
 * way every 30 s until a minute before the end. Records a `rekey` event whenever the link's
 * `REKEY` counts change. Passes if the node both sent and received a `REKEY`, the link never
 * closed, and every message was delivered.
 */
internal class LinkRekey(
    node: MeshLink,
    args: LabArgs,
    recorder: Recorder,
) : LinkScenario(node, args, recorder) {
    private val messages = ((args.duration - QUIET) / INTERVAL).toInt().coerceAtLeast(0)

    override suspend fun CoroutineScope.exercise(peer: NodeId) {
        launch {
            repeat(messages) { sequence ->
                traffic.send(this, peer, sequence, SIZE)
                delay(INTERVAL)
            }
        }
        var last = node.linkLab.counts()
        while (true) {
            delay(POLL)
            val now = node.linkLab.counts()
            if (now.rekeysSent != last.rekeysSent || now.rekeysReceived != last.rekeysReceived) rekey(now)
            last = now
        }
    }

    override suspend fun check(peer: NodeId) {
        val counts = node.linkLab.counts()
        rekey(counts)
        if (counts.rekeysSent.values.sum() < 1) failures += "no REKEY sent"
        if (counts.rekeysReceived.values.sum() < 1) failures += "no REKEY received"
        if (watch.closed > 0) failures += "the link closed ${watch.closed} times"
        failures += traffic.failures(expected = messages)
    }

    private fun rekey(counts: LinkCounts) =
        record("rekey", "sent" to counts.rekeysSent.values.sum(), "received" to counts.rekeysReceived.values.sum())

    private companion object {
        const val SIZE = 1_024
        val INTERVAL = 30.seconds
        val QUIET = 60.seconds
        val POLL = 10.seconds
    }
}
