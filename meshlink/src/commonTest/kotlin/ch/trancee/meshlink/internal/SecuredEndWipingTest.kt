package ch.trancee.meshlink.internal

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A secured node wipes a dropped session's keys once no opened message still needs its receipt (ADR 0023). */
@OptIn(ExperimentalCoroutinesApi::class)
class SecuredEndWipingTest {
    private val neighbor = nodeId(1)

    private fun TestScope.node(seed: Int): SecuredNode =
        securedNode(securedKeys(SchedulerClock(testScheduler), seed), neighbor, certified = true)

    private fun TestScope.expiry() = (nowSeconds() + LIFETIME).toUInt()

    private fun TestScope.afterExpiry() = nowSeconds() + LIFETIME + Protocol.CLOCK_SKEW_SECONDS + 1

    private fun TestScope.nowSeconds() = SchedulerClock(testScheduler).wallClockMillis() / 1_000

    @Test
    fun aDroppedSessionIsWipedOnceNoOpenedMessageStillNeedsItsReceipt() =
        runTest {
            // Arrange
            val (alice, bob) = node(1) to node(2)
            session(alice, bob)
            val conversation = assertNotNull(bob.end.sessions.current(alice.nodeId, nowSeconds()))
            bob.end.sessions.clear()
            val whileNeeded = conversation.draft(SECOND, expiry())

            // Act
            bob.end.acknowledger.repeated(byteArrayOf(MessageFrame.TYPE.toByte()), afterExpiry())

            // Assert
            assertNotNull(whileNeeded)
            assertNull(conversation.draft(SECOND, expiry()))
        }

    @Test
    fun aSessionNoOpenedMessageNeedsIsWipedWhenDropped() =
        runTest {
            // Arrange
            val (alice, bob) = node(1) to node(2)
            session(alice, bob)
            val conversation = assertNotNull(bob.end.sessions.current(alice.nodeId, nowSeconds()))
            bob.end.acknowledger.repeated(byteArrayOf(MessageFrame.TYPE.toByte()), afterExpiry())
            val whileHeld = conversation.draft(SECOND, expiry())

            // Act
            bob.end.sessions.clear()

            // Assert
            assertNotNull(whileHeld)
            assertNull(conversation.draft(SECOND, expiry()))
        }

    @Test
    fun aDroppedSessionIsWipedWhileOnlyAnotherSessionsOpenedMessageNeedsItsReceipt() =
        runTest {
            // Arrange
            val (alice, bob, carol) = Triple(node(1), node(2), node(3))
            session(alice, bob)
            val conversation = assertNotNull(bob.end.sessions.current(alice.nodeId, nowSeconds()))
            bob.end.acknowledger.repeated(byteArrayOf(MessageFrame.TYPE.toByte()), afterExpiry())
            session(carol, bob)
            val whileHeld = conversation.draft(SECOND, expiry())
            bob.end.sessions.lapsed(conversation)

            // Act
            bob.end.sessions.answered(emptyList())

            // Assert
            assertNotNull(whileHeld)
            assertNull(conversation.draft(SECOND, expiry()))
        }

    @Test
    fun anEndedNodeWipesADroppedSessionEvenWhileAnOpenedMessageStillNeedsItsReceipt() =
        runTest {
            // Arrange
            val (alice, bob) = node(1) to node(2)
            session(alice, bob)
            val conversation = assertNotNull(bob.end.sessions.current(alice.nodeId, nowSeconds()))
            val draft = assertNotNull(alice.end.draft(entry(bob.nodeId, SECOND)))
            assertTrue(bob.end.deliver(alice.end.frame(draft, hopLimit = 5), nowSeconds()))

            // Act
            bob.end.acknowledger.clear()
            bob.end.sessions.clear()

            // Assert
            assertNull(conversation.draft(SECOND, expiry()))
        }

    private companion object {
        const val LIFETIME = 60L
        val SECOND = "second".encodeToByteArray()
    }
}
