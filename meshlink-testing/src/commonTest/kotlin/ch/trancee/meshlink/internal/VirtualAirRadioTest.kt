package ch.trancee.meshlink.internal

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class VirtualAirRadioTest {
    @Test
    fun radioRejectsAnAttMtuWithNoRoomAfterTheHeader() =
        runTest {
            val air = air()

            val failure = assertFailsWith<IllegalArgumentException> { air.radio(maxAttMtu = RadioPort.ATT_HEADER) }

            assertEquals("maxAttMtu 3 leaves no room after the ATT header", failure.message)
        }
}
