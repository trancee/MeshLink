package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DiagnosticEvent
import ch.trancee.meshlink.NodeId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

// The bounds and eviction order of holding for others (spec "Holding"), at wall-clock second NOW.
class HoldingTest {
    private val diagnosed = mutableListOf<DiagnosticEvent>()
    private val holding = Holding(enabled = true, diagnosed::add)
    private val alice = nodeId(1)
    private val bob = nodeId(2)
    private val carol = nodeId(3)
    private val dave = nodeId(4)
    private val eve = nodeId(5)

    @Test
    fun aSmallTimelyFrameThatCanGoOnIsHeldAndListed() {
        // Act
        val held = holding.hold(unicast(alice, 1), HOP_LIMIT, NOW_MILLIS)

        // Assert
        assertTrue(held)
        assertEquals(listOf(id(1)), holding.unicasts(NOW_MILLIS).map { it.messageId.toList() })
        assertEquals(emptyList(), holding.broadcasts(NOW_MILLIS))
        assertContentEquals(tag(9), holding.find(mid(1), NOW_MILLIS)?.destinationTag)
    }

    @Test
    fun aBroadcastIsHeldUnderTheSameQuotaAndListedApart() {
        // Arrange
        repeat(SHARE - 1) { holding.hold(unicast(alice, it), HOP_LIMIT, NOW_MILLIS) }

        // Act
        val first = holding.hold(broadcast(alice, SHARE), HOP_LIMIT, NOW_MILLIS)
        val over = holding.hold(broadcast(alice, SHARE + 1, expiry = NOW + LIFETIME), HOP_LIMIT, NOW_MILLIS)

        // Assert
        assertTrue(first)
        assertFalse(over)
        assertEquals(listOf(id(SHARE)), holding.broadcasts(NOW_MILLIS).map { it.messageId.toList() })
        assertEquals(SHARE - 1, holding.unicasts(NOW_MILLIS).size)
    }

    @Test
    fun aFrameThatArrivedWithHopLimitOneIsNotHeldAndTwoIs() {
        // Act
        val one = holding.hold(unicast(alice, 1), 1, NOW_MILLIS)
        val two = holding.hold(unicast(alice, 2), 2, NOW_MILLIS)

        // Assert
        assertFalse(one)
        assertTrue(two)
    }

    @Test
    fun aLargeFrameIsNotHeldAndOneOfTheSmallMaximumIs() {
        // Act
        val large = holding.hold(unicast(alice, 1, size = Reassembly.FRAME_SMALL_MAX + 1), HOP_LIMIT, NOW_MILLIS)
        val small = holding.hold(unicast(alice, 2, size = Reassembly.FRAME_SMALL_MAX), HOP_LIMIT, NOW_MILLIS)

        // Assert
        assertFalse(large)
        assertTrue(small)
    }

    @Test
    fun aFrameWithNineSecondsLeftIsNotHeldAndOneWithTenIs() {
        // Act
        val nine = holding.hold(unicast(alice, 1, expiry = NOW + 9), HOP_LIMIT, NOW_MILLIS)
        val ten = holding.hold(unicast(alice, 2, expiry = NOW + 10), HOP_LIMIT, NOW_MILLIS)

        // Assert
        assertFalse(nine)
        assertTrue(ten)
    }

    @Test
    fun aFrameExpiringFurtherAheadThanALifetimePlusSkewIsNotHeld() {
        // Arrange
        val bound = NOW + UnsecuredMessaging.LIFETIME_MAX_SECONDS + Protocol.CLOCK_SKEW_SECONDS

        // Act
        val over = holding.hold(unicast(alice, 1, expiry = bound + 1), HOP_LIMIT, NOW_MILLIS)
        val edge = holding.hold(unicast(alice, 2, expiry = bound), HOP_LIMIT, NOW_MILLIS)

        // Assert
        assertFalse(over)
        assertTrue(edge)
    }

    @Test
    fun aHeldFrameIsGoneAtItsExpiry() {
        // Arrange
        holding.hold(unicast(alice, 1, expiry = NOW + 10), HOP_LIMIT, NOW_MILLIS)
        val expiryMillis = (NOW + 10) * MILLIS

        // Act
        val before = holding.find(mid(1), expiryMillis - 1)
        val at = holding.find(mid(1), expiryMillis)

        // Assert
        assertTrue(before != null)
        assertNull(at)
        assertEquals(emptyList(), holding.unicasts(expiryMillis))
    }

