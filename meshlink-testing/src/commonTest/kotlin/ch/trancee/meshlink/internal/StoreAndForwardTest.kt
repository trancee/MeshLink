package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DeliveryStatus
import ch.trancee.meshlink.SecurityProfile
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/**
 * Store-and-forward (spec "Holding", ADR 0014) on seeded air: a relay holds a frame for a destination out of
 * reach and hands it over when the destination returns, through the `CATCH_UP` held list and `GRAFT`, or when a
 * route to it passes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StoreAndForwardTest {
    @Test
    fun anUnsecuredRelayHandsAHeldMessageToItsReturningDestinationThroughAGraft() =
        runTest(timeout = 5.minutes) {
            handsOver(SecurityProfile.Unsecured)
        }

    @Test
    fun aClassicalRelayHandsAHeldMessageToItsReturningDestinationThroughAGraft() =
        runTest(timeout = 5.minutes) {
            handsOver(SecurityProfile.Classical)
        }

    @Test
    fun theDestinationGetsTheRelaysCopyWithItsSenderGoneAndTheSenderBackClaimsTheHeldReceipt() =
        runTest(timeout = 5.minutes) {
            // Arrange
            val mesh = ChatMesh(this, SecurityProfile.Unsecured, count = 3).start()
            val nodeEId = mesh.id(NODE_E)
            mesh.leave(NODE_E)
            val message = mesh.send(NODE_A, nodeEId, "hello")
            mesh.leave(NODE_A)

            // Act
            mesh.place(NODE_E, 2 * SPACING)
            advanceTimeBy(SETTLE_MILLIS)
            val statusWhileAway = message.status.value
            mesh.place(NODE_A, 0.0)
            advanceTimeBy(SETTLE_MILLIS)

            // Assert
            assertEquals(listOf("hello"), mesh.texts(NODE_E))
            assertTrue(mesh.grafts(NODE_E) > 0, "E sent no GRAFT")
            assertTrue(statusWhileAway !is DeliveryStatus.Delivered, "A was away: $statusWhileAway")
            assertEquals(DeliveryStatus.Delivered, message.status.value)
        }

    @Test
    fun aClassicalRelayHoldsAFirstMessageAndASessionFrameThatTheirDestinationClaimsAfterAnEpochChange() =
        runTest(timeout = 5.minutes) {
            // Arrange: A has a conversation with E, B none.
            val mesh = ChatMesh(this, SecurityProfile.Classical, count = 4).start()
            val nodeEId = mesh.id(NODE_E)
            mesh.place(NODE_B, 0.0)
            mesh.place(NODE_E, 2 * SPACING)
            advanceTimeBy(SETTLE_MILLIS)
            mesh.send(NODE_A, nodeEId, "opening")
            assertEquals(listOf("opening"), mesh.texts(NODE_E))
            mesh.leave(NODE_E)
            mesh.send(NODE_A, nodeEId, "in session")
            mesh.send(NODE_B, nodeEId, "first")
            mesh.leave(NODE_A)
            mesh.leave(NODE_B)

            // Act
            advanceTimeBy(EPOCH_MILLIS)
            mesh.place(NODE_E, 2 * SPACING)
            advanceTimeBy(SETTLE_MILLIS)

            // Assert
            assertEquals(listOf("first", "in session", "opening"), mesh.texts(NODE_E).sorted())
            assertTrue(mesh.grafts(NODE_E) >= 2, "E grafted ${mesh.grafts(NODE_E)} frames")
        }

    @Test
    fun aRelayHandsAHeldMessageOnAtOnceWhenItsDestinationsRouteRequestPassesInTheSameEpoch() =
        runTest(timeout = 5.minutes) {
            // Arrange: E, of the medium class while away, comes back next to Q, which never held the message and is
            // next to R; all within the first epoch, as a relay can't tell E's tags of two epochs apart.
            val mesh = ChatMesh(this, SecurityProfile.Unsecured, count = 4).start()
            val nodeAId = mesh.id(NODE_A)
            val nodeEId = mesh.id(NODE_E)
            mesh.leave(NODE_E)
            mesh.leave(NODE_Q)
            val crowd = List(MEDIUM_CROWD) { advertiseFake(mesh.air, capability = null) }
            crowd.forEach { mesh.air.move(it, AWAY + NODE_E * AWAY, CROWD_OFFSET) }
            mesh.send(NODE_A, nodeEId, "hello")
            mesh.leave(NODE_A)
            mesh.place(NODE_Q, 2 * SPACING)
            advanceTimeBy(SETTLE_MILLIS)
            crowd.forEach { mesh.air.move(it, 3 * SPACING, CROWD_OFFSET) }
            mesh.place(NODE_E, 3 * SPACING)
            advanceTimeBy(LINK_MILLIS)
            assertEquals(emptyList(), mesh.texts(NODE_E))
            assertEquals(MEDIUM_OFF, lastGap(mesh.platforms[NODE_E]), "E's scan off time")

            // Act
            mesh.send(NODE_E, nodeAId, "anyone there?", settleMillis = LINK_MILLIS)

            // Assert
            assertTrue(testScheduler.currentTime < EPOCH_SECONDS_MILLIS, "past the first epoch")
            assertEquals(listOf("hello"), mesh.texts(NODE_E))
            assertEquals(0, mesh.grafts(NODE_E), "E grafted")
        }

    @Test
    fun aRelayThatStopsAndStartsAgainHasNothingToHandOver() =
        runTest(timeout = 5.minutes) {
            // Arrange
            val mesh = ChatMesh(this, SecurityProfile.Unsecured, count = 3).start()
            val nodeEId = mesh.id(NODE_E)
            mesh.leave(NODE_E)
            mesh.send(NODE_A, nodeEId, "hello")
            mesh.leave(NODE_A)
            mesh.nodes[NODE_R].stop()
            mesh.nodes[NODE_R].start()
            advanceTimeBy(SETTLE_MILLIS)

            // Act
            mesh.place(NODE_E, 2 * SPACING)
            advanceTimeBy(SETTLE_MILLIS)

            // Assert
            assertEquals(emptyList(), mesh.texts(NODE_E))
            assertEquals(0, mesh.grafts(NODE_E), "E grafted")
        }

    @Test
    fun anUnsecuredRelaysCopyIsDeletedByTheTombstoneOfAReceiptAnotherRelayCarried() =
        runTest(timeout = 5.minutes) {
            buries(SecurityProfile.Unsecured, WireProfile.UNSECURED)
        }

    @Test
    fun aClassicalRelaysCopyIsDeletedByTheTombstoneOfAReceiptAnotherRelayCarried() =
        runTest(timeout = 5.minutes) {
            buries(SecurityProfile.Classical, WireProfile.CLASSICAL)
        }

    @Test
    fun aPostQuantumRelaysCopyIsDeletedByTheTombstoneOfAReceiptAnotherRelayCarried() =
        runTest(timeout = 5.minutes) {
            buries(SecurityProfile.PostQuantum, WireProfile.POST_QUANTUM)
        }

    // E is away while A sends; R holds the frame; E returns next to R once A's retries have run on.
    private suspend fun TestScope.handsOver(profile: SecurityProfile) {
        // Arrange
        val mesh = ChatMesh(this, profile, count = 3).start()
        val nodeEId = mesh.id(NODE_E)
        mesh.leave(NODE_E)
        val message = mesh.send(NODE_A, nodeEId, "hello", settleMillis = RETRIES_MILLIS)

        // Act
        mesh.place(NODE_E, 2 * SPACING)
        advanceTimeBy(SETTLE_MILLIS)

        // Assert
        assertEquals(listOf("hello"), mesh.texts(NODE_E))
        assertTrue(mesh.grafts(NODE_E) > 0, "E sent no GRAFT")
        assertEquals(DeliveryStatus.Delivered, message.status.value)
    }

    // R1 and R2, of the medium class amid a crowd, both hold A's message to E; E returns next to R1 and its receipt
    // through R1 carries the tombstone; R2 then meets R1, and F, which met R2 before, meets it again.
    private suspend fun TestScope.buries(
        profile: SecurityProfile,
        wire: WireProfile,
    ) {
        // Arrange
        val mesh = ChatMesh(this, profile, count = 5).start()
        val nodeEId = mesh.id(NODE_E)
        mesh.leave(NODE_E)
        mesh.leave(NODE_F)
        mesh.place(NODE_R2, -SPACING)
        repeat(MEDIUM_CROWD) { mesh.air.move(advertiseFake(mesh.air, null, profile = wire), 0.0, CROWD_NEAR) }
        advanceTimeBy(SETTLE_MILLIS)
        val relayGaps = listOf(NODE_R, NODE_R2).map { lastGap(mesh.platforms[it]) }
        assertEquals(listOf(MEDIUM_OFF, MEDIUM_OFF), relayGaps, "scan off")
        mesh.send(NODE_A, nodeEId, "hello", settleMillis = RETRIES_MILLIS)
        mesh.leave(NODE_A)
        mesh.meetFar(NODE_R2, NODE_F)
        mesh.leave(NODE_F)
        mesh.place(NODE_E, 2 * SPACING)
        advanceTimeBy(SETTLE_MILLIS)

        // Act
        mesh.place(NODE_R2, 0.0)
        advanceTimeBy(SETTLE_MILLIS)
        mesh.meetFar(NODE_R2, NODE_F)

        // Assert
        assertEquals(listOf("hello"), mesh.texts(NODE_E))
        val seen = mesh.catchUps(NODE_F).filter { it.held.isNotEmpty() || it.tombstones.isNotEmpty() }
        assertEquals(listOf(1 to 0, 0 to 1), seen.map { it.held.size to it.tombstones.size })
        assertContentEquals(seen[0].held[0].messageId, seen[1].tombstones[0].messageId)
    }

    private companion object {
        const val NODE_A = 0
        const val NODE_R = 1
        const val NODE_E = 2
        const val NODE_B = 3
        const val NODE_Q = 3
        const val NODE_R2 = 3
        const val NODE_F = 4
        const val SPACING = 25.0
        const val AWAY = 1_000.0
        const val SETTLE_MILLIS = 60_000L

        // Past A's backoff retries: at 5 and 15 s in the low class, at 2, 6, 14 and 30 s in the medium class.
        const val RETRIES_MILLIS = 31_000L

        // Past the next epoch: the tags E claims are no longer its current ones.
        const val EPOCH_MILLIS = 400_000L
        const val EPOCH_SECONDS_MILLIS = 300_000L
        const val LINK_MILLIS = 10_000L
        const val MEDIUM_CROWD = 13
        const val MEDIUM_OFF = 12_000L
        const val CROWD_OFFSET = 20.0

        // In range of A, R1 and R2, not of E at 2 × SPACING.
        const val CROWD_NEAR = 10.0
        const val GRAFT: Byte = 0x0C
        const val CATCH_UP: Byte = 0x0A
    }
}
