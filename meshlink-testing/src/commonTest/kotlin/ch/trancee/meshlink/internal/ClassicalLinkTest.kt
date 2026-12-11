package ch.trancee.meshlink.internal

import ch.trancee.meshlink.SecurityProfile
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

@OptIn(ExperimentalCoroutinesApi::class)
class ClassicalLinkTest : SecuredLinkTest(SecurityProfile.Classical, WireProfile.CLASSICAL) {
    @Test
    fun aSealedMessageFrameFillsOneRecordUpToItsSealedBodyAndGoesAsFragmentsAbove() {
        val records = mutableListOf<Pair<Int, Int>>()
        listOf(FITTING_PAYLOAD to FITTING_FRAME, OVER_PAYLOAD to OVER_FRAME).forEach { (payload, size) ->
            runTest {
                // Arrange
                val air = air()
                val alice = air.platform(StandardTestDispatcher(testScheduler))
                val node = securedNode(alice, null).also { it.start() }
                val fake = FakePeer(wire, TestClock(testScheduler))
                val link = connectFake(air, alice)
                val end = alice.radio.ends.single()
                initiateGranting(fake, link, end)

                // Act
                node.send(
                    node.peers.value
                        .single()
                        .nodeId,
                    ByteArray(payload),
                )
                advanceTimeBy(SETTLE_MILLIS)

                // Assert
                val frames = fake.opened.withoutUpkeep()
                val fragments = frames.count { (LinkFrame.decode(it) as? Decoded.Valid)?.value is LinkFrame.Fragment }
                val sealed = frames.reassembled().single()
                assertEquals(size, sealed.size)
                assertNotNull(fake.opened(sealed, TestClock(testScheduler).wallClockMillis() / MILLIS_PER_SECOND))
                records += frames.size to fragments
            }
        }
        assertEquals(listOf(1 to 0, 2 to 2), records)
    }

    private companion object {
        // A first message's plaintext is padded to 32 B, so its frame grows in steps of 32 B.
        const val FITTING_PAYLOAD = 592
        const val FITTING_FRAME = 984
        const val OVER_PAYLOAD = 624
        const val OVER_FRAME = 1_016
        const val MILLIS_PER_SECOND = 1_000L
    }
}
