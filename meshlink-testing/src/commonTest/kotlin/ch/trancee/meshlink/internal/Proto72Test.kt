package ch.trancee.meshlink.internal

import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.SendResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.time.Duration.Companion.minutes

// PROTOTYPE (ticket 72), never merged: D-58 per-retry search against a route-error frame on the diamond.
@OptIn(ExperimentalCoroutinesApi::class)
class Proto72Test {
    @Test
    fun diamond() {
        val lines = mutableListOf<String>()
        for (rate in listOf<Int?>(null, 20_000, 50_000)) {
            for (enabled in listOf(false, true)) {
                for (seed in 1L..5L) lines += "rate=$rate error=$enabled seed=$seed " + run(seed, rate, enabled)
            }
        }
        println("PROTO72\n" + lines.joinToString("\n"))
    }

    private fun run(
        seed: Long,
        rate: Int?,
        enabled: Boolean,
    ): String {
        var out = ""
        runTest(timeout = 5.minutes) {
            Proto72.enabled = enabled
            val air = air(seed = seed, airtimeBytesPerSecond = rate)
            val platforms = List(4) { air.platform(StandardTestDispatcher(testScheduler)) }
            val nodes = platforms.map { node(it) }.onEach { it.start() }
            advanceTimeBy(SETTLE)
            val (a, x, c, y) = platforms
            val to = nodes[0].peerOn(c)
            air.move(a.radio, 0.0, 0.0)
            air.move(x.radio, 20.0, 10.0)
            air.move(y.radio, 20.0, -10.0)
            air.move(c.radio, 40.0, 15.0)
            advanceTimeBy(SETTLE)
            var arrived = -1L
            backgroundScope.launch {
                nodes[2].messages.collect { if (it.payload.size == LARGEST.size) arrived = testScheduler.currentTime }
            }
            nodes[0].send(to, ByteArray(4_097))
            advanceTimeBy(SETTLE + (rate?.let { 10_000L } ?: 0))
            air.move(c.radio, 40.0, -15.0)
            advanceTimeBy(SETTLE)
            Proto72.reset()
            var bytes = 0L
            air.onWrite = { _, b -> bytes += b.size }
            val sentAt = testScheduler.currentTime
            check(nodes[0].send(to, LARGEST) is SendResult.Accepted)
            advanceTimeBy(WINDOW)
            val latency = if (arrived < 0) "lost" else "${arrived - sentAt}"
            out =
                "latency_ms=$latency searches=${Proto72.searches} errors_sent=${Proto72.errorsSent} " +
                "error_resends=${Proto72.errorResends} bytes=$bytes"
            Proto72.enabled = false
            nodes.forEach { it.close() }
        }
        return out
    }

    private fun MeshLink.peerOn(platform: VirtualPlatform): NodeId =
        peers.value.single { it.nodeId.toByteArray().contentEquals(nodeId(platform)) }.nodeId

    private companion object {
        val LARGEST = ByteArray(131_072) { it.toByte() }
        const val SETTLE = 10_000L
        const val WINDOW = 120_000L
    }
}
