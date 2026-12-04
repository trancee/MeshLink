package ch.trancee.meshlink.internal

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

class RadioEventsTest {
    @Test
    fun anEventPastTheBoundIsDroppedAndCountedBeforeTheNextEventCollected() =
        runTest {
            // Arrange
            val events = RadioEvents()
            val held = List(RadioEvents.CAPACITY) { sighted() }
            held.forEach(events::emit)

            // Act
            events.emit(sighted())
            events.emit(sighted())

            // Assert
            val collected = events.events.take(3).toList()
            assertEquals(2, assertIs<RadioEvent.Dropped>(collected[0]).count)
            assertSame(held[0], collected[1])
            assertSame(held[1], collected[2])
        }

    @Test
    fun aDroppedOpeningClosesItsLinkOrChannelAndOtherDropsCloseNothing() {
        // Arrange
        val events = RadioEvents()
        repeat(RadioEvents.CAPACITY) { events.emit(sighted()) }
        val connected = FakeLink()
        val opened = FakeLink()
        val lost = FakeLink()

        // Act
        events.emit(RadioEvent.Connected(connected))
        events.emit(RadioEvent.ChannelOpened(opened))
        events.emit(RadioEvent.Disconnected(lost))

        // Assert
        assertEquals(listOf(true, true, false), listOf(connected, opened, lost).map { it.disconnected })
    }

    @Test
    fun noDropMeansNoCount() =
        runTest {
            // Arrange
            val events = RadioEvents()
            val event = sighted()

            // Act
            events.emit(event)

            // Assert
            assertTrue(
                events.events
                    .take(1)
                    .toList()
                    .single() === event,
            )
        }

    private fun sighted() = RadioEvent.Sighted(Sighting(payload = null, peer = Handle, rssi = 0))

    private object Handle : PeerHandle

    private class FakeLink : RadioLink {
        var disconnected = false

        override val peer: PeerHandle = Handle
        override val incoming: Flow<ByteArray> = emptyFlow()
        override val attMtu: Int = 23
        override val platformCode: Int? = null
        override val phy: RadioPhy? = null

        override suspend fun write(bytes: ByteArray): RadioResult<Unit> = RadioResult.Ok(Unit)

        override fun disconnect() {
            disconnected = true
        }
    }
}
