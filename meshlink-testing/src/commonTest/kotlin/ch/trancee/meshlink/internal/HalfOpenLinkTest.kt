package ch.trancee.meshlink.internal

import ch.trancee.meshlink.InternalMeshLinkApi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A central whose link dropped only at its end dials again while the peripheral still holds the old link
 * (ticket 137, run `t137-ip6-cen-classical-4`).
 */
@OptIn(ExperimentalCoroutinesApi::class, InternalMeshLinkApi::class)
class HalfOpenLinkTest {
    @Test
    fun aCentralWhoseLinkDroppedOnlyAtItsEndIsLinkedAgainWithinAMinute() =
        runTest {
            // Arrange
            val air = air()
            val alice = air.platform(StandardTestDispatcher(testScheduler))
            val bob = air.platform(StandardTestDispatcher(testScheduler))
            val nodes = listOf(node(alice), node(bob).apply { restrictedLinkRole = LinkRole.PERIPHERAL })
            nodes.forEach { it.start() }
            advanceTimeBy(SETTLE_MILLIS)
            val first = alice.radio.ends.single()

            // Act
            first.dropHere()
            advanceTimeBy(RELINK_MILLIS)

            // Assert
            assertEquals(1, nodes[0].peers.value.size)
            assertEquals(
                true,
                alice.radio.ends
                    .last()
                    .open,
            )
        }

    private companion object {
        const val RELINK_MILLIS = 60_000L
    }
}
