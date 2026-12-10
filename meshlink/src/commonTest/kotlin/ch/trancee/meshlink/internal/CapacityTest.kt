package ch.trancee.meshlink.internal

import ch.trancee.meshlink.MeshLinkException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class CapacityTest {
    @Test
    fun zeroByteReservationsStopAtTheMessageCountLimit() {
        // Arrange
        val capacity = Capacity()

        // Act
        repeat(Capacity.COUNT_LIMIT) { assertTrue(capacity.reserve(0)) }
        val overflow = capacity.reserve(0)
        capacity.release(0)
        val afterRelease = capacity.reserve(0)

        // Assert
        assertFalse(overflow)
        assertTrue(afterRelease)
    }

    @Test
    fun awaitThrowsClosedWhenTheCapacityClosesWhileWaiting() =
        runTest {
            // Arrange
            val capacity = Capacity()
            assertTrue(capacity.reserve(Capacity.LIMIT.toInt()))
            var thrown: Throwable? = null
            val waiter = launch { thrown = runCatching { capacity.await() }.exceptionOrNull() }
            runCurrent()

            // Act
            capacity.close()
            waiter.join()

            // Assert
            assertIs<MeshLinkException.Closed>(thrown)
        }
}
