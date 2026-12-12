package ch.trancee.meshlink.internal

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalCoroutinesApi::class)
class VirtualChannelAirtimeTest {
    @Test
    fun channelWritesSpendConfiguredAirtimeBeforeArriving() =
        runTest {
            // Arrange
            val air = VirtualAir(backgroundScope, TestClock(testScheduler), SeededRandom(1), latencyMillis = 25..25)
            air.airtimeBytesPerSecond = 1_000
            val peripheral = air.radio(coc = true)
            val central = air.radio(coc = true)
            peripheral.serveCapability(byteArrayOf(1))
            val psm = assertIs<RadioResult.Ok<Int>>(peripheral.listenForChannels()).value
            central.startScanning()
            peripheral.startAdvertising(ByteArray(RadioPort.ADVERTISEMENT_LENGTH) { 1 })
            val sighted = assertIs<RadioEvent.Sighted>(central.events.first { it is RadioEvent.Sighted }).sighting.peer
            val link = assertIs<RadioResult.Ok<CentralLink>>(central.connect(sighted)).value
            val channel = assertIs<RadioResult.Ok<RadioStream>>(link.openChannel(psm)).value
            val accepted =
                assertIs<RadioEvent.ChannelOpened>(
                    withTimeout(100) { peripheral.events.first { it is RadioEvent.ChannelOpened } },
                ).channel

            testScheduler.advanceTimeBy(2_000)
            val firstPayload = ByteArray(1_000) { 7 }
            val secondPayload = ByteArray(1_000) { 8 }

            val before = testScheduler.currentTime
            assertIs<RadioResult.Ok<Unit>>(channel.write(firstPayload))
            assertIs<RadioResult.Ok<Unit>>(channel.write(secondPayload))
            val first = withTimeout(3_000) { accepted.incoming.first() }
            val firstArrival = testScheduler.currentTime - before
            val second = withTimeout(3_000) { accepted.incoming.first() }
            val secondArrival = testScheduler.currentTime - before

            // Assert
            assertEquals(1_025L, firstArrival)
            assertEquals(2_025L, secondArrival)
            assertContentEquals(firstPayload, first)
            assertContentEquals(secondPayload, second)
        }

    @Test
    fun writesStayInOrderWhenTheLaterWriteDrawsLessLatency() =
        runTest {
            val latencies = ArrayDeque(listOf(30, 5))
            val random =
                object : RandomSource {
                    override fun nextInt(
                        from: Int,
                        until: Int,
                    ): Int = latencies.removeFirst()
                }
            val air = VirtualAir(backgroundScope, TestClock(testScheduler), random)
            val pipe = air.Pipe()
            val arrivals = Channel<Pair<Int, Long>>(capacity = 2)

            pipe.send { arrivals.trySend(7 to testScheduler.currentTime) }
            pipe.send { arrivals.trySend(8 to testScheduler.currentTime) }

            val delivered = withTimeout(100) { List(2) { arrivals.receive() } }
            assertEquals(listOf(7 to 30L, 8 to 30L), delivered)
        }
}
