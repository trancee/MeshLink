package ch.trancee.lab

import ch.trancee.meshlink.internal.LinkChannels
import ch.trancee.meshlink.internal.LinkRole
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class CocInterruptRulesTest {
    @Test
    fun aCentralAlternatesDropsAndStopsStartingWithADropAndAPeripheralOnlyStops() {
        val central = List(CocInterruptRules.CYCLES) { CocInterruptRules.interruption(it, central = true) }
        val peripheral = List(CocInterruptRules.CYCLES) { CocInterruptRules.interruption(it, central = false) }

        val alternating = List(CocInterruptRules.CYCLES / 2) { listOf(Interruption.Drop, Interruption.Stop) }
        assertEquals(alternating.flatten(), central)
        assertEquals(List(CocInterruptRules.CYCLES) { Interruption.Stop }, peripheral)
    }

    @Test
    fun cyclesThatClearEveryChannelAndRelinkOnCocPass() {
        assertEquals(emptyList(), CocInterruptRules.failures(List(CocInterruptRules.CYCLES) { good(it) }))
    }

    @Test
    fun anUnsettledLinkAMissingLinkOpenedAStrayChannelAStoppedNodeHoldingAPsmAndAMissingRelinkEachFail() {
        val cycles =
            List(CocInterruptRules.CYCLES) { good(it) }.toMutableList().apply {
                this[0] = InterruptCycle(0, Interruption.Drop, false, null, null, null, null)
                this[1] = good(1).copy(openAtInterrupt = null, clearedAfter = null, left = null, relinkedAfter = null)
                this[2] = good(2).copy(clearedAfter = null, left = LinkChannels(open = 1, published = 1))
                this[3] = good(3).copy(left = LinkChannels(open = 0, published = 1))
                this[4] = good(4).copy(clearedAfter = 3.seconds)
                this[5] = good(5).copy(relinkedAfter = null)
            }

        assertEquals(
            listOf(
                "cycle 0 (drop): the link was not on L2CAP CoC before the cycle",
                "cycle 1 (stop): no LinkOpened within 1m after arming",
                "cycle 2 (drop): a channel still open 2s after the drop",
                "cycle 3 (stop): the stopped node still held LinkChannels(open=0, published=1)",
                "cycle 4 (drop): a channel still open 2s after the drop",
                "cycle 5 (stop): the peer did not relink on L2CAP CoC within 1m",
            ),
            CocInterruptRules.failures(cycles),
        )
    }

    @Test
    fun aRunThatEndsBeforeItsLastCycleFails() {
        assertEquals(listOf("only 5 of 6 interrupt cycles ran"), CocInterruptRules.failures(List(5) { good(it) }))
    }

    @Test
    fun theCheckWantsTheDirectPeerOnOneChannelAndAPsmUnlessTheNodeIsCentralOnly() {
        val one = LinkChannels(open = 1, published = 1)

        assertEquals(emptyList(), CocInterruptRules.checkFailures(direct = true, one, role = null))
        assertEquals(emptyList(), CocInterruptRules.checkFailures(direct = true, one, LinkRole.PERIPHERAL))
        assertEquals(
            emptyList(),
            CocInterruptRules.checkFailures(direct = true, LinkChannels(open = 1, published = 0), LinkRole.CENTRAL),
        )
        assertEquals(
            listOf(
                "the peer was not direct at the check",
                "held LinkChannels(open=2, published=0) at the check, not LinkChannels(open=1, published=1)",
            ),
            CocInterruptRules.checkFailures(direct = false, LinkChannels(open = 2, published = 0), role = null),
        )
    }

    @Test
    fun withBluetoothOffTheNodeHoldsNoChannelOrPsm() {
        val off = CocInterruptRules.BLUETOOTH_OFF + CocInterruptRules.OWNER_GRACE
        val none = LinkChannels(open = 0, published = 0)
        val held = LinkChannels(open = 1, published = 1)
        val on = CocInterruptRules.BLUETOOTH_ON
        val samples = listOf(off - 1.seconds to held, off to none, off + 2.seconds to none, on to held)

        assertEquals(emptyList(), CocInterruptRules.powerOffFailures(samples))
        assertEquals(
            listOf("held LinkChannels(open=0, published=1) at 672 s with Bluetooth off"),
            CocInterruptRules.powerOffFailures(samples + (off + 2.seconds to LinkChannels(open = 0, published = 1))),
        )
        assertEquals(
            listOf("no channel sample while Bluetooth was off"),
            CocInterruptRules.powerOffFailures(listOf(off - 500.milliseconds to none)),
        )
    }

    private fun good(index: Int) =
        InterruptCycle(
            index = index,
            interruption = CocInterruptRules.interruption(index, central = true),
            settled = true,
            openAtInterrupt = 0,
            clearedAfter = 200.milliseconds,
            left = LinkChannels(open = 0, published = if (index % 2 == 0) 1 else 0),
            relinkedAfter = 12.seconds,
        )
}
