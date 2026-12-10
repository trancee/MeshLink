package ch.trancee.meshlink.internal

import ch.trancee.meshlink.InternalMeshLinkApi
import ch.trancee.meshlink.internal.CloseReason.RESOURCE_LIMIT
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A central refused for a peer's link cap (spec "Connect retries and link caps", D-76). */
@OptIn(ExperimentalCoroutinesApi::class, InternalMeshLinkApi::class)
class LinkRefusalTest {
    @Test
    fun aCentralRefusedForTheCapDoesNotDialThatAddressAgain() =
        runTest {
            // Arrange
            val air = air()
            val virtual = air.platform(StandardTestDispatcher(testScheduler))
            val full = advertiseFake(air, versions = listOf(1))
            backgroundScope.launch {
                full.events.collect { event ->
                    if (event is RadioEvent.Connected) event.link.write(record(LinkFrame.Close(RESOURCE_LIMIT)))
                }
            }
            node(virtual).start()
            advanceTimeBy(SETTLE_MILLIS)

            // Act
            val other = advertiseFake(air, versions = listOf(1))
            advanceTimeBy(PAST_DIAL_BACKOFF_MILLIS)

            // Assert
            assertEquals(1, full.ends.size)
            assertTrue(other.ends.isNotEmpty())
        }

    @Test
    fun aCentralRefusedForTheCapDoesNotDialThatPeerAgainUnderANewAddress() =
        runTest {
            // Arrange: a capped peer whose address changes while it keeps its advertisement.
            val air = air()
            val virtual = air.platform(StandardTestDispatcher(testScheduler))
            val payload =
                advertiseFake(air, versions = listOf(1))
                    .also { it.stopAdvertising() }
                    .advertisements
                    .last()
                    .second
            val before = refusing(air, payload)
            node(virtual).start()
            advanceTimeBy(SETTLE_MILLIS)

            // Act
            before.stopAdvertising()
            val after = refusing(air, payload)
            advanceTimeBy(SETTLE_MILLIS)

            // Assert
            assertEquals(1, before.ends.size)
            assertEquals(0, after.ends.size)
        }

    @Test
    fun aCentralRefusedByAPeerWithoutAnAdvertisementIdentifierDoesNotDialThatAddressAgain() =
        runTest {
            // Arrange: a backgrounded iPhone advertises no identifier and keeps its address.
            val air = air()
            val virtual = air.platform(StandardTestDispatcher(testScheduler))
            val payload =
                advertiseFake(air, versions = listOf(1))
                    .also { it.stopAdvertising() }
                    .advertisements
                    .last()
                    .second
            val full = refusing(air, payload, background = true)

            // Act
            node(virtual).start()
            advanceTimeBy(PAST_DIAL_BACKOFF_MILLIS)

            // Assert
            assertEquals(1, full.ends.size)
        }

    /** A raw radio advertising [payload] that answers every bearer with `CLOSE` `RESOURCE_LIMIT`, like a full peer. */
    private fun TestScope.refusing(
        air: VirtualAir,
        payload: ByteArray,
        background: Boolean = false,
    ): VirtualRadio {
        val radio = air.radio()
        radio.background = background
        radio.serveCapability(CapabilityRecord.of(listOf(1), payload).encode())
        radio.startAdvertising(payload)
        backgroundScope.launch {
            radio.events.collect { event ->
                if (event is RadioEvent.Connected) event.link.write(record(LinkFrame.Close(RESOURCE_LIMIT)))
            }
        }
        return radio
    }

    private companion object {
        // Long enough for a backed-off candidate to be dialed again (Backoff), had the refusal been forgotten.
        const val PAST_DIAL_BACKOFF_MILLIS = 120_000L
    }
}
