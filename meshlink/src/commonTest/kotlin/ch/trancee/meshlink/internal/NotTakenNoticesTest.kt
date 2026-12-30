package ch.trancee.meshlink.internal

import ch.trancee.meshlink.crypto.sodium.SodiumCryptoProvider
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** How a node routes, sends and takes not-taken notices (spec "Not-taken notices"). */
class NotTakenNoticesTest {
    private val crypto = SodiumCryptoProvider
    private val alice = nodeId(1)
    private val bob = nodeId(2)
    private val lanes = Lanes().apply { listOf(alice, bob).forEach { open(it) } }
    private val endpoint = FakeEndpoint(OWN)

    private fun TestScope.router(kinds: Set<Int>): Router {
        endpoint.kinds = kinds
        val floods = Floods(lanes, broadcastCodec(), lowTree(lanes), keptTombstones()) {}
        return Router(SchedulerClock(testScheduler), lanes, Routes(), { ByteArray(it) }, endpoint, Handoff(floods))
    }

    private fun TestScope.notice(
        id: Int,
        destination: ByteArray,
    ): ByteArray {
        val header = UnicastHeader(5, messageId(id), (nowSeconds() + 60).toUInt(), destination, tag(8))
        return NotTaken(header, Container.Transport(0u, ByteArray(17))).encode()
    }

    private fun TestScope.node(seed: Int): SecuredNode = securedNode(securedKeys(SchedulerClock(testScheduler), seed), alice)

    private fun TestScope.nowSeconds() = SchedulerClock(testScheduler).wallClockMillis() / 1_000

    @Test
    fun aNoticeForThisNodeIsTakenAndOneForAnotherIsRelayed() =
        runTest {
            // Arrange
            val router = router(setOf(Container.TRANSPORT))
            val mine = notice(id = 1, destination = OWN)

            // Act
            router.received(alice, mine)
            router.received(alice, notice(id = 2, destination = tag(9)))

            // Assert
            assertContentEquals(mine, endpoint.notTaken.single())
            assertEquals(emptyList(), endpoint.read)
            assertEquals(1, lanes.drain(bob).size)
        }

    @Test
    fun aMalformedOrDisallowedNoticeIsDropped() =
        runTest {
            // Arrange
            val router = router(setOf(Container.UNSECURED))
            val malformed = notice(id = 1, destination = OWN).let { it.copyOf(it.size - 1) }

            // Act
            router.received(alice, malformed)
            router.received(alice, notice(id = 2, destination = OWN))
            router.received(alice, notice(id = 3, destination = tag(9)))

            // Assert
            assertEquals(emptyList(), endpoint.notTaken)
            assertEquals(0, lanes.drain(bob).size)
        }

    @Test
    fun aNoticeGoesInTheSessionAndOnlyItsPeerTakesIt() =
        runTest {
            // Arrange
            val (sender, recipient, stranger) = Triple(node(1), node(2), node(3))
            session(sender, recipient)
            val draft = assertNotNull(sender.end.draft(entry(recipient.nodeId)))
            recipient.end.deliver(sender.end.frame(draft, hopLimit = 5), nowSeconds())
            val conversation = assertNotNull(recipient.end.sessions.current(sender.nodeId, nowSeconds()))
            recipient.end.acknowledger.notice(conversation, listOf(ID), (nowSeconds() + 60).toUInt())
            val frame = recipient.replies.last().frame(5)

            // Act
            sender.end.acknowledger.listed(frame.copyOf().also { it[it.lastIndex]++ }, nowSeconds(), Listing.NOT_TAKEN)
            sender.end.acknowledger.listed(byteArrayOf(NotTaken.TYPE.toByte()), nowSeconds(), Listing.NOT_TAKEN)
            stranger.end.acknowledger.listed(frame, nowSeconds(), Listing.NOT_TAKEN)
            sender.end.acknowledger.listed(frame, nowSeconds(), Listing.NOT_TAKEN)

            // Assert
            assertEquals(listOf(recipient.nodeId to listOf(ID.toList())), sender.noticed)
            assertEquals(emptyList(), stranger.noticed)
            assertEquals(emptyList(), sender.read)
        }

    @Test
    fun noNoticeGoesOnceTheSessionCanSealNoMore() =
        runTest {
            // Arrange
            val (sender, recipient) = node(1) to node(2)
            val key = ByteArray(KEY) { 1 }
            val spent = EndToEndSession(key, key, CipherState(crypto, key, ULong.MAX_VALUE), CipherState(crypto, key))
            val conversation =
                Conversation(crypto, spent, key, recipient.keys.certificate, sender.keys.nodeId, initiator = true)

            // Act
            recipient.end.acknowledger.notice(conversation, listOf(ID), EXPIRY)

            // Assert
            assertEquals(emptyList(), recipient.replies)
        }

    private companion object {
        val OWN = tag(0x55)
        val ID = ByteArray(12) { 7 }
        const val KEY = 32
        const val EXPIRY = 4_000_000_000u
    }
}
