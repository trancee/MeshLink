package ch.trancee.meshlink.internal

import kotlin.test.Test
import kotlin.test.assertEquals

class HopLimitsTest {
    private val limits = HopLimits()

    @Test
    fun aReceiptTakesTheLongerOfItsMessagesLatestAndItsRoutesHopsPlusTheSlackAtMostTheMaximum() {
        // Arrange
        limits.heard(tag(1), hopLimit = 250)
        limits.heard(tag(1), hopLimit = 252)
        limits.heard(tag(2), hopLimit = 1)

        // Act
        val receipts =
            listOf(
                limits.of(tag(1), Reach.ROUTE_OR_WIDE, routeHops = null),
                limits.of(tag(1), Reach.ROUTE_OR_WIDE, routeHops = 6),
                limits.of(tag(2), Reach.ROUTE_OR_WIDE, routeHops = null),
                limits.of(tag(3), Reach.ROUTE_OR_WIDE, routeHops = 0),
            )

        // Assert
        assertEquals(listOf(6, 8, 255, 255), receipts)
    }

    @Test
    fun otherFramesTakeTheMaximumFloodedOrRoutedElseTheFloodRadius() {
        // Arrange
        limits.heard(tag(1), hopLimit = 252)

        // Act
        val sent =
            listOf(
                limits.of(tag(1), Reach.FLOOD, routeHops = null),
                limits.of(tag(1), Reach.ROUTE_OR_FLOOD, routeHops = 2),
                limits.of(tag(1), Reach.ROUTE_OR_FLOOD, routeHops = null),
            )

        // Assert
        assertEquals(listOf(255, 255, 3), sent)
    }

    @Test
    fun theLeastRecentlyHeardTagIsForgottenBeyondCapacity() {
        // Arrange
        repeat(Routes.CAPACITY) { limits.heard(tag(it), hopLimit = 255) }
        limits.heard(tag(0), hopLimit = 255)

        // Act
        limits.heard(tag(Routes.CAPACITY), hopLimit = 255)

        // Assert
        assertEquals(
            listOf(3, 255, 3),
            listOf(0, 1, 2).map { limits.of(tag(it), Reach.ROUTE_OR_WIDE, routeHops = null) },
        )
    }

    private fun tag(n: Int) = ByteArray(12) { (n shr (8 * (it % 4))).toByte() }
}
