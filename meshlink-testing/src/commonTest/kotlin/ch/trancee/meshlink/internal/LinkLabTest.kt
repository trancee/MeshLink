package ch.trancee.meshlink.internal

import ch.trancee.meshlink.InternalMeshLinkApi
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.MeshPlatform
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.Preset
import ch.trancee.meshlink.ReceivedMessage
import ch.trancee.meshlink.SecurityProfile
import ch.trancee.meshlink.SendResult
import ch.trancee.meshlink.meshLinkConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** The lab apps' link-layer counts and forced events (ticket 33). */
@OptIn(ExperimentalCoroutinesApi::class, InternalMeshLinkApi::class)
class LinkLabTest {
    @Test
    fun eachKeptLinkCountsTheRekeysOfBothDirections() =
        runTest {
            // Arrange
            val air = air()
            val nodes = List(2) { securedNode(air.platform(StandardTestDispatcher(testScheduler)), null) }
            nodes.forEach { it.start() }
            advanceTimeBy(SETTLE_MILLIS)

            // Act
            advanceTimeBy(HOURS * LinkCipher.REKEY_INTERVAL_MILLIS + SETTLE_MILLIS)

            // Assert
            nodes.forEach { node ->
                val counts = node.linkLab.counts()
                val peer = node.peer()
                assertEquals(mapOf(peer to HOURS), counts.rekeysSent)
                assertEquals(mapOf(peer to HOURS), counts.rekeysReceived)
            }
        }

    @Test
    fun aNodeCountsEachRotationOfItsAdvertisement() =
        runTest {
            // Arrange
            val node = node(air().platform(StandardTestDispatcher(testScheduler)))
            node.start()
            advanceTimeBy(SETTLE_MILLIS)
            val before = node.linkLab.counts()

            // Act
            advanceTimeBy(EPOCHS * EPOCH_MILLIS)

            // Assert
            assertEquals(before.ownRotations + EPOCHS, node.linkLab.counts().ownRotations)
            assertEquals(emptyMap(), before.rekeysSent)
        }

    @Test
    fun aHastenedResolvingKeyIsAnnouncedAtOnceAndTheLinkOutlivesTheSwitch() =
        runTest {
            // Arrange
            val air = air()
            val platforms = List(2) { air.platform(StandardTestDispatcher(testScheduler)) }
            val nodes = platforms.map { securedNode(it, MESH_KEY) }
            nodes.forEach { it.start() }
            advanceTimeBy(SETTLE_MILLIS)
            val ends = platforms.map { it.radio.ends.size }
            val before = nodes.map { it.linkLab.counts() }

            // Act
            val hastened = nodes[0].linkLab.hastenResolvingKey()
            advanceTimeBy(SETTLE_MILLIS)
            val announced = nodes.map { it.linkLab.counts() }
            advanceTimeBy(SWITCH_EPOCHS * EPOCH_MILLIS)

            // Assert
            assertTrue(hastened)
            assertEquals(listOf(0, 0), before.map { it.resolvingKeysAnnounced })
            assertEquals(listOf(1, 0), announced.map { it.resolvingKeysAnnounced })
            assertEquals(
                listOf(0, 1),
                announced.zip(before) { after, earlier -> after.resolvingKeysLearned - earlier.resolvingKeysLearned },
            )
            assertEquals(listOf(1, 1), nodes.map { it.peers.value.size })
            assertEquals(ends, platforms.map { it.radio.ends.size })
        }

    @Test
    fun anUnsecuredNodeHasNoResolvingKeyToHasten() =
        runTest {
            // Arrange
            val node = node(air().platform(StandardTestDispatcher(testScheduler)))
            node.start()
            advanceTimeBy(SETTLE_MILLIS)

            // Act
            val hastened = node.linkLab.hastenResolvingKey()

            // Assert
            assertFalse(hastened)
            assertEquals(0, node.linkLab.counts().resolvingKeysAnnounced)
        }

    @Test
    fun aClosedCocChannelEndsTheLinkAndTheNodesLinkAgainOnCoc() =
        runTest {
            // Arrange
            val air = air()
            val platforms = List(2) { air.platform(StandardTestDispatcher(testScheduler), coc = true) }
            val nodes = platforms.map { node(it) }
            nodes.forEach { it.start() }
            advanceTimeBy(SETTLE_MILLIS)
            val lost = platforms.map { platform -> platform.radio.ends.single { it.open } }

            // Act
            val closed = nodes[0].linkLab.closeCocChannel(nodes[0].peer())
            advanceTimeBy(SETTLE_MILLIS)

            // Assert
            assertTrue(closed)
            assertTrue(lost.none { it.open })
            val again = platforms.map { platform -> platform.radio.ends.single { it.open } }
            assertEquals(listOf(1, 1), again.map { it.channels.size })
            assertEquals(listOf(1, 1), nodes.map { it.peers.value.size })
        }

