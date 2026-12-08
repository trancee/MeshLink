package ch.trancee.lab

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class LineRulesTest {
    @Test
    fun theEndsHaveOneNeighborAndTheMiddleTwo() {
        assertEquals(listOf(1), LineRules.neighbors(4, 0))
        assertEquals(listOf(1, 3), LineRules.neighbors(4, 2))
        assertEquals(listOf(2), LineRules.neighbors(4, 3))
        assertTrue(LineRules.end(4, 3))
        assertFalse(LineRules.end(4, 1))
    }

    @Test
    fun theChurnEndsSendEveryThirtySecondsUntilThreeMinutesBeforeTheEnd() {
        val sends = LineRules.churnSends(900.seconds)

        assertEquals(60.seconds, sends.first())
        assertEquals(720.seconds, sends.last())
        assertEquals(23, sends.size)
        assertEquals(listOf(300.seconds, 600.seconds), LineRules.drops(900.seconds))
        assertEquals(2, LineRules.dropper(4))
    }

    @Test
    fun eachScenarioExpectsTheMessagesOfItsSenders() {
        assertEquals(
            mapOf(0 to 0..4, 2 to 0..4, 3 to 0..4),
            LineRules.expected(LabArgs.MESH_LINE_UNICAST, 4, 1, 600.seconds),
        )
        assertEquals(mapOf(0 to 0..9, 3 to 0..9), LineRules.expected(LabArgs.MESH_LINE_BROADCAST, 4, 1, 600.seconds))
        assertEquals(mapOf(3 to 0..9), LineRules.expected(LabArgs.MESH_LINE_BROADCAST, 4, 0, 600.seconds))
        assertEquals(mapOf(0 to 0..12), LineRules.expected(LabArgs.MESH_LINE_CHURN, 4, 3, 600.seconds))
        assertEquals(emptyMap(), LineRules.expected(LabArgs.MESH_LINE_CHURN, 4, 1, 600.seconds))
        assertEquals(mapOf(3 to 0..22), LineRules.expected(LabArgs.MESH_LINE_STORE, 4, 0, 900.seconds))
        assertEquals(emptyMap(), LineRules.expected(LabArgs.MESH_LINE_STORE, 4, 1, 900.seconds))
    }

    @Test
    fun theRelayNextToTheFirstEndStopsForTwoMinutesFromThreeMinutesOn() {
        assertEquals(1, LineRules.STOPPER)
        assertEquals(180.seconds, LineRules.STOP_AT)
        assertEquals(120.seconds, LineRules.OUTAGE)
        assertEquals(4, LineRules.STORE_PHONES.first)
    }
}
