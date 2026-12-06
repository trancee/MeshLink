package ch.trancee.lab

import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.ProximityBucket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The `link-proximity` scenario: samples the peer's proximity every 2 s while the owner holds the
 * phones 0.3 m, 2 m and 8 m apart for [LinkRules.PHASE] each. The phase buckets must be Immediate,
 * Near and Far. After the last phase the phone launched with `leaves=1` stops; the other must drop
 * the peer from its peers within 30 s.
 */
internal class LinkProximity(
    node: MeshLink,
    args: LabArgs,
    recorder: Recorder,
) : LinkScenario(node, args, recorder) {
    private val samples = mutableListOf<Pair<Duration, ProximityBucket>>()
    private val phasesEnd = LinkRules.PHASE * LinkRules.EXPECTED_BUCKETS.size

    override suspend fun CoroutineScope.exercise(peer: NodeId) {
        while (recorder.elapsed < phasesEnd) {
            val proximity =
                node.peers.value
                    .firstOrNull { it.nodeId == peer }
                    ?.proximity
            if (proximity != null) {
                samples += recorder.elapsed to proximity.bucket
                record("proximity", "bucket" to proximity.bucket.name, "rssi" to proximity.rssi?.toString())
            }
            delay(SAMPLE)
        }
        if (!args.leaves) awaitCancellation()
    }

    override suspend fun check(peer: NodeId) {
        val buckets = LinkRules.phaseBuckets(samples)
        record("phases", "buckets" to buckets.map { it?.name })
        if (buckets != LinkRules.EXPECTED_BUCKETS) {
            failures += "phase buckets $buckets, expected ${LinkRules.EXPECTED_BUCKETS}"
        }
        if (args.leaves) return
        val left = watch.peerLeft
        record("peer_left", "after_ms" to left?.minus(phasesEnd)?.inWholeMilliseconds)
        if (left == null || left - phasesEnd > LEAVE_WITHIN) {
            failures += "the peer was still listed $LEAVE_WITHIN after it stopped"
        }
    }

    private companion object {
        val SAMPLE = 2.seconds
        val LEAVE_WITHIN = 30.seconds
    }
}
