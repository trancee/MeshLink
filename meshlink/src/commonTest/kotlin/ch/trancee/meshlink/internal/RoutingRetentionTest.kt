package ch.trancee.meshlink.internal

import ch.trancee.meshlink.NodeId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RoutingRetentionTest {
    @Test
    fun aRefusedRouteFlushCanBeTriedAgainOnTheSameLink() =
        runTest {
            val relay = Relay(this)
            val held = relay.holdMessage()
            relay.open(destination)
            relay.fill(destination)
            relay.flush(destination)
            assertTrue(relay.drain(destination).none { it.contentEquals(held) })

            relay.flush(destination)

            assertContentEquals(held, relay.drain(destination).single())
        }

    @Test
    fun aRefusedHeldGraftCanBeTriedAgainOnTheSameLink() =
        runTest {
            val relay = Relay(this)
            val held = relay.holdMessage()
            relay.open(destination)
            relay.fill(destination)
            relay.graft(destination)
            assertTrue(relay.drain(destination).none { it.contentEquals(held) })

            relay.graft(destination)

            assertContentEquals(held, relay.drain(destination).single())
        }

    @Test
    fun aHeldGraftCanTakeALiveCopyButNotAnExpiredOne() =
        runTest {
            val relay = Relay(this)
            val held = relay.holdMessage(lifetime = 60)
            val other = nodeId(4)
            relay.open(destination)
            relay.open(other)
            advanceTimeBy(59_999)
            relay.graft(destination)
            assertContentEquals(held, relay.drain(destination).single())

            advanceTimeBy(1)
            relay.graft(other)

            assertEquals(emptyList(), relay.drain(other))
        }

    @Test
    fun aReopenedLinkCanClaimAgainButTheOriginalIncomingPeerIsStillExcluded() =
        runTest {
            val relay = Relay(this)
            val held = relay.holdMessage()
            relay.open(destination)
            relay.flush(destination)
            assertContentEquals(held, relay.drain(destination).single())
            // A GRAFT and a route flush share the same one-copy rule on a live link.
            relay.graft(destination)
            assertEquals(emptyList(), relay.drain(destination))
            relay.close(destination)
            relay.close(origin)

            relay.open(origin)
            relay.open(destination)
            relay.graft(origin)
            relay.graft(destination)

            assertEquals(emptyList(), relay.drain(origin))
            assertContentEquals(held, relay.drain(destination).single())
        }

    @Test
    fun aRefusedCatchUpRequestDoesNotSuppressAnOfferOnAnotherLink() =
        runTest {
            val relay = Relay(this)
            relay.requestFrom(destination)

            relay.requestFrom(origin)

            assertContentEquals(LinkFrame.Graft(messageId(1)).encode(), relay.drain(origin).single())
        }

    @Test
    fun anUnforwardedReceiptDoesNotContributeAnUnmatchedTombstoneToCatchUp() =
        runTest {
            val relay = Relay(this)

            relay.receiveReceipt(listOf(proof(1)))
            relay.open(destination)

            assertEquals(emptyList(), relay.catchUp(destination).tombstones)
        }

    @Test
    fun aReceiptRefusedByEveryLaneStillBuriesItsMatchingCopyButDoesNotKeepUnmatchedProof() =
        runTest {
            val relay = Relay(this)
            relay.holdMessage(commitment = tombstoneCommitment(proof(1).k))
            relay.open(destination)
            relay.fill(destination)

            val receipt = relay.receiveReceipt(listOf(proof(1), proof(2)))
            val catchUp = relay.catchUp(destination)

            assertTrue(relay.drain(destination).none { it.contentEquals(receipt) })
            assertEquals(listOf(messageId(1).toList()), catchUp.tombstones.map { it.messageId.toList() })
            assertTrue(catchUp.held.none { it.messageId.contentEquals(messageId(1)) })
        }

    @Test
    fun aVerifiedTombstoneFromAHopExhaustedReceiptLastsUntilTheHeldCopyExpires() =
        runTest {
            val relay = Relay(this)
            relay.holdMessage(commitment = tombstoneCommitment(proof(1).k))
            relay.open(destination)

            relay.receiveReceipt(listOf(proof(1), proof(2)), hopLimit = 1, lifetime = 60)
            advanceTimeBy(60_000)

            val catchUp = relay.catchUp(destination)
            assertEquals(emptyList(), relay.drain(destination))
            assertEquals(emptyList(), catchUp.held)
            assertEquals(listOf(messageId(1).toList()), catchUp.tombstones.map { it.messageId.toList() })
        }

    @Test
    fun aReceiptAdmittedByOneLaneKeepsUnmatchedProofButNeverProofThatFailsVerification() =
        runTest {
            val relay = Relay(this)
            val other = nodeId(4)
            relay.holdMessage()
            relay.open(destination)
            relay.open(other)
            relay.fill(destination)

            val receipt = relay.receiveReceipt(listOf(proof(1), proof(2)))
            val catchUp = relay.catchUp(destination)

            assertContentEquals(receipt, relay.drain(other).single())
            assertEquals(listOf(messageId(2).toList()), catchUp.tombstones.map { it.messageId.toList() })
            assertTrue(catchUp.held.any { it.messageId.contentEquals(messageId(1)) })
        }

    @Test
    fun anUnmatchedTombstoneIsOfferedOnlyAfterItsHeldReceiptIsHandedOver() =
        runTest {
            val relay = Relay(this)
            val receipt = relay.receiveReceipt(listOf(proof(1)))
            relay.open(destination)
            assertEquals(emptyList(), relay.catchUp(destination).tombstones)

            relay.graft(destination, id = 2)
            val catchUp = relay.catchUp(destination)

            assertContentEquals(receipt, relay.drain(destination).single())
            assertEquals(listOf(messageId(1).toList()), catchUp.tombstones.map { it.messageId.toList() })
        }

    @Test
    fun aHeldReceiptsPreviouslyRejectedProofDoesNotBecomeUnmatchedWhenTheCopyExpires() =
        runTest {
            val relay = Relay(this)
            relay.holdMessage(lifetime = 60)
            val receipt = relay.receiveReceipt(listOf(proof(1)))
            relay.open(destination)
            advanceTimeBy(60_000)

            relay.graft(destination, id = 2)

            assertContentEquals(receipt, relay.drain(destination).single())
            assertEquals(emptyList(), relay.catchUp(destination).tombstones)
        }

    private class Relay(
        scope: TestScope,
    ) {
        private val clock = SchedulerClock(scope.testScheduler)
        private val lanes = Lanes().apply { open(origin) }
        private val floods = Floods(lanes, broadcastCodec(), lowTree(lanes, scope, clock), keptTombstones()) {}
        private val router = Router(clock, lanes, Routes(), { ByteArray(it) }, FakeEndpoint(tag(1)), Handoff(floods))

        fun open(peer: NodeId) = lanes.open(peer)

        fun close(peer: NodeId) {
            lanes.close(peer)
            floods.unlinked(peer)
            router.unlinked(peer)
        }

        fun holdMessage(
            commitment: ByteArray = ByteArray(16),
            lifetime: Int = 120,
        ): ByteArray {
            val body = messageBody(container, commitment)
            val bytes = unicast(MessageFrame.TYPE, 5, messageId(1), expiry(lifetime), tag(3), tag(2), body)
            router.received(origin, bytes)
            return bytes.also { it[1] = 4 }
        }

        fun receiveReceipt(
            tombstones: List<Tombstone>,
            hopLimit: Int = 5,
            lifetime: Int = 120,
        ): ByteArray {
            val header = UnicastHeader(hopLimit, messageId(2), expiry(lifetime).toUInt(), tag(4), tag(5))
            val receipt = DeliveryReceipt(header, tombstones, container).encode()
            router.received(origin, receipt)
            return receipt.also { it[1] = 4 }
        }

        fun catchUp(peer: NodeId) = floods.linked(peer, clock.wallClockMillis())

        fun fill(peer: NodeId) {
            repeat(Lanes.CAPACITY) { index ->
                val id = messageId(index + 10)
                assertTrue(lanes.put(peer, Parcel(id, relayed = true, { id }) {}))
            }
        }

        fun flush(peer: NodeId) = router.handOver.flush(tag(3), peer)

        fun graft(
            peer: NodeId,
            id: Int = 1,
        ) = floods.plumtree(peer, LinkFrame.Graft(messageId(id)), clock.wallClockMillis())

        fun requestFrom(peer: NodeId) {
            router.handOver.caughtUp(peer, listOf(LinkFrame.CatchUp.Held(messageId(1), tag(1))))
        }

        suspend fun drain(peer: NodeId) = lanes.drain(peer).map { it.render() }

        private fun expiry(lifetime: Int) = clock.wallClockSeconds() + lifetime
    }

    private companion object {
        val origin = nodeId(2)
        val destination = nodeId(3)
        val container = Container.Unsecured(ByteArray(32), byteArrayOf())

        fun proof(id: Int) = Tombstone(messageId(id), ByteArray(16) { id.toByte() })
    }
}
