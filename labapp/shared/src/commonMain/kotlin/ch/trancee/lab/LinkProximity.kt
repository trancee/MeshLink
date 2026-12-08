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
 * phones 0.3 m, 2 m and 8 m apart for [LinkRules.PHASE] each. Each phase's median RSSI must fall
 * [LinkRules.STEP_DB] dB below the phase before; the phase buckets are recorded too. After the last
 * phase the phone launched with `leaves=1` stops; the other must drop the peer from its peers within
 * 30 s.
 */
internal class LinkProximity(
    node: MeshLink,
    args: LabArgs,
    recorder: Recorder,
) : LinkScenario(node, args, recorder) {
    private val buckets = mutableListOf<Pair<Duration, ProximityBucket>>()
    private val signals = mutableListOf<Pair<Duration, Double>>()
    private val phasesEnd = LinkRules.PHASE * LinkRules.DISTANCES.size

    override suspend fun CoroutineScope.exercise(peer: NodeId) {
        while (recorder.elapsed < phasesEnd) {
            val proximity =
                node.peers.value
                    .firstOrNull { it.nodeId == peer }
                    ?.proximity
            if (proximity != null) {
                buckets += recorder.elapsed to proximity.bucket
                proximity.rssi?.let { signals += recorder.elapsed to it }
                record("proximity", "bucket" to proximity.bucket.name, "rssi" to proximity.rssi?.toString())
            }
            delay(SAMPLE)
        }
        if (!args.leaves) awaitCancellation()
    }

    override suspend fun check(peer: NodeId) {
        val medians = LinkRules.phaseRssi(signals)
        record(
            "phases",
            "rssi" to medians.map { it?.toString() },
            "buckets" to LinkRules.phaseBuckets(buckets).map { it?.name },
        )
        failures += LinkRules.orderingFailures(medians)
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
