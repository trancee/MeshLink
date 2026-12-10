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

/**
 * A GATT service failure restarts discovery after a backoff, and a scan failure is retried in the
 * next scan window, while the node stays running (ticket 123).
 */
@OptIn(ExperimentalCoroutinesApi::class, InternalMeshLinkApi::class)
class RadioFailureRetryTest {
    @Test
    fun refusedServeIsRetriedAfterGrowingBackoffWhileTheNodeStaysRunning() =
        runTest {
            // Arrange
            val attempts = mutableListOf<Long>()
            val node = serving(attempts) { true }

            // Act
            node.start()
            advanceTimeBy(BACKOFF_SPAN_MILLIS)

            // Assert: 5 s, 15 s, then 60 s apart.
            assertEquals(listOf(0L, 5_000L, 20_000L, 80_000L, 140_000L), attempts)
            assertIs<MeshState.Running>(node.state.value)
        }

    @Test
    fun retriedRunThatServesClearsTheFailureAndFindsPeers() =
        runTest {
            // Arrange
            val air = air()
            val attempts = mutableListOf<Long>()
            val alice = serving(attempts, air) { attempts.size == 1 }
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
            // Arrange: the first serve fails, then the run that starts at 5 s fails at 80 s.
            val attempts = mutableListOf<Long>()
            val platform = air().platform(StandardTestDispatcher(testScheduler))
            val late = { testScheduler.currentTime >= LATE_FAILURE_MILLIS }
            val node = serving(attempts, platform) { attempts.size == 1 || late() }
            node.start()
            advanceTimeBy(LATE_FAILURE_MILLIS)

            // Act
            platform.radio.emit(RadioEvent.ServeFailed(RadioFailure.RADIO_ERROR))
            advanceTimeBy(BACKOFF_SPAN_MILLIS)

            // Assert: after the long run fails, the retries start again at 5 s, then 15 s.
            val retries = attempts.filter { it >= LATE_FAILURE_MILLIS }.map { it - LATE_FAILURE_MILLIS }
            assertEquals(listOf(5_000L, 20_000L), retries.take(2))
        }

    @Test
    fun refusedScanIsReportedAndRetriedInTheNextWindowWhileTheNodeAdvertises() =
        runTest {
            // Arrange
            val attempts = mutableListOf<Long>()
            val virtual = air().platform(StandardTestDispatcher(testScheduler))
            val node = node(platformWith(virtual, refusingScans(virtual.radio, attempts) { attempts.size == 1 }))
            val reported = diagnostics(node, "ML2002")

            // Act
            node.start()
            runCurrent()
            val failure = node.radioFailure
            val advertisement = virtual.radio.advertisement
            advanceTimeBy(NEXT_WINDOW_MILLIS)

            // Assert
            assertNull(failure)
            assertNotNull(advertisement)
            assertEquals(1, reported.size)
            assertEquals(2, attempts.size)
            assertTrue(virtual.radio.scanning)
        }

    @Test
    fun lateScanFailureKeepsTheLinksAndScansAgainInTheNextWindow() =
        runTest {
            // Arrange
            val air = air()
            val platforms = List(2) { air.platform(StandardTestDispatcher(testScheduler)) }
            val starts = mutableListOf<Long>()
            val alice = node(platformWith(platforms[0], refusingScans(platforms[0].radio, starts) { false }))
            val bob = node(platforms[1])
            listOf(alice, bob).forEach { it.start() }
            advanceTimeBy(FIND_MILLIS)
            val closed = diagnostics(alice, "ML3002")
            val before = starts.size

            // Act
            platforms[0].radio.emit(RadioEvent.ScanFailed(RadioFailure.RADIO_ERROR, platformCode = 2))
            advanceTimeBy(NEXT_WINDOW_MILLIS)

            // Assert
            assertEquals(emptyList(), closed)
            assertNull(alice.radioFailure)
            assertEquals(1, alice.peers.value.size)
            assertTrue(starts.size > before)
        }

    /**
     * A node on [air] whose radio records the time of every capability-record serve in [attempts]
     * and refuses it when [fails].
     */
    private fun TestScope.serving(
        attempts: MutableList<Long>,
        air: VirtualAir = air(),
        fails: () -> Boolean,
    ): MeshLink = serving(attempts, air.platform(StandardTestDispatcher(testScheduler)), fails)

    private fun TestScope.serving(
        attempts: MutableList<Long>,
        virtual: VirtualPlatform,
        fails: () -> Boolean,
    ): MeshLink {
        val radio =
            object : RadioPort by virtual.radio {
                override fun serveCapability(record: ByteArray): RadioResult<Unit> {
                    attempts += testScheduler.currentTime
                    if (fails()) return RadioResult.Failed(RadioFailure.RADIO_ERROR)
                    return virtual.radio.serveCapability(record)
                }
            }
        return node(platformWith(virtual, radio))
    }

    /** [radio], recording every scan start in [attempts] and refusing it when [fails]. */
    private fun refusingScans(
        radio: RadioPort,
        attempts: MutableList<Long>,
        fails: () -> Boolean,
    ): RadioPort =
        object : RadioPort by radio {
            override fun startScanning(): RadioResult<Unit> {
                attempts += 0L
                return if (fails()) RadioResult.Failed(RadioFailure.RADIO_ERROR) else radio.startScanning()
            }
        }

    private companion object {
        const val FIRST_BACKOFF_MILLIS = 5_000L
        const val BACKOFF_SPAN_MILLIS = 150_000L
        const val FIND_MILLIS = 16_000L
        const val LATE_FAILURE_MILLIS = 80_000L

        /** Past the end of the first scan window and the rest after it. */
        const val NEXT_WINDOW_MILLIS = 10_000L
    }
}
