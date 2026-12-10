package ch.trancee.meshlink.internal

import kotlin.test.Test
import kotlin.test.assertEquals

/** How long [Backoff] keeps a candidate undialed after each kind of failed dial [D-79]. */
class BackoffTest {
    @Test
    fun aTransientFailureBacksOffThreeSecondsEveryTimeAndDoesNotCountTowardTheSixtySecondBackoff() {
        // Arrange
        val clock = SteppedClock()
        val backoff = Backoff(clock)

        // Act
        val transient = List(3) { backedOffFor(clock, backoff, DialOutcome.TRANSIENT) }
        val failedAfterTransient = backedOffFor(clock, backoff, DialOutcome.FAILED)
        val failedAgain = backedOffFor(clock, backoff, DialOutcome.FAILED)

        // Assert
        assertEquals(List(3) { Backoff.FIRST_BACKOFF_MILLIS }, transient)
        assertEquals(Backoff.FIRST_BACKOFF_MILLIS, failedAfterTransient)
        assertEquals(Backoff.REPEATED_BACKOFF_MILLIS, failedAgain)
    }

    @Test
    fun aTransientFailureAfterACountedOneStillBacksOffOnlyThreeSeconds() {
        // Arrange
        val clock = SteppedClock()
        val backoff = Backoff(clock)
        backedOffFor(clock, backoff, DialOutcome.FAILED)

        // Act
        val transient = backedOffFor(clock, backoff, DialOutcome.TRANSIENT)
        val failedAgain = backedOffFor(clock, backoff, DialOutcome.FAILED)

        // Assert
        assertEquals(Backoff.FIRST_BACKOFF_MILLIS, transient)
        assertEquals(Backoff.REPEATED_BACKOFF_MILLIS, failedAgain)
    }

    @Test
    fun onlyAConnectThatFailedTransientlyMakesATransientDial() {
        // Act
        val transient = DialOutcome.failed(RadioResult.Failed(RadioFailure.TRANSIENT, platformCode = 133))
        val unreachable = DialOutcome.failed(RadioResult.Failed(RadioFailure.PEER_UNREACHABLE))
        val notFailed = DialOutcome.failed(RadioResult.Ok(Unit))

        // Assert
        assertEquals(DialOutcome.TRANSIENT, transient)
        assertEquals(DialOutcome.FAILED, unreachable)
        assertEquals(DialOutcome.FAILED, notFailed)
    }

    /** Reports a dial to [HANDLE] ending with [outcome], then how long [backoff] keeps it undialed. */
    private fun backedOffFor(
        clock: SteppedClock,
        backoff: Backoff,
        outcome: DialOutcome,
    ): Long {
        val dialedAt = clock.now
        backoff.dialed(HANDLE, outcome)
        while (true) {
            backoff.update(setOf(HANDLE), clock.now)
            if (HANDLE !in backoff) return clock.now - dialedAt
            clock.now += STEP_MILLIS
        }
    }

    private class SteppedClock : Clock {
        var now = 0L

        override fun monotonicMillis(): Long = now

        override fun wallClockMillis(): Long = now
    }

    private companion object {
        val HANDLE = object : PeerHandle {}

        /** The clock step, a divisor of every backoff, so each measured backoff is exact. */
        const val STEP_MILLIS = 1_000L
    }
}
