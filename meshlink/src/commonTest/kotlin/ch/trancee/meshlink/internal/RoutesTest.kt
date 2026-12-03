package ch.trancee.meshlink.internal

import ch.trancee.meshlink.NodeId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoutesTest {
    private val routes = Routes()
    private val alice = nodeId(1)
    private val bob = nodeId(2)

    @Test
    fun aReverseRouteHoldsSixSecondsUnlessUsed() {
        // Act
        routes.learn(tag(1), alice, nowMillis = 0)

        // Assert
        assertEquals(alice, routes.peer(tag(1), Routes.REVERSE_MILLIS - 1))
        assertNull(Routes().apply { learn(tag(1), alice, 0) }.use(tag(1), Routes.REVERSE_MILLIS))
        assertNull(routes.use(tag(2), 0))
    }

    @Test
    fun aRouteDiscoveryFoundIsTheOnlyOneAskedForAsDiscovered() {
        // Arrange
        routes.learn(tag(1), alice, nowMillis = 0)
        routes.offer(tag(2), Routes.Route(bob, expiry = 1_000, sequence = 1u, hops = 1), nowMillis = 0)

        // Act
        val reverse = routes.use(tag(1), 0, discovered = true) to routes.active(tag(1), 0, discovered = true)
        val found = routes.use(tag(2), 0, discovered = true) to routes.active(tag(2), 0, discovered = true)

        // Assert
        assertEquals(null to null, reverse)
        assertEquals(bob to bob, found.first?.peer to found.second?.peer)
        assertEquals(alice, routes.use(tag(1), 0)?.peer)
    }

    @Test
    fun aDiscoveredRouteIsOneFoundWithinTheActiveTimeoutHoweverLongItsUseKeepsItActive() {
        // Arrange
        routes.offer(tag(1), sequenced(alice, 0, sequence = 1u, hops = 2), nowMillis = 0)
        val refound = Routes.ACTIVE_MILLIS + 1_000

        // Act
        routes.use(tag(1), Routes.ACTIVE_MILLIS - 1)
        val fresh = routes.active(tag(1), Routes.ACTIVE_MILLIS - 1, discovered = true)
        val stale = routes.use(tag(1), Routes.ACTIVE_MILLIS, discovered = true)
        val active = routes.active(tag(1), Routes.ACTIVE_MILLIS)
        routes.offer(tag(1), sequenced(alice, refound, sequence = 2u, hops = 2), refound)

        // Assert
        assertEquals(alice, fresh?.peer)
        assertNull(stale)
        assertEquals(alice, active?.peer)
        assertEquals(alice, routes.active(tag(1), refound + Routes.ACTIVE_MILLIS - 1, discovered = true)?.peer)
    }

    @Test
    fun usingARouteKeepsItActiveThirtySecondsAfterTheUse() {
        // Arrange
        routes.learn(tag(1), alice, nowMillis = 0)

        // Act
        routes.use(tag(1), nowMillis = 1_000)

        // Assert
        assertEquals(alice, routes.peer(tag(1), 1_000 + Routes.ACTIVE_MILLIS - 1))
        assertNull(routes.use(tag(1), 1_000 + 2 * Routes.ACTIVE_MILLIS))
    }

    @Test
    fun relearningOnTheSameLinkKeepsTheLaterExpiryAndAnotherLinkReplacesTheRoute() {
        // Arrange
        routes.learn(tag(1), alice, nowMillis = 0)
        routes.use(tag(1), nowMillis = 0)

        // Act
        routes.learn(tag(1), alice, nowMillis = 1_000)

        // Assert
        assertEquals(alice, routes.peer(tag(1), Routes.ACTIVE_MILLIS - 1))
        routes.learn(tag(1), bob, nowMillis = Routes.ACTIVE_MILLIS)
        assertEquals(bob, routes.peer(tag(1), Routes.ACTIVE_MILLIS))
    }

    @Test
    fun aClosedLinksRoutesGo() {
        // Arrange
        routes.learn(tag(1), alice, nowMillis = 0)
        routes.learn(tag(2), bob, nowMillis = 0)

        // Act
        routes.unlinked(alice)

        // Assert
        assertNull(routes.use(tag(1), 0))
        assertEquals(bob, routes.peer(tag(2), 0))
    }

    @Test
    fun theOldestRouteIsForgottenBeyondCapacity() {
        // Arrange
        repeat(Routes.CAPACITY) { routes.learn(tag(it), alice, nowMillis = 0) }

        // Act
        routes.learn(tag(Routes.CAPACITY), alice, nowMillis = 0)

        // Assert
        assertNull(routes.use(tag(0), 0))
        assertEquals(alice, routes.peer(tag(1), 0))
    }

    @Test
    fun relearningARouteMakesItTheNewestBeforeCapacity() {
        // Arrange
        repeat(Routes.CAPACITY) { routes.learn(tag(it), alice, nowMillis = 0) }
        routes.learn(tag(0), alice, nowMillis = 0)

        // Act
        routes.learn(tag(Routes.CAPACITY), alice, nowMillis = 0)

        // Assert
        assertEquals(alice, routes.peer(tag(0), 0))
        assertNull(routes.use(tag(1), 0))
    }

    @Test
    fun aReplyRouteHoldsSixtySecondsThenThirtyAfterItsLastUse() {
        // Arrange
        routes.offer(tag(1), sequenced(alice, nowMillis = 0, sequence = 1u, hops = 2), nowMillis = 0)

        // Act
        val used = routes.use(tag(1), nowMillis = 1_000)

        // Assert
        assertEquals(2, used?.hops)
        assertEquals(alice, routes.peer(tag(1), Routes.FORWARD_MILLIS - 1))
        assertNull(routes.use(tag(1), Routes.FORWARD_MILLIS - 1 + Routes.ACTIVE_MILLIS))
    }

    @Test
    fun aNewerSequenceWinsThenFewerHops() {
        // Arrange
        routes.offer(tag(1), sequenced(alice, nowMillis = 0, sequence = 5u, hops = 2), nowMillis = 0)

        // Act
        val older = routes.offer(tag(1), sequenced(bob, nowMillis = 0, sequence = 4u, hops = 1), nowMillis = 0)
        val longer = routes.offer(tag(1), sequenced(bob, nowMillis = 0, sequence = 5u, hops = 3), nowMillis = 0)
        val tie = routes.offer(tag(1), sequenced(bob, nowMillis = 0, sequence = 5u, hops = 2), nowMillis = 0)
        val shorter = routes.offer(tag(1), sequenced(bob, nowMillis = 0, sequence = 5u, hops = 1), nowMillis = 0)
        val newer = routes.offer(tag(1), sequenced(alice, nowMillis = 0, sequence = 6u, hops = 9), nowMillis = 0)

        // Assert
        assertEquals(listOf(false, false, false, true, true), listOf(older, longer, tie, shorter, newer))
        assertEquals(9, routes.use(tag(1), 0)?.hops)
        assertEquals(6u, routes.sequence(tag(1)))
    }

    @Test
    fun theSameRouteOfferedAgainKeepsTheLaterExpiry() {
        // Arrange
        routes.offer(tag(1), sequenced(alice, nowMillis = 0, sequence = 1u, hops = 1), nowMillis = 0)

        // Act
        val again =
            routes.offer(tag(1), sequenced(alice, nowMillis = 10_000, sequence = 1u, hops = 1), nowMillis = 10_000)
        val short =
            routes.offer(tag(1), Routes.Route(alice, expiry = 10_001, sequence = 1u, hops = 1), nowMillis = 10_000)

        // Assert
        assertTrue(again && short)
        assertEquals(alice, routes.peer(tag(1), 10_000 + Routes.FORWARD_MILLIS - 1))
    }

    @Test
    fun anUnsequencedRouteNeverReplacesALiveSequencedOneOnAnotherLink() {
        // Arrange
        routes.offer(tag(1), sequenced(alice, nowMillis = 0, sequence = 1u, hops = 4), nowMillis = 0)

        // Act
        routes.learn(tag(1), bob, nowMillis = 0)
        routes.learn(tag(1), alice, nowMillis = Routes.FORWARD_MILLIS - 1)

        // Assert
        val kept = routes.use(tag(1), Routes.FORWARD_MILLIS - 1)
        assertEquals(alice, kept?.peer)
        assertEquals(4, kept?.hops)
        routes.learn(tag(1), bob, nowMillis = Routes.FORWARD_MILLIS + 2 * Routes.ACTIVE_MILLIS)
        assertEquals(bob, routes.peer(tag(1), Routes.FORWARD_MILLIS + 2 * Routes.ACTIVE_MILLIS))
    }

    @Test
    fun aSequencedRouteReplacesAnUnsequencedOneOrAnExpiredOne() {
        // Arrange
        routes.learn(tag(1), alice, nowMillis = 0)
        routes.offer(tag(2), sequenced(alice, nowMillis = 0, sequence = 9u, hops = 1), nowMillis = 0)

        // Act
        val overUnsequenced =
            routes.offer(tag(1), sequenced(bob, nowMillis = 0, sequence = 1u, hops = 3), nowMillis = 0)
        val overExpired =
            routes.offer(
                tag(2),
                sequenced(bob, Routes.FORWARD_MILLIS, sequence = 1u, hops = 3),
                Routes.FORWARD_MILLIS,
            )

        // Assert
        assertTrue(overUnsequenced && overExpired)
        assertEquals(bob, routes.peer(tag(1), 0))
        assertEquals(bob, routes.peer(tag(2), Routes.FORWARD_MILLIS))
    }

    @Test
    fun theLastKnownSequenceOutlivesItsRouteAndAnUnknownTagHasNone() {
        // Arrange
        routes.offer(tag(1), sequenced(alice, nowMillis = 0, sequence = 7u, hops = 1), nowMillis = 0)

        // Act
        val expired = routes.use(tag(1), Routes.FORWARD_MILLIS)

        // Assert
        assertNull(expired)
        assertEquals(7u, routes.sequence(tag(1)))
        assertEquals(0u, routes.sequence(tag(2)))
        assertNull(routes.active(tag(1), Routes.FORWARD_MILLIS))
    }

    @Test
    fun anActiveRouteIsReadWithoutRefreshingIt() {
        // Arrange
        routes.learn(tag(1), alice, nowMillis = 0)

        // Act
        val read = routes.active(tag(1), Routes.REVERSE_MILLIS - 1)

        // Assert
        assertEquals(alice, read?.peer)
        assertEquals(0, read?.hops)
        assertNull(routes.active(tag(1), Routes.REVERSE_MILLIS))
    }

    private fun sequenced(
        peer: NodeId,
        nowMillis: Long,
        sequence: UInt,
        hops: Int,
    ) = Routes.Route(peer, nowMillis + Routes.FORWARD_MILLIS, sequence, hops)

    private fun Routes.peer(
        tag: ByteArray,
        nowMillis: Long,
    ) = use(tag, nowMillis)?.peer

    private fun tag(n: Int) = ByteArray(8) { (n shr (8 * (it % 4))).toByte() }
}
