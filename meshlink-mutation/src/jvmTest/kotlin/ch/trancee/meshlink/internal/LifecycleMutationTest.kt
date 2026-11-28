package ch.trancee.meshlink.internal

import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.MeshState
import ch.trancee.meshlink.Preset
import ch.trancee.meshlink.Requirement
import ch.trancee.meshlink.SecurityProfile
import ch.trancee.meshlink.meshLinkConfig
import io.github.anschnapp.mutflow.MutFlow
import io.github.anschnapp.mutflow.junit.MutFlowTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

// PROTOTYPE (ticket 67): MeshLinkLifecycleTest cases; underTest takes no suspend block, so it wraps runTest.
@OptIn(ExperimentalCoroutinesApi::class)
@MutFlowTest
class LifecycleMutationTest {
    @Test
    fun stateMovesFromStoppedThroughRunningBackToStopped() =
        MutFlow.underTest {
            runTest(timeout = 1.seconds) {
            val node = node(platform())
            val states = recordStates(node)

            node.start()
            node.stop()
            runCurrent()

            assertEquals(listOf(MeshState.Stopped, MeshState.Starting, RUNNING, MeshState.Stopping, MeshState.Stopped), states)
        }
        }

    @Test
    fun runningNodeIsBlockedWhileARequirementIsMissing() =
        MutFlow.underTest {
            runTest(timeout = 1.seconds) {
            val platform = platform()
            val node = node(platform)
            node.start()

            platform.radio.report(setOf(Requirement.BluetoothOff))
            runCurrent()
            val blocked = node.state.value
            platform.radio.report(emptySet())
            runCurrent()

            assertEquals(MeshState.Blocked(setOf(Requirement.BluetoothOff)), blocked)
            assertEquals(RUNNING, node.state.value)
        }
        }

    @Test
    fun secondNodeOnTheSamePlatformRadioRunsOnceTheFirstStops() =
        MutFlow.underTest {
            runTest(timeout = 1.seconds) {
            val platform = platform()
            val first = node(platform)
            val second = node(platform)
            first.start()

            second.start()
            val blocked = second.state.value
            first.stop()
            runCurrent()

            assertEquals(MeshState.Blocked(setOf(Requirement.RadioInUse)), blocked)
            assertEquals(RUNNING, second.state.value)
        }
        }

    @Test
    fun closingTheRunningNodeFreesTheRadio() =
        MutFlow.underTest {
            runTest(timeout = 1.seconds) {
            val platform = platform()
            val first = node(platform)
            val second = node(platform)
            first.start()
            second.start()

            first.close()
            runCurrent()

            assertEquals(RUNNING, second.state.value)
        }
        }

    private fun TestScope.platform(): VirtualPlatform =
        VirtualAir(backgroundScope, TestClock(testScheduler), SeededRandom(1)).platform(StandardTestDispatcher(testScheduler))

    private fun node(platform: VirtualPlatform): MeshLink =
        MeshLink.create(
            meshLinkConfig(Preset.OfflineChat, SecurityProfile.Unsecured) { meshId = "Lifecycle" }.build(),
            platform.meshPlatform,
        )

    private fun TestScope.recordStates(node: MeshLink): List<MeshState> {
        val states = mutableListOf<MeshState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { node.state.toList(states) }
        return states
    }

    private companion object {
        val RUNNING: MeshState = MeshState.Running(emptySet())
    }
}
