package ch.trancee.meshlink.internal

import ch.trancee.meshlink.internal.RadioEvent.GattRetried
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** The kind of GATT request; only a callback of the same kind answers it. */
internal enum class GattOperation { CONNECT, MTU, DISCOVER, READ, RSSI, WRITE, DESCRIPTOR_WRITE, NOTIFY }

/** What a GATT callback answered: its [status] and, for some callbacks, a [number] or [bytes]. */
internal class GattAnswer(
    val status: Int,
    val number: Int = 0,
    val bytes: ByteArray = ByteArray(0),
)

/**
 * One GATT request at a time and the callback that answers it (library rules R12 and R14). Android
 * drops or refuses a request issued while another is outstanding, so every request waits for the
 * previous one's callback; a request the stack reports busy retries every [BUSY_RETRY_MILLIS] up to
 * [BUSY_RETRIES] times, and [emit]s one [GattRetried] when it first retries. Only a callback of the
 * request's [GattOperation] and owner answers it; a cancelled request is no longer outstanding.
 */
internal class GattExchange(
    private val emit: (RadioEvent) -> Unit,
) {
    private val mutex = Mutex()

    @Volatile private var pending: Pending? = null

    @Volatile private var closed = false

    /**
     * Issues the request [start] and returns the callback's answer; null if the request never
     * started, the exchange closed or [owner] abandoned it. [start] returns [STARTED], [BUSY], or
     * anything else for a refusal. With [stalled], a started request still unanswered after
     * [answerTimeoutMillis] calls it and returns null, so a lost callback cannot hold the exchange.
     */
    suspend fun request(
        operation: GattOperation,
        owner: Any? = null,
        stalled: (() -> Unit)? = null,
        answerTimeoutMillis: Long = ANSWER_TIMEOUT_MILLIS,
        start: () -> Int,
    ): GattAnswer? =
        mutex.withLock {
            val request = Pending(operation, owner, CompletableDeferred())
            pending = request
            try {
                if (closed) request.reply.complete(null)
                if (!request.reply.isCompleted && !begin(request, start)) request.reply.complete(null)
                if (stalled != null && withTimeoutOrNull(answerTimeoutMillis) { request.reply.join() } == null) {
                    request.reply.complete(null)
                    stalled()
                }
                request.reply.await()
            } finally {
                pending = null
            }
        }

    /**
     * Answers the outstanding request if it is an [operation] request [owner] made; does nothing
     * otherwise, so a late or unsolicited callback, or one for another central, answers nothing.
     */
    fun answer(
        operation: GattOperation,
        answer: GattAnswer,
        owner: Any? = null,
    ) {
        pending?.let { if (it.operation == operation && it.owner === owner) it.reply.complete(answer) }
    }

    /** Fails the outstanding request if [owner] made it: its answer may never come. */
    fun abandon(owner: Any) {
        pending?.let { if (it.owner === owner) it.reply.complete(null) }
    }

    /** Fails the outstanding request and every later one. */
    fun close() {
        closed = true
        pending?.let { it.reply.complete(null) }
    }

    private suspend fun begin(
        request: Pending,
        start: () -> Int,
    ): Boolean {
        var result = start()
        if (busy(result)) emit(GattRetried(result.takeIf { it == BUSY }))
        var attempts = 1
        while (busy(result) && attempts < BUSY_RETRIES) {
            if (closed || request.reply.isCompleted) return false
            delay(BUSY_RETRY_MILLIS)
            result = start()
            attempts++
        }
        return result == STARTED
    }

    private fun busy(result: Int): Boolean = result == BUSY || result == LEGACY_BUSY

    private class Pending(
        val operation: GattOperation,
        val owner: Any?,
        val reply: CompletableDeferred<GattAnswer?>,
    )

    companion object {
        /** [request]'s start succeeded; its callback follows. */
        const val STARTED: Int = 0

        /** [request]'s start found the stack busy, so it retries (`ERROR_GATT_WRITE_REQUEST_BUSY`). */
        const val BUSY: Int = 201

        /** How long a busy request waits before it retries. */
        const val BUSY_RETRY_MILLIS: Long = 10

        /** How often a busy request is tried before it fails: one second in all. */
        const val BUSY_RETRIES: Int = 100

        /**
         * How long a request on an open link waits for its callback before its link closes (D-81): the
         * ATT transaction timeout (Core 6.0 Vol 3 Part F 3.3.3). The stack ends a link whose peer
         * never answers, but Android 8 can deliver an answered request's callback under the device's
         * previous address, which `BluetoothGatt` drops, and nothing else would end the wait.
         */
        const val ANSWER_TIMEOUT_MILLIS: Long = 30_000

        /**
         * How long a write without response waits for its callback on Android 8 before its link closes
         * (D-82). The stack calls back once it has queued the write, normally within milliseconds, but
         * Android 8's `GattService` can lose an open link's connection entry and then drop every write
         * without a callback.
         */
        const val LEGACY_WRITE_ANSWER_TIMEOUT_MILLIS: Long = 5_000

        /** A request that was refused before it reached the stack, for example on a closed link. */
        const val REFUSED: Int = -1

        /** A legacy request found the stack busy; it gave no status, so none is reported. */
        private const val LEGACY_BUSY: Int = -2

        /** [STARTED] if [started], else a busy stack: a legacy request reports one only as false. */
        fun legacy(started: Boolean): Int = if (started) STARTED else LEGACY_BUSY
    }
}
