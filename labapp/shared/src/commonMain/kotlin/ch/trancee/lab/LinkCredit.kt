package ch.trancee.lab

import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.internal.LinkRole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation

/**
 * The `link-credit` scenario, on GATT only: the peripheral sends a burst of messages, which reach
 * the central as notifications, and the link must stay up to the end. Passes if on each side the
 * notifications stayed within the credits the central granted, every message was delivered, and
 * the link never closed.
 */
internal class LinkCredit(
    node: MeshLink,
    args: LabArgs,
    recorder: Recorder,
) : LinkScenario(node, args, recorder) {
    override suspend fun CoroutineScope.exercise(peer: NodeId) {
        if (!args.gattOnly) failures += "link-credit needs bearer=gatt"
        if (role == LinkRole.PERIPHERAL) repeat(BURST) { sequence -> traffic.send(this, peer, sequence, SIZE) }
        awaitCancellation()
    }

    override suspend fun check(peer: NodeId) {
        val counts = node.linkLab.counts()
        record(
            "credits",
            "granted" to counts.creditsGranted.values.sum(),
            "notifications" to counts.creditedNotifications.values.sum(),
        )
        if (counts.creditedNotifications.values.sum() == 0) failures += "no credited notification counted"
        failures += LinkRules.creditFailures(counts.creditsGranted, counts.creditedNotifications)
        if (watch.closed > 0) failures += "the link closed ${watch.closed} times"
        failures += traffic.failures(expected = if (role == LinkRole.CENTRAL) BURST else 0)
    }

    private companion object {
        const val BURST = 20
        const val SIZE = 8_192
    }
}
