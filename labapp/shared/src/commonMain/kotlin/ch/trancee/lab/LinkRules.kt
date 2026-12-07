package ch.trancee.lab

import ch.trancee.meshlink.ProximityBucket
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** The pass rules of the link scenarios that need more than a comparison (ticket 33). */
internal object LinkRules {
    /** How long each `link-proximity` phase holds the phones at one distance. */
    val PHASE: Duration = 90.seconds

    /** How long before its end a link scenario checks, so the peer's own end never counts. */
    val CLOSING: Duration = 15.seconds

    /**
     * When a link scenario of [duration] checks: [CLOSING] before its end, but not before its middle.
     * The node then runs until the end, so a peer launched a little later checks while it still runs.
     */
    fun checkTime(duration: Duration): Duration = (duration - CLOSING).coerceAtLeast(duration / 2)

    /** The end of each phase whose samples decide its bucket. */
    val DECIDING: Duration = 30.seconds

    /** The buckets the phases expect, at 0.3 m, 2 m and 8 m. */
    val EXPECTED_BUCKETS: List<ProximityBucket> =
        listOf(ProximityBucket.Immediate, ProximityBucket.Near, ProximityBucket.Far)

    /**
     * The most common bucket of the [samples], by time since the run started, in the last [DECIDING]
     * of each phase, or `null` for a phase without samples; a tie goes to the closer bucket.
     */
    fun phaseBuckets(samples: List<Pair<Duration, ProximityBucket>>): List<ProximityBucket?> =
        EXPECTED_BUCKETS.indices.map { phase ->
            val end = PHASE * (phase + 1)
            samples
                .filter { (time, _) -> time >= end - DECIDING && time < end }
                .groupingBy { it.second }
                .eachCount()
                .entries
                .sortedWith(compareByDescending<Map.Entry<ProximityBucket, Int>> { it.value }.thenBy { it.key })
                .firstOrNull()
                ?.key
        }

    /**
     * Why the links break GATT flow control: each link, by peer, that carried more [notifications]
     * than its central [granted] credits.
     */
    fun <Peer> creditFailures(
        granted: Map<Peer, Int>,
        notifications: Map<Peer, Int>,
    ): List<String> =
        notifications.mapNotNull { (peer, carried) ->
            val credits = granted[peer] ?: 0
            if (carried > credits) "link to $peer carried $carried notifications on $credits credits" else null
        }
}
