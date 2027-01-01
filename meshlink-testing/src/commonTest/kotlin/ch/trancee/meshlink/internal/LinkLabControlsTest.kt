package ch.trancee.meshlink.internal

import ch.trancee.meshlink.InternalMeshLinkApi
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.ReceivedMessage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The lab's withheld credit grants and delayed bearer switch (ticket 140). */
@OptIn(ExperimentalCoroutinesApi::class, InternalMeshLinkApi::class)
class LinkLabControlsTest {
    @Test
    fun aWithholdingNodeStallsItsPeerAfterTheOpeningWindowUntilItReleasesTheGrantsItOwes() =
        runTest {
            // Arrange
            val air = air()
            val (sender, receiver) = List(2) { node(air.platform(StandardTestDispatcher(testScheduler))) }
            val received = receivedBy(receiver)
            receiver.linkLab.withholdCredits(true)
            listOf(sender, receiver).forEach { it.start() }
            advanceTimeBy(SETTLE_MILLIS)

            // Act
            repeat(MESSAGES) { sender.send(sender.peer(), byteArrayOf(it.toByte())) }
            advanceTimeBy(SETTLE_MILLIS)
            val whileWithheld = received.size
            val heldCounts = receiver.linkLab.counts()
            receiver.linkLab.withholdCredits(false)
            advanceTimeBy(SETTLE_MILLIS)

            // Assert
            assertTrue(whileWithheld < MESSAGES, "received $whileWithheld while withheld")
            assertEquals(CREDIT_WINDOW, heldCounts.creditsGranted.values.single())
            assertTrue(heldCounts.creditedRecords.values.single() <= CREDIT_WINDOW)
            assertEquals(List(MESSAGES) { it }, received.map { it.payload.single().toInt() })
        }

    @Test
    fun aBearerSwitchWakesTheWriterAWithholdingPeerLeftWaitingForCredits() =
        runTest {
            // Arrange
            val air = air()
            val (sender, receiver) =
                List(2) { node(air.platform(StandardTestDispatcher(testScheduler), coc = true)) }
            val received = receivedBy(receiver)
            receiver.linkLab.withholdCredits(true)
            listOf(sender, receiver).forEach { it.linkLab.delayBearerSwitch(SWITCH_DELAY_MILLIS) }
            listOf(sender, receiver).forEach { it.start() }
            advanceTimeBy(SETTLE_MILLIS)

            // Act
            repeat(MESSAGES) { sender.send(sender.peer(), byteArrayOf(it.toByte())) }
            advanceTimeBy(SETTLE_MILLIS)
            val beforeSwitch = received.size
            advanceTimeBy(SWITCH_DELAY_MILLIS)

            // Assert
            assertTrue(beforeSwitch < MESSAGES, "received $beforeSwitch before the switch")
            assertEquals(List(MESSAGES) { it }, received.map { it.payload.single().toInt() })
            assertEquals(
                1,
                sender.linkLab
                    .counts()
                    .switchWakes.values
                    .single(),
            )
        }

    @Test
    fun releasingALinkThatOwesNothingGrantsNothingMore() =
        runTest {
            // Arrange
            val air = air()
            val nodes = List(2) { node(air.platform(StandardTestDispatcher(testScheduler))) }
            nodes.forEach { it.start() }
            advanceTimeBy(SETTLE_MILLIS)
            val before = nodes[1].linkLab.counts().creditsGranted

            // Act
            nodes[1].linkLab.withholdCredits(false)
            advanceTimeBy(SETTLE_MILLIS)

            // Assert
            assertEquals(before, nodes[1].linkLab.counts().creditsGranted)
        }

    @Test
    fun aNegativeBearerSwitchDelayIsRefused() =
        runTest {
            // Arrange
            val node = node(air().platform(StandardTestDispatcher(testScheduler)))

            // Act + Assert
            assertFailsWith<IllegalArgumentException> { node.linkLab.delayBearerSwitch(-1) }
        }

    private fun TestScope.receivedBy(node: MeshLink): List<ReceivedMessage> {
        val received = mutableListOf<ReceivedMessage>()
        backgroundScope.launch { node.messages.collect { received += it } }
        return received
    }

    private fun MeshLink.peer(): NodeId = peers.value.single().nodeId

    private companion object {
        const val MESSAGES = 12
        const val SWITCH_DELAY_MILLIS = 5_000L
    }
}