    @Test
    fun aStoppedNodeHoldsNoChannelOrPsmAndItsPeerClosesItsChannel() =
        runTest {
            // Arrange
            val air = air()
            val platforms = List(2) { air.platform(StandardTestDispatcher(testScheduler), coc = true) }
            val nodes = platforms.map { node(it) }
            nodes.forEach { it.start() }
            advanceTimeBy(SETTLE_MILLIS)
            val linked = nodes.map { it.linkLab.channels() }

            // Act
            nodes[0].stop()
            advanceTimeBy(SETTLE_MILLIS)

            // Assert
            assertEquals(List(2) { LinkChannels(open = 1, published = 1) }, linked)
            assertEquals(LinkChannels(open = 0, published = 0), nodes[0].linkLab.channels())
            assertEquals(LinkChannels(open = 0, published = 1), nodes[1].linkLab.channels())
        }

    @Test
    fun aLinkWithoutCocHasNoChannelToClose() =
        runTest {
            // Arrange
            val air = air()
            val nodes = List(2) { node(air.platform(StandardTestDispatcher(testScheduler))) }
            nodes.forEach { it.start() }
            advanceTimeBy(SETTLE_MILLIS)
            val second = nodes[0].peer()

            // Act
            val onGatt = nodes[0].linkLab.closeCocChannel(second)
            val toItself = nodes[1].linkLab.closeCocChannel(second)

            // Assert
            assertFalse(onGatt)
            assertFalse(toItself)
            assertEquals(emptyMap(), nodes[0].linkLab.counts().rekeysSent)
            assertEquals(listOf(1, 1), nodes.map { it.peers.value.size })
        }

    @Test
    fun aStoppedNodeCountsNoLinkAndItsHastenDoesNotCarryIntoTheNextRun() =
        runTest {
            // Arrange
            val air = air()
            val nodes = List(2) { securedNode(air.platform(StandardTestDispatcher(testScheduler)), MESH_KEY) }
            nodes.forEach { it.start() }
            advanceTimeBy(SETTLE_MILLIS)
            val peer = nodes[0].peer()
            nodes[0].stop()

            // Act
            val counts = nodes[0].linkLab.counts()
            val hastened = nodes[0].linkLab.hastenResolvingKey()
            val closed = nodes[0].linkLab.closeCocChannel(peer)
            nodes[0].start()
            advanceTimeBy(SETTLE_MILLIS)

            // Assert
            assertEquals(
                LinkCounts(
                    emptyMap(),
                    emptyMap(),
                    emptyMap(),
                    emptyMap(),
                    emptyMap(),
                    emptyMap(),
                    emptyMap(),
                    counts.ownRotations,
                    0,
                    0,
                    emptyMap(),
                ),
                counts,
            )
            assertFalse(hastened)
            assertFalse(closed)
            assertEquals(0, nodes[0].linkLab.counts().resolvingKeysAnnounced)
            assertEquals(listOf(1, 1), nodes.map { it.peers.value.size })
        }

    @Test
    fun theCreditedRecordsEachEndOfAGattLinkReceivesStayWithinTheCreditsItGranted() =
        runTest {
            // Arrange
            val air = air()
            val nodes = List(2) { node(air.platform(StandardTestDispatcher(testScheduler))) }
            nodes.forEach { it.start() }
            advanceTimeBy(SETTLE_MILLIS)

            // Act
            nodes.forEach { it.send(it.peer(), ByteArray(BURST_BYTES)) }
            advanceTimeBy(SETTLE_MILLIS)

            // Assert
            val counts = nodes.map { it.linkLab.counts() }
            val received = counts.map { it.creditedRecords.values.single() }
            val granted = counts.map { it.creditsGranted.values.single() }
            assertTrue(received.all { it > CREDIT_WINDOW })
            assertTrue(received.zip(granted).all { (records, credits) -> records <= credits })
        }

