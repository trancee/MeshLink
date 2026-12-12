package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DensityClass
import ch.trancee.meshlink.NodeId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

// The broadcast tree on lanes to three linked peers: eager and lazy links, grafts, and its bounds.
@OptIn(ExperimentalCoroutinesApi::class)
class PlumtreeTest {
    private val alice = nodeId(1)
    private val bob = nodeId(2)
    private val carol = nodeId(3)
    private val dave = nodeId(4)
    private val lanes = Lanes().apply { listOf(alice, bob, carol).forEach { open(it) } }
    private var density = DensityClass.Medium

    private fun TestScope.tree() = Plumtree(lanes, SchedulerClock(testScheduler), backgroundScope) { density }

    private suspend fun waiting(vararg peers: NodeId = arrayOf(alice, bob, carol)) =
        peers.associateWith { peer -> lanes.drain(peer).map { it.render().toList() } }

    @Test
    fun aDuplicateOnAnEagerLinkAnswersWithOnePruneAndTheLinkThenGetsIhave() =
        runTest {
            // Arrange
            val tree = tree()
            tree.spread(alice, parcel(1), EXPIRY)
            waiting()

            // Act
            tree.duplicate(bob)
            val pruned = waiting()
            tree.duplicate(bob)
            val again = waiting()
            tree.spread(null, parcel(2), EXPIRY)

            // Assert
            assertEquals(mapOf(alice to emptyList(), bob to listOf(PRUNE), carol to emptyList()), pruned)
            assertEquals(mapOf(alice to emptyList<List<Byte>>(), bob to emptyList(), carol to emptyList()), again)
            assertEquals(mapOf(alice to listOf(full(2)), bob to listOf(ihave(2)), carol to listOf(full(2))), waiting())
        }

    @Test
    fun aDuplicateFromAPeerWithoutALaneLeavesItsNextLinkEager() =
        runTest {
            // Arrange
            val tree = tree()

            // Act
            tree.duplicate(dave)
            lanes.open(dave)
            tree.spread(null, parcel(1), EXPIRY)

            // Assert
            assertEquals(listOf(full(1)), waiting(dave).getValue(dave))
        }

    @Test
    fun theLowClassNeverPrunesAndSendsInFullOnLazyLinks() =
        runTest {
            // Arrange
            val tree = tree()
            density = DensityClass.Low
            tree.pruned(bob)

            // Act
            tree.duplicate(carol)
            tree.spread(alice, parcel(1), EXPIRY)

            // Assert
            assertEquals(mapOf(alice to emptyList(), bob to listOf(full(1)), carol to listOf(full(1))), waiting())
        }

    @Test
    fun aPruneMakesALinkedPeersLinkLazyAndIsIgnoredFromAnUnlinkedPeer() =
        runTest {
            // Arrange
            val tree = tree()

            // Act
            tree.pruned(bob)
            tree.pruned(dave)
            lanes.open(dave)
            tree.spread(null, parcel(1), EXPIRY)

            // Assert
            val expected =
                mapOf(
                    alice to listOf(full(1)),
                    bob to listOf(ihave(1)),
                    carol to listOf(full(1)),
                    dave to listOf(full(1)),
                )
            assertEquals(expected, waiting(alice, bob, carol, dave))
        }

    @Test
    fun anAnnouncedIdIsGraftedFromEachAnnouncerInTurnAndTheirLinksTurnEager() =
        runTest {
            // Arrange
            val tree = tree()
            listOf(alice, bob, carol).forEach { tree.pruned(it) }

            // Act
            tree.announced(alice, messageId(1))
            tree.announced(bob, messageId(1))
            tree.announced(alice, messageId(1))
            advanceTimeBy(Plumtree.GRAFT_BASE_MILLIS - 1)
            val early = waiting()
            advanceTimeBy(1)
            runCurrent()
            val first = waiting()
            advanceTimeBy(Plumtree.GRAFT_PER_ANNOUNCER_MILLIS - 1)
            val notYet = waiting()
            advanceTimeBy(1)
            runCurrent()
            val second = waiting()
            advanceTimeBy(Plumtree.GRAFT_PER_ANNOUNCER_MILLIS * 2)
            tree.spread(null, parcel(2), EXPIRY)

            // Assert
            val none = mapOf(alice to emptyList<List<Byte>>(), bob to emptyList(), carol to emptyList())
            assertEquals(none, early)
            assertEquals(mapOf(alice to listOf(graft(1)), bob to emptyList(), carol to emptyList()), first)
            assertEquals(none, notYet)
            assertEquals(mapOf(alice to emptyList(), bob to listOf(graft(1)), carol to emptyList()), second)
            assertEquals(mapOf(alice to listOf(full(2)), bob to listOf(full(2)), carol to listOf(ihave(2))), waiting())
        }

