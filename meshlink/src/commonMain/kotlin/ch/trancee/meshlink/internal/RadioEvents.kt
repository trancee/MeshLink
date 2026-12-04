package ch.trancee.meshlink.internal

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.update

/**
 * A radio's events on their way from platform callbacks to the node's one collector, at most
 * [CAPACITY] unread (Constitution Q15). An event past the bound is dropped; a dropped
 * [RadioEvent.Connected] or [RadioEvent.ChannelOpened] disconnects its link or channel, which the
 * node never learns of. [events] reports the drops as [RadioEvent.Dropped] before the next event it
 * carries. Thread-safe.
 */
internal class RadioEvents {
    private val channel = Channel<RadioEvent>(CAPACITY)
    private val dropped = MutableStateFlow(0)

    val events: Flow<RadioEvent> =
        channel.receiveAsFlow().transform { event ->
            val count = dropped.getAndUpdate { 0 }
            if (count > 0) emit(RadioEvent.Dropped(count))
            emit(event)
        }

    /** Queues [event] for [events], or drops it if [CAPACITY] events wait. */
    fun emit(event: RadioEvent) {
        if (channel.trySend(event).isSuccess) return
        dropped.update { it + 1 }
        when (event) {
            is RadioEvent.Connected -> event.link.disconnect()
            is RadioEvent.ChannelOpened -> event.channel.disconnect()
            else -> Unit
        }
    }

    companion object {
        /** 32 times the deepest queue seen in VirtualAir's density runs (ticket 100). */
        const val CAPACITY: Int = 256
    }
}
