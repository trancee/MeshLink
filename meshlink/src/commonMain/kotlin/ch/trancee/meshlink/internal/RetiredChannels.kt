package ch.trancee.meshlink.internal

/**
 * The closed `CBL2CAPChannel`s of one radio session, kept until [release] (ADR 0009 amendment of 2026-12-07).
 *
 * When a `CBL2CAPChannel` is freed, CoreBluetooth closes the channel to its peer and PSM, even if
 * that channel already closed. iOS reuses the PSM for the peer's next channel, so freeing a closed
 * channel closes its open successor. Kotlin/Native frees an unreachable channel at its next
 * garbage collection, every 10 s or so, so a dropped channel would kill the next one. [retire]
 * keeps each closed channel reachable. [release] drops them all at the end of the radio session and
 * calls [collectGarbage] once, so iOS frees them while no channel is wanted. It also counts the
 * channels CoreBluetooth handed over ([received]) that are still [open], for the lab (ticket 137).
 */
internal class RetiredChannels(
    private val collectGarbage: () -> Unit,
) {
    private val channels = mutableListOf<CoreBluetoothChannel>()
    private var received = 0
    private var closed = 0

    /** The channels [received] and not yet closed, across radio sessions. */
    val open: Int get() = received - closed

    /** How many closed channels are kept. */
    val count: Int get() = channels.size

    /** CoreBluetooth handed over a channel; it counts as open until it is retired. */
    fun received() {
        received++
    }

    /** Keeps the closed [channel] until [release]. */
    fun retire(channel: CoreBluetoothChannel) {
        channels += channel
        closed++
    }

    /** Closes the unwanted [channel] and keeps it until [release]. */
    fun close(channel: CoreBluetoothChannel) {
        channel.close()
        retire(channel)
    }

    /** Drops every kept channel and, if there was one, collects garbage once. */
    fun release() {
        if (channels.isNotEmpty()) {
            channels.clear()
            collectGarbage()
        }
    }
}
