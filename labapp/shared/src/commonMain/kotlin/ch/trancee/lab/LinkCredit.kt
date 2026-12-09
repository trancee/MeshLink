package ch.trancee.lab

import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.NodeId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation

/**
 * The `link-credit` scenario, on GATT only: both ends send a burst of messages to each other at
 * once, and the link must stay up to the end. Passes if on each side the credited records it
 * received stayed within the credits it granted, every message was delivered, and the link never
 * closed (D-75).
 */
internal class LinkCredit(
    node: MeshLink,
    args: LabArgs,
    recorder: Recorder,
) : LinkScenario(node, args, recorder) {
    override suspend fun CoroutineScope.exercise(peer: NodeId) {
        if (!args.gattOnly) failures += "link-credit needs bearer=gatt"
        repeat(BURST) { sequence -> traffic.send(this, peer, sequence, SIZE) }
        awaitCancellation()
    }

    override suspend fun check(peer: NodeId) {
        val counts = node.linkLab.counts()
        record(
            "credits",
            "granted" to counts.creditsGranted.values.sum(),
            "records" to counts.creditedRecords.values.sum(),
        )
        if (counts.creditedRecords.values.sum() == 0) failures += "no credited record counted"
        failures += LinkRules.creditFailures(counts.creditsGranted, counts.creditedRecords)
        if (watch.closed > 0) failures += "the link closed ${watch.closed} times"
        failures += traffic.failures(expected = BURST)
    }

    private companion object {
        const val BURST = 20
        const val SIZE = 8_192
    }
}
