package ch.trancee.meshlink.internal

import ch.trancee.meshlink.InternalMeshLinkApi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The dial cool-down after a peer closed its kept link (v1 parameters "Dial backoff to one peer", D-89). */
@OptIn(ExperimentalCoroutinesApi::class, InternalMeshLinkApi::class)
class DialCoolDownTest {
    @Test
    fun aPeerThatClosedItsKeptLinkIsNotDialedAgainFor120Seconds() =
        runTest {
            // Arrange
            val air = air()
            val alice = air.platform(StandardTestDispatcher(testScheduler))
            val peer = advertiser(air, IDENTIFIER)
            node(alice).start()
            advanceTimeBy(SETTLE_MILLIS)
            val toAlice = peer.ends.single()
            toAlice.write(record(LinkFrame.PlainHello(1, digest(MESH), OTHER_ID)))
            advanceTimeBy(SETTLE_MILLIS)

            // Act
            toAlice.write(record(LinkFrame.Close(CloseReason.NORMAL)))
            advanceTimeBy(COOL_DOWN_MILLIS - SETTLE_MILLIS)
            val cooled = peer.ends.size
            advanceTimeBy(SCAN_PERIOD_MILLIS + SETTLE_MILLIS)

            // Assert
            assertEquals(1, cooled)
            assertEquals(2, peer.ends.size)
        }

    @Test
    fun aPeerThatClosedItsKeptLinkBecauseItIsShuttingDownIsDialedAgainWithoutTheCoolDown() =
        runTest {
            // Arrange
            val air = air()
            val alice = air.platform(StandardTestDispatcher(testScheduler))
            val peer = advertiser(air, IDENTIFIER)
            node(alice).start()
            advanceTimeBy(SETTLE_MILLIS)
            val toAlice = peer.ends.single()
            toAlice.write(record(LinkFrame.PlainHello(1, digest(MESH), OTHER_ID)))
            advanceTimeBy(SETTLE_MILLIS)

            // Act: the peer's app stops its node, then starts it again at the same address.
            toAlice.write(record(LinkFrame.Close(CloseReason.SHUTTING_DOWN)))
            advanceTimeBy(SCAN_PERIOD_MILLIS + SETTLE_MILLIS)

            // Assert
            assertEquals(2, peer.ends.size)
        }

    @Test
    fun aPeerThatShutDownIsNotDialedAtItsAddressUntilHeardThereAfterTheClose() =
        runTest {
            // Arrange
            val air = air()
            val alice = air.platform(StandardTestDispatcher(testScheduler))
            var dials = 0
            val radio =
                object : RadioPort by alice.radio {
                    override suspend fun connect(peer: PeerHandle): RadioResult<CentralLink> {
                        dials++
                        return alice.radio.connect(peer)
                    }
                }
            val peer = advertiser(air, IDENTIFIER)
            node(platformWith(alice, radio)).start()
            advanceTimeBy(SETTLE_MILLIS)
            val toAlice = peer.ends.single()
            toAlice.write(record(LinkFrame.PlainHello(1, digest(MESH), OTHER_ID)))
            advanceTimeBy(SETTLE_MILLIS)
            while (!alice.radio.scanning) advanceTimeBy(STEP_MILLIS)
            advanceTimeBy(STEP_MILLIS)
            val before = dials

            // Act: just after Alice heard it, the peer's app stops its node, which never advertises at
            // that address again.
            peer.stopAdvertising()
            toAlice.write(record(LinkFrame.Close(CloseReason.SHUTTING_DOWN)))
            advanceTimeBy(SCAN_PERIOD_MILLIS + SETTLE_MILLIS)

            // Assert
            assertEquals(before, dials)
        }

    private companion object {
        const val COOL_DOWN_MILLIS = 120_000L
        const val SCAN_PERIOD_MILLIS = 8_000L
        const val STEP_MILLIS = 100L
        val OTHER_ID = ByteArray(32) { 0x7E }
        val IDENTIFIER = ByteArray(Advertisement.RESOLVABLE_TAG_LENGTH) { 1 }
    }
}
