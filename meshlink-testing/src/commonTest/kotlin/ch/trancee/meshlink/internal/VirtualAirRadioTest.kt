package ch.trancee.meshlink.internal

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class VirtualAirRadioTest {
    @Test
    fun radioRejectsAnAttMtuWithNoRoomAfterTheHeader() =
        runTest {
            val air = air()

            val failure = assertFailsWith<IllegalArgumentException> { air.radio(maxAttMtu = RadioPort.ATT_HEADER) }

            assertEquals("maxAttMtu 3 leaves no room after the ATT header", failure.message)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun anInFlightDialFailsWhenItsRadiosAreNoLongerInReach() =
        runTest {
            val air = VirtualAir(backgroundScope, TestClock(testScheduler), SeededRandom(1), latencyMillis = 25..25)
            val central = air.radio()
            val peripheral = air.radio()
            assertIs<RadioResult.Ok<Unit>>(peripheral.startAdvertising(ByteArray(RadioPort.ADVERTISEMENT_LENGTH)))
            val connecting = async { central.connect(peripheral.handle) }
            testScheduler.runCurrent()

            air.setReachable(central, peripheral, false)

            val failure = assertIs<RadioResult.Failed>(connecting.await())
            assertEquals(RadioFailure.PEER_UNREACHABLE, failure.reason)
            assertTrue(peripheral.ends.isEmpty())
        }
}
