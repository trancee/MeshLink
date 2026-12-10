package ch.trancee.meshlink.internal

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class VirtualChannelAirtimeTest {
    @Test
    fun channelWritesSpendConfiguredAirtimeBeforeArriving() =
        runTest {
            // Arrange
            val air = air()
            air.airtimeBytesPerSecond = 1_000
            val peripheral = air.radio(coc = true)
            val central = air.radio(coc = true)
            peripheral.serveCapability(byteArrayOf(1))
            val psm = assertIs<RadioResult.Ok<Int>>(peripheral.listenForChannels()).value
            central.startScanning()
            peripheral.startAdvertising(ByteArray(RadioPort.ADVERTISEMENT_LENGTH) { 1 })
            val sighted = (central.events.first { it is RadioEvent.Sighted } as RadioEvent.Sighted).sighting.peer
            val link = assertIs<RadioResult.Ok<CentralLink>>(central.connect(sighted)).value
            var accepted: RadioStream? = null
            val acceptJob =
                launch {
                    val event = peripheral.events.first { it is RadioEvent.ChannelOpened } as RadioEvent.ChannelOpened
                    accepted = event.channel
                }
            val channel = assertIs<RadioResult.Ok<RadioStream>>(link.openChannel(psm)).value
            acceptJob.join()
            // Act: two back-to-back 1,000 B writes at 1,000 B/s serialize the second behind 1,000 ms of airtime.
            val before = testScheduler.currentTime
            channel.write(ByteArray(1_000) { 7 })
            channel.write(ByteArray(1_000) { 8 })
            val first = accepted!!.incoming.first()
            val second = accepted.incoming.first()
            val elapsed = testScheduler.currentTime - before

            // Assert
            assertEquals(1_000, first.size)
            assertEquals(1_000, second.size)
            assertTrue(elapsed >= 1_000L, "expected >= 1000 ms airtime, got $elapsed ms")
        }
}
