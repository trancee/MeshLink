package ch.trancee.lab

import kotlin.time.TimeMark

/** How often a timed operation runs: [warmUp] untimed runs first, then [timed] timed runs. */
internal data class Repetitions(
    val warmUp: Int = 30,
    val timed: Int = 300,
)

/** The nearest-rank median and 95th percentile of a set of timed runs, in nanoseconds. */
internal class Sample private constructor(
    val medianNanos: Long,
    val p95Nanos: Long,
) {
    companion object {
        /** The nearest-rank median and p95 of [nanos], which must not be empty. */
        fun of(nanos: List<Long>): Sample {
            require(nanos.isNotEmpty()) { "a sample needs at least one run" }
            val sorted = nanos.sorted()
            return Sample(sorted.nearestRank(MEDIAN), sorted.nearestRank(P95))
        }

        private fun List<Long>.nearestRank(percent: Int): Long = this[(size * percent + PERCENT - 1) / PERCENT - 1]

        private const val MEDIAN = 50
        private const val P95 = 95
        private const val PERCENT = 100
    }
}

/** The [Sample] of [operation]'s timed runs, each timed on the monotonic clock behind [markNow]. */
internal fun measure(
    repetitions: Repetitions,
    markNow: () -> TimeMark,
    operation: () -> Unit,
): Sample {
    repeat(repetitions.warmUp) { operation() }
    return Sample.of(List(repetitions.timed) { nanosOf(markNow, operation) })
}

/** The nanoseconds [operation] takes on the monotonic clock behind [markNow]. */
internal fun nanosOf(
    markNow: () -> TimeMark,
    operation: () -> Unit,
): Long {
    val mark = markNow()
    operation()
    return mark.elapsedNow().inWholeNanoseconds
}
