package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DeliveryStatus
import ch.trancee.meshlink.InternalMeshLinkApi
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.MeshPlatform
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.Preset
import ch.trancee.meshlink.SecurityProfile
import ch.trancee.meshlink.SendResult
import ch.trancee.meshlink.meshLinkConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/**
 * Large messages at their origin (spec "Size classes"): sent only on a direct link or on a route
 * that route discovery found, never flooded, in every density class.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LargeMessageTest {
    @Test
    fun aLargeMessageToALinkedPeerGoesOnlyOnItsLink() =
        runTest(timeout = 5.minutes) {
            // Arrange: A, B and C side by side and linked.
            val (air, platforms, nodes) = trio()
            val nodeCId = nodes[0].peerOn(platforms[2])
            val inbox = inbox(nodes[2])

            // Act
            val status = statuses(nodes[0].send(nodeCId, LARGEST))
            advanceTimeBy(HOP_MILLIS)

            // Assert
            assertEquals(listOf(LARGEST.toList()), inbox.map { it.toList() })
            assertEquals(listOf(DeliveryStatus.Queued, DeliveryStatus.Sent, DeliveryStatus.Delivered), status)
            assertEquals(emptyList(), messages(platforms[0], platforms[1]))
            assertEquals(listOf(1), messages(platforms[0], platforms[2]).map { it[1].toInt() and 0xFF })
        }

    @Test
    fun inTheLowClassALargeMessageCrossesALineOnARouteItsOriginFound() =
        runTest(timeout = 5.minutes) {
            // Arrange: A, B and C linked side by side, then in a line where only neighbors are in range.
            val (air, platforms, nodes) = trio()
            val nodeCId = nodes[0].peerOn(platforms[2])
            platforms.forEachIndexed { index, platform -> air.move(platform.radio, index * SPACING, 0.0) }
            advanceTimeBy(SETTLE_MILLIS)
            val inbox = inbox(nodes[2])

            // Act
            val statuses = listOf(SMALLEST_LARGE, LARGEST).map { statuses(nodes[0].send(nodeCId, it)) }
            advanceTimeBy(LINE_MILLIS)

            // Assert: the resend and retries of the largest message wait for its assumed transit time
            // across both hops, by when its receipt is back, so each link carries one copy (D-65).
            assertEquals(listOf(SMALLEST_LARGE.size, LARGEST.size), inbox.map { it.size }.sorted())
            val delivered = listOf(DeliveryStatus.Queued, DeliveryStatus.Sent, DeliveryStatus.Delivered)
            assertEquals(listOf(delivered, delivered), statuses)
            val copies = listOf(1, 1)
            assertEquals(copies, frameCounts(messages(platforms[0], platforms[1])))
            assertEquals(copies, frameCounts(messages(platforms[1], platforms[2])))
        }

    @Test
    fun aLargeMessageWithNoRouteFoundByItsResendTimeIsHeldAndNeverFlooded() =
        runTest(timeout = 5.minutes) {
            // Arrange: C, away, answers no route request; A is still linked to B.
            val (air, platforms, nodes) = trio()
            val nodeCId = nodes[0].peerOn(platforms[2])
            air.move(platforms[2].radio, AWAY, 0.0)
            advanceTimeBy(SETTLE_MILLIS)
            val status = statuses(nodes[0].send(nodeCId, SMALLEST_LARGE))
            advanceTimeBy(SEARCH_MILLIS)
            val searching = status.toList()

            // Act: the check due at SEARCH_MILLIS runs once time passes it.
            advanceTimeBy(1)

            // Assert
            assertEquals(listOf(DeliveryStatus.Queued), searching)
            assertEquals(searching + DeliveryStatus.Held, status)
            assertEquals(emptyList(), messages(platforms[0], platforms[1]))
        }

    @Test
    fun aRouteBrokenAheadOfItsOriginDropsTheLargeFrameAndTheOriginsRetryDeliversItOnANewRoute() =
        runTest(timeout = 5.minutes) {
            // Arrange: A reaches C only through relay X; relay Y is linked to A but out of C's range.
            val (air, platforms, nodes) = trio(count = 4)
            val nodeA = platforms[0]
            val relayX = platforms[1]
            val nodeC = platforms[2]
            val relayY = platforms[3]
            val to = nodes[0].peerOn(nodeC)
            air.move(nodeA.radio, 0.0, 0.0)
            air.move(relayX.radio, RELAY_X, RELAY_OFFSET)
            air.move(relayY.radio, RELAY_X, -RELAY_OFFSET)
            air.move(nodeC.radio, END_X, END_OFFSET)
            advanceTimeBy(SETTLE_MILLIS)
            val inbox = inbox(nodes[2])
            val found = statuses(nodes[0].send(to, SMALLEST_LARGE))
            advanceTimeBy(SETTLE_MILLIS)
            val viaX = messages(relayX, nodeC).size

            // Act: C moves out of X's range into Y's while A's route through X is still fresh.
            air.move(nodeC.radio, END_X, -END_OFFSET)
            advanceTimeBy(SETTLE_MILLIS)
            val status = statuses(nodes[0].send(to, LARGEST))
            advanceTimeBy(RECOVERY_MILLIS)
            val viaY = messages(relayY, nodeC).size

            // Assert: X dropped its copy, and holds none for C once C is back in its range.
            air.move(nodeC.radio, END_X, END_OFFSET)
            advanceTimeBy(LINE_MILLIS)
            assertEquals(listOf(SMALLEST_LARGE.size, LARGEST.size), inbox.map { it.size })
            val delivered = listOf(DeliveryStatus.Queued, DeliveryStatus.Sent, DeliveryStatus.Delivered)
            assertEquals(listOf(delivered, delivered), listOf(found, status))
            assertEquals(listOf(1, 1), listOf(viaX, viaY))
            assertTrue(messages(nodeA, relayX).any { it.size > LARGEST.size }, "A sent the largest message to X")
            assertEquals(viaX, messages(relayX, nodeC).size)
            assertTrue(messages(relayX, nodeA).isEmpty() && messages(relayX, relayY).isEmpty())
        }

    @Test
    fun aHubWhoseReassemblyBudgetIsFullAnswersBusyAndEveryLargeMessageStillArrives() =
        runTest(timeout = 5.minutes) {
            // Arrange: five senders all linked to the hub, on links whose streams take seconds.
            val (_, platforms, nodes) = trio(count = HUB_SENDERS + 1, airtimeBytesPerSecond = AIRTIME_BYTES_PER_SECOND)
            val hub = platforms[0]
            val inbox = inbox(nodes[0])

            // Act: their largest messages reach the hub at once, more than its budget holds.
            val statuses = nodes.drop(1).map { statuses(it.send(it.peerOn(hub), LARGEST)) }
            advanceTimeBy(HUB_MILLIS)

            // Assert
            val busies = hub.radio.ends.flatMap { end -> frames(end).filterIsInstance<LinkFrame.Busy>() }
            assertTrue(busies.isNotEmpty() && busies.all { it.code == BusyReason.LARGE_BUDGET.code }, "$busies")
            assertEquals(List(HUB_SENDERS) { LARGEST.size }, inbox.map { it.size })
            val delivered = listOf(DeliveryStatus.Queued, DeliveryStatus.Sent, DeliveryStatus.Delivered)
            assertEquals(List(HUB_SENDERS) { delivered }, statuses)
        }

    /**
     * A burst outlasts its session on a slow link: the sender's retries lapse the session while the
     * receiver's receipts still come back for the copies it took. Each of those receipts counts though
     * the message's new draft waits behind the one outstanding first message (device run t33-credit-ip).
     */
    @Test
    fun receiptsForCopiesSentBeforeTheSessionLapsedStillCount() =
        runTest(timeout = 5.minutes) {
            val air = air(airtimeBytesPerSecond = SLOW_AIRTIME)
            val platforms = List(2) { air.platform(StandardTestDispatcher(testScheduler)) }
            val nodes = platforms.map { securedNode(it) }.onEach { it.start() }
            advanceTimeBy(SETTLE_MILLIS)
            inbox(nodes[0])
            val to = nodes[1].peerOn(platforms[0])
            val statuses =
                List(BURST) { index -> statuses(nodes[1].send(to, ByteArray(BURST_SIZE) { index.toByte() })) }

            advanceTimeBy(BURST_MILLIS)

            assertEquals(List(BURST) { DeliveryStatus.Delivered }, statuses.map { it.last() })
        }

    /**
     * Two peers send each other their largest message at once on a slow GATT link. The central's
     * writes queue below it, as an Android stack's do, so a credit it grants waits behind its own
     * message unless the peripheral credits those writes too (device run d62pe, D-75).
     */
    @Test
    fun peersSendingLargestMessagesToEachOtherAtOnceBothDeliver() =
        runTest(timeout = 5.minutes) {
            // Arrange
            val air = air(airtimeBytesPerSecond = SLOW_AIRTIME)
            val platforms = List(2) { air.platform(StandardTestDispatcher(testScheduler)) }
            val nodes = platforms.map { securedNode(it) }.onEach { it.start() }
            advanceTimeBy(SETTLE_MILLIS)
            val inboxes = nodes.map { inbox(it) }

            // Act
            val statuses =
                listOf(
                    statuses(nodes[0].send(nodes[0].peerOn(platforms[1]), LARGEST)),
                    statuses(nodes[1].send(nodes[1].peerOn(platforms[0]), LARGEST)),
                )
            advanceTimeBy(CROSSING_MILLIS)

            // Assert
            assertEquals(List(2) { DeliveryStatus.Delivered }, statuses.map { it.lastOrNull() })
            assertEquals(List(2) { listOf(LARGEST.toList()) }, inboxes.map { inbox -> inbox.map { it.toList() } })
        }

    /**
     * Two peers send each other their largest message at once. Each one's message proves its
     * certificate again on arrival, which sends nothing again: both messages were sealed before.
     */
    @Test
    fun aCertificateProvedAgainDoesNotSendAMessageAlreadySentAgain() =
        runTest(timeout = 5.minutes) {
            // Arrange
            val air = air(airtimeBytesPerSecond = SLOW_AIRTIME)
            val platforms = List(2) { air.platform(StandardTestDispatcher(testScheduler)) }
            val nodes = platforms.map { securedNode(it) }.onEach { it.start() }
            advanceTimeBy(SETTLE_MILLIS)
            nodes.forEach { inbox(it) }

            // Act
            nodes[0].send(nodes[0].peerOn(platforms[1]), LARGEST)
            nodes[1].send(nodes[1].peerOn(platforms[0]), LARGEST)
            advanceTimeBy(CROSSING_MILLIS)

            // Assert
            val written = listOf(bytesWritten(platforms[0], platforms[1]), bytesWritten(platforms[1], platforms[0]))
            assertTrue(written.all { it in LARGEST.size until 2 * LARGEST.size }, "wrote $written B")
        }

    /**
     * Two peers send each other their largest message at once on a slow CoC link. The channel takes
     * whole writes into a deep buffer at once, as the platforms' sockets do, so each end's records
     * need credits there too: else its retries pile copies in front of its receipt (ticket 132).
     */
    @Test
    fun peersSendingLargestMessagesToEachOtherOnAChannelSeeThemDeliveredPromptly() =
        runTest(timeout = 5.minutes) {
            // Arrange
            val air = air(airtimeBytesPerSecond = CHANNEL_AIRTIME)
            val platforms = List(2) { air.platform(StandardTestDispatcher(testScheduler), coc = true) }
            val nodes = platforms.map { securedNode(it) }.onEach { it.start() }
            advanceTimeBy(SETTLE_MILLIS)
            val arrivals = nodes.map { arrivals(it) }

            // Act
            val delivered =
                listOf(
                    deliveredAt(nodes[0].send(nodes[0].peerOn(platforms[1]), LARGEST)),
                    deliveredAt(nodes[1].send(nodes[1].peerOn(platforms[0]), LARGEST)),
                )
            advanceTimeBy(CHANNEL_CROSSING_MILLIS)

            // Assert
            val waits = delivered.indices.map { index -> delivered[index].single() - arrivals[1 - index].single() }
            assertTrue(waits.all { it <= RECEIPT_MILLIS }, "Delivered waited $waits ms after arrival")
        }

    @OptIn(InternalMeshLinkApi::class)
    private fun securedNode(platform: VirtualPlatform): MeshLink =
        MeshLink.create(
            meshLinkConfig(Preset.OfflineChat, SecurityProfile.Classical) { meshId = MESH }.build(),
            MeshPlatform.of(platform),
        )

    /** [count] started nodes, three by default, side by side and linked, on [airtimeBytesPerSecond] air. */
    private suspend fun TestScope.trio(
        count: Int = 3,
        airtimeBytesPerSecond: Int? = null,
    ): Triple<VirtualAir, List<VirtualPlatform>, List<MeshLink>> {
        val air = air(airtimeBytesPerSecond = airtimeBytesPerSecond)
        val platforms = List(count) { air.platform(StandardTestDispatcher(testScheduler)) }
        val nodes = platforms.map { node(it) }.onEach { it.start() }
        advanceTimeBy(SETTLE_MILLIS)
        return Triple(air, platforms, nodes)
    }

    /** The NodeId of this node's linked peer on [platform]. */
    private fun MeshLink.peerOn(platform: VirtualPlatform): NodeId =
        peers.value.single { it.nodeId.toByteArray().contentEquals(nodeId(platform)) }.nodeId

    /** Every payload [node] receives from now on. */
    private fun TestScope.inbox(node: MeshLink): List<ByteArray> {
        val received = mutableListOf<ByteArray>()
        backgroundScope.launch { node.messages.collect { received += it.payload } }
        return received
    }

    /** When [node] receives each message from now on, in virtual milliseconds. */
    private fun TestScope.arrivals(node: MeshLink): List<Long> {
        val times = mutableListOf<Long>()
        backgroundScope.launch { node.messages.collect { times += testScheduler.currentTime } }
        return times
    }

    /** When the message [result] accepted turns Delivered, in virtual milliseconds. */
    private fun TestScope.deliveredAt(result: SendResult): List<Long> {
        val times = mutableListOf<Long>()
        backgroundScope.launch {
            assertIs<SendResult.Accepted>(result).message.status.collect {
                if (it == DeliveryStatus.Delivered) times += testScheduler.currentTime
            }
        }
        return times
    }

    /** Every status of the message [result] accepted from now on. */
    private fun TestScope.statuses(result: SendResult): List<DeliveryStatus> {
        val seen = mutableListOf<DeliveryStatus>()
        backgroundScope.launch { assertIs<SendResult.Accepted>(result).message.status.toList(seen) }
        return seen
    }

    /** The `MESSAGE` frames [from] wrote on its links to [to], reassembled. */
    private fun messages(
        from: VirtualPlatform,
        to: VirtualPlatform,
    ): List<ByteArray> =
        from.radio.ends
            .filter { it.remote == to.radio }
            .flatMap { written(it).first }
            .filter { it[0] == MessageFrame.TYPE.toByte() }

    /** The bytes [from] wrote on its links to [to]. */
    private fun bytesWritten(
        from: VirtualPlatform,
        to: VirtualPlatform,
    ): Int =
        from.radio.ends
            .filter { it.remote == to.radio }
            .sumOf { it.written.size }

    /** How many frames of each size, smallest first, are among [frames]. */
    private fun frameCounts(frames: List<ByteArray>): List<Int> =
        frames
            .groupingBy { it.size }
            .eachCount()
            .entries
            .sortedBy { it.key }
            .map { it.value }

    private companion object {
        val SMALLEST_LARGE = ByteArray(4_097) { it.toByte() }
        val LARGEST = ByteArray(131_072) { it.toByte() }
        const val SPACING = 25.0
        const val AWAY = 1_000.0

        /** Senders enough that their largest messages pass `large-reassembly-budget` together. */
        const val HUB_SENDERS = 5

        /** A link rate at which each sender's largest message takes about 2.6 s to cross. */
        const val AIRTIME_BYTES_PER_SECOND = 50_000

        /** Long enough for each refused sender's retry to cross its link again. */
        const val HUB_MILLIS = 30_000L

        // A diamond: A at the origin, relays X and Y either side of A's line to C, C either side too.
        const val RELAY_X = 20.0
        const val RELAY_OFFSET = 10.0
        const val END_X = 40.0
        const val END_OFFSET = 15.0

        /** `resend-base` + `resend-per-hop` × `u6-flood-radius` (D-55). */
        const val SEARCH_MILLIS = 1_600L

        /**
         * Long enough for the largest message and its receipt to cross one link: its 129 records take
         * about 0.8 s, paced by one credit grant per 4 records (D-75).
         */
        const val HOP_MILLIS = 5_000L

        /** Long enough for every copy of the largest message to cross a 2-hop line. */
        const val LINE_MILLIS = 15_000L

        /**
         * Long enough for the origin's resend of the largest message, due after its assumed transit time
         * across 2 hops, about 21 s (D-65), to cross.
         */
        const val RECOVERY_MILLIS = 30_000L

        /** About the airtime the device run's link carried: a burst takes longer than its session lasts. */
        const val SLOW_AIRTIME = 5_500

        /** About the airtime a phone's CoC channel carried each way (device run t62snoop-pixel6-se2016). */
        const val CHANNEL_AIRTIME = 5_000

        /** Long enough for both largest messages to cross a [CHANNEL_AIRTIME] channel, about 26 s, and retry. */
        const val CHANNEL_CROSSING_MILLIS = 120_000L

        /** How long after its arrival a message's receipt may take to come back. */
        const val RECEIPT_MILLIS = 5_000L

        /** The device run's burst: messages of [BURST_SIZE] bytes. */
        const val BURST = 20
        const val BURST_SIZE = 8_192

        /** Long enough for two largest messages to cross at [SLOW_AIRTIME], one each way. */
        const val CROSSING_MILLIS = 60_000L

        /** Long enough for the burst and its resent copies to cross at [SLOW_AIRTIME]. */
        const val BURST_MILLIS = 180_000L
    }
}
