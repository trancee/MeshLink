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

    /**
     * The most common bucket of the [samples], by time since the run started, in the last [DECIDING]
     * of each phase, or `null` for a phase without samples; a tie goes to the closer bucket. Recorded,
     * not checked: see [orderingFailures].
     */
    fun phaseBuckets(samples: List<Pair<Duration, ProximityBucket>>): List<ProximityBucket?> =
        DISTANCES.indices.map { phase ->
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
     * The median RSSI, in dBm, of the [samples] in the last [DECIDING] of each phase, or `null` for a
     * phase without samples.
     */
    fun phaseRssi(samples: List<Pair<Duration, Double>>): List<Double?> =
        DISTANCES.indices.map { phase ->
            val end = PHASE * (phase + 1)
            val sorted = samples.filter { (time, _) -> time >= end - DECIDING && time < end }.map { it.second }.sorted()
            when {
                sorted.isEmpty() -> null
                sorted.size % 2 == 1 -> sorted[sorted.size / 2]
                else -> (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2
            }
        }

    /**
     * Why the phase [medians] do not fall with distance: a phase without RSSI, or one less than [STEP_DB]
     * below the phase before. Buckets use fixed thresholds that devices miss by up to 25 dB (ADR 0007
     * decision 10), so the proof is the ordering.
     */
    fun orderingFailures(medians: List<Double?>): List<String> {
        val known = medians.filterNotNull()
        if (known.size < medians.size) {
            return medians.indices.filter { medians[it] == null }.map { "no RSSI at ${DISTANCES[it]}" }
        }
        return known.zipWithNext().mapIndexedNotNull { phase, (nearer, farther) ->
            if (nearer - farther >= STEP_DB) {
                null
            } else {
                "the ${DISTANCES[phase + 1]} median $farther dBm is not $STEP_DB dB below the " +
                    "${DISTANCES[phase]} median $nearer dBm"
            }
        }
    }

    /** The distances of the phases. */
    val DISTANCES: List<String> = listOf("0.3 m", "2 m", "8 m")

    /** How far, in dB, each phase's median must fall below the phase before. */
    const val STEP_DB: Int = 5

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