    @Test
    fun eachEndCountsTheBytesItWroteOnALinkAsThePeerCountsTheBytesItRead() =
        runTest {
            // Arrange
            val air = air()
            val nodes = List(2) { node(air.platform(StandardTestDispatcher(testScheduler))) }
            nodes.forEach { it.start() }
            advanceTimeBy(SETTLE_MILLIS)

            // Act
            nodes[0].send(nodes[0].peer(), ByteArray(BURST_BYTES))
            advanceTimeBy(SETTLE_MILLIS)

            // Assert
            val (sender, receiver) = nodes.map { it.linkLab.counts() }
            val sent = sender.bytesSent.values.single()
            assertTrue(sent > BURST_BYTES, "sent $sent")
            assertEquals(sent, receiver.bytesReceived.values.single())
            assertEquals(receiver.bytesSent.values.single(), sender.bytesReceived.values.single())
        }

    @Test
    fun allowlistsForceFourNodesInReachOfEachOtherIntoALineThatCarriesAMessageEndToEnd() =
        runTest(timeout = 5.minutes) {
            // Arrange
            val air = air()
            val nodes = List(LINE) { node(air.platform(StandardTestDispatcher(testScheduler))) }
            nodes.forEach { it.start() }
            val ids = nodes.map { assertNotNull(it.linkLab.nodeId()) }
            nodes.forEach { it.stop() }
            val received = mutableListOf<ReceivedMessage>()
            backgroundScope.launch { nodes.last().messages.collect { received += it } }

            // Act
            nodes.forEachIndexed { index, node ->
                node.linkLab.restrictLinks(setOfNotNull(ids.getOrNull(index - 1), ids.getOrNull(index + 1)))
            }
            nodes.forEach { it.start() }
            advanceTimeBy(LINE_SETTLE_MILLIS)
            val sent = nodes.first().send(ids.last(), PAYLOAD)
            advanceTimeBy(LINE_SETTLE_MILLIS)

            // Assert
            assertEquals(
                listOf(setOf(ids[1]), setOf(ids[0], ids[2]), setOf(ids[1], ids[3]), setOf(ids[2])),
                nodes.map { it.linkRoles.keys },
            )
            assertIs<SendResult.Accepted>(sent)
            assertEquals(listOf(PAYLOAD.toList()), received.map { it.payload.toList() })
        }

    @Test
    fun nodesThatRefuseEachOtherDialEachOtherOnceWhileTheirAddressesStayCandidates() =
        runTest(timeout = 5.minutes) {
            // Arrange
            val air = air()
            val platforms = List(2) { air.platform(StandardTestDispatcher(testScheduler)) }
            val nodes = platforms.map { node(it) }
            nodes.forEach { it.linkLab.restrictLinks(emptySet()) }
            val before = nodes.sumOf { it.linkLab.counts().ownRotations }

            // Act
            nodes.forEach { it.start() }
            advanceTimeBy(LINE_SETTLE_MILLIS)

            // Assert
            // Each central dials once, and once more each time the other node rotates to a new address.
            val rotations = nodes.sumOf { it.linkLab.counts().ownRotations } - before
            assertEquals(listOf(emptyList(), emptyList()), nodes.map { it.peers.value })
            assertEquals(List(2) { 2 + rotations }, platforms.map { platform -> platform.radio.ends.size })
        }

    @Test
    fun eachNodeCountsTheLinksItRefusedRightAfterTheirHello() =
        runTest(timeout = 5.minutes) {
            // Arrange
            val air = air()
            val nodes = List(2) { node(air.platform(StandardTestDispatcher(testScheduler))) }
            nodes.forEach { it.start() }
            val ids = nodes.map { assertNotNull(it.linkLab.nodeId()) }
            nodes.forEach { it.stop() }
            nodes.forEach { it.linkLab.restrictLinks(emptySet()) }

            // Act
            nodes.forEach { it.start() }
            advanceTimeBy(LINE_SETTLE_MILLIS)

            // Assert
            val refusals = nodes.map { it.linkLab.counts().refusals }
            assertEquals(listOf(setOf(ids[1]), setOf(ids[0])), refusals.map { it.keys })
            assertTrue(refusals.all { refused -> refused.values.all { it.count >= 1 } })
            assertTrue(refusals.all { refused -> refused.values.all { it.slowestMillis < REFUSAL_LIMIT_MILLIS } })
        }

