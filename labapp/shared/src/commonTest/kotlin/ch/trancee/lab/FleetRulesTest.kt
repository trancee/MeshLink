package ch.trancee.lab

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

class FleetRulesTest {
    @Test
    fun eachPhoneSendsAUnicastEveryTenSecondsRoundRobinOverTheOthers() {
        val unicasts = FleetRules.unicasts(4, 1, 1_080.seconds)

        assertEquals(60, unicasts.size)
        assertEquals(180.seconds to 0, unicasts[0])
        assertEquals(190.seconds to 2, unicasts[1])
        assertEquals(200.seconds to 3, unicasts[2])
        assertEquals(210.seconds to 0, unicasts[3])
        assertEquals(770.seconds, unicasts.last().first)
    }

    @Test
    fun eachPhoneBroadcastsEveryTwoMinutesOfTraffic() {
        assertEquals(
            listOf(180.seconds, 300.seconds, 420.seconds, 540.seconds, 660.seconds),
            FleetRules.broadcasts(1_080.seconds),
        )
    }

    @Test
    fun aShorterRunKeepsTheLinkUpAndDrainAndShortensTheTraffic() {
        assertEquals(12, FleetRules.unicasts(3, 0, 600.seconds).size)
        assertEquals(listOf(180.seconds), FleetRules.broadcasts(600.seconds))
    }

    @Test
    fun aPhoneExpectsTheUnicastsAddressedToItAndEveryBroadcastOfEachOtherPhone() {
        val expected = FleetRules.expected(3, 0, 600.seconds)

        val broadcast = FleetRules.BROADCAST_SEQUENCES.first
        assertEquals(setOf(1, 2), expected.keys)
        assertEquals(listOf(0, 2, 4, 6, 8, 10, broadcast), expected.getValue(1).toList())
        assertEquals(listOf(0, 2, 4, 6, 8, 10, broadcast), expected.getValue(2).toList())
        assertEquals(listOf(1, 3, 5, 7, 9, 11, broadcast), FleetRules.expected(3, 2, 600.seconds).getValue(0).toList())
    }
}