    @Test
    fun aHeldFrameIsCopiedForAGraftUntilItsExpiry() {
        // Arrange
        val frame = unicast(alice, 1, expiry = NOW + 10)
        holding.hold(frame, HOP_LIMIT, NOW_MILLIS)
        val expiryMillis = (NOW + 10) * MILLIS

        // Act
        val before = holding.copy(mid(1), expiryMillis - 1)?.takenBy(bob)
        val at = holding.copy(mid(1), expiryMillis)

        // Assert
        assertContentEquals(mid(1), before?.messageId)
        assertEquals(setOf(bob), frame.sentTo)
        assertNull(at)
    }

    @Test
    fun aFrameHeldAlreadyIsNotHeldAgain() {
        // Arrange
        val first = unicast(alice, 1)
        holding.hold(first, HOP_LIMIT, NOW_MILLIS)

        // Act
        val again = holding.hold(unicast(bob, 1), HOP_LIMIT, NOW_MILLIS)

        // Assert
        assertFalse(again)
        assertSame(first, holding.find(mid(1), NOW_MILLIS))
    }

    @Test
    fun aLinkThatFloodsFillsAtMostAQuarterOfTheMessages() {
        // Act
        val taken = (0 until SHARE + 10).count { holding.hold(unicast(alice, it), HOP_LIMIT, NOW_MILLIS) }

        // Assert
        assertEquals(SHARE, taken)
        assertEquals(SHARE, holding.unicasts(NOW_MILLIS).size)
    }

    @Test
    fun aLinkThatFloodsFillsAtMostAQuarterOfTheBytes() {
        // Arrange
        val size = Reassembly.FRAME_SMALL_MAX
        val fit = Holding.BYTES_MAX / Holding.LINK_SHARE_DIVISOR / size

        // Act
        val taken = (0 until fit + 3).count { holding.hold(unicast(alice, it, size = size), HOP_LIMIT, NOW_MILLIS) }

        // Assert
        assertEquals(fit, taken)
    }

    @Test
    fun aLinkAtItsShareReplacesItsOwnFrameClosestToExpiryOnlyWithALongerLivedOne() {
        // Arrange: a's frame 0 expires first, the rest later.
        holding.hold(unicast(alice, 0, expiry = NOW + 100), HOP_LIMIT, NOW_MILLIS)
        (1 until SHARE).forEach { holding.hold(unicast(alice, it, expiry = NOW + 200), HOP_LIMIT, NOW_MILLIS) }
        holding.hold(unicast(bob, 50, expiry = NOW + 50), HOP_LIMIT, NOW_MILLIS)

        // Act
        val shorter = holding.hold(unicast(alice, 60, expiry = NOW + 100), HOP_LIMIT, NOW_MILLIS)
        val longer = holding.hold(unicast(alice, 61, expiry = NOW + 101), HOP_LIMIT, NOW_MILLIS)

        // Assert
        assertFalse(shorter)
        assertTrue(longer)
        assertNull(holding.find(mid(0), NOW_MILLIS))
        assertTrue(holding.find(mid(50), NOW_MILLIS) != null, "b's frame stays: a only replaces its own")
        assertEquals(listOf("ML6001 HeldMessageEvicted(reason=LinkShare) x1"), diagnosed.map { it.toString() })
    }

