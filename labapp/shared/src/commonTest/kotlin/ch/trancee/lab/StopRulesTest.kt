package ch.trancee.lab

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

class StopRulesTest {
    @Test
    fun everyFourthStopIsCancelledStartingWithTheFirst() {
        val cancelled = (0 until StopRules.CYCLES).filter { StopRules.cancelled(it) }

        assertEquals(listOf(0, 4, 8, 12, 16), cancelled)
    }

    @Test
    fun twentyCyclesThatStopInTimeRunAgainAndRelinkPass() {
        assertEquals(emptyList(), StopRules.failures(List(StopRules.CYCLES) { good(it) }))
    }

    @Test
    fun aSlowStopAStuckStopANodeThatDoesNotRunAndAMissingRelinkEachFail() {
        val cycles =
            List(StopRules.CYCLES) { good(it) }.toMutableList().apply {
                this[1] = good(1).copy(stoppedAfter = 11.seconds)
                this[2] = good(2).copy(running = false)
                this[3] = good(3).copy(relinkedAfter = null)
                this[4] = good(4).copy(stoppedAfter = null, running = false, relinkedAfter = null)
            }

        assertEquals(
            listOf(
                "cycle 1: Stopped after 11s, not within 10s",
                "cycle 2: not Running after start()",
                "cycle 3: the peer did not relink within 1m",
                "cycle 4 (cancelled stop): never reached Stopped",
            ),
            StopRules.failures(cycles),
        )
    }

    @Test
    fun aRunThatEndsBeforeItsLastCycleFails() {
        assertEquals(listOf("only 19 of 20 stop cycles ran"), StopRules.failures(List(19) { good(it) }))
    }

    private fun good(index: Int) =
        StopCycle(
            index = index,
            cancelled = StopRules.cancelled(index),
            stoppedAfter = 2.seconds,
            running = true,
            relinkedAfter = 8.seconds,
        )
}
