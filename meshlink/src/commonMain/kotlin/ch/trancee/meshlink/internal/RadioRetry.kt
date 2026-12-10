package ch.trancee.meshlink.internal

import kotlinx.coroutines.delay
import kotlin.math.min

/**
 * Restarts discovery after a radio failure (ticket 123). A refused or failed GATT service ends a
 * run; the node stays running and starts the next run after [BACKOFF_MILLIS]: 5 s, 15 s, then
 * every 60 s. The first wait stays above Android's limit of 5 scan starts in 30 s, given the scan
 * windows. A run that lasted [RESET_MILLIS] starts the backoff over. A scan failure only skips its
 * scan window (ADR 0010 amendment of 2026-12-11).
 */
internal class RadioRetry(
    private val clock: Clock,
) {
    /**
     * Runs [run] until it ends without a radio failure, waiting the backoff after each one that
     * returned a failure.
     */
    suspend fun repeat(run: suspend () -> RadioFailure?) {
        var retries = 0
        while (true) {
            val started = clock.monotonicMillis()
            run() ?: return
            if (clock.monotonicMillis() - started >= RESET_MILLIS) retries = 0
            delay(BACKOFF_MILLIS[min(retries++, BACKOFF_MILLIS.lastIndex)])
        }
    }

    private companion object {
        /** The waits before the first, second and every later retry. */
        private val BACKOFF_MILLIS: List<Long> = listOf(5_000L, 15_000L, 60_000L)

        /** How long a run lasts before its failure counts as new rather than as a retry's. */
        const val RESET_MILLIS: Long = 60_000L
    }
}
