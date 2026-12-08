package ch.trancee.meshlink.internal

import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs

/** A central link's RSSI reads, answered by `didReadRSSI`. */
@OptIn(ExperimentalCoroutinesApi::class)
class AppleRadioRssiTest {
    private val bluetooth = FakeCoreBluetooth()
    private val radio = AppleRadio(bluetooth) {}.also { bluetooth.events = FakeEvents(it.delegates) }
    private val peripheral = FakePeripheral("A")
    private val characteristics = listOf(AppleGatt.CAPABILITY, AppleGatt.TO_PERIPHERAL, AppleGatt.TO_CENTRAL)

    private fun <T> TestScope.start(block: suspend () -> T): Deferred<T> {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        return async(dispatcher) { block() }
    }

    private suspend fun TestScope.linked(): CentralLink {
        val connecting = start { radio.connect(ApplePeer(peripheral)) }
        bluetooth.events.connected(peripheral)
        bluetooth.events.servicesDiscovered(peripheral, listOf(AppleGatt.SERVICE))
        bluetooth.events.characteristicsDiscovered(peripheral, characteristics)
        return assertIs<RadioResult.Ok<CentralLink>>(connecting.await()).value
    }

    private fun failure(result: RadioResult<*>): RadioFailure = assertIs<RadioResult.Failed>(result).reason

    @Test
    fun theLinkReadsTheRssiOfItsPeripheral() =
        runTest {
            // Arrange
            val link = linked()
            val reading = start { link.readRssi() }

            // Act
            bluetooth.events.rssiRead(peripheral, -55)

            // Assert
            assertEquals(-55, assertIs<RadioResult.Ok<Int>>(reading.await()).value)
            assertEquals("readRssi A", bluetooth.calls.last())
        }

    @Test
    fun aFailedRssiReadIsARadioError() =
        runTest {
            // Arrange
            val link = linked()
            val reading = start { link.readRssi() }

            // Act
            bluetooth.events.rssiRead(peripheral, null)

            // Assert
            assertEquals(RadioFailure.RADIO_ERROR, failure(reading.await()))
        }

    @Test
    fun anUnavailableRssiReadIsARadioError() =
        runTest {
            // Arrange
            val link = linked()
            val reading = start { link.readRssi() }

            // Act
            bluetooth.events.rssiRead(peripheral, 127)

            // Assert
            assertEquals(RadioFailure.RADIO_ERROR, failure(reading.await()))
        }

    @Test
    fun readingTheRssiOfAClosedLinkIsAClosedLink() =
        runTest {
            // Arrange
            val link = linked()
            link.disconnect()

            // Act
            val result = link.readRssi()

            // Assert
            assertEquals(RadioFailure.LINK_CLOSED, failure(result))
            assertFalse("readRssi A" in bluetooth.calls)
        }
}
