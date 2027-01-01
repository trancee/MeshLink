package ch.trancee.meshlink.internal

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class CreditsTest {
    @Test
    fun aSenderWaitsForAGrantOnceItHasTakenTheWindow() =
        runTest {
            // Arrange
            val credits = Credits()
            credits.grant(Credits.WINDOW)
            repeat(Credits.WINDOW) {
                credits.awaitReady()
                credits.spend()
            }

            // Act
            val next = async { credits.awaitReady() }
            runCurrent()
            val waited = !next.isCompleted
            credits.grant(Credits.HALF)

            // Assert
            assertTrue(waited)
            assertTrue(next.await())
        }

    @Test
    fun aGrantAboveTheWindowIsRefused() {
        // Arrange
        val credits = Credits()
        credits.grant(Credits.WINDOW)

        // Act
        val accepted = credits.grant(1)

        // Assert
        assertFalse(accepted)
    }

    @Test
    fun aCreditRemainsAvailableIfTheReadyRecordIsNotWritten() =
        runTest {
            val credits = Credits()
            credits.grant(1)

            credits.awaitReady()
            val next = async { credits.awaitReady() }
            runCurrent()

            assertTrue(next.isCompleted)
            assertTrue(next.await())
        }

    @Test
    fun aReceiverGrantsHalfTheWindowPerHalfWindowOfCreditedRecords() {
        // Arrange
        val credits = Credits()
        credits.opening()

        // Act
        val grants = List(Credits.WINDOW) { credits.received() }

        // Assert
        assertEquals(listOf(null, null, null, Credits.HALF, null, null, null, Credits.HALF), grants)
        assertEquals(2 * Credits.WINDOW, credits.creditsGranted)
    }

    @Test
    fun onlyCreditCloseBearerSwitchAndRekeyRecordsGoUncredited() {
        // Arrange
        val frames =
            listOf(
                LinkFrame.Credit(1),
                LinkFrame.Close(CloseReason.NORMAL),
                LinkFrame.BearerSwitch,
                LinkFrame.Rekey,
                LinkFrame.Busy(0, BusyReason.REASSEMBLY_SLOTS),
            )

        // Act
        val credited = frames.map { Credits.credited(it.encode()) } + Credits.credited(byteArrayOf())

        // Assert
        assertEquals(listOf(false, false, false, false, true, true), credited)
    }

    @Test
    fun waivingCreditsUnblocksAWriterWithoutAGrant() =
        runTest {
            val credits = Credits()
            val next = async { credits.awaitReady() }
            runCurrent()
            assertFalse(next.isCompleted)

            credits.waive()
            runCurrent()

            assertTrue(next.isCompleted)
            assertTrue(next.await())
        }

    @Test
    fun aWaivedWriterSpendsNoCredit() {
        // Arrange
        val credits = Credits()
        credits.grant(Credits.WINDOW)
        credits.waive()

        // Act
        repeat(Credits.WINDOW) { credits.spend() }

        // Assert
        assertFalse(credits.grant(1))
    }

    @Test
    fun aClosingLinkEndsTheWaitWithoutACredit() =
        runTest {
            // Arrange
            val credits = Credits()
            val next = async { credits.awaitReady() }
            runCurrent()

            // Act
            credits.stop()

            // Assert
            assertFalse(next.await())
        }

    @Test
    fun aWithholdingReceiverOwesItsGrantsUntilItIsReleased() {
        // Arrange
        val controls = LinkLabControls()
        val credits = Credits(controls)
        credits.opening()
        controls.withholdingCredits = true

        // Act
        val grants = List(Credits.WINDOW) { credits.received() }
        val heldCount = credits.creditsGranted
        controls.withholdingCredits = false
        val released = credits.release()
        val again = credits.release()

        // Assert
        assertEquals(List(Credits.WINDOW) { null }, grants)
        assertEquals(Credits.WINDOW, heldCount)
        assertEquals(Credits.WINDOW, released)
        assertEquals(null, again)
        assertEquals(2 * Credits.WINDOW, credits.creditsGranted)
    }

    @Test
    fun aWithholdingReceiverReleasesNothingWhileItStillWithholds() {
        // Arrange
        val controls = LinkLabControls()
        val credits = Credits(controls)
        controls.withholdingCredits = true
        repeat(Credits.HALF) { credits.received() }

        // Act
        val released = credits.release()

        // Assert
        assertEquals(null, released)
    }

    @Test
    fun aReceiverThatOwesNothingReleasesNothing() {
        // Arrange
        val credits = Credits(LinkLabControls())
        credits.opening()

        // Act
        val released = credits.release()

        // Assert
        assertEquals(null, released)
    }

    @Test
    fun aSwitchDropsTheGrantsOwedForTheOldAccount() {
        // Arrange
        val controls = LinkLabControls()
        val receiving = Credits(controls)
        val sending = Credits(controls)
        controls.withholdingCredits = true
        repeat(Credits.HALF) {
            receiving.received()
            sending.received()
        }

        // Act
        receiving.receiving()
        sending.sending()
        controls.withholdingCredits = false

        // Assert
        assertEquals(null, receiving.release())
        assertEquals(null, sending.release())
    }

    @Test
    fun aWaitTheSwitchEndsCountsAsASwitchWakeAndAWaitAGrantEndsDoesNot() =
        runTest {
            // Arrange
            val granted = Credits()
            val written = Credits()
            val waived = Credits()
            val waits = listOf(granted, written, waived).map { async { it.awaitReady() } }
            runCurrent()

            // Act
            granted.grant(Credits.HALF)
            written.sending()
            waived.waive()
            waits.forEach { it.await() }

            // Assert
            assertEquals(listOf(0, 1, 1), listOf(granted, written, waived).map { it.switchWakes })
        }
}
