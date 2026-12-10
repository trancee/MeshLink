package ch.trancee.meshlink.internal

import ch.trancee.meshlink.InternalMeshLinkApi
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.MeshState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A radio failure restarts discovery after a backoff while the node stays running (ticket 123). */
@OptIn(ExperimentalCoroutinesApi::class, InternalMeshLinkApi::class)
class RadioFailureRetryTest {
    @Test
    fun refusedScanIsRetriedAfterGrowingBackoffWhileTheNodeStaysRunning() =
        runTest {
            // Arrange
            val attempts = mutableListOf<Long>()
            val node = scanning(attempts) { true }

            // Act
            node.start()
            advanceTimeBy(BACKOFF_SPAN_MILLIS)

            // Assert: 5 s, 15 s, then 60 s apart.
            assertEquals(listOf(0L, 5_000L, 20_000L, 80_000L, 140_000L), attempts)
            assertIs<MeshState.Running>(node.state.value)
        }

    @Test
    fun retriedRunThatScansClearsTheFailureAndFindsPeers() =
        runTest {
            // Arrange
            val air = air()
            val attempts = mutableListOf<Long>()
            val alice = scanning(attempts, air) { attempts.size == 1 }
            val bob = node(air.platform(StandardTestDispatcher(testScheduler)))
            bob.start()

            // Act
            alice.start()
            runCurrent()
            val failed = alice.radioFailure
            advanceTimeBy(FIRST_BACKOFF_MILLIS + FIND_MILLIS)

            // Assert
            assertNotNull(failed)
            assertNull(alice.radioFailure)
            assertEquals(1, alice.peers.value.size)
        }

    @Test
    fun lateServeFailureIsRetriedAndTheNodeAdvertisesAgain() =
        runTest {
            // Arrange
            val platform = air().platform(StandardTestDispatcher(testScheduler))
            val node = node(platform)
            node.start()
            runCurrent()

            // Act
            platform.radio.emit(RadioEvent.ServeFailed(RadioFailure.RADIO_ERROR))
            runCurrent()
            val stopped = platform.radio.advertisement
            advanceTimeBy(FIRST_BACKOFF_MILLIS + 1)

            // Assert
            assertNull(stopped)
            assertNotNull(platform.radio.advertisement)
            assertTrue(platform.radio.scanning)
        }

    @Test
    fun runThatLastedAMinuteResetsTheBackoff() =
        runTest {
            // Arrange: the first start fails, then every start after 80 s, so a run lasts from 5 s to past 80 s.
            val attempts = mutableListOf<Long>()
            val node = scanning(attempts) { attempts.size == 1 || testScheduler.currentTime >= LATE_FAILURE_MILLIS }

            // Act
            node.start()
            advanceTimeBy(LATE_FAILURE_MILLIS + BACKOFF_SPAN_MILLIS)

            // Assert: after the long run fails, the retries start again at 5 s, then 15 s.
            val failing = attempts.filter { it >= LATE_FAILURE_MILLIS }
            assertEquals(listOf(5_000L, 15_000L), failing.zipWithNext { earlier, later -> later - earlier }.take(2))
        }

    /**
     * A node on [air] whose radio records the time of every scan start in [attempts] and refuses it
     * when [fails].
     */
    private fun TestScope.scanning(
        attempts: MutableList<Long>,
        air: VirtualAir = air(),
        fails: () -> Boolean,
    ): MeshLink {
        val virtual = air.platform(StandardTestDispatcher(testScheduler))
        val radio =
            object : RadioPort by virtual.radio {
                override fun startScanning(): RadioResult<Unit> {
                    attempts += testScheduler.currentTime
                    return if (fails()) RadioResult.Failed(RadioFailure.RADIO_ERROR) else virtual.radio.startScanning()
                }
            }
        return node(platformWith(virtual, radio))
    }

    private companion object {
        const val FIRST_BACKOFF_MILLIS = 5_000L
        const val BACKOFF_SPAN_MILLIS = 150_000L
        const val FIND_MILLIS = 16_000L
        const val LATE_FAILURE_MILLIS = 80_000L
    }
}
