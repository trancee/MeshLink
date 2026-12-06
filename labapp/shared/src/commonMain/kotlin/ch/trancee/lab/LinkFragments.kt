package ch.trancee.lab

import ch.trancee.meshlink.LinkSnapshot
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.NodeId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The `link-fragments` scenario: sends the peer one message of each size up to the largest unicast
 * payload, 131,072 bytes, while the peer does the same, so every message crosses the link in
 * fragments. With `bearer=any` it waits up to 30 s for the switch to L2CAP CoC first. Every message
 * must arrive once, intact, and be delivered.
 */
internal class LinkFragments(
    node: MeshLink,
    args: LabArgs,
    recorder: Recorder,
) : LinkScenario(node, args, recorder) {
    override suspend fun CoroutineScope.exercise(peer: NodeId) {
        if (!args.gattOnly) withTimeoutOrNull(SWITCH_WAIT) { while (watch.switched == 0) delay(POLL) }
        val bearer =
            node.diagnostics
                .snapshot()
                .links
                .firstOrNull()
                ?.bearer
        record("bearer", "bearer" to bearer?.name)
        if (args.gattOnly && bearer != LinkSnapshot.Bearer.Gatt) failures += "bearer=gatt ran on $bearer"
        SIZES.forEachIndexed { sequence, size -> traffic.send(this, peer, sequence, size) }
        awaitCancellation()
    }

    override suspend fun check(peer: NodeId) {
        failures += traffic.failures(expected = SIZES.size)
        record("busy", "count" to watch.busy)
    }

    private companion object {
        val SIZES = listOf(244, 4_096, 16_384, 65_536, 131_072)
        val SWITCH_WAIT = 30.seconds
        val POLL = 200.milliseconds
    }
}