    @Test
    fun aRefusedGraftLeavesItsAnnouncerLazyAndTriesTheNextAnnouncer() =
        runTest {
            val tree = tree()
            tree.pruned(alice)
            tree.pruned(bob)
            repeat(Lanes.GENERATED_CAPACITY) { index ->
                val bytes = LinkFrame.Graft(messageId(index)).encode()
                lanes.put(alice, Parcel(bytes, relayed = false, { bytes }) {})
            }
            tree.announced(alice, messageId(250))
            tree.announced(bob, messageId(250))

            advanceTimeBy(Plumtree.GRAFT_BASE_MILLIS + Plumtree.GRAFT_PER_ANNOUNCER_MILLIS + 1)
            val grafts = waiting()
            tree.spread(null, parcel(251), EXPIRY)

            val forwarded = waiting(alice, bob)
            assertEquals(listOf(graft(250)), grafts.getValue(bob))
            assertEquals(listOf(ihave(251)), forwarded.getValue(alice))
            assertEquals(listOf(full(251)), forwarded.getValue(bob))
        }

    @Test
    fun anIdWhoseGraftsEndedCanBeAnnouncedAndGraftedAgain() =
        runTest {
            // Arrange
            val tree = tree()
            tree.announced(alice, messageId(1))
            advanceTimeBy(Plumtree.GRAFT_BASE_MILLIS + Plumtree.GRAFT_PER_ANNOUNCER_MILLIS + 1)
            waiting()

            // Act
            tree.announced(alice, messageId(1))
            advanceTimeBy(Plumtree.GRAFT_BASE_MILLIS + 1)

            // Assert
            assertEquals(listOf(graft(1)), waiting(alice).getValue(alice))
        }

    @Test
    fun anArrivedIdIsNotGraftedUntilItIsAnnouncedAgain() =
        runTest {
            // Arrange
            val tree = tree()
            tree.announced(alice, messageId(1))

            // Act
            tree.arrived(messageId(1))
            tree.arrived(messageId(2))
            advanceTimeBy(Plumtree.GRAFT_BASE_MILLIS * 2)
            val none = waiting()
            tree.announced(bob, messageId(1))
            advanceTimeBy(Plumtree.GRAFT_BASE_MILLIS + 1)

            // Assert
            assertEquals(mapOf(alice to emptyList(), bob to emptyList(), carol to emptyList()), none)
            assertEquals(mapOf(alice to emptyList(), bob to listOf(graft(1)), carol to emptyList()), waiting())
        }

    @Test
    fun anUnlinkedPeerIsNoAnnouncerUntilItAnnouncesAgainAndItsNextLinkStartsEager() =
        runTest {
            // Arrange
            val tree = tree()
            tree.pruned(alice)
            tree.announced(alice, messageId(1))
            tree.announced(bob, messageId(1))

            // Act
            tree.unlinked(alice)
            tree.announced(alice, messageId(1))
            advanceTimeBy(Plumtree.GRAFT_BASE_MILLIS + 1)
            val first = waiting()
            advanceTimeBy(Plumtree.GRAFT_PER_ANNOUNCER_MILLIS)
            val second = waiting()
            tree.spread(null, parcel(2), EXPIRY)

            // Assert
            assertEquals(mapOf(alice to emptyList(), bob to listOf(graft(1)), carol to emptyList()), first)
            assertEquals(mapOf(alice to listOf(graft(1)), bob to emptyList(), carol to emptyList()), second)
            assertEquals(listOf(full(2)), waiting(alice).getValue(alice))
        }

