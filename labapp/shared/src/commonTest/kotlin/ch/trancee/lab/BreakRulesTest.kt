package ch.trancee.lab

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BreakRulesTest {
    @Test
    fun theReceiverReleasesOnlyAfterTheFirstBroadcastWasDroppedUnwritten() {
        val dropped = BreakRules.FILLER_PAUSE + BreakRules.LIFETIME + BreakRules.CLOCK_SKEW

        assertTrue(BreakRules.RELEASE_AFTER > dropped)
    }

    @Test
    fun theFillersOutlastEveryCreditASenderCanHoldWhileTheReceiverWithholds() {
        assertTrue(BreakRules.FILLERS > BreakRules.CREDIT_WINDOW)
        assertTrue(BreakRules.WAKE_MESSAGES > BreakRules.CREDIT_WINDOW)
    }

    @Test
    fun aSenderThatWokeBrokeResentLittleAndLetTheBroadcastExpireUnwrittenPasses() {
        assertEquals(emptyList(), BreakRules.senderFailures(sender()))
    }

    @Test
    fun aGattSenderNeedsNoSwitchWake() {
        assertEquals(emptyList(), BreakRules.senderFailures(sender().copy(coc = false, switchWakes = 0)))
    }

    @Test
    fun aCocSenderWithoutASwitchWakeFails() {
        assertEquals(
            listOf("no credit wait ended at the bearer switch"),
            BreakRules.senderFailures(sender().copy(switchWakes = 0)),
        )
    }

    @Test
    fun aLinkThatNeverBrokeOrResentTooMuchFails() {
        assertEquals(
            listOf("the link never broke while the 32768 B message was on its way"),
            BreakRules.senderFailures(sender().copy(broke = false)),
        )
        assertEquals(
            listOf("the new link carried 49153 B by the message's Delivered, more than 49152 B"),
            BreakRules.senderFailures(sender().copy(resentBytes = 49_153)),
        )
        assertEquals(
            listOf("the new link's bytes were never read"),
            BreakRules.senderFailures(sender().copy(resentBytes = null)),
        )
    }

    @Test
    fun aFirstBroadcastThatWasWrittenOrDidNotExpireFails() {
        assertEquals(
            listOf("broadcast B1 reached Sent, though it should expire unwritten"),
            BreakRules.senderFailures(sender().copy(firstBroadcast = listOf("Queued", "Sent", "Expired"))),
        )
        assertEquals(
            listOf("broadcast B1 ended Queued, not Expired"),
            BreakRules.senderFailures(sender().copy(firstBroadcast = listOf("Queued"))),
        )
        assertEquals(
            listOf("broadcast B1 was never accepted"),
            BreakRules.senderFailures(sender().copy(firstBroadcast = emptyList())),
        )
    }

    @Test
    fun aReceiverThatCountedRecordsBeyondTheWindowBrokeAndGotOnlyTheSecondBroadcastPasses() {
        assertEquals(emptyList(), BreakRules.receiverFailures(receiver()))
    }

    @Test
    fun aGattReceiverCountsNoWakeRecords() {
        assertEquals(emptyList(), BreakRules.receiverFailures(receiver().copy(coc = false, wakeTaken = 0, wakeRecords = 0)))
    }

    @Test
    fun aReceiverThatMissedTheWakeOrTheBreakFails() {
        assertEquals(
            listOf("counted 8 credited records while withholding, none beyond the 8-record window"),
            BreakRules.receiverFailures(receiver().copy(wakeRecords = BreakRules.CREDIT_WINDOW)),
        )
        assertEquals(
            listOf("the 32768 B message arrived before the link broke"),
            BreakRules.receiverFailures(receiver().copy(brokeFirst = false)),
        )
    }

    @Test
    fun anExpiredBroadcastThatArrivedOrAMissingSecondOneFails() {
        assertEquals(
            listOf("broadcast B1 arrived 1 times, though it expired unwritten", "broadcast B2 arrived 0 times, not once"),
            BreakRules.receiverFailures(receiver().copy(firstBroadcasts = 1, secondBroadcasts = 0)),
        )
    }

    private fun sender() =
        BreakSender(
            coc = true,
            switchWakes = 1,
            broke = true,
            resentBytes = 40_000,
            firstBroadcast = listOf("Queued", "Expired"),
        )

    private fun receiver() =
        BreakReceiver(
            coc = true,
            wakeTaken = 8,
            wakeRecords = 2 * BreakRules.CREDIT_WINDOW,
            brokeFirst = true,
            firstBroadcasts = 0,
            secondBroadcasts = 1,
        )
}
