package ch.trancee.lab

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The schedule and expectations of the `fleet-smoke` scenario (ticket 135): every lab phone in one
 * mesh, no link restriction. Phones are named by their position in the run's NodeId list.
 */
internal object FleetRules {
    /** How long after its launch a phone may take to link before it starts sending, as in [LineRules.START]. */
    val START: Duration = LineRules.START

    /** How long each phone keeps relaying after its last send, so the last messages are delivered. */
    val DRAIN: Duration = 300.seconds

    /** The size of every fleet message. */
    const val SIZE: Int = 1_024

    /** The time between two unicasts of one phone, round-robin over the other phones. */
    val UNICAST_GAP: Duration = 10.seconds

    /** The time between two broadcasts of one phone. */
    val BROADCAST_GAP: Duration = 120.seconds

    /** How often each phone samples its peers, links and queues. */
    val SAMPLE_GAP: Duration = 30.seconds

    /** The phones a fleet runs on. */
    val PHONES: IntRange = 2..64

    /** The sequences of broadcasts, apart from the unicasts' so a receiver tells them apart. */
    val BROADCAST_SEQUENCES: IntRange = 10_000..10_999

    /**
     * The unicasts the phone at [position] of [size] sends in a run of [duration]: when, and to which
     * position; the index is the sequence. One every [UNICAST_GAP] from [START] until [DRAIN] before the end.
     */
    fun unicasts(
        size: Int,
        position: Int,
        duration: Duration,
    ): List<Pair<Duration, Int>> {
        val others = (0 until size).filter { it != position }
        return sends(duration, UNICAST_GAP).mapIndexed { sequence, at -> at to others[sequence % others.size] }
    }

    /**
     * When each phone broadcasts in a run of [duration]: every [BROADCAST_GAP] from [START] until [DRAIN]
     * before the end.
     */
    fun broadcasts(duration: Duration): List<Duration> = sends(duration, BROADCAST_GAP)

    /** The sequences the phone at [position] of [size] must receive in a run of [duration], by sender position. */
    fun expected(
        size: Int,
        position: Int,
        duration: Duration,
    ): Map<Int, List<Int>> {
        val broadcasts = broadcasts(duration).indices.map { BROADCAST_SEQUENCES.first + it }
        return (0 until size).filter { it != position }.associateWith { sender ->
            unicasts(size, sender, duration).withIndex().filter { it.value.second == position }.map { it.index } +
                broadcasts
        }
    }

    private fun sends(
        duration: Duration,
        gap: Duration,
    ): List<Duration> = generateSequence(START) { it + gap }.takeWhile { it < duration - DRAIN }.toList()
}