    @Test
    fun theHundredAndFirstFrameEvictsFromTheLinkFurthestOverItsShare() {
        // Arrange: alice and bob hold a quarter each, carol and dave less, so the mesh holds 100 frames.
        fill(alice, from = 0, count = SHARE)
        fill(bob, from = 100, count = SHARE)
        fill(carol, from = 200, count = SHARE)
        fill(dave, from = 300, count = SHARE - 1)
        holding.hold(unicast(dave, 399, expiry = NOW + 50), HOP_LIMIT, NOW_MILLIS)
        assertEquals(Holding.MESSAGES_MAX, holding.unicasts(NOW_MILLIS).size)

        // Act: eve holds nothing, so all four are over its fair share of 100 / 5; the first, alice, goes first.
        val held = holding.hold(unicast(eve, 500, expiry = NOW + 20), HOP_LIMIT, NOW_MILLIS)

        // Assert: alice's frame closest to expiry went, though dave holds the frame closest to expiry of all.
        assertTrue(held)
        assertEquals(Holding.MESSAGES_MAX, holding.unicasts(NOW_MILLIS).size)
        assertNull(holding.find(mid(0), NOW_MILLIS))
        assertTrue(holding.find(mid(399), NOW_MILLIS) != null)
        assertEquals(listOf("ML6001 HeldMessageEvicted(reason=LinkShare) x1"), diagnosed.map { it.toString() })
    }

    @Test
    fun byte524289EvictsFromTheLinkFurthestOverItsShare() {
        // Arrange: four links fill the bytes with frames of the small maximum, a's first frame expiring first.
        val size = Reassembly.FRAME_SMALL_MAX
        val perLink = Holding.BYTES_MAX / Holding.LINK_SHARE_DIVISOR / size
        listOf(alice, bob, carol, dave).forEachIndexed { link, from ->
            repeat(perLink) {
                val expiry = if (link == 0 && it == 0) NOW + 100 else NOW + 200
                holding.hold(unicast(from, link * 100 + it, size = size, expiry = expiry), HOP_LIMIT, NOW_MILLIS)
            }
        }
        assertEquals(Holding.BYTES_MAX, holding.unicasts(NOW_MILLIS).sumOf { it.bytes.size })

        // Act
        val held = holding.hold(unicast(eve, 500, size = 1), HOP_LIMIT, NOW_MILLIS)

        // Assert
        assertTrue(held)
        assertNull(holding.find(mid(0), NOW_MILLIS))
        assertTrue(holding.unicasts(NOW_MILLIS).sumOf { it.bytes.size } <= Holding.BYTES_MAX)
        assertEquals(listOf("ML6001 HeldMessageEvicted(reason=LinkShare) x1"), diagnosed.map { it.toString() })
    }

    @Test
    fun whenFullAndNoOtherLinkIsOverItsFairShareTheFrameClosestToExpiryGivesWayOnlyToALongerLivedOne() {
        // Arrange: five links hold 20 frames each, their fair share of 100; a's first frame expires first.
        holding.hold(unicast(alice, 0, expiry = NOW + 100), HOP_LIMIT, NOW_MILLIS)
        fill(alice, from = 1, count = 19)
        listOf(bob, carol, dave, eve).forEachIndexed { index, link -> fill(link, from = (index + 1) * 100, count = 20) }
        assertEquals(Holding.MESSAGES_MAX, holding.unicasts(NOW_MILLIS).size)

        // Act
        val shorter = holding.hold(unicast(bob, 900, expiry = NOW + 100), HOP_LIMIT, NOW_MILLIS)
        val longer = holding.hold(unicast(bob, 901, expiry = NOW + 101), HOP_LIMIT, NOW_MILLIS)

        // Assert
        assertFalse(shorter)
        assertTrue(longer)
        assertEquals(Holding.MESSAGES_MAX, holding.unicasts(NOW_MILLIS).size)
        assertNull(holding.find(mid(0), NOW_MILLIS))
        assertEquals(listOf("ML6001 HeldMessageEvicted(reason=ClosestToExpiry) x1"), diagnosed.map { it.toString() })
    }

    @Test
    fun expiredFramesGoFirst() {
        // Arrange: the mesh is full, and alice's frames expire soon.
        fill(alice, from = 0, count = SHARE, expiry = NOW + 10)
        fill(bob, from = 100, count = SHARE, expiry = NOW + 200)
        fill(carol, from = 200, count = SHARE, expiry = NOW + 200)
        fill(dave, from = 300, count = SHARE, expiry = NOW + 200)
        val later = (NOW + 10) * MILLIS

        // Act
        val held = holding.hold(unicast(dave, 400, expiry = NOW + 100), HOP_LIMIT, later)

        // Assert: dave's share counts only live frames; nothing live was evicted.
        assertFalse(held, "d is at its share and its frames outlive the new one")
        assertTrue(holding.hold(unicast(eve, 500, expiry = NOW + 100), HOP_LIMIT, later))
        assertEquals(SHARE * 3 + 1, holding.unicasts(later).size)
        assertEquals(emptyList(), diagnosed, "an expired frame is not evicted")
    }

