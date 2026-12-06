package ch.trancee.lab

import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.NodeId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

/**
 * The `link-phy` scenario: holds one link with a message each way and records the PHY the platform
 * reports for it. The host checks the PHY requests in the Android central's HCI trace; this node
 * checks the messages.
 */
internal class LinkPhy(
    node: MeshLink,
    args: LabArgs,
    recorder: Recorder,
) : LinkScenario(node, args, recorder) {
    override suspend fun CoroutineScope.exercise(peer: NodeId) {
        traffic.send(this, peer, sequence = 0, size = SIZE)
        delay(SETTLE)
        phy()
        awaitCancellation()
    }

    override suspend fun check(peer: NodeId) {
        phy()
        failures += traffic.failures(expected = 1)
    }

    private suspend fun phy() {
        val link =
            node.diagnostics
                .snapshot()
                .links
                .firstOrNull()
        record("phy", "phy" to link?.phy?.name, "bearer" to link?.bearer?.name, "mtu" to link?.mtu)
    }

    private companion object {
        const val SIZE = 1_024
        val SETTLE = 10.seconds
    }
}
