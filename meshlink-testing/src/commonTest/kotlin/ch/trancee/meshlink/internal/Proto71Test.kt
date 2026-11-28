package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DeliveryStatus
import ch.trancee.meshlink.SecurityProfile
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.time.Duration.Companion.minutes

/** PROTOTYPE 71 (throwaway): fixed against airtime-scaled timers for 131,072 B messages on the 5-node line. */
class Proto71Test {
    @Test
    fun measure() =
        runTest(timeout = 60.minutes) {
            val rows = mutableListOf<String>()
            for (rate in listOf(20_000)) for (medium in listOf(false)) for (variant in listOf("measured1.5")) for (drop in listOf(false)) {
                val scaled = variant != "fixed"
                Proto71.factor = variant.removePrefix("measured").toDouble()
                Proto71.measured = true
                for (seed in 1L..1L) {
                    Proto71.rate = null
                    Proto71.lapses = 0
                    val line = SecuredLine(seed)
                    try {
                        line.start(SecurityProfile.Classical)
                        if (medium) line.medium(0)
                        line.airtime(rate)
                        val e = line.id(4)
                        repeat(MESSAGES) { n ->
                            val text = ('a' + n).toString().repeat(LARGEST)
                            line.send(e, text, from = 0, settleMillis = 0)
                            val at = line.sentAtMillis
                            if (drop) {
                                line.settle(DROP_AT)
                                line.move(2, 10_000.0)
                                line.settle(DROP_FOR)
                                line.move(2, 50.0)
                                line.settle(SETTLE - DROP_AT - DROP_FOR)
                            } else {
                                line.settle(SETTLE)
                            }
                            val copies = (0 until 4).map { line.written(it, it + 1, at) / LARGEST.toDouble() }
                            val delivered = line.history[text]?.contains(DeliveryStatus.Delivered) == true
                            val latency = line.changes.firstOrNull { it.first == DeliveryStatus.Delivered && it.second >= at }?.second?.minus(at)
                            rows += "PROTO71 rate=$rate class=${if (medium) "medium" else "low"} timers=$variant drop=$drop seed=$seed msg=$n delivered=$delivered latencyMs=$latency copies=${copies.joinToString("/") { "%.2f".format(it) }} lapses=${Proto71.lapses}"
                        }
                    } finally {
                        line.close()
                    }
                }
            }
            println(rows.joinToString("\n"))
            java.io.File("/tmp/proto71.txt").writeText(rows.joinToString("\n"))
        }

    private companion object {
        const val LARGEST = 131_072
        const val MESSAGES = 3
        const val SETTLE = 120_000L
        const val DROP_AT = 3_000L
        const val DROP_FOR = 5_000L
    }
}
