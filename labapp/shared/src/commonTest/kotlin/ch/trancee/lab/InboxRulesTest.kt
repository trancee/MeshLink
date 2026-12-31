package ch.trancee.lab

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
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
    fun anUndeliveredMessageAndAMissingCycleEachFail() {
        val cycles =
            listOf(
                fill(0),
                fill(1).copy(delivered = 64, slowest = null),
                fill(2),
            )

        assertEquals(
            listOf(
                "cycle 1 (late drain): 64 of 65 messages Delivered",
                "only 3 of 4 fill cycles ran",
            ),
            InboxRules.fillFailures(cycles),
        )
    }

    @Test
    fun anEarlyCycleDeliveredByTheRetryAfterABackloggedProbePasses() {
        // Pixel 6 to iPhone 12 mini over CoC (t138-p6m-cen-classical-2): the probe's first refusal came 13.5 s
        // after it was sent, so the retry after the early drain delivered it 15.8 s after the probe.
        val cycles = List(InboxRules.CYCLES) { fill(it) }.toMutableList().apply { this[0] = fill(0).copy(slowest = 15_847.milliseconds) }

        assertEquals(emptyList(), InboxRules.fillFailures(cycles))
    }

    @Test
    fun drainsAfterTheRequiredRefusalsThatTakeEveryMessagePass() {
        assertEquals(emptyList(), InboxRules.drainFailures(List(InboxRules.CYCLES) { drain(it) }))
    }

    @Test
    fun aDrainWithoutRefusalALateDrainBeforeTheWindowClosedAndAShortDrainEachFail() {
        val cycles =
            listOf(
                drain(0).copy(refusals = 0, waited = null),
                drain(1).copy(waited = 9.seconds),
                drain(2).copy(taken = 40),
            )

        assertEquals(
            listOf(
                "cycle 0 (early drain): the inbox never refused a message",
                "cycle 1 (late drain): it drained 9s after the first refusal, before the 10s coalescing window closed",
                "cycle 2 (early drain): took 40 of 65 messages",
                "only 3 of 4 drain cycles ran",
            ),
            InboxRules.drainFailures(cycles),
        )
    }

    @Test
    fun aLateDrainAfterOneCoalescedRefusalPasses() {
        // iPhone 12 mini to Pixel 6 over CoC (t138-mp6-per-pq-2, cycle 3): the probe and its retries arrived within one
        // coalescing window, so no repeat refusal came and the drain followed 20 s after the only one.
        val cycles =
            List(InboxRules.CYCLES) { drain(it) }.toMutableList().apply { this[3] = drain(3).copy(refusals = 1, waited = 20.seconds) }

        assertEquals(emptyList(), InboxRules.drainFailures(cycles))
    }

    private fun fill(index: Int) = FillCycle(index, InboxRules.early(index), InboxRules.MESSAGES, slowest = 6.seconds)

    private fun drain(index: Int) =
        DrainCycle(
            index,
            InboxRules.early(index),
            refusals = if (InboxRules.early(index)) 1 else 2,
            InboxRules.MESSAGES,
            waited = if (InboxRules.early(index)) 0.seconds else 10.seconds,
        )
}
