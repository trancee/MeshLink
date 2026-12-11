package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DeliveryStatus
import ch.trancee.meshlink.SecurityProfile
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.time.Duration.Companion.minutes

/** PROTOTYPE (throwaway): the lab's mesh-line-unicast burst on an 8-node seeded line; prints latency by hops. */
class PrototypeSlowLineTest {
    @Test
    fun burst() =
        runTest(timeout = 30.minutes) {
            val seeds = (System.getenv("PROTO_SEEDS") ?: "1").split(",").map { it.trim().toLong() }
            val airtime = System.getenv("PROTO_AIRTIME")?.toInt()
            ProtoKnobs.shareDivisor = System.getenv("PROTO_SHARE")?.toInt() ?: 4
            ProtoKnobs.unicastUnlimited = System.getenv("PROTO_NOLIMIT") == "1"
            ProtoKnobs.holdOff = System.getenv("PROTO_HOLDOFF") == "1"
            for (seed in seeds) {
                val line = SecuredLine(seed, length = 8)
                line.configure = { diagnostics.debug = true }
                try {
                    line.start(SecurityProfile.Classical)
                    if (airtime != null) line.airtime(airtime)
                    val ids = List(8) { line.id(it) }
                    val start = TestClock(testScheduler).wallClockMillis()
                    val texts = mutableMapOf<String, Int>()
                    for (from in 0 until 8) for (to in 0 until 8) {
                        if (from == to) continue
                        repeat(5) { seq ->
                            val text = "$from-$to-$seq-".padEnd(256, 'x')
                            texts[text] = kotlin.math.abs(from - to)
                            line.send(ids[to], text, from = from, settleMillis = 0)
                        }
                    }
                    val doneAt = mutableMapOf<String, Long>()
                    var elapsed = 0L
                    while (elapsed < 420_000 && doneAt.size < texts.size) {
                        line.settle(1_000)
                        elapsed += 1_000
                        for (text in texts.keys) {
                            if (text !in doneAt && line.latestOf(text) == DeliveryStatus.Delivered) doneAt[text] = elapsed
                        }
                    }
                    val byHops = texts.entries.groupBy({ it.value }, { doneAt[it.key] })
                    val summary =
                        byHops.toSortedMap().map { (hops, times) ->
                            val ok = times.filterNotNull().sorted()
                            val median = ok.getOrNull(ok.size / 2)?.div(1000)
                            "$hops:n=${times.size} ok=${ok.size} med=${median}s max=${ok.lastOrNull()?.div(1000)}s"
                        }
                    val codes = line.diagnostics.flatten().groupBy { it::class.simpleName }.mapValues { (_, events) -> events.sumOf { it.count } }
                    println("PROTO codes $codes bytes " + (0 until 7).joinToString(" ") { "${it}>${it+1}=${line.written(it, it + 1, start)} ${it+1}>${it}=${line.written(it + 1, it, start)}" })
                    println("PROTO seed=$seed airtime=$airtime share=${ProtoKnobs.shareDivisor} nolimit=${ProtoKnobs.unicastUnlimited} holdoff=${ProtoKnobs.holdOff} ${summary.joinToString(" ")} start=$start")
                } finally {
                    line.close()
                }
            }
        }
}
