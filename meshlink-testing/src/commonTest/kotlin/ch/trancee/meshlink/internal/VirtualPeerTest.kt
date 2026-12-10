package ch.trancee.meshlink.internal

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotSame

class VirtualPeerTest {
    @Test
    fun eachLinkEndHoldsItsOwnHandleEqualToTheRadiosAsOnThePlatforms() =
        runTest {
            val air = VirtualAir(backgroundScope, TestClock(testScheduler), SeededRandom(1))
            val central = air.radio()
            val peripheral = air.radio()
            assertIs<RadioResult.Ok<Unit>>(peripheral.startAdvertising(ByteArray(RadioPort.ADVERTISEMENT_LENGTH)))

            val link = assertIs<RadioResult.Ok<CentralLink>>(central.connect(peripheral.handle)).value
            val inbound = assertIs<RadioEvent.Connected>(peripheral.events.first()).link

            assertEquals(peripheral.handle, link.peer)
            assertNotSame(peripheral.handle, link.peer)
            assertEquals(central.handle, inbound.peer)
            assertNotSame(central.handle, inbound.peer)
        }
}
