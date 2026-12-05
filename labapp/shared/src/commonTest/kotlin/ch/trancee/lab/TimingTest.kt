package ch.trancee.lab

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.TestTimeSource

class TimingTest {
    @Test
    fun theMedianAndP95AreNearestRankSamples() {
        val sample = Sample.of((300 downTo 1).map(Int::toLong))

        assertEquals(150, sample.medianNanos)
        assertEquals(285, sample.p95Nanos)
    }

    @Test
    fun aSingleSampleIsItsOwnMedianAndP95() {
        val sample = Sample.of(listOf(7))

        assertEquals(7, sample.medianNanos)
        assertEquals(7, sample.p95Nanos)
    }

    @Test
    fun anEmptySampleIsRefused() {
        assertFailsWith<IllegalArgumentException> { Sample.of(emptyList()) }
    }

    @Test
    fun measuringRunsTheWarmUpUntimedThenTimesEachRun() {
        val time = TestTimeSource()
        var runs = 0

        val sample =
            measure(Repetitions(warmUp = 2, timed = 3), time::markNow) {
                runs++
                time += (runs * 10).nanoseconds
            }

        assertEquals(5, runs)
        assertEquals(40, sample.medianNanos)
        assertEquals(50, sample.p95Nanos)
    }
}
