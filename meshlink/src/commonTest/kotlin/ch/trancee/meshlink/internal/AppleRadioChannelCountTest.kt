package ch.trancee.meshlink.internal

import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** The open channels and published PSMs the iOS radio counts for the lab (ticket 137). */
@OptIn(ExperimentalCoroutinesApi::class)
class AppleRadioChannelCountTest {
    private val bluetooth = FakeCoreBluetooth()
    private val radio = AppleRadio(bluetooth) {}.also { bluetooth.events = FakeEvents(it.delegates) }
    private val peripheral = FakePeripheral("A")
    private val characteristics = listOf(AppleGatt.CAPABILITY, AppleGatt.TO_PERIPHERAL, AppleGatt.TO_CENTRAL)

    private fun <T> TestScope.start(block: suspend () -> T): Deferred<T> =
        async(UnconfinedTestDispatcher(testScheduler)) {
            block()
        }

    private suspend fun TestScope.listening() {
        bluetooth.events.peripheralState(CoreBluetoothState.POWERED_ON)
        val listening = start { radio.listenForChannels() }
        bluetooth.events.channelPublished(PSM)
        listening.await()
    }

    private suspend fun TestScope.accepted(): RadioStream {
        val seen = mutableListOf<RadioEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { radio.events.toList(seen) }
        listening()
        bluetooth.events.channelOpened(FakeChannel("C"))
        return assertIs<RadioEvent.ChannelOpened>(seen.single()).channel
    }

    private suspend fun TestScope.linked(): CentralLink {
        val connecting = start { radio.connect(ApplePeer(peripheral)) }
        bluetooth.events.connected(peripheral)
        bluetooth.events.servicesDiscovered(peripheral, listOf(AppleGatt.SERVICE))
        bluetooth.events.characteristicsDiscovered(peripheral, characteristics)
        return assertIs<RadioResult.Ok<CentralLink>>(connecting.await()).value
    }

    @Test
    fun aPublishedChannelCountsUntilListeningStops() =
        runTest {
            // Arrange
            listening()
            val published = radio.channels

            // Act
            radio.stopListening()

            // Assert
            assertEquals(RadioChannels(open = 0, published = 1), published)
            assertEquals(RadioChannels(open = 0, published = 0), radio.channels)
        }

    @Test
    fun aPsmPublishedForACancelledWaiterIsNotCounted() =
        runTest {
            // Arrange
            bluetooth.events.peripheralState(CoreBluetoothState.POWERED_ON)
            val listening = async { radio.listenForChannels() }
            runCurrent()
            bluetooth.events.channelPublished(PSM)

            // Act
            listening.cancelAndJoin()

            // Assert
            assertEquals(RadioChannels(open = 0, published = 0), radio.channels)
        }

    @Test
    fun bluetoothTurningOffForgetsThePublishedPsmAndAcceptedChannels() =
        runTest {
            // Arrange
            accepted()

            // Act
            bluetooth.events.peripheralState(CoreBluetoothState.POWERED_OFF)

            // Assert
            assertEquals(RadioChannels(open = 0, published = 0), radio.channels)
        }

    @Test
    fun anAcceptedChannelCountsAsOpenUntilItCloses() =
        runTest {
            // Arrange
            val stream = accepted()
            val open = radio.channels.open

            // Act
            stream.disconnect()

            // Assert
            assertEquals(1, open)
            assertEquals(0, radio.channels.open)
        }

    @Test
    fun aChannelOpenedOnALinkCountsAsOpenUntilTheLinkCloses() =
        runTest {
            // Arrange
            val link = linked()
            val opening = start { link.openChannel(PSM) }
            bluetooth.events.channelOpened(peripheral, FakeChannel("A"))
            opening.await()
            val open = radio.channels.open

            // Act
            link.disconnect()

            // Assert
            assertEquals(1, open)
            assertEquals(0, radio.channels.open)
        }

    @Test
    fun aChannelThatOpensWithNoWaiterIsNotCounted() =
        runTest {
            // Arrange
            linked()

            // Act
            bluetooth.events.channelOpened(peripheral, FakeChannel("A"))

            // Assert
            assertEquals(0, radio.channels.open)
        }

    private companion object {
        const val PSM = 0x0081
    }
}
