package ch.trancee.meshlink.internal

import ch.trancee.meshlink.InternalMeshLinkApi
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.MeshPlatform
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.Preset
import ch.trancee.meshlink.SecurityProfile
import ch.trancee.meshlink.meshLinkConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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
            assertEquals(LinkCounts(emptyMap(), emptyMap(), emptyMap(), emptyMap(), counts.ownRotations, 0, 0), counts)
            assertFalse(hastened)
            assertFalse(closed)
            assertEquals(0, nodes[0].linkLab.counts().resolvingKeysAnnounced)
            assertEquals(listOf(1, 1), nodes.map { it.peers.value.size })
        }

    @Test
    fun theNotificationsOfAGattLinkStayWithinTheCreditsItsCentralGranted() =
        runTest {
            // Arrange
            val air = air()
            val nodes = List(2) { node(air.platform(StandardTestDispatcher(testScheduler))) }
            nodes.forEach { it.start() }
            advanceTimeBy(SETTLE_MILLIS)
            val (central, peripheral) = nodes.sortedBy { it.linkRoles.getValue(it.peer()) != LinkRole.CENTRAL }

            // Act
            peripheral.send(peripheral.peer(), ByteArray(BURST_BYTES))
            advanceTimeBy(SETTLE_MILLIS)

            // Assert
            val sent = peripheral.linkLab.counts()
            val received = central.linkLab.counts()
            val notified = sent.creditedNotifications.getValue(peripheral.peer())
            val granted = received.creditsGranted.getValue(central.peer())
            assertTrue(notified > CREDIT_WINDOW)
            assertEquals(notified, received.creditedNotifications.getValue(central.peer()))
            assertEquals(granted, sent.creditsGranted.getValue(peripheral.peer()))
            assertTrue(notified <= granted)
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
        const val BURST_BYTES = 20_000
        const val CREDIT_WINDOW = 8
        const val EPOCHS = 4
        const val EPOCH_MILLIS = 300_000L

        // The switch one epoch after the announcement, and the old key's expiry one epoch later.
        const val SWITCH_EPOCHS = 3
        val MESH_KEY = ByteArray(32) { 0x11 }
    }
}
