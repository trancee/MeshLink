package ch.trancee.meshlink.internal

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class AppleRadioHardeningTest {
    @Test
    fun discoveryTimeoutReturnsTransientFailure() =
        runTest {
            // Arrange
            val bluetooth = FakeCoreBluetooth()
            val radio = openRadio(bluetooth)
            bluetooth.delegates.central.centralState(CoreBluetoothState.POWERED_ON)
            val peripheral = FakePeripheral("peer-1")
            val opening = async { radio.connect(ApplePeer(peripheral)) }
            runCurrent()
            bluetooth.delegates.central.connected(peripheral)
            runCurrent()

            // Act: peripheral never answers discoverServices within 30 s.
            advanceTimeBy(DISCOVERY_TIMEOUT_MILLIS + 1)
            val result = opening.await()

            // Assert
            assertEquals(RadioFailure.TRANSIENT, assertIs<RadioResult.Failed>(result).reason)
        }

    @Test
    fun lateServicesDiscoveredDoesNotAnswerCharacteristicDiscovery() =
        runTest {
            // Arrange
            val bluetooth = FakeCoreBluetooth()
            val radio = openRadio(bluetooth)
            bluetooth.delegates.central.centralState(CoreBluetoothState.POWERED_ON)
            val peripheral = FakePeripheral("peer-2")
            val opening = async { radio.connect(ApplePeer(peripheral)) }
            runCurrent()
            bluetooth.delegates.central.connected(peripheral)
            runCurrent()
            bluetooth.delegates.peripheral.servicesDiscovered(peripheral, listOf(AppleGatt.SERVICE))
            runCurrent()

            // Act: deliver a stray servicesDiscovered while awaiting characteristics, then real characteristics.
            bluetooth.delegates.peripheral.servicesDiscovered(peripheral, emptyList())
            runCurrent()
            bluetooth.delegates.peripheral.characteristicsDiscovered(
                peripheral,
                listOf(AppleGatt.CAPABILITY, AppleGatt.TO_PERIPHERAL, AppleGatt.TO_CENTRAL),
            )
            val result = opening.await()

            // Assert
            assertIs<RadioResult.Ok<CentralLink>>(result)
        }

    @Test
    fun disconnectRightAfterCharacteristicDiscoveryReturnsLinkClosed() =
        runTest {
            // Arrange
            val bluetooth = FakeCoreBluetooth()
            val radio = openRadio(bluetooth)
            bluetooth.delegates.central.centralState(CoreBluetoothState.POWERED_ON)
            val peripheral = FakePeripheral("peer-3")
            val opening = async { radio.connect(ApplePeer(peripheral)) }
            runCurrent()
            bluetooth.delegates.central.connected(peripheral)
            runCurrent()
            bluetooth.delegates.peripheral.servicesDiscovered(peripheral, listOf(AppleGatt.SERVICE))
            runCurrent()

            // Act: disconnect immediately after characteristicsDiscovered before open() resumes.
            bluetooth.delegates.peripheral.characteristicsDiscovered(
                peripheral,
                listOf(AppleGatt.CAPABILITY, AppleGatt.TO_PERIPHERAL, AppleGatt.TO_CENTRAL),
            )
            bluetooth.delegates.central.disconnected(peripheral, null)
            val result = opening.await()

            // Assert
            assertEquals(RadioFailure.LINK_CLOSED, assertIs<RadioResult.Failed>(result).reason)
        }

    @Test
    fun poweringOffEndsTheLinkNormallyWhenItsDisconnectObservationIsDropped() =
        runTest {
            val bluetooth = FakeCoreBluetooth()
            val radio = openRadio(bluetooth)
            val peripheral = FakePeripheral("peer-4")
            val central = bluetooth.delegates.central
            central.centralState(CoreBluetoothState.POWERED_ON)
            val opening = async { radio.connect(ApplePeer(peripheral)) }
            runCurrent()
            central.connected(peripheral)
            runCurrent()
            bluetooth.delegates.peripheral.servicesDiscovered(peripheral, listOf(AppleGatt.SERVICE))
            runCurrent()
            bluetooth.delegates.peripheral.characteristicsDiscovered(
                peripheral,
                listOf(AppleGatt.CAPABILITY, AppleGatt.TO_PERIPHERAL, AppleGatt.TO_CENTRAL),
            )
            val opened = assertIs<RadioResult.Ok<CentralLink>>(opening.await())
            val link = assertIs<TerminatingCentralLink>(opened.value)
            radio.startScanning()
            repeat(RadioEvents.CAPACITY) { central.discovered(peripheral, emptyList(), -60) }

            central.centralState(CoreBluetoothState.POWERED_OFF)

            assertEquals(LinkTermination.NORMAL, withTimeout(1.seconds) { link.awaitTermination() })
            assertEquals(1, assertIs<RadioEvent.Dropped>(radio.events.first()).count)
        }

    @Test
    fun missingCharacteristicOnWriteFailsTheLinkInsteadOfDroppingSilently() =
        runTest {
            // Arrange
            val bluetooth = FakeCoreBluetooth()
            val radio = openRadio(bluetooth)
            bluetooth.delegates.central.centralState(CoreBluetoothState.POWERED_ON)
            val peripheral = FakePeripheral("peer-4")
            val opening = async { radio.connect(ApplePeer(peripheral)) }
            runCurrent()
            bluetooth.delegates.central.connected(peripheral)
            runCurrent()
            bluetooth.delegates.peripheral.servicesDiscovered(peripheral, listOf(AppleGatt.SERVICE))
            runCurrent()
            bluetooth.delegates.peripheral.characteristicsDiscovered(
                peripheral,
                listOf(AppleGatt.CAPABILITY, AppleGatt.TO_PERIPHERAL, AppleGatt.TO_CENTRAL),
            )
            val link = assertIs<RadioResult.Ok<CentralLink>>(opening.await()).value
            bluetooth.writeFails = true

            // Act
            val written = link.write(byteArrayOf(1, 2, 3))

            // Assert
            assertEquals(RadioFailure.LINK_CLOSED, assertIs<RadioResult.Failed>(written).reason)
        }

    @Test
    fun negativeReadOffsetRespondsWithInvalidOffsetInsteadOfThrowing() =
        runTest {
            // Arrange
            val bluetooth = FakeCoreBluetooth()
            val radio = openRadio(bluetooth)
            bluetooth.delegates.peripheralManager.peripheralState(CoreBluetoothState.POWERED_ON)
            radio.serveCapability(byteArrayOf(1, 2, 3, 4))
            val request = FakeReadRequest(FakeCentral("c1"), AppleGatt.CAPABILITY, offset = -1)

            // Act
            bluetooth.delegates.peripheralManager.readRequested(request)

            // Assert
            assertEquals(listOf<ByteArray?>(null), bluetooth.responses)
        }

    private fun TestScope.openRadio(bluetooth: FakeCoreBluetooth): AppleRadio =
        AppleRadio(bluetooth) {}.also { radio ->
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { radio.requirements.collect {} }
        }

    private companion object {
        const val DISCOVERY_TIMEOUT_MILLIS = 30_000L
    }
}