    @Test
    fun nodesThatRefusedEachOtherLinkOnceTheRestrictionIsLifted() =
        runTest(timeout = 5.minutes) {
            // Arrange
            val air = air()
            val nodes = List(2) { node(air.platform(StandardTestDispatcher(testScheduler))) }
            nodes.forEach { it.linkLab.restrictLinks(emptySet()) }
            nodes.forEach { it.start() }
            advanceTimeBy(LINE_SETTLE_MILLIS)
            val refused = nodes.map { it.peers.value.size }

            // Act
            nodes.forEach { it.linkLab.restrictLinks(null) }
            advanceTimeBy(LINE_SETTLE_MILLIS)

            // Assert
            assertEquals(listOf(0, 0), refused)
            assertEquals(listOf(1, 1), nodes.map { it.peers.value.size })
        }

    @Test
    fun aNodeKnowsItsNodeIdOnlyOnceItLoadedItsIdentity() =
        runTest {
            // Arrange
            val platform = air().platform(StandardTestDispatcher(testScheduler))
            val node = node(platform)
            val before = node.linkLab.nodeId()

            // Act
            node.start()

            // Assert
            assertNull(before)
            assertContentEquals(nodeId(platform), node.linkLab.nodeId()?.toByteArray())
        }

    @Test
    fun aNodeIdReadsBackFromItsHexDigits() =
        runTest {
            // Arrange
            val node = node(air().platform(StandardTestDispatcher(testScheduler)))
            node.start()
            val own = assertNotNull(node.linkLab.nodeId())

            // Act
            val parsed = node.linkLab.nodeIdOf(own.toString())

            // Assert
            assertEquals(own, parsed)
            assertFailsWith<IllegalArgumentException> { node.linkLab.nodeIdOf("${own}0") }
            assertFailsWith<IllegalArgumentException> { node.linkLab.nodeIdOf(own.toString().uppercase()) }
        }

    @Test
    fun aDroppedLinkClosesAndTheNodesLinkAgain() =
        runTest(timeout = 5.minutes) {
            // Arrange
            val air = air()
            val platforms = List(2) { air.platform(StandardTestDispatcher(testScheduler)) }
            val nodes = platforms.map { node(it) }
            nodes.forEach { it.start() }
            advanceTimeBy(LINE_SETTLE_MILLIS)
            val first = platforms.map { platform -> platform.radio.ends.single { it.open } }

            // Act
            val dropped = nodes.first().linkLab.dropLink(nodes.first().peer())
            advanceTimeBy(LINE_SETTLE_MILLIS)

            // Assert
            assertTrue(dropped)
            assertTrue(first.none { it.open })
            assertEquals(listOf(1, 1), nodes.map { it.peers.value.size })
            assertEquals(listOf(1, 1), platforms.map { platform -> platform.radio.ends.count { it.open } })
        }

    @Test
    fun droppingALinkThatIsNotKeptReportsFalse() =
        runTest {
            // Arrange
            val node = node(air().platform(StandardTestDispatcher(testScheduler)))
            node.start()
            val own = assertNotNull(node.linkLab.nodeId())

            // Act
            val dropped = node.linkLab.dropLink(own)

            // Assert
            assertFalse(dropped)
        }

    @Test
    fun droppingALinkBeforeStartReportsFalse() =
        runTest {
            // Arrange
            val node = node(air().platform(StandardTestDispatcher(testScheduler)))
            val stranger = node.linkLab.nodeIdOf("ab".repeat(32))

            // Act
            val dropped = node.linkLab.dropLink(stranger)

            // Assert
            assertFalse(dropped)
        }

    /** A stopped `Classical` node of [MESH], gated with [meshKey] if set. */
    private fun securedNode(
        platform: PlatformPort,
        meshKey: ByteArray?,
    ): MeshLink =
        MeshLink.create(
            meshLinkConfig(Preset.OfflineChat, SecurityProfile.Classical) {
                meshId = MESH
                this.meshKey = meshKey
            }.build(),
            MeshPlatform.of(platform),
        )

    private fun MeshLink.peer(): NodeId = peers.value.single().nodeId

    private companion object {
        const val HOURS = 2
        const val LINE = 4
        const val LINE_SETTLE_MILLIS = 60_000L
        const val REFUSAL_LIMIT_MILLIS = 5_000L
        val PAYLOAD = "across the line".encodeToByteArray()
        const val BURST_BYTES = 20_000
        const val CREDIT_WINDOW = 8
        const val EPOCHS = 4
        const val EPOCH_MILLIS = 300_000L

        // The switch one epoch after the announcement, and the old key's expiry one epoch later.
        const val SWITCH_EPOCHS = 3
        val MESH_KEY = ByteArray(32) { 0x11 }
    }
}
