package ch.trancee.meshlink.internal

import kotlinx.coroutines.CompletableDeferred

/**
 * A CoC callback signals completion but keeps its result here until the waiter takes it.
 * This lets a cancelled waiter clean up the result on the Bluetooth queue, where both sides run.
 */
internal class AppleChannelRequest<Resource : Any> {
    private val ready = CompletableDeferred<Unit>()
    private var result: Resource? = null

    /** Stores the callback result before waking the waiter; false if already complete. */
    fun complete(result: Resource?): Boolean {
        if (ready.isCompleted) return false
        this.result = result
        ready.complete(Unit)
        return true
    }

    /** Waits for the callback without taking ownership of its resource. */
    suspend fun await() = ready.await()

    /** Takes the callback result, if any, for use or cleanup. */
    fun take(): Resource? = result.also { result = null }
}