    @Test
    fun theFramesHeldTowardATagAreItsLiveUnicasts() {
        // Arrange
        holding.hold(unicast(alice, 1, destination = tag(7)), HOP_LIMIT, NOW_MILLIS)
        holding.hold(unicast(alice, 2, destination = tag(8)), HOP_LIMIT, NOW_MILLIS)
        holding.hold(unicast(alice, 3, destination = tag(7), expiry = NOW + 10), HOP_LIMIT, NOW_MILLIS)
        holding.hold(broadcast(alice, 4), HOP_LIMIT, NOW_MILLIS)

        // Act
        val toward = holding.toward(tag(7), NOW_MILLIS + 10 * MILLIS)

        // Assert
        assertEquals(listOf(id(1)), toward.map { it.messageId.toList() })
    }

    @Test
    fun aFrameDroppedEvictedOrClearedIsNoLongerHeldTowardItsTag() {
        // Arrange: alice holds her share toward tag 9.
        fill(alice, from = 0, count = SHARE)

        // Act: a longer-lived frame evicts alice's first, then her second is dropped.
        holding.hold(unicast(alice, 100, expiry = NOW + 300), HOP_LIMIT, NOW_MILLIS)
        holding.drop(unicast(alice, 1))
        val afterDrop = holding.toward(tag(9), NOW_MILLIS).map { it.messageId.toList() }
        holding.clear()
        val afterClear = holding.toward(tag(9), NOW_MILLIS)

        // Assert
        assertEquals((2 until SHARE).map(::id) + listOf(id(100)), afterDrop)
        assertEquals(emptyList(), afterClear)
    }

    @Test
    fun clearDropsEveryHeldFrame() {
        // Arrange
        holding.hold(unicast(alice, 1), HOP_LIMIT, NOW_MILLIS)
        holding.hold(broadcast(alice, 2), HOP_LIMIT, NOW_MILLIS)

        // Act
        holding.clear()

        // Assert
        assertEquals(emptyList(), holding.unicasts(NOW_MILLIS))
        assertEquals(emptyList(), holding.broadcasts(NOW_MILLIS))
        assertTrue(holding.hold(unicast(alice, 1), HOP_LIMIT, NOW_MILLIS))
    }

    private fun fill(
        link: NodeId,
        from: Int,
        count: Int,
        expiry: Long = NOW + 200,
    ) {
        repeat(count) { assertTrue(holding.hold(unicast(link, from + it, expiry = expiry), HOP_LIMIT, NOW_MILLIS)) }
    }

    private fun unicast(
        from: NodeId,
        id: Int,
        expiry: Long = NOW + LIFETIME,
        size: Int = SIZE,
        destination: ByteArray = tag(9),
    ) = HeldFrame(from, mid(id), destination, expiry, ByteArray(size))

    private fun broadcast(
        from: NodeId,
        id: Int,
        expiry: Long = NOW + LIFETIME,
    ) = HeldFrame(from, mid(id), null, expiry, ByteArray(SIZE))

    private fun id(n: Int) = mid(n).toList()

    // A message_id unique for each n below 2^32.
    private fun mid(n: Int) = ByteArray(12) { (n shr (8 * (it % 4))).toByte() }

    private companion object {
        const val NOW = 1_767_225_600L
        const val MILLIS = 1_000L
        const val NOW_MILLIS = NOW * MILLIS
        const val LIFETIME = 300L
        const val HOP_LIMIT = 5
        const val SIZE = 100
        const val SHARE = Holding.MESSAGES_MAX / Holding.LINK_SHARE_DIVISOR
    }
}

// The live frame with message_id [id], unicast or broadcast, if held.
private fun Holding.find(
    id: ByteArray,
    nowMillis: Long,
): HeldFrame? = (unicasts(nowMillis) + broadcasts(nowMillis)).firstOrNull { it.messageId.contentEquals(id) }
