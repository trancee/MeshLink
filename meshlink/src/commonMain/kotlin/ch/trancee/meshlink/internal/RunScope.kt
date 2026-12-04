package ch.trancee.meshlink.internal

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext

/**
 * One run of a node inside [scope]: a child scope that [begin] opens and [end] cancels, with every job
 * launched in it. Ended until the first [begin], so nothing launched before it runs.
 */
internal class RunScope(
    private val scope: CoroutineScope,
) : CoroutineScope {
    private var run = CoroutineScope(Job().apply { cancel() })

    override val coroutineContext: CoroutineContext get() = run.coroutineContext

    /** Starts a run. */
    fun begin() {
        run = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext.job))
    }

    /** Ends the run and waits for its jobs to finish cancelling. */
    suspend fun end() {
        run.coroutineContext.job.cancelAndJoin()
    }
}

/**
 * Items batched per key during a [run]: a key's first item starts a [delayMillis] timer, and its batch
 * goes to [send] once it holds [max] items or the timer fires, whichever comes first.
 */
internal class Batches<K : Any, T>(
    private val run: RunScope,
    private val delayMillis: Long,
    private val max: Int,
    private val send: (key: K, batch: List<T>) -> Unit,
) {
    private val pending = mutableMapOf<K, MutableList<T>>()

    /** Drops every batch not yet sent. */
    fun clear() {
        pending.clear()
    }

    /** Adds [item] to [key]'s batch. */
    fun add(
        key: K,
        item: T,
    ) {
        val batch =
            pending.getOrPut(key) {
                mutableListOf<T>().also {
                    run.launch {
                        delay(delayMillis)
                        flush(key, it)
                    }
                }
            }
        batch += item
        if (batch.size == max) flush(key, batch)
    }

    // A batch sent when full is gone by the time its timer fires.
    private fun flush(
        key: K,
        batch: List<T>,
    ) {
        if (pending[key] !== batch) return
        pending -= key
        send(key, batch)
    }
}
