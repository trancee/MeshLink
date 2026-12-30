package ch.trancee.lab

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

class InboxRulesTest {
    @Test
    fun theCyclesAlternateAnEarlyAndALateDrainStartingEarly() {
        val early = (0 until InboxRules.CYCLES).map { InboxRules.early(it) }

        assertEquals(listOf(true, false, true, false), early)
    }

    @Test
    fun theFillersExactlyFillTheSenderBoundSoOneMoreMessageIsRefused() {
        assertEquals(262_144, InboxRules.FILLERS * InboxRules.SIZE)
        assertEquals(InboxRules.FILLERS + 1, InboxRules.MESSAGES)
    }

    @Test
    fun fillsWhoseMessagesAreAllDeliveredPass() {
        assertEquals(emptyList(), InboxRules.fillFailures(List(InboxRules.CYCLES) { fill(it) }))
    }

    @Test
    fun anUndeliveredMessageALateEarlyDrainAndAMissingCycleEachFail() {
        val cycles =
            listOf(
                fill(0).copy(slowest = 16.seconds),
                fill(1).copy(delivered = 64, slowest = null),
                fill(2),
            )

        assertEquals(
            listOf(
                "cycle 0 (early drain): its last message was Delivered 16s after the probe, not within 15s",
                "cycle 1 (late drain): 64 of 65 messages Delivered",
                "only 3 of 4 fill cycles ran",
            ),
            InboxRules.fillFailures(cycles),
        )
    }

    @Test
    fun aLateDrainMayTakeLongerThanTheSecondRetry() {
        val cycles = List(InboxRules.CYCLES) { fill(it) }.toMutableList().apply { this[1] = fill(1).copy(slowest = 16.seconds) }

        assertEquals(emptyList(), InboxRules.fillFailures(cycles))
    }

    @Test
    fun drainsAfterTheRequiredRefusalsThatTakeEveryMessagePass() {
        assertEquals(emptyList(), InboxRules.drainFailures(List(InboxRules.CYCLES) { drain(it) }))
    }

    @Test
    fun aDrainWithoutRefusalALateDrainWithoutARefusedRetryAndAShortDrainEachFail() {
        val cycles =
            listOf(
                drain(0).copy(refusals = 0),
                drain(1).copy(refusals = 1),
                drain(2).copy(taken = 40),
            )

        assertEquals(
            listOf(
                "cycle 0 (early drain): the inbox never refused a message",
                "cycle 1 (late drain): the first retry was not refused before the drain",
                "cycle 2 (early drain): took 40 of 65 messages",
                "only 3 of 4 drain cycles ran",
            ),
            InboxRules.drainFailures(cycles),
        )
    }

    private fun fill(index: Int) = FillCycle(index, InboxRules.early(index), InboxRules.MESSAGES, slowest = 6.seconds)

    private fun drain(index: Int) =
        DrainCycle(index, InboxRules.early(index), refusals = if (InboxRules.early(index)) 1 else 2, InboxRules.MESSAGES)
}
