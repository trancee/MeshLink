package ch.trancee.meshlink.internal

import java.util.concurrent.atomic.AtomicInteger

/** The CoC channels an Android radio made and has not closed yet, on any thread, for the lab (ticket 137). */
internal class OpenChannels {
    private val count = AtomicInteger()

    val open: Int get() = count.get()

    /** Counts a new channel as open; its `onClosed` calls [closed] once. */
    fun opened() {
        count.incrementAndGet()
    }

    fun closed() {
        count.decrementAndGet()
    }
}
