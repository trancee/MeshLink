package ch.trancee.meshlink.internal

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LanesTest {
    private val lanes = Lanes()
    private val peer = nodeId(1)

    private fun parcel(
        id: Int,
        relayed: Boolean = true,
        kind: Parcel.Kind = Parcel.Kind.OTHER,
        reserved: Boolean = false,
    ): Parcel {
        val lifetime = if (reserved) Parcel.Lifetime(reserved = true) else Parcel.Lifetime.UNBOUNDED
        return Parcel(messageId(id), relayed, { byteArrayOf(id.toByte()) }, kind = kind, lifetime = lifetime) {}
    }

    private suspend fun Lanes.order(): List<Int> = drain(peer).map { it.render()[0].toInt() and 0xFF }

    @Test
    fun aFullLaneDropsANewFrame() =
        runTest {
            // Arrange
            lanes.open(peer)
            repeat(Lanes.CAPACITY) { assertTrue(lanes.put(peer, parcel(it))) }

            // Act
            val taken = lanes.put(peer, parcel(Lanes.CAPACITY))

            // Assert
            assertFalse(taken)
            assertEquals((0 until Lanes.CAPACITY).toList(), lanes.drain(peer).map { it.render()[0].toInt() })
        }

    @Test
    fun aFullRelayQuotaStillTakesAnAppFrame() =
        runTest {
            // Arrange
            lanes.open(peer)
            repeat(Lanes.CAPACITY) { lanes.put(peer, parcel(it)) }

            // Act
            val taken = lanes.put(peer, parcel(Lanes.CAPACITY, relayed = false, reserved = true))

            // Assert
            assertTrue(taken)
            assertEquals(Lanes.CAPACITY + 1, lanes.drain(peer).size)
        }

    @Test
    fun appFramesDoNotCountAgainstTheRelayCap() =
        runTest {
            // Arrange
            lanes.open(peer)
            repeat(Lanes.CAPACITY) { lanes.put(peer, parcel(it, relayed = false, reserved = true)) }

            // Act
            val taken = lanes.put(peer, parcel(Lanes.CAPACITY))

            // Assert
            assertTrue(taken)
        }

    @Test
    fun aWritingRelayKeepsItsSlotForAReplacementLink() =
        runTest {
            lanes.open(peer)
            repeat(Lanes.CAPACITY) { lanes.put(peer, parcel(it)) }
            val writing = lanes.next(peer)
            lanes.open(peer)
            val replacement = async(start = CoroutineStart.UNDISPATCHED) { lanes.next(peer) }

            val extra = lanes.put(peer, parcel(Lanes.CAPACITY))
            val waited = !replacement.isCompleted
            lanes.settled(peer, writing, Settled.FAILED)

            assertTrue(waited)
            assertFalse(extra)
            val retried = replacement.await()
            assertSame(writing.parcel, retried.parcel)
            lanes.settled(peer, retried, Settled.SENT)
            assertEquals((1 until Lanes.CAPACITY).toList(), lanes.order())
        }

    @Test
    fun generatedFramesDoNotAccumulateOnAStalledLink() =
        runTest {
            lanes.open(peer)
            repeat(Lanes.GENERATED_CAPACITY) { lanes.put(peer, parcel(it, relayed = false)) }
            val writing = lanes.next(peer)

            val extra = lanes.put(peer, parcel(Lanes.GENERATED_CAPACITY, relayed = false))
            val sameIdAppSend = lanes.put(peer, parcel(0, relayed = false, reserved = true))
            val sameIdRelay = lanes.put(peer, parcel(0))
            lanes.settled(peer, writing, Settled.FAILED)

            assertFalse(extra)
            assertTrue(sameIdAppSend)
            assertTrue(sameIdRelay)
            assertEquals((0 until Lanes.GENERATED_CAPACITY).toList() + listOf(0, 0), lanes.order())
        }

    @Test
    fun aParcelPutBackIsTakenFirst() =
        runTest {
            // Arrange
            lanes.open(peer)
            lanes.put(peer, parcel(2))
            lanes.put(peer, parcel(1))
            val failed = lanes.next(peer)

            // Act
            lanes.settled(peer, failed, Settled.FAILED)

            // Assert
            assertEquals(listOf(2, 1), lanes.drain(peer).map { it.render()[0].toInt() })
        }

    @Test
    fun aParcelPutBackOnAClosedLaneIsDropped() =
        runTest {
            // Arrange
            lanes.open(peer)
            lanes.put(peer, parcel(1))
            val old = lanes.next(peer)
            lanes.close(peer)
            lanes.open(peer)
            val fresh = parcel(2)
            lanes.put(peer, fresh)

            lanes.settled(peer, old, Settled.FAILED)

            assertEquals(listOf(fresh), lanes.drain(peer))
        }

    @Test
    fun aFailedOlderCopyDoesNotDisplaceANewerWaitingCopy() =
        runTest {
            lanes.open(peer)
            lanes.put(peer, parcel(1))
            val old = lanes.next(peer)
            val newer = Parcel(messageId(1), relayed = true, { byteArrayOf(2) }) {}
            lanes.put(peer, newer)

            lanes.settled(peer, old, Settled.FAILED)

            assertEquals(listOf(newer), lanes.drain(peer))
        }

    @Test
    fun withdrawingAnAppSendDropsItsCopiesWithoutDroppingARelayWithTheSameId() =
        runTest {
            val other = nodeId(2)
            lanes.open(peer)
            lanes.open(other)
            val app = parcel(1, relayed = false, reserved = true)
            val relay = parcel(1)
            lanes.put(peer, app)
            lanes.put(other, app)
            lanes.put(other, relay)

            lanes.withdraw(app.messageId)

            assertEquals(emptyList(), lanes.drain(peer))
            assertEquals(listOf(relay), lanes.drain(other))
        }

    @Test
    fun aWithdrawnAppSendNoLongerOwnsItsClaimWhileTheLinkIsStalled() =
        runTest {
            lanes.open(peer)
            val app = parcel(1, relayed = false, reserved = true)
            lanes.put(peer, app)
            val claim = lanes.next(peer)

            lanes.withdraw(app.messageId)

            assertFalse(lanes.writing(app.messageId))
            lanes.settled(peer, claim, Settled.FAILED)
            assertEquals(emptyList(), lanes.drain(peer))
        }

    @Test
    fun aFailedClaimNoLongerWantedIsNotReturned() =
        runTest {
            var live = true
            lanes.open(peer)
            val lifetime = Parcel.Lifetime(reserved = true) { live }
            val parcel = Parcel(messageId(1), relayed = false, { byteArrayOf(1) }, lifetime = lifetime) {}
            lanes.put(peer, parcel)
            val claim = lanes.next(peer)

            live = false
            lanes.settled(peer, claim, Settled.FAILED)
            live = true

            assertEquals(emptyList(), lanes.drain(peer))
        }

    @Test
    fun aFrameWhoseMessageIdIsWaitingReplacesItInPlaceEvenInAFullLane() =
        runTest {
            // Arrange
            lanes.open(peer)
            repeat(Lanes.CAPACITY) { lanes.put(peer, parcel(it)) }
            val replacement = Parcel(messageId(1), relayed = true, { byteArrayOf(-1) }) {}

            // Act
            val taken = lanes.put(peer, replacement)

            // Assert
            assertTrue(taken)
            val drained = lanes.drain(peer)
            assertEquals(Lanes.CAPACITY, drained.size)
            assertSame(replacement, drained[1])
        }

    @Test
    fun aClosedLaneTakesNoFrameAndDropsItsFrames() =
        runTest {
            // Arrange
            lanes.open(peer)
            lanes.put(peer, parcel(1))

            // Act
            lanes.close(peer)

            // Assert
            assertFalse(lanes.put(peer, parcel(2)))
            assertEquals(emptyList(), lanes.peers)
            lanes.open(peer)
            assertEquals(emptyList(), lanes.drain(peer))
        }

    @Test
    fun openingAnOpenLaneKeepsItsFrames() =
        runTest {
            // Arrange
            lanes.open(peer)
            lanes.put(peer, parcel(1))

            // Act
            lanes.open(peer)

            // Assert
            assertEquals(listOf(peer), lanes.peers)
            assertEquals(1, lanes.drain(peer).size)
        }

    @Test
    fun nextWaitsForTheLaneToOpenAndForAFrame() =
        runTest {
            // Arrange
            val next = async(start = CoroutineStart.UNDISPATCHED) { lanes.next(peer) }
            lanes.open(peer)
            runCurrent()
            assertFalse(next.isCompleted)
            val parcel = parcel(1)

            // Act
            lanes.put(peer, parcel)
            runCurrent()

            // Assert
            assertSame(parcel, next.await().parcel)
        }

    @Test
    fun aFrameNoLongerWantedIsSkipped() =
        runTest {
            // Arrange
            lanes.open(peer)
            val lifetime = Parcel.Lifetime { false }
            lanes.put(peer, Parcel(messageId(1), relayed = false, { byteArrayOf(1) }, lifetime = lifetime) {})
            val wanted = parcel(2)
            lanes.put(peer, wanted)

            // Act
            val next = lanes.next(peer)

            // Assert
            assertSame(wanted, next.parcel)
        }

    @Test
    fun aTakenFrameIsBeingWrittenUntilItSettles() =
        runTest {
            // Arrange
            lanes.open(peer)
            lanes.put(peer, parcel(1, relayed = false, reserved = true))
            val claim = lanes.next(peer)
            val taken = lanes.writing(messageId(1))

            // Act
            lanes.settled(peer, claim, Settled.SENT)

            // Assert
            assertTrue(taken)
            assertFalse(lanes.writing(messageId(1)))
        }

    @Test
    fun aWaitingFrameIsNotBeingWritten() =
        runTest {
            // Arrange
            lanes.open(peer)

            // Act
            lanes.put(peer, parcel(1, relayed = false, reserved = true))

            // Assert
            assertFalse(lanes.writing(messageId(1)))
        }

    @Test
    fun aClosedLaneWritesNothing() =
        runTest {
            // Arrange
            lanes.open(peer)
            lanes.put(peer, parcel(1, relayed = false, reserved = true))
            lanes.next(peer)

            // Act
            lanes.close(peer)

            // Assert
            assertFalse(lanes.writing(messageId(1)))
        }

    @Test
    fun withPriorityABroadcastGoesAheadOfWaitingMessagesBehindOtherFrames() =
        runTest {
            // Arrange
            val lanes = Lanes(broadcastPriority = true).apply { open(peer) }
            lanes.put(peer, parcel(1))
            lanes.put(peer, parcel(2, kind = Parcel.Kind.MESSAGE))
            lanes.put(peer, parcel(3, kind = Parcel.Kind.BROADCAST))
            lanes.put(peer, parcel(4, kind = Parcel.Kind.MESSAGE))

            // Act
            lanes.put(peer, parcel(5, relayed = false, kind = Parcel.Kind.BROADCAST))

            // Assert
            assertEquals(listOf(1, 3, 5, 2, 4), lanes.order())
        }

    @Test
    fun withoutPriorityABroadcastWaitsBehindMessages() =
        runTest {
            // Arrange
            lanes.open(peer)
            lanes.put(peer, parcel(1, kind = Parcel.Kind.MESSAGE))

            // Act
            lanes.put(peer, parcel(2, kind = Parcel.Kind.BROADCAST))

            // Assert
            assertEquals(listOf(1, 2), lanes.order())
        }

    @Test
    fun aWaitingMessageIsOvertakenByAtMostThreeBroadcasts() =
        runTest {
            // Arrange
            val lanes = Lanes(broadcastPriority = true).apply { open(peer) }
            lanes.put(peer, parcel(0, kind = Parcel.Kind.MESSAGE))

            // Act
            (1..5).forEach { lanes.put(peer, parcel(it, kind = Parcel.Kind.BROADCAST)) }

            // Assert
            assertEquals(listOf(1, 2, 3, 0, 4, 5), lanes.order())
        }

    @Test
    fun aMessageQueuedLaterCanStillBeOvertaken() =
        runTest {
            // Arrange
            val lanes = Lanes(broadcastPriority = true).apply { open(peer) }
            lanes.put(peer, parcel(0, kind = Parcel.Kind.MESSAGE))
            (1..3).forEach { lanes.put(peer, parcel(it, kind = Parcel.Kind.BROADCAST)) }
            lanes.put(peer, parcel(4, kind = Parcel.Kind.MESSAGE))

            // Act
            lanes.put(peer, parcel(5, kind = Parcel.Kind.BROADCAST))

            // Assert
            assertEquals(listOf(1, 2, 3, 0, 5, 4), lanes.order())
        }

    @Test
    fun aMessageReplacedInPlaceKeepsItsOvertakenCount() =
        runTest {
            // Arrange
            val lanes = Lanes(broadcastPriority = true).apply { open(peer) }
            lanes.put(peer, parcel(0, kind = Parcel.Kind.MESSAGE))
            (1..3).forEach { lanes.put(peer, parcel(it, kind = Parcel.Kind.BROADCAST)) }

            // Act
            lanes.put(peer, parcel(0, kind = Parcel.Kind.MESSAGE))
            lanes.put(peer, parcel(4, kind = Parcel.Kind.BROADCAST))

            // Assert
            assertEquals(listOf(1, 2, 3, 0, 4), lanes.order())
        }
}