    @Test
    fun aGraftIsAnsweredWithTheHeldFrameAndMakesTheLinkEager() =
        runTest {
            // Arrange
            val tree = tree()
            tree.spread(alice, parcel(1), EXPIRY)
            tree.pruned(bob)
            waiting()

            // Act
            tree.grafted(bob, messageId(1))
            tree.grafted(carol, messageId(2))
            val answers = waiting()
            tree.spread(null, parcel(2), EXPIRY)

            // Assert
            assertEquals(mapOf(alice to emptyList(), bob to listOf(full(1)), carol to emptyList()), answers)
            assertEquals(listOf(full(2)), waiting(bob).getValue(bob))
        }

    @Test
    fun aFrameIsHeldForTheCacheTimeAtMost() =
        runTest {
            // Arrange
            val tree = tree()
            tree.spread(alice, parcel(1), EXPIRY)
            waiting()

            // Act
            advanceTimeBy(Plumtree.HOLD_MILLIS - 1)
            tree.grafted(bob, messageId(1))
            val last = waiting(bob)
            val offered = tree.offered()
            advanceTimeBy(1)
            tree.grafted(bob, messageId(1))

            // Assert
            assertEquals(listOf(full(1)), last.getValue(bob))
            assertEquals(emptyList(), waiting(bob).getValue(bob))
            assertEquals(listOf(messageId(1).toList()), offered.map { it.toList() })
            assertEquals(emptyList(), tree.offered())
        }

    @Test
    fun aFrameIsHeldUntilItsExpiryAtMost() =
        runTest {
            // Arrange
            val tree = tree()
            val expiry = SchedulerClock.WALL_START_MILLIS / MILLIS_PER_SECOND + 1
            tree.spread(alice, parcel(1), expiry)
            waiting()

            // Act
            advanceTimeBy(MILLIS_PER_SECOND - 1)
            tree.grafted(bob, messageId(1))
            val last = waiting(bob)
            val offered = tree.offered()
            advanceTimeBy(1)
            tree.grafted(bob, messageId(1))

            // Assert
            assertEquals(listOf(full(1)), last.getValue(bob))
            assertEquals(emptyList(), waiting(bob).getValue(bob))
            assertEquals(listOf(messageId(1).toList()), offered.map { it.toList() })
            assertEquals(emptyList(), tree.offered())
        }

    @Test
    fun theOldestHeldFrameGoesBeyondTheBound() =
        runTest {
            // Arrange
            val tree = tree()
            lanes.close(bob)
            lanes.close(carol)

            // Act
            (0..Plumtree.HELD_MAX).forEach { tree.spread(alice, parcel(it), EXPIRY) }
            tree.spread(alice, parcel(1), EXPIRY)
            tree.spread(alice, parcel(Plumtree.HELD_MAX + 1), EXPIRY)
            lanes.open(bob)
            listOf(0, 1, 2, 3).forEach { tree.grafted(bob, messageId(it)) }

            // Assert
            assertEquals(listOf(full(1), full(3)), waiting(bob).getValue(bob))
            val offered = (3..Plumtree.HELD_MAX) + 1 + (Plumtree.HELD_MAX + 1)
            assertEquals(offered.map { messageId(it).toList() }, tree.offered().map { it.toList() })
        }

    @Test
    fun theOldestPendingIdGoesBeyondTheBound() =
        runTest {
            // Arrange
            val tree = tree()

            // Act
            (0..Plumtree.PENDING_MAX).forEach { tree.announced(alice, messageId(it)) }
            advanceTimeBy(Plumtree.GRAFT_BASE_MILLIS + 1)

            // Assert
            val grafts = waiting(alice).getValue(alice)
            assertEquals(Plumtree.PENDING_MAX, grafts.size)
            assertContentEquals(graft(1), grafts.first())
            assertContentEquals(graft(Plumtree.PENDING_MAX), grafts.last())
        }

    private fun parcel(n: Int) = Parcel(messageId(n), relayed = true, { full(n).toByteArray() }) {}

    private fun full(n: Int) = listOf(BroadcastFrame.TYPE.toByte()) + messageId(n).toList()

    private fun ihave(n: Int) = LinkFrame.Ihave(listOf(messageId(n))).encode().toList()

    private fun graft(n: Int) = LinkFrame.Graft(messageId(n)).encode().toList()

    private companion object {
        const val MILLIS_PER_SECOND = 1_000L
        const val EXPIRY = SchedulerClock.WALL_START_MILLIS / MILLIS_PER_SECOND + 3_600
        val PRUNE = LinkFrame.Prune.encode().toList()
    }
}
