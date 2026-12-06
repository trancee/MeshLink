package ch.trancee.lab

import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.internal.LinkCounts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

/**
 * The `link-rotation` scenario: holds one link while the advertisement rotates at least three times.
 * In a gated mesh the node announces its next resolving key at once and must learn the peer's, so
 * the peer stays recognized across the rotations; in an open mesh no resolving key moves. Either
 * way the node lists one peer and the link never closes.
 */
internal class LinkRotation(
    node: MeshLink,
    args: LabArgs,
    recorder: Recorder,
) : LinkScenario(node, args, recorder) {
    private lateinit var first: LinkCounts

    override suspend fun CoroutineScope.exercise(peer: NodeId) {
        first = node.linkLab.counts()
        if (args.meshKey != null && !node.linkLab.hastenResolvingKey()) failures += "the resolving key was not hastened"
        while (true) {
            delay(POLL)
            counts(node.linkLab.counts())
        }
    }

    override suspend fun check(peer: NodeId) {
        val last = node.linkLab.counts()
        counts(last)
        val rotations = last.ownRotations - first.ownRotations
        if (rotations < ROTATIONS) {
            failures += "the advertisement rotated $rotations times, expected at least $ROTATIONS"
        }
        val learned = last.resolvingKeysLearned - first.resolvingKeysLearned
        if (args.meshKey != null) {
            if (last.resolvingKeysAnnounced < 1) failures += "no resolving key announced"
            if (learned < 1) failures += "no resolving key learned from the peer"
        } else if (last.resolvingKeysAnnounced != 0 || last.resolvingKeysLearned != 0) {
            failures += "an open mesh moved resolving keys"
        }
        if (watch.mostPeers > 1) failures += "listed ${watch.mostPeers} peers at once, expected 1"
        if (watch.closed > 0) failures += "the link closed ${watch.closed} times"
    }

    private fun counts(counts: LinkCounts) =
        record(
            "counts",
            "rotations" to counts.ownRotations,
            "announced" to counts.resolvingKeysAnnounced,
            "learned" to counts.resolvingKeysLearned,
        )

    private companion object {
        const val ROTATIONS = 3
        val POLL = 30.seconds
    }
}
